package com.example.kursovoi_project

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

private fun JSONObject.field(key: String) = if (isNull(key)) "" else getString(key)
private fun <T> JSONArray.rows(map: (JSONObject) -> T) = List(length()) { map(getJSONObject(it)) }

class CalendarApi(private val vault: Credentials, private val transport: ApiTransport = UrlConnectionTransport()) {
    private val sessionLock = Credentials.sessionLock
    private val refreshLock = Mutex()
    private var generation = 0L
    private data class Snapshot(val generation: Long, val host: String, val tokens: JSONObject?, val revision: String)
    private var observedRevision = vault.revision
    private fun snapshot() = synchronized(sessionLock) {
        if(observedRevision != vault.revision) { tokens=vault.read(); observedRevision=vault.revision; generation++ }
        Snapshot(generation, host, tokens, vault.revision)
    }
    private fun checkSession(s: Snapshot) {
        if (generation != s.generation || host != s.host || vault.revision != s.revision) throw CancellationException("Сессия изменена")
    }
    private fun <T> mutate(s: Snapshot, action: () -> T): T = synchronized(sessionLock) {
        checkSession(s)
        action()
    }
    @Volatile private var tokens = vault.read()
    @Volatile var recoveryProof: String = ""
        private set
    val signedIn get() = tokens != null
    val host get() = vault.host

    private suspend fun <T> onIo(action: suspend () -> T): T = withContext(Dispatchers.IO) {
        action()
    }
    private suspend fun send(base: String, path: String, method: String = "GET", body: ByteArray? = null,
        bearer: String? = null, contentType: String = "application/json; charset=utf-8"): String =
        transport.awaitExchange(base, path, method, body, bearer, contentType).checked()

    suspend fun connect(input: String) = onIo {
        val s = snapshot()
        val base = serverUrl(input, BuildConfig.DEBUG)
        // Anonymous probe deliberately bypasses authenticated refresh and session handling.
        val result = transport.awaitExchange(base, "/api/auth/me", "GET", null, null, "application/json")
        require(result.status == 401 && runCatching { JSONObject(result.body).opt("detail") is String }.getOrDefault(false)) {
            "API не подтвердил доступность (HTTP ${result.status}). Проверьте адрес сервера."
        }
        mutate(s) { if (base != host) { generation++; vault.changeHost(base); tokens = null } }
    }
    private fun clearSession() { generation++; tokens = null; recoveryProof = ""; vault.clear() }
    fun logout() = synchronized(sessionLock) { clearSession() }
    private fun replaceTokens(pair: JSONObject, newIdentity: Boolean = false) {
        recoveryProof = pair.optString("recovery_token").takeUnless { it == "null" }.orEmpty()
        val credentials = JSONObject().put("access_token", pair.getString("access_token")).put("refresh_token", pair.getString("refresh_token"))
        vault.save(credentials, newIdentity)
        observedRevision = vault.revision
        tokens = credentials
    }
    suspend fun authenticate(email: String, password: String, name: String?): LoginResult = onIo {
        val s = snapshot()
        val body = JSONObject().put(if(name==null) "identifier" else "username", email.trim()).put("password", password)
        val action = if (name == null) "login" else { body.put("name", name.trim()); "register" }
        val response = JSONObject(send(s.host, "/api/auth/" + action, "POST", body.toString().toByteArray()))
        mutate(s) { if (response.optBoolean("mfa_required")) {
            clearSession()
            LoginResult.FactorRequired(response.getString("challenge_token"))
        } else {
            generation++; replaceTokens(response, true)
            LoginResult.SignedIn
        } }
    }
    suspend fun verifyFactor(challenge: String, code: String) = onIo {
        val s = snapshot()
        val data = JSONObject().put("challenge_token", challenge).put("code", code.trim())
        val response = JSONObject(send(s.host, "/api/auth/mfa/verify", "POST", data.toString().toByteArray()))
        mutate(s) { generation++; replaceTokens(response, true) }
    }
    suspend fun forgot(email: String): String = onIo {
        val body = JSONObject().put("email", email.trim())
        JSONObject(send(host, "/api/auth/password/forgot", "POST", body.toString().toByteArray())).getString("message")
    }
    suspend fun resetPassword(link: String, password: String, confirmation: String): String = onIo {
        val s = snapshot()
        validatePassword(password, confirmation)
        val body = JSONObject().put("token", recoveryToken(link)).put("new_password", password)
        val response = JSONObject(send(s.host, "/api/auth/password/reset", "POST", body.toString().toByteArray()))
        mutate(s) { clearSession() }
        response.getString("message")
    }
    // Network I/O never holds sessionLock. Only refreshes are serialized.
    private suspend fun authorized(path: String, method: String, body: ByteArray?, contentType: String,
        s: Snapshot = snapshot()): String {
        suspend fun sessionRejected(failure: HttpFailure, access: String): Boolean {
            if (failure.status != 401) return false
            // MFA mutations also use 401 for an incorrect password/code. Check the
            // access token separately before retrying any sensitive submission.
            if (path in setOf("auth/mfa/setup", "auth/mfa/enable", "auth/mfa/disable", "account", "account/password", "account/email/request")) {
                val probe = transport.awaitExchange(s.host, "/api/auth/me", "GET", null, access, "application/json")
                if (probe.status != 401) { probe.checked(); return false }
            }
            return true
        }
        val pair = s.tokens ?: throw SessionExpired()
        suspend fun attempt(access: String): String {
            try {
                val result = send(s.host, "/api/" + path, method, body, access, contentType)
                mutate(s) { }
                return result
            } catch (e: Exception) {
                mutate(s) { }
                throw e
            }
        }
        try {
            return attempt(pair.getString("access_token"))
        } catch (failure: HttpFailure) {
            if (!sessionRejected(failure, pair.getString("access_token"))) throw failure
        }
        val access = refreshLock.withLock {
            val current = mutate(s) { tokens ?: throw SessionExpired() }
            if (current !== pair) current.getString("access_token") else {
                try {
                    val refresh = JSONObject().put("refresh_token", pair.getString("refresh_token"))
                    val response = JSONObject(send(s.host, "/api/auth/refresh", "POST", refresh.toString().toByteArray()))
                    mutate(s) { replaceTokens(response); tokens!!.getString("access_token") }
                } catch (failure: HttpFailure) {
                    if (failure.status != 401) throw failure
                    mutate(s) { clearSession() }
                    throw SessionExpired()
                }
            }
        }
        try {
            return attempt(access)
        } catch (failure: HttpFailure) {
            if (!sessionRejected(failure, access)) throw failure
            mutate(s) { clearSession() }
            throw SessionExpired()
        }
    }
    private suspend fun request(path: String, method: String = "GET", body: JSONObject? = null): String =
        onIo { authorized(path, method, body?.toString()?.toByteArray(), "application/json; charset=utf-8") }

    suspend fun securityStatus() = JSONObject(request("auth/mfa/status"))
    suspend fun setupFactor(password: String) =
        JSONObject(request("auth/mfa/setup", "POST", JSONObject().put("password", password)))
    suspend fun enableFactor(code: String): List<String> = onIo {
        val s = snapshot()
        val data = JSONObject().put("code", code.trim()).toString().toByteArray()
        val response = JSONObject(authorized("auth/mfa/enable", "POST", data, "application/json", s))
        mutate(s) { generation++; replaceTokens(response, true) }
        response.getJSONArray("recovery_codes").let { list -> List(list.length()) { list.getString(it) } }
    }
    suspend fun disableFactor(password: String, code: String) = onIo {
        val s = snapshot()
        val data = JSONObject().put("password", password).put("code", code.trim().ifBlank { recoveryProof }).toString().toByteArray()
        val response = JSONObject(authorized("auth/mfa/disable", "POST", data, "application/json", s))
        mutate(s) { generation++; replaceTokens(response, true) }
    }
    suspend fun agentChat(message: String, propose: Boolean): JSONObject {
        require(message.trim().length in 1..2000) { "Введите вопрос до 2000 символов" }
        return JSONObject(request("agent/chat", "POST", JSONObject().put("message", message.trim()).put("mode", if(propose) "propose" else "advice")))
    }
    suspend fun importSchedule(bytes: ByteArray): JSONObject = onIo {
        require(bytes.size in 1..MAX_IMPORT_BYTES) { "Выберите XLSX до 512 КиБ" }
        JSONObject(authorized("agent/import", "POST", bytes, "application/octet-stream"))
    }
    suspend fun confirmProposal(id: String): Int =
        JSONObject(request("agent/confirm", "POST", JSONObject().put("proposal_id", id))).getInt("applied")
    suspend fun profileName() = JSONObject(request("auth/me")).getString("name")
    suspend fun profile() = JSONObject(request("auth/me"))
    suspend fun updateProfile(data: JSONObject) = JSONObject(request("account", "PATCH", data))
    suspend fun reminders() = JSONArray(request("account/reminders"))
    suspend fun requestEmail(email: String, password: String, code: String) = JSONObject(request("account/email/request", "POST", JSONObject().put("email",email.trim()).put("password",password).put("code",code))).getString("message")
    private suspend fun accountTokens(path: String, data: JSONObject) = onIo {
        val s=snapshot()
        val response=JSONObject(authorized(path,"POST",data.toString().toByteArray(),"application/json",s))
        mutate(s) { generation++; replaceTokens(response,true) }
    }
    suspend fun confirmEmail(code: String) = accountTokens("account/email/confirm",JSONObject().put("code",code.trim()))
    suspend fun changePassword(password: String, next: String, confirmation: String, code: String) {
        validatePassword(next,confirmation)
        accountTokens("account/password",JSONObject().put("password",password).put("new_password",next).put("code",code))
    }
    suspend fun avatar(bytes: ByteArray?) = onIo {
        JSONObject(authorized("account/avatar",if(bytes==null)"DELETE" else "PUT",bytes,"application/octet-stream"))
    }
    suspend fun records(note: Boolean): List<Entry> = JSONArray(request(if (note) "notes" else "events")).rows {
        Entry(note,it.getInt("id"),it.field("title"),it.field(if(note) "text" else "description"),it.field("date"),
            it.field("type"),it.field(if(note) "time" else "start_time").take(5),it.field("end_time").take(5),it.field("link"),it.field("category_name"),it.field("category_color"))
    }
    suspend fun save(entry: Entry) {
        entry.validate()
        val body = JSONObject().put("title",entry.title.trim().ifBlank { "Без названия" })
        fun optional(key: String, value: String) { body.put(key, if(value.isBlank()) JSONObject.NULL else value.trim()) }
        if (entry.note) { body.put("text",entry.text.trim()); optional("note_date",entry.date); optional("time",entry.start) }
        else {
            body.put("date",entry.date).put("type",entry.type)
            val category = entry.category()
            body.put("category_name",category.name).put("category_color",category.color)
            optional("description",entry.text); optional("start_time",entry.start); optional("end_time",entry.end); optional("link",entry.link)
        }
        val collection = if(entry.note) "notes" else "events"
        if(entry.id == 0) request(collection,"POST",body) else request(collection + "/" + entry.id,"PUT",body)
    }
    suspend fun delete(entry: Entry) { request((if(entry.note) "notes/" else "events/") + entry.id,"DELETE") }
    suspend fun categories() = JSONArray(request("categories")).rows { Category(it.getString("name"),it.getString("color")) }
    suspend fun createCategory(name: String, color: String): Category {
        val data=JSONObject(request("categories","POST",JSONObject().put("name",name.trim()).put("color",color)))
        return Category(data.getString("name"),data.getString("color"))
    }
    suspend fun notices() = JSONArray(request("notifications?today=" + LocalDate.now())).rows {
        Notice(it.getInt("id"),it.getString("message"),it.getBoolean("is_read"))
    }
    suspend fun markRead(id: Int) { request("notifications/" + id + "/read","PATCH") }
    suspend fun analytics(start: LocalDate,end: LocalDate): Summary {
        val data = JSONObject(request("analytics?from=" + start + "&to=" + end))
        return Summary(data.getInt("total_events"),data.getInt("total_notes"),
            data.getJSONArray("by_type").rows { it.getString("type") to it.getInt("count") }.toMap(),
            data.getJSONArray("daily_activity").rows { LocalDate.parse(it.getString("date")) to it.getInt("count") }.toMap())
    }
    suspend fun analyze() = JSONObject(request("ai/analyze")).getString("analysis")
}
