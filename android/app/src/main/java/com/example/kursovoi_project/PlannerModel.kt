package com.example.kursovoi_project

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import java.time.LocalDate
import org.json.JSONObject
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.net.Uri

enum class Page(val label: String) { SERVER("Сервер"), AUTH("Вход"), CALENDAR("Календарь"), NOTES("Заметки"), STATS("Аналитика"), INBOX("Уведомления"), EDIT("Запись"), MFA("Подтверждение входа"), RECOVERY("Восстановление"), ACCOUNT("Аккаунт"), SECURITY("Безопасность"), AGENT("Ассистент") }

class PlannerModel(app: Application, private val api: CalendarApi) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, CalendarApi(Credentials(app)))
    val host get() = api.host
    val canRecoverFactor get() = api.recoveryProof.isNotEmpty()
    private val preferences=app.getSharedPreferences("preferences",0)
    var themeMode by mutableStateOf(preferences.getString("theme","system").orEmpty())
        private set
    var account by mutableStateOf<JSONObject?>(null)
        private set
    var accountMessage by mutableStateOf("")
        private set
    var page by mutableStateOf(if (host.isEmpty()) Page.SERVER else if(api.signedIn) Page.CALENDAR else Page.AUTH)
        private set
    var day by mutableStateOf(LocalDate.now())
    var period by mutableStateOf(Period.MONTH)
    var statsMonth by mutableStateOf(false)
        private set
    var records by mutableStateOf(emptyList<Entry>())
        private set
    var notices by mutableStateOf(emptyList<Notice>())
        private set
    var summary by mutableStateOf<Summary?>(null)
        private set
    var userName by mutableStateOf("")
        private set
    var analysis by mutableStateOf("")
        private set
    var categories by mutableStateOf(defaultCategories)
        private set
    var categoriesReady by mutableStateOf(false)
        private set
    fun createCategory(name: String, color: String) = run {
        val created=api.createCategory(name,color)
        categories=categories+created
        draft=draft.copy(categoryName=created.name,categoryColor=created.color,type="task")
    }
    var draft by mutableStateOf(Entry(false))
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf("")
        private set
    var challenge by mutableStateOf("")
        private set
    var authMessage by mutableStateOf("")
        private set
    var security by mutableStateOf<JSONObject?>(null)
        private set
    var factorSecret by mutableStateOf("")
        private set
    var recoveryCodes by mutableStateOf(emptyList<String>())
        private set
    var agentReply by mutableStateOf("")
        private set
    var proposal by mutableStateOf<JSONObject?>(null)
        private set
    var importErrors by mutableStateOf(emptyList<String>())
        private set
    var confirmationUncertain by mutableStateOf(false)
        private set
    private var origin = Page.CALENDAR
    private var serverOrigin = page
    private var operation: Job? = null
    private var operationId = 0L

    fun cancelRequest() {
        operationId++
        operation?.cancel()
        operation = null
        busy = false
        error = "Ожидание прекращено. Если выполнялось сохранение, обновите данные: сервер мог принять изменение."
    }

    init { if (page == Page.CALENDAR) refresh() }
    private fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        val id = ++operationId
        operation = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: SessionExpired) { reset(); page = Page.AUTH; error = e.message.orEmpty() }
            catch (e: javax.net.ssl.SSLException) { error = "Не удалось проверить защищённое соединение с сервером. Проверьте адрес и сертификат." }
            catch (e: IOException) { error = "Не удалось связаться с сервером. Проверьте сеть и повторите." }
            catch (e: Exception) { error = e.localizedMessage ?: "Не удалось выполнить запрос" }
            finally { if (id == operationId) { busy = false; operation = null } }
        }
        operation?.start()
    }
    private fun reset() {
        categories=defaultCategories; categoriesReady=false
        account=null; accountMessage=""; ReminderScheduler.clear(getApplication())
        challenge = ""; authMessage = ""; clearSecurity(); clearProposal(); agentReply = "";
        userName = ""; records = emptyList(); notices = emptyList(); summary = null; analysis = ""; draft = Entry(false)
        day = LocalDate.now(); period = Period.MONTH
    }
    fun logout() { cancelRequest(); api.logout(); reset(); error = ""; page = Page.AUTH }
    fun settings() { cancelRequest(); serverOrigin = page; clearSecurity(); clearProposal(); page = Page.SERVER; error = "" }
    fun connect(input: String) = run {
        val base = serverUrl(input, BuildConfig.DEBUG)
        val changed = base != host
        api.connect(base)
        if (changed) reset()
        page = if(api.signedIn) Page.CALENDAR else Page.AUTH
        if (api.signedIn) load()
    }
    fun authenticate(email: String, password: String, name: String?) = run {
        require(email.isNotBlank() && password.isNotEmpty()) { "Введите логин и пароль" }
        when (val result = api.authenticate(email, password, name?.ifBlank { email.trim() })) {
            LoginResult.SignedIn -> { challenge = ""; page = Page.CALENDAR; load() }
            is LoginResult.FactorRequired -> { challenge = result.challenge; page = Page.MFA }
        }
    }
    fun navigate(next: Page) {
        cancelRequest()
        if (page in listOf(Page.SECURITY,Page.ACCOUNT)) clearSecurity()
        if (page == Page.AGENT) { clearProposal(); agentReply = "" }
        if (page == Page.MFA) challenge = ""
        authMessage = ""
        page = if(next==Page.SECURITY) Page.ACCOUNT else next
        run { load() }
    }
    fun verify(code: String) = run {
        require(code.isNotBlank()) { "Введите код приложения или резервный код" }
        api.verifyFactor(challenge, code)
        challenge = ""; page = if (api.recoveryProof.isNotEmpty()) Page.ACCOUNT else Page.CALENDAR; load()
    }
    fun forgot(email: String) = run { authMessage = api.forgot(email) }
    fun recover(link: String, password: String, confirmation: String) = run {
        val message = api.resetPassword(link, password, confirmation)
        reset(); authMessage = message
    }
    private fun clearSecurity() { security = null; factorSecret = ""; recoveryCodes = emptyList() }
    fun restartFactorSetup() { if (!busy) { factorSecret = ""; error = "" } }
    fun setupFactor(password: String) = run {
        factorSecret = api.setupFactor(password).getString("secret")
    }
    fun enableFactor(code: String) = run {
        recoveryCodes = api.enableFactor(code)
        factorSecret = ""
        security = JSONObject().put("enabled", true).put("recovery_codes_remaining", recoveryCodes.size)
        syncReminders()
    }
    fun disableFactor(password: String, code: String) = run {
        api.disableFactor(password, code)
        clearSecurity()
        security = JSONObject().put("enabled", false).put("recovery_codes_remaining", 0)
        syncReminders()
    }
    fun clearProposal() { proposal = null; importErrors = emptyList(); confirmationUncertain = false }
    private fun showProposal(response: JSONObject) {
        proposal = response.optJSONObject("proposal")
        agentReply = response.optString("reply", if (proposal == null) "Нет изменений для применения" else "")
        val errors = response.optJSONArray("errors")
        importErrors = if (errors == null) emptyList() else List(errors.length()) {
            val row = errors.getJSONObject(it)
            "Строка " + row.getInt("row") + ": " + row.getString("error")
        }
    }
    fun askAgent(message: String, propose: Boolean) = run {
        clearProposal(); agentReply = ""
        showProposal(api.agentChat(message, propose))
    }
    fun importSchedule(uri: Uri) = run {
        clearProposal(); agentReply = ""
        val bytes = withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break
                    require(output.size() + count <= MAX_IMPORT_BYTES) { "Файл больше 512 КиБ" }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } ?: throw IllegalArgumentException("Не удалось открыть файл")
        }
        showProposal(api.importSchedule(bytes))
    }
    fun confirmProposal() = run {
        val id = proposal?.getString("id") ?: return@run
        try {
            val count = api.confirmProposal(id)
            clearProposal(); agentReply = "Изменений сохранено: " + count
            records = emptyList()
            notices = emptyList()
        } catch (e: HttpFailure) {
            if (e.status in listOf(404, 409)) {
                clearProposal()
                agentReply = "Обновите календарь и создайте новый предпросмотр."
            }
            if (e.status >= 500) {
                confirmationUncertain = true
                agentReply = "Проверьте календарь перед повторным подтверждением: сервер не подтвердил результат."
            }
            throw e
        } catch (e: IOException) {
            confirmationUncertain = true
            agentReply = "Ответ не получен. Изменения могли сохраниться. Проверьте календарь перед повторным подтверждением."
            throw e
        }
    }
    fun refresh() = run { load() }
    private fun showAccount(data: JSONObject) {
        account=data;userName=data.optString("name",userName)
        themeMode=data.optString("theme","system");preferences.edit().putString("theme",themeMode).apply()
    }
    private suspend fun syncReminders() {
        try {
            val revision=Credentials(getApplication()).revision
            val rows=api.reminders()
            ReminderScheduler.replace(getApplication(),rows,revision)
        } catch(e: CancellationException) { throw e }
        catch(e: SessionExpired) { throw e }
        catch(e: Exception) { accountMessage="Не удалось обновить напоминания. Повторим при восстановлении связи." }
    }
    fun updateAccount(data: JSONObject)=run {showAccount(api.updateProfile(data));accountMessage="Настройки сохранены";syncReminders()}
    fun bindEmail(email:String,password:String,code:String)=run {accountMessage=api.requestEmail(email,password,code)}
    fun confirmEmail(code:String)=run {api.confirmEmail(code);showAccount(api.profile());accountMessage="Почта подтверждена. Теперь её можно использовать для входа.";syncReminders()}
    fun changePassword(password:String,next:String,confirmation:String,code:String)=run {api.changePassword(password,next,confirmation,code);accountMessage="Пароль изменён, другие сеансы завершены";syncReminders()}
    fun avatar(uri:Uri?)=run {
        val bytes=if(uri==null)null else withContext(Dispatchers.IO){
            val resolver=getApplication<Application>().contentResolver
            val options=android.graphics.BitmapFactory.Options().apply {inJustDecodeBounds=true}
            resolver.openInputStream(uri)?.use {android.graphics.BitmapFactory.decodeStream(it,null,options)}
            require(options.outWidth>0 && options.outHeight>0){"Не удалось прочитать изображение"}
            var sample=1;while(options.outWidth/sample>512 || options.outHeight/sample>512)sample*=2
            val bitmap=resolver.openInputStream(uri)?.use {android.graphics.BitmapFactory.decodeStream(it,null,android.graphics.BitmapFactory.Options().apply{inSampleSize=sample})}
                ?:throw IllegalArgumentException("Не удалось открыть фото")
            java.io.ByteArrayOutputStream().use {out->bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,85,out);bitmap.recycle();out.toByteArray()}
        }
        showAccount(api.avatar(bytes));accountMessage="Аватар сохранён"
    }
    private suspend fun load() {
        when (page) {
            Page.CALENDAR -> {
                if (userName.isBlank()) showAccount(api.profile())
                val events = api.records(false)
                records = events + api.records(true)
                notices = api.notices()
                syncReminders()
            }
            Page.NOTES -> records = api.records(true)
            Page.STATS -> {
                summary = null
                val start = statsStart()
                summary = api.analytics(start, if (statsMonth) start.plusMonths(1).minusDays(1) else start.plusDays(6))
            }
            Page.SECURITY -> security = api.securityStatus()
            Page.ACCOUNT -> {showAccount(api.profile());security=api.securityStatus()}
            Page.EDIT -> if(!draft.note) {categories=api.categories();categoriesReady=true}
            Page.INBOX -> notices = api.notices()
            else -> Unit
        }
    }
    fun statsStart(): LocalDate = LocalDate.now().let { if(statsMonth) it.withDayOfMonth(1) else it.monday() }
    fun stats(month: Boolean) = run { statsMonth = month; load() }
    fun analyze() = run { analysis = api.analyze() }
    fun mark(id: Int) = run { api.markRead(id); notices = notices.map { if(it.id == id) it.copy(read = true) else it } }
    fun edit(entry: Entry) {
        if (busy) return
        origin = page; draft = entry; error = ""; page = Page.EDIT
        if(!entry.note) run { categoriesReady=false; categories=api.categories(); categoriesReady=true }
    }
    fun save() = run {
        val saved = draft
        api.save(saved)
        if (origin == Page.CALENDAR && saved.date.isNotBlank()) day = LocalDate.parse(saved.date)
        page = origin; load()
        if(origin!=Page.CALENDAR) syncReminders()
    }
    fun delete(entry: Entry) = run {
        api.delete(entry)
        records = records.filterNot { it.note == entry.note && it.id == entry.id }
        load()
        if(page!=Page.CALENDAR) syncReminders()
    }
    fun back() {
        if (busy) { cancelRequest(); return }
        error = ""
        when(page) {
            Page.EDIT -> page = origin
            Page.SERVER -> page = if (serverOrigin == Page.SERVER) Page.AUTH else serverOrigin
            Page.MFA -> { challenge = ""; page = Page.AUTH }
            Page.RECOVERY -> { authMessage = ""; page = Page.AUTH }
            Page.NOTES,Page.STATS,Page.INBOX,Page.SECURITY,Page.ACCOUNT,Page.AGENT -> navigate(Page.CALENDAR)
            else -> Unit
        }
    }
}
