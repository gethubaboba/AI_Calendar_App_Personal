package com.example.kursovoi_project

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import org.json.JSONObject

@Composable fun AgentScreen(m: PlannerModel) {
    var message by rememberSaveable {mutableStateOf("")}
    var propose by rememberSaveable {mutableStateOf(false)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) m.importSchedule(uri)
    }
    Panel {
        Heading("Ассистент календаря")
        Choices(listOf("Совет","Предложить изменение"),if(propose) 1 else 0) {
            if(!m.busy) {propose=it==1;m.clearProposal()}
        }
        Field("Вопрос",message,{if(!m.busy && it.length<=2000) {message=it;m.clearProposal()}},multiline=true)
        Action("Отправить",!m.busy && message.isNotBlank()) {m.askAgent(message,propose)}
    }
    Panel {
        Heading("Импорт расписания")
        Hint("XLSX до 512 КиБ, один лист до 100 строк. Обязательные столбцы title и date. Время задаётся парой start_time и end_time.")
        Action("Выбрать XLSX",!m.busy) {picker.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))}
    }
    if(m.importErrors.isNotEmpty()) Panel {m.importErrors.forEach {Text(it,color=MaterialTheme.colorScheme.error)}}
    m.proposal?.let { proposal ->
        Panel {
            Heading("Предпросмотр")
            val changes=proposal.getJSONArray("changes")
            repeat(changes.length()) {index ->
                val change=changes.getJSONObject(index)
                val action=mapOf("create" to "Создать","update" to "Изменить","delete" to "Удалить")[change.optString("action")].orEmpty()
                Text(action+" "+if(change.optString("kind")=="note") "заметку" else "событие")
                change.optJSONObject("before")?.let {Fields("Было",it)}
                change.optJSONObject("after")?.let {Fields("Станет",it)}
                HorizontalDivider()
            }
            if(m.confirmationUncertain) {
                Hint("Проверьте календарь. Повтор того же подтверждения может вернуть «уже использовано».")
                TextButton({m.navigate(Page.CALENDAR)},enabled=!m.busy) {Text("Проверить календарь")}
            }
            Action("Подтвердить ("+changes.length()+")",!m.busy) {m.confirmProposal()}
            TextButton({m.clearProposal()},enabled=!m.busy) {Text("Отмена")}
        }
    }
    if(m.agentReply.isNotBlank()) Panel {Text(m.agentReply)}
}
@Composable private fun Fields(label:String, fields:JSONObject) {
    val names=mapOf("title" to "Название","text" to "Текст","description" to "Описание","date" to "Дата",
        "type" to "Тип","start_time" to "Начало","end_time" to "Конец","link" to "Ссылка")
    Text(label)
    fields.keys().forEach {key ->
        if(!fields.isNull(key)) Hint((names[key] ?: key)+": "+fields.get(key).toString())
    }
}
