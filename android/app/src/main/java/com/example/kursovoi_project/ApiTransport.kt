package com.example.kursovoi_project

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ApiResponse(val status: Int, val body: String)
fun interface ApiTransport {
    fun exchange(base: String, path: String, method: String, body: ByteArray?, bearer: String?, contentType: String): ApiResponse
}
// Test transports may be synchronous; production disconnects the socket on cancellation.
suspend fun ApiTransport.awaitExchange(base: String, path: String, method: String, body: ByteArray?, bearer: String?, contentType: String): ApiResponse =
    if (this is UrlConnectionTransport) cancellableExchange(base, path, method, body, bearer, contentType)
    else runInterruptible(Dispatchers.IO) { exchange(base, path, method, body, bearer, contentType) }
class HttpFailure(val status: Int, message: String) : Exception(message)
class SessionExpired : Exception("Сессия завершена. Войдите снова.")

class UrlConnectionTransport : ApiTransport {
    suspend fun cancellableExchange(base: String, path: String, method: String, body: ByteArray?, bearer: String?, contentType: String): ApiResponse =
        suspendCancellableCoroutine { continuation ->
            val connection = URL(base + path).openConnection() as HttpURLConnection
            continuation.invokeOnCancellation { connection.disconnect() }
            Dispatchers.IO.dispatch(EmptyCoroutineContext, Runnable {
                try {
                    if (continuation.isActive) continuation.resume(exchangeConnection(connection, path, method, body, bearer, contentType))
                } catch (e: Exception) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                } finally { connection.disconnect() }
            })
        }
    override fun exchange(base: String, path: String, method: String, body: ByteArray?, bearer: String?, contentType: String): ApiResponse {
        val connection = URL(base + path).openConnection() as HttpURLConnection
        return exchangeConnection(connection, path, method, body, bearer, contentType)
    }
    private fun exchangeConnection(connection: HttpURLConnection, path: String, method: String, body: ByteArray?, bearer: String?, contentType: String): ApiResponse {
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8000
            connection.readTimeout = if (path in listOf("/api/ai/analyze", "/api/agent/chat")) 120000 else 20000
            connection.requestMethod = method
            connection.setRequestProperty("Accept", "application/json")
            bearer?.let { connection.setRequestProperty("Authorization", "Bearer " + it) }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", contentType)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            return ApiResponse(status, stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }
}

fun ApiResponse.checked(): String {
    if (status in 200..299) return body
    val detail = runCatching { JSONObject(body).opt("detail") }.getOrNull()
    val message = when (detail) {
        is String -> detail
        is JSONArray -> (0 until detail.length()).mapNotNull { detail.optJSONObject(it)?.optString("msg") }.joinToString("\n")
        else -> ""
    }
    throw HttpFailure(status, message.ifBlank { "Ошибка сервера (HTTP $status). Повторите позже." })
}
