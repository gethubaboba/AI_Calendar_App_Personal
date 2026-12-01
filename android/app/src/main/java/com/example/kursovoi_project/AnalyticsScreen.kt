package com.example.kursovoi_project

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import java.time.temporal.ChronoUnit

@Composable fun Stats(m: PlannerModel) {
    Panel {
        Heading("Аналитика")
        Choices(listOf("Неделя","Месяц"),if(m.statsMonth) 1 else 0) {m.stats(it==1)}
        val start=m.statsStart()
        val end=if(m.statsMonth) start.plusMonths(1).minusDays(1) else start.plusDays(6)
        Hint("$start — $end")
        m.summary?.let { stats ->
            Text("Событий за период: "+stats.events)
            Text("Всего заметок: "+stats.notes)
            Heading("По типам")
            types.forEach { (type,label) -> Bar(label,stats.counts[type] ?: 0,stats.events) }
            Heading("Активность")
            val days=ChronoUnit.DAYS.between(start,end).toInt()+1
            val buckets=(0 until days).chunked(if(m.statsMonth) 7 else 1)
            val counts=buckets.map { group -> group.sumOf { stats.daily[start.plusDays(it.toLong())] ?: 0 } }
            buckets.forEachIndexed { index,group ->
                val day=start.plusDays(group.first().toLong())
                Bar(if(m.statsMonth) "Неделя "+(index+1) else day.toString(),counts[index],counts.maxOrNull() ?: 0)
            }
        }
    }
    Panel {
        Heading("ИИ-анализ")
        if(m.analysis.isNotBlank()) Text(m.analysis)
        Action(if(m.analysis.isBlank()) "Получить анализ" else "Повторить анализ",!m.busy,m::analyze)
    }
}
@Composable private fun Bar(label:String,value:Int,max:Int) {
    Text(label+" · "+value)
    LinearProgressIndicator(progress={if(max>0) value.toFloat()/max else 0f},modifier=Modifier.fillMaxWidth(),color=Emerald)
}
@Composable fun Inbox(m: PlannerModel) {
    Panel {
        Heading("Уведомления")
        if(m.notices.isEmpty() && !m.busy && m.error.isBlank()) Hint("Новых уведомлений нет")
        m.notices.forEach { notice ->
            Text(notice.message)
            if(notice.read) Hint("Прочитано")
            else TextButton({m.mark(notice.id)},enabled=!m.busy) {Text("Отметить прочитанным")}
        }
        TextButton(m::refresh,enabled=!m.busy) {Text("Обновить")}
    }
}
