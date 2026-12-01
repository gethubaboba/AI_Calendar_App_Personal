package com.example.kursovoi_project

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import java.nio.ByteBuffer

class Stage2IntegrationTest {
    private fun server():String {
        val value=InstrumentationRegistry.getArguments().getString("calendarTestUrl").orEmpty()
        assumeTrue("Requires disposable test backend",value.isNotEmpty())
        return value
    }
    private fun api()=CalendarApi(Credentials(InstrumentationRegistry.getInstrumentation().targetContext,"stage2-"+UUID.randomUUID()))
    private fun totp(secret:String):String {
        val alphabet="ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        var bits=0;var buffer=0
        val bytes=java.io.ByteArrayOutputStream()
        secret.forEach { char ->
            buffer=(buffer shl 5) or alphabet.indexOf(char)
            bits+=5
            if(bits>=8) { bits-=8;bytes.write((buffer shr bits) and 255) }
        }
        val mac=Mac.getInstance("HmacSHA1").apply {init(SecretKeySpec(bytes.toByteArray(),"HmacSHA1"))}
        val hash=mac.doFinal(ByteBuffer.allocate(8).putLong(System.currentTimeMillis()/30000).array())
        val offset=hash.last().toInt() and 15
        val number=ByteBuffer.wrap(hash,offset,4).int and 0x7fffffff
        return (number%1000000).toString().padStart(6,'0')
    }

    @Test fun realMfaAndImportContracts()=runBlocking {
        val api=api();api.connect(server())
        val email="stage2-"+UUID.randomUUID()+"@example.org"
        val password="Stage2-TestPassword!"
        api.authenticate(email,password,"Stage2")
        try {api.setupFactor("IncorrectPassword123!");fail()} catch(e:HttpFailure) {assertEquals(401,e.status)}
        assertTrue(api.signedIn)
        val secret=api.setupFactor(password).getString("secret")
        try {api.enableFactor("wrong");fail()} catch(e:HttpFailure) {assertEquals(401,e.status)}
        assertTrue(api.signedIn)
        val recovery=api.enableFactor(totp(secret))
        assertTrue(api.securityStatus().getBoolean("enabled"))
        assertTrue(recovery.size>=2)
        api.logout()
        val login=api.authenticate(email,password,null) as LoginResult.FactorRequired
        api.verifyFactor(login.challenge,recovery[0])
        assertEquals(recovery.size-1,api.securityStatus().getInt("recovery_codes_remaining"))
        val data=InstrumentationRegistry.getInstrumentation().context.assets.open("schedule.xlsx").use {it.readBytes()}
        val preview=api.importSchedule(data).getJSONObject("proposal")
        assertTrue(api.records(false).isEmpty())
        assertEquals(1,api.confirmProposal(preview.getString("id")))
        assertEquals("Imported Android event",api.records(false).single().title)
        try {api.confirmProposal(preview.getString("id"));fail()} catch(e:HttpFailure) {assertEquals(404,e.status)}
        api.disableFactor(password,recovery[1])
        assertFalse(api.securityStatus().getBoolean("enabled"))
        try {api.agentChat("Совет",false);fail()} catch(e:HttpFailure) {assertEquals(503,e.status)}
        assertTrue(api.signedIn)
    }

    @Test fun resetConsumesOnlyDisposableSeededToken()=runBlocking {
        assumeTrue("Requires specifically seeded reset fixture",
            InstrumentationRegistry.getArguments().getString("calendarResetFixture")=="true")
        val api=api();api.connect(server())
        val link="https://gethubaboba.github.io/AI_Calendar_App_Personal/reset-password/#token="+"R".repeat(43)
        api.resetPassword(link,"ChangedStage2Pass123!","ChangedStage2Pass123!")
        assertFalse(api.signedIn)
        api.authenticate("android-reset-fixture@example.org","ChangedStage2Pass123!",null)
        assertEquals("Reset fixture",api.profileName())
        try {api.resetPassword(link,"ChangedAgainPass123!","ChangedAgainPass123!");fail()}
        catch(e:HttpFailure) {assertEquals(400,e.status)}
        assertTrue(api.signedIn)
    }
}
