package com.example.kursovoi_project

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class CalendarApiTest {
    @Test fun refreshEditDeleteAndReadReminder() = runBlocking {
        val server = InstrumentationRegistry.getArguments().getString("calendarTestUrl").orEmpty()
        assumeTrue("Requires a disposable backend", server.isNotEmpty())
        val id = UUID.randomUUID().toString()
        val vault = Credentials(InstrumentationRegistry.getInstrumentation().targetContext, "qa-" + id)
        val email = "qa-" + id + "@example.org"
        val api = CalendarApi(vault)
        api.connect(server)
        api.authenticate(email, "calendar-qa-password", "QA")
        api.logout()
        api.authenticate(email, "calendar-qa-password", null)
        vault.save(vault.read()!!.put("access_token", "expired"))
        val restored = CalendarApi(vault)
        assertEquals("QA", restored.profileName())
        assertNotEquals("expired", vault.read()!!.getString("access_token"))
        val today = LocalDate.now().toString()
        restored.save(Entry(false, title = "Meeting", date = today, start = "10:00", end = "11:00"))
        val event = restored.records(false).single()
        restored.save(event.copy(type = "task", start = "", end = ""))
        assertEquals("task", restored.records(false).single().type)
        val notice = restored.notices().single()
        restored.markRead(notice.id)
        assertTrue(restored.notices().single().read)
        restored.save(Entry(true, title = "Note", text = "Draft", date = today))
        val note = restored.records(true).single()
        restored.save(note.copy(text = "Updated", date = ""))
        assertEquals("", restored.records(true).single().date)
        restored.delete(note)
        restored.delete(event)
        assertTrue(restored.records(false).isEmpty())
        assertTrue(restored.records(true).isEmpty())
        restored.logout()
        assertNull(vault.read())
    }
}
