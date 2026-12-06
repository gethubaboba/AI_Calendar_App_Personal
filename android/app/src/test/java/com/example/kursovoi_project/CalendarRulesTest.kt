package com.example.kursovoi_project

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class CalendarRulesTest {
    @Test fun httpIsOnlyForPrivateDebugServers() {
        for (host in listOf("10.0.0.1","192.168.2.3","172.31.255.254")) {
            val url = "http://" + host + ":8000"
            assertEquals(url,serverUrl(url+"/",true))
            assertThrows(IllegalArgumentException::class.java) {serverUrl(url,false)}
        }
        for (host in listOf("172.32.0.1","8.8.8.8","localhost","192.168.256.1","user@10.0.0.1","10.0.1.1/api","012.1.1.1")) {
            assertThrows(IllegalArgumentException::class.java) {serverUrl("http://"+host,true)}
        }
        assertEquals("https://calendar.example",serverUrl("https://calendar.example/",false))
    }
    @Test fun datesSurviveMonthAndWeekBoundaries() {
        val day=LocalDate.parse("2024-03-31")
        assertEquals(LocalDate.parse("2024-02-29"),day.move(Period.MONTH,-1))
        assertEquals(LocalDate.parse("2024-03-25"),day.monday())
        assertEquals(day.plusDays(7),day.move(Period.WEEK,1))
    }
    @Test fun validatesNoteAndTimeContracts() {
        Entry(true,text="Заметка").validate()
        val event=Entry(false,title="Встреча",date="2024-02-29")
        event.copy(start="09:30",end="10:00").validate()
        event.copy(start="09:30").validate()
        Entry(true,title="Убраться").validate()
        assertEquals(64,categoryColors.toSet().size)
        for (item in listOf(event.copy(date="2024-02-30"),event.copy(end="10:00"),event.copy(start="11:00",end="10:00"),Entry(true))) {
            assertThrows(IllegalArgumentException::class.java) {item.validate()}
        }
    }
}
