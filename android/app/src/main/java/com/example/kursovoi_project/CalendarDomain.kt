package com.example.kursovoi_project

import java.net.URI
import java.time.LocalDate
import java.time.LocalTime

enum class Period(val label: String) { MONTH("Месяц"), WEEK("Неделя"), DAY("День") }

fun LocalDate.move(period: Period, steps: Long): LocalDate = when (period) {
    Period.MONTH -> plusMonths(steps)
    Period.WEEK -> plusWeeks(steps)
    Period.DAY -> plusDays(steps)
}
fun LocalDate.monday(): LocalDate = minusDays(dayOfWeek.value - 1L)

fun privateHost(host: String): Boolean {
    val parts = host.split(".")
    if (parts.size != 4 || parts.any { !it.matches(Regex("0|[1-9][0-9]{0,2}")) }) return false
    val ip = parts.map(String::toInt)
    return ip.all { it <= 255 } && (ip[0] == 10 || ip[0] == 192 && ip[1] == 168 || ip[0] == 172 && ip[1] in 16..31)
}

fun serverUrl(input: String, debug: Boolean): String {
    val uri = runCatching { URI(input.trim()) }.getOrNull()
    require(uri != null && uri.host != null && uri.userInfo == null && uri.query == null &&
        uri.fragment == null && uri.path in listOf("", "/") && (uri.port == -1 || uri.port in 1..65535)) {
        "Введите адрес сервера со схемой и портом, без пути /api"
    }
    require(uri.scheme == "https" || debug && uri.scheme == "http" && privateHost(uri.host)) {
        "Используйте HTTPS или частный IPv4-адрес компьютера по HTTP в debug-сборке"
    }
    return uri.toASCIIString().trimEnd('/')
}

data class Entry(val note: Boolean, val id: Int = 0, val title: String = "", val text: String = "",
    val date: String = "", val type: String = "task", val start: String = "", val end: String = "", val link: String = "", val categoryName: String = "", val categoryColor: String = "") {
    fun validate() {
        require(if (note) title.isNotBlank() || text.isNotBlank() else title.isNotBlank()) { if (note) "Введите название или описание заметки" else "Введите название" }
        require(note && date.isBlank() || runCatching { LocalDate.parse(date) }.isSuccess) { "Укажите дату в формате ГГГГ-ММ-ДД" }
        if(note && start.isNotBlank()) require(date.isNotBlank() && runCatching {LocalTime.parse(start)}.isSuccess) {"Для времени заметки укажите дату"}
        if (!note) {
            require((start.isEmpty() && end.isEmpty()) || runCatching { val from = LocalTime.parse(start); end.isEmpty() || from < LocalTime.parse(end) }.getOrDefault(false)) {
                "Для окончания укажите начало. Конец должен быть позже начала."
            }
            require(link.isEmpty() || runCatching { URI(link).let { it.scheme in listOf("http","https") && it.host != null } }.getOrDefault(false)) { "Введите ссылку HTTP или HTTPS" }
        }
    }
}
val types = mapOf("meeting" to "Встреча", "task" to "Задача", "note" to "Заметка")
data class Notice(val id: Int, val message: String, val read: Boolean)
data class Summary(val events: Int, val notes: Int, val counts: Map<String, Int>, val daily: Map<LocalDate, Int>)


data class Category(val name: String, val color: String)
val categoryColors = listOf(51,102,153,204).flatMap { r -> listOf(51,102,153,204).flatMap { g -> listOf(51,102,153,204).map { b -> "#%02x%02x%02x".format(r,g,b) } } }
val defaultCategories = listOf(Category("Задача","#3366cc"),Category("Работа","#9966cc"),Category("Учёба","#cc9933"),Category("Отдых","#339966"),Category("Встреча","#339999"),Category("Заметка","#cc6633"))
fun Entry.category() = Category(categoryName.ifBlank {types[type] ?: "Задача"}, categoryColor.ifBlank {when(type){"meeting"->"#339999";"note"->"#cc6633";else->"#3366cc"}})
