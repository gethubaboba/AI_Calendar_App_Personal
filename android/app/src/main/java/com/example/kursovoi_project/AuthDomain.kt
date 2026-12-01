package com.example.kursovoi_project

import java.net.URI
import java.net.URLDecoder

const val PUBLIC_API = "https://adm1.tail8308a5.ts.net"
const val RESET_HOST = "gethubaboba.github.io"
const val RESET_PATH = "/AI_Calendar_App_Personal/reset-password"
const val MAX_IMPORT_BYTES = 512 * 1024

sealed interface LoginResult {
    data object SignedIn : LoginResult
    data class FactorRequired(val challenge: String) : LoginResult
}

fun recoveryToken(link: String): String {
    val uri = runCatching { URI(link.trim()) }.getOrNull()
    require(uri != null && uri.scheme == "https" && uri.host == RESET_HOST && uri.userInfo == null &&
        uri.port == -1 && uri.query == null && uri.path.trimEnd('/') == RESET_PATH) {
        "Вставьте ссылку восстановления с сайта календаря из письма"
    }
    val values = uri.rawFragment.orEmpty().split("&").filter { it.substringBefore("=") == "token" }
    require(values.size == 1) { "В ссылке отсутствует единственный токен восстановления" }
    val token = runCatching { URLDecoder.decode(values.single().substringAfter("=", ""), "UTF-8") }.getOrDefault("")
    require(token.matches(Regex("[A-Za-z0-9_-]{1,128}"))) { "Некорректная ссылка восстановления" }
    return token
}

fun validatePassword(password: String, confirmation: String) {
    require(password.length >= 12 && password.toByteArray(Charsets.UTF_8).size <= 72) {
        "Пароль — от 12 символов и до 72 байт UTF-8"
    }
    require(password == confirmation) { "Пароли не совпадают" }
}
