package com.example.kursovoi_project

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID

class PublicApiTest {
    @Test fun anonymousHttpsProbeOnPublicServer() = runBlocking {
        assumeTrue("Explicit opt-in for the anonymous public probe",
            InstrumentationRegistry.getArguments().getString("calendarPublicProbe") == "true")
        val vault = Credentials(InstrumentationRegistry.getInstrumentation().targetContext, "public-probe-" + UUID.randomUUID())
        val api = CalendarApi(vault)
        api.connect(PUBLIC_API)
        assertEquals(PUBLIC_API, api.host)
        assertFalse(api.signedIn)
        assertNull(vault.read())
    }
}
