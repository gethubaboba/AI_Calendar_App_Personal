package com.example.kursovoi_project

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SessionTransportTest {
    private fun vault() = Credentials(InstrumentationRegistry.getInstrumentation().targetContext,"session-test-"+UUID.randomUUID())
    private fun pair(access:String="old")=JSONObject().put("access_token",access).put("refresh_token","refresh")
    private val unauthorized=ApiResponse(401,"{\"detail\":\"Not authenticated\"}")

    @Test fun probePreservesSessionAndNeverSendsBearer()=runBlocking {
        val vault=vault()
        vault.save(pair())
        var response=unauthorized
        val api=CalendarApi(vault,ApiTransport {_,path,_,_,token,_ ->
            assertEquals("/api/auth/me",path);assertNull(token);response
        })
        api.connect(PUBLIC_API)
        assertTrue(api.signedIn)
        response=ApiResponse(404,"{}")
        try {api.connect("https://another.example");fail()} catch(_:IllegalArgumentException) {}
        assertEquals(PUBLIC_API,api.host)
        assertNotNull(vault.read())
        response=unauthorized
        api.connect("https://another.example")
        assertFalse(api.signedIn)
    }

    @Test fun concurrent401RefreshesOnceAndRetainsTokensOnNetworkFailures()=runBlocking {
        val vault=vault();vault.save(pair())
        var refreshes=0
        var failNetwork=false
        val api=CalendarApi(vault,ApiTransport {_,path,_,_,token,_ ->
            if(failNetwork) throw IOException("offline")
            if(path=="/api/auth/refresh") {refreshes++;ApiResponse(200,pair("new").toString())}
            else if(token=="old") unauthorized else ApiResponse(200,"{\"name\":\"QA\"}")
        })
        coroutineScope {List(8) {async {api.profileName()}}.awaitAll()}
        assertEquals(1,refreshes)
        failNetwork=true
        try {api.profileName();fail()} catch(_:IOException) {}
        assertTrue(api.signedIn);assertNotNull(vault.read())
    }

    @Test fun refreshServerErrorDoesNotLogoutButInvalidRefreshDoes()=runBlocking {
        val vault=vault();vault.save(pair())
        var status=503
        val api=CalendarApi(vault,ApiTransport {_,path,_,_,_,_ ->
            if(path=="/api/auth/refresh") ApiResponse(status,"{\"detail\":\"Unavailable\"}") else unauthorized
        })
        try {api.profileName();fail()} catch(e:HttpFailure) {assertEquals(503,e.status)}
        assertTrue(api.signedIn)
        status=401
        try {api.profileName();fail()} catch(_:SessionExpired) {}
        assertFalse(api.signedIn);assertNull(vault.read())
    }

    @Test fun logoutDoesNotWaitForRefreshAndLateResponseCannotRestoreSession()=runBlocking {
        val vault=vault();vault.save(pair())
        val entered=CountDownLatch(1);val release=CountDownLatch(1)
        val api=CalendarApi(vault,ApiTransport {_,path,_,_,token,_ ->
            if(path=="/api/auth/refresh") {
                entered.countDown();check(release.await(5,TimeUnit.SECONDS))
                ApiResponse(200,pair("new").toString())
            } else if(token=="old") unauthorized else ApiResponse(200,"{\"name\":\"QA\"}")
        })
        val request=async(Dispatchers.Default) {api.profileName()}
        assertTrue(entered.await(5,TimeUnit.SECONDS))
        withTimeout(1000) { withContext(Dispatchers.Default) { api.logout() } }
        assertNull(vault.read());assertFalse(api.signedIn)
        release.countDown()
        try {request.await();fail("Old response must be discarded")} catch(_:CancellationException) {}
        assertNull(vault.read());assertFalse(api.signedIn)
    }

    @Test fun longAgentRequestDoesNotBlockCalendarAndCanBeCancelled()=runBlocking {
        val vault=vault();vault.save(pair())
        val entered=CountDownLatch(1)
        val api=CalendarApi(vault,ApiTransport {_,path,_,_,_,_ ->
            if(path=="/api/agent/chat") {
                entered.countDown()
                Thread.sleep(30000)
                ApiResponse(200,"{}")
            } else ApiResponse(200,"{\"name\":\"QA\"}")
        })
        val slow=launch(Dispatchers.Default) {api.agentChat("Question",false)}
        assertTrue(entered.await(5,TimeUnit.SECONDS))
        assertEquals("QA",withTimeout(1000){api.profileName()})
        withTimeout(1000){slow.cancelAndJoin()}
        assertTrue(api.signedIn)
    }

    @Test fun oldDataIsDiscardedAfterServerChange()=runBlocking {
        val vault=vault();vault.save(pair())
        val entered=CountDownLatch(1);val release=CountDownLatch(1)
        val api=CalendarApi(vault,ApiTransport {_,_,_,_,bearer,_ ->
            if(bearer==null) unauthorized else {
                entered.countDown();check(release.await(5,TimeUnit.SECONDS))
                ApiResponse(200,"{\"name\":\"Old account\"}")
            }
        })
        val request=async(Dispatchers.Default){api.profileName()}
        assertTrue(entered.await(5,TimeUnit.SECONDS))
        withTimeout(1000){api.connect("https://another.example")}
        release.countDown()
        try {request.await();fail("Old server data must be discarded")} catch(_:CancellationException) {}
        assertEquals("https://another.example",api.host)
        assertFalse(api.signedIn)
    }

    @Test fun mfaAndRecoveryErrorsAreNotSessionRefresh()=runBlocking {
        var verifies=0
        val vault=vault()
        val api=CalendarApi(vault,ApiTransport {_,path,_,body,_,_ ->
            when(path) {
                "/api/auth/login" -> ApiResponse(200,"{\"mfa_required\":true,\"challenge_token\":\"challenge\"}")
                "/api/auth/mfa/verify" -> {
                    verifies++
                    assertEquals("challenge",JSONObject(String(body!!)).getString("challenge_token"))
                    if(verifies==1) unauthorized else ApiResponse(200,pair().toString())
                }
                else -> error("Unexpected endpoint")
            }
        })
        assertTrue(api.authenticate("qa@example.org","test",null) is LoginResult.FactorRequired)
        assertFalse(api.signedIn);assertNull(vault.read())
        try {api.verifyFactor("challenge","wrong");fail()} catch(e:HttpFailure) {assertEquals(401,e.status)}
        api.verifyFactor("challenge","recovery-code")
        assertTrue(api.signedIn)
    }

    @Test fun wrongSecurityCredentialsDoNotRetryOrLogout()=runBlocking {
        val vault=vault();vault.save(pair())
        var submissions=0
        var stale=false
        var refreshes=0
        val api=CalendarApi(vault,ApiTransport {_,path,_,_,token,_ ->
            when(path) {
                "/api/auth/mfa/setup", "/api/auth/mfa/enable", "/api/auth/mfa/disable" -> {
                    submissions++;unauthorized
                }
                "/api/auth/me" -> if(stale && token=="old") unauthorized else ApiResponse(200,"{}")
                "/api/auth/refresh" -> {refreshes++;ApiResponse(200,pair("new").toString())}
                else -> error("Unexpected endpoint")
            }
        })
        try {api.setupFactor("wrong");fail()} catch(e:HttpFailure) {assertEquals(401,e.status)}
        try {api.enableFactor("wrong");fail()} catch(e:HttpFailure) {assertEquals(401,e.status)}
        try {api.disableFactor("wrong","wrong");fail()} catch(e:HttpFailure) {assertEquals(401,e.status)}
        assertEquals(3,submissions);assertEquals(0,refreshes);assertTrue(api.signedIn)
        stale=true
        try {api.setupFactor("wrong");fail()} catch(e:HttpFailure) {assertEquals(401,e.status)}
        assertEquals(5,submissions);assertEquals(1,refreshes);assertTrue(api.signedIn)
    }

    @Test fun enablePersistsTokensWithoutOneTimeRecoveryCodes()=runBlocking {
        val vault=vault();vault.save(pair())
        val api=CalendarApi(vault,ApiTransport {_,_,_,_,_,_ ->
            ApiResponse(200,pair("enabled").put("recovery_codes",org.json.JSONArray().put("one-time-code")).toString())
        })
        assertEquals(listOf("one-time-code"),api.enableFactor("123456"))
        assertEquals(2,vault.read()!!.length())
        assertFalse(vault.read()!!.has("recovery_codes"))
    }

    @Test fun resetAndAgentMatchWireContracts()=runBlocking {
        val vault=vault();vault.save(pair())
        val api=CalendarApi(vault,ApiTransport {_,path,method,body,token,type ->
            assertEquals("POST",method)
            when(path) {
                "/api/agent/import" -> {
                    assertEquals("application/octet-stream",type);assertArrayEquals(byteArrayOf(1,2,3),body)
                    ApiResponse(200,"{\"proposal\":null,\"errors\":[{\"row\":2,\"error\":\"Bad date\"}]}")
                }
                "/api/agent/confirm" -> {
                    assertEquals("proposal",JSONObject(String(body!!)).getString("proposal_id"))
                    ApiResponse(409,"{\"detail\":\"Snapshot changed\"}")
                }
                "/api/auth/password/reset" -> {
                    assertNull(token)
                    val json=JSONObject(String(body!!));assertEquals("reset-token",json.getString("token"))
                    assertEquals("LongPassword123!",json.getString("new_password"))
                    ApiResponse(200,"{\"message\":\"Password changed\"}")
                }
                else -> error("Unexpected endpoint")
            }
        })
        assertEquals(1,api.importSchedule(byteArrayOf(1,2,3)).getJSONArray("errors").length())
        try {api.confirmProposal("proposal");fail()} catch(e:HttpFailure) {assertEquals(409,e.status)}
        assertTrue(api.signedIn)
        api.resetPassword("https://gethubaboba.github.io/AI_Calendar_App_Personal/reset-password#token=reset-token","LongPassword123!","LongPassword123!")
        assertFalse(api.signedIn)
    }
}
