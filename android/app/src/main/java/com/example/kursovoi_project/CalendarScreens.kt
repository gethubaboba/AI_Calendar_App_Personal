package com.example.kursovoi_project

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val locale = Locale.forLanguageTag("ru")
private val monthTitle = DateTimeFormatter.ofPattern("LLLL yyyy",locale)

private val weekdays = listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс")

@Composable fun CalendarScreen(m: PlannerModel) {
    val day = m.day
    Text("Ваш день",fontSize=30.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold,color=Ink)
    Hint(day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM",locale)).replaceFirstChar {it.titlecase(locale)})
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ m.day = day.move(m.period, -1) }) {
                Text("‹", Modifier.semantics { contentDescription = "Предыдущий период" })
            }
            val title = when (m.period) {
                Period.MONTH -> day.format(monthTitle).replaceFirstChar { it.titlecase(locale) }
                Period.WEEK -> day.monday().let { it.format(DateTimeFormatter.ofPattern("dd.MM")) + " – " + it.plusDays(6).format(DateTimeFormatter.ofPattern("dd.MM")) }
                Period.DAY -> day.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
            }
            Text(title, Modifier.weight(1f), fontSize = 16.sp)
            IconButton({ m.day = day.move(m.period, 1) }) {
                Text("›", Modifier.semantics { contentDescription = "Следующий период" })
            }
            TextButton({ m.day = LocalDate.now() }) { Text("Сегодня") }
        }
        Choices(Period.entries.map { it.label }, m.period.ordinal) { m.period = Period.entries[it] }
        if(m.period!=Period.DAY) {
            val month = m.period==Period.MONTH
            val first = if(month) day.withDayOfMonth(1).monday() else day.monday()
            val occupied = remember(m.records) {m.records.map {it.date}.toSet()}
            Row { weekdays.forEach { Box(Modifier.weight(1f),contentAlignment=Alignment.Center) {Text(it,color=Muted,fontSize=12.sp)} } }
            Column { repeat(if(month) 6 else 1) { week ->
                Row {
                    repeat(7) { col ->
                        val date=first.plusDays((week*7+col).toLong())
                        val marked=date.toString() in occupied
                        val fill=when {date==day -> Mint; marked -> palette.surfaceVariant; else -> palette.surface}
                        Surface(onClick={m.day=date},modifier=Modifier.weight(1f).semantics {contentDescription=date.toString()},
                            color=fill,shape=RoundedCornerShape(8.dp)) {
                            Box(Modifier.height(42.dp),contentAlignment=Alignment.Center) {
                                Text(date.dayOfMonth.toString(),fontSize=13.sp,color=if(month && date.month!=day.month) Muted else Ink)
                            }
                        }
                    }
                }
            } }
        }
    }
    Panel {
        Heading("События дня")
        val rows=m.records.filter {it.date==day.toString()}.sortedBy {it.start}
        if(rows.isEmpty() && !m.busy && m.error.isBlank()) Hint("На этот день записей нет")
        rows.forEach { entry -> key(entry.note,entry.id) {EntryCard(m,entry)} }
        TextButton({m.edit(Entry(true,date=day.toString()))},enabled=!m.busy) {Text("+ Заметка на этот день")}
    }
}
@Composable fun NotesScreen(m: PlannerModel) {
    Text("Заметки",fontSize=30.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold,color=Ink)
    Hint("Идеи и дела в одном месте")
    Panel {
        Heading("Заметки")
        Action("Новая заметка",!m.busy) {m.edit(Entry(true))}
        val notes=m.records.filter {it.note}
        if(notes.isEmpty() && !m.busy && m.error.isBlank()) Hint("Пока нет заметок")
        notes.forEach {key(it.id) {EntryCard(m,it)}}
    }
}
@Composable private fun EntryCard(m: PlannerModel,e: Entry) {
    var confirm by remember {mutableStateOf(false)}
    var linkError by remember {mutableStateOf(false)}
    val uri=LocalUriHandler.current
    Column(Modifier.fillMaxWidth().background(palette.surfaceVariant,RoundedCornerShape(18.dp)).padding(16.dp)) {
        Hint(if(e.note) listOf("Заметка",e.date,e.start).filter(String::isNotBlank).joinToString(" · ")
            else listOf(types[e.type].orEmpty(), listOf(e.start,e.end).filter(String::isNotBlank).joinToString(" – ")).filter(String::isNotBlank).joinToString(" · "))
        Text(e.title,color=Ink,fontSize=18.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.Medium)
        if(e.text.isNotBlank()) Text(e.text,color=Muted)
        if(e.link.isNotBlank()) TextButton({
            linkError=runCatching { require(java.net.URI(e.link).scheme in listOf("https","http")); uri.openUri(e.link) }.isFailure
        }) {Text("Открыть ссылку")}
        if(linkError) Hint("Не удалось открыть ссылку")
        Row {
            TextButton({m.edit(e)},enabled=!m.busy) {Text("Изменить")}
            TextButton({confirm=true},enabled=!m.busy) {Text("Удалить")}
        }
    }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("Удалить запись?")},text={Text(e.title)},
        confirmButton={TextButton({confirm=false;m.delete(e)}) {Text("Удалить")}},
        dismissButton={TextButton({confirm=false}) {Text("Отмена")}})
}
@Composable fun Editor(m: PlannerModel) {
    val e=m.draft
    val context=LocalContext.current
    Panel {
        Heading(if(e.id!=0) "Редактировать запись" else if(e.note) "Новая заметка" else "Новое событие")
        if(!e.note) Choices(types.values.toList(),types.keys.indexOf(e.type)) {m.draft=e.copy(type=types.keys.elementAt(it))}
        Field("Название",e.title,{m.draft=m.draft.copy(title=it)})
        Field(if(e.note) "Текст заметки" else "Описание",e.text,{m.draft=m.draft.copy(text=it)},multiline=true)
        OutlinedButton({
            val date=e.date.takeIf(String::isNotBlank)?.let(LocalDate::parse) ?: m.day
            DatePickerDialog(context,{_,y,mo,d->m.draft=m.draft.copy(date=LocalDate.of(y,mo+1,d).toString())},
                date.year,date.monthValue-1,date.dayOfMonth).show()
        }) {Text("Дата · "+e.date.ifBlank {"Выбрать"})}
        if(e.note && e.date.isNotEmpty()) TextButton({m.draft=e.copy(date="",start="")}) {Text("Без даты")}
        if(e.note) {
            TextButton({
                val t=runCatching{LocalTime.parse(e.start)}.getOrDefault(LocalTime.of(13,0))
                TimePickerDialog(context,{_,h,min->m.draft=m.draft.copy(start=LocalTime.of(h,min).format(DateTimeFormatter.ofPattern("HH:mm")))},t.hour,t.minute,true).show()
            }){Text("Время заметки · "+e.start.ifBlank{"Выбрать"})}
            if(e.start.isNotEmpty())TextButton({m.draft=e.copy(start="")}){Text("Без времени")}
        }
        if(!e.note) {
            Row {
                listOf(true,false).forEach {start->
                    val value=if(start)e.start else e.end
                    TextButton({
                        val t=value.takeIf(String::isNotBlank)?.let(LocalTime::parse) ?: LocalTime.of(if(start) 9 else 10,0)
                        TimePickerDialog(context,{_,h,min->
                            val v=LocalTime.of(h,min).format(DateTimeFormatter.ofPattern("HH:mm"))
                            m.draft=if(start)m.draft.copy(start=v) else m.draft.copy(end=v)
                        },t.hour,t.minute,true).show()
                    }) {Text((if(start)"Начало" else "Конец")+" · "+value.ifEmpty {"—"})}
                }
            }
            if(e.start.isNotEmpty() || e.end.isNotEmpty()) TextButton({m.draft=e.copy(start="",end="")}) {Text("Без времени")}
            Field("Ссылка",e.link,{m.draft=m.draft.copy(link=it)})
        }
        Action(if(e.note) "Сохранить заметку" else "Сохранить событие",!m.busy,m::save)
        TextButton(m::back,enabled=!m.busy) {Text("Отмена")}
    }
}
