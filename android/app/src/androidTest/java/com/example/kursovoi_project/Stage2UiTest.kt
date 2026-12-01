package com.example.kursovoi_project

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID
import java.util.concurrent.CountDownLatch

class Stage2UiTest {
    @get:Rule val ui=createComposeRule()
    private fun model(transport:ApiTransport):PlannerModel {
        val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        val m=PlannerModel(app,CalendarApi(Credentials(app,"ui-"+UUID.randomUUID()),transport))
        ui.setContent {MaterialTheme {PlannerApp(m)}}
        return m
    }
    private fun tap(text:String)=ui.onNodeWithText(text).performScrollTo().performClick()
    private fun ready(m:PlannerModel)=ui.waitUntil(10000){!m.busy}

    @Test fun slowRequestKeepsLogoutAndNavigationAvailable() {
        val entered=CountDownLatch(1)
        val m=model(ApiTransport {_,path,_,_,_,_ ->
            when(path) {
                "/api/auth/login" -> ApiResponse(200,"{\"access_token\":\"a\",\"refresh_token\":\"r\"}")
                "/api/auth/me" -> ApiResponse(200,"{\"name\":\"QA\"}")
                "/api/agent/chat" -> {entered.countDown();Thread.sleep(30000);ApiResponse(200,"{\"reply\":\"Old response\"}")}
                else -> ApiResponse(200,"[]")
            }
        })
        ui.runOnIdle {m.authenticate("qa@example.org","password",null)};ready(m)
        ui.runOnIdle {m.navigate(Page.AGENT)};ready(m)
        ui.runOnIdle {m.askAgent("Question",false)}
        ui.waitUntil(5000){entered.count==0L}
        ui.onNodeWithText("Прекратить ожидание").assertIsEnabled()
        ui.onNodeWithText("Меню").performClick()
        ui.onNodeWithText("Выйти").performClick()
        ready(m)
        assertEquals(Page.AUTH,m.page)
        assertEquals("",m.agentReply)
        ui.onNodeWithText("Войти").assertExists()
    }

    @Test fun mfaRetryPreservesChallengeAndEntersCalendar() {
        var attempts=0
        val m=model(ApiTransport {_,path,_,body,_,_ ->
            when(path) {
                "/api/auth/login" -> ApiResponse(200,"{\"mfa_required\":true,\"challenge_token\":\"test\"}")
                "/api/auth/mfa/verify" -> {
                    assertEquals("test",JSONObject(String(body!!)).getString("challenge_token"))
                    attempts++
                    if(attempts==1) ApiResponse(401,"{\"detail\":\"Неверный код\"}")
                    else ApiResponse(200,"{\"access_token\":\"a\",\"refresh_token\":\"r\"}")
                }
                "/api/auth/me" -> ApiResponse(200,"{\"name\":\"QA\"}")
                else -> ApiResponse(200,"[]")
            }
        })
        ui.onNodeWithText("Электронная почта").performTextInput("qa@example.org")
        ui.onNodeWithText("Пароль").performTextInput("password")
        tap("Войти");ready(m)
        ui.onNodeWithText("Код").performTextInput("wrong")
        tap("Подтвердить вход");ready(m)
        ui.onNodeWithText("Неверный код").assertExists()
        ui.onNodeWithText("Код").performTextReplacement("recovery-code")
        tap("Подтвердить вход");ready(m)
        assertEquals(Page.CALENDAR,m.page)
    }

    @Test fun proposalNeedsConfirmationAndConflictClearsPreview() {
        var confirms=0
        val m=model(ApiTransport {_,path,_,_,_,_ ->
            when(path) {
                "/api/auth/login" -> ApiResponse(200,"{\"access_token\":\"a\",\"refresh_token\":\"r\"}")
                "/api/auth/me" -> ApiResponse(200,"{\"name\":\"QA\"}")
                "/api/agent/chat" -> ApiResponse(200,"{\"reply\":\"Проверьте изменение\",\"proposal\":{\"id\":\"p\",\"changes\":[{\"action\":\"create\",\"kind\":\"event\",\"after\":{\"title\":\"Meeting\"}}]}}")
                "/api/agent/confirm" -> {confirms++;ApiResponse(409,"{\"detail\":\"Данные изменились\"}")}
                else -> ApiResponse(200,"[]")
            }
        })
        ui.runOnIdle {m.authenticate("qa@example.org","password",null)};ready(m)
        ui.runOnIdle {m.navigate(Page.AGENT)};ready(m)
        ui.onNodeWithText("Вопрос").performTextInput("Создай встречу")
        tap("Предложить изменение");tap("Отправить");ready(m)
        assertEquals(0,confirms)
        tap("Подтвердить (1)");ready(m)
        assertEquals(1,confirms);assertNull(m.proposal)
        ui.onNodeWithText("Данные изменились").assertExists()
    }

    @Test fun recoveryRequestShowsMessageAndKeepsLoginAccessible() {
        var calls=0
        val m=model(ApiTransport {_,path,_,body,token,_ ->
            assertEquals("/api/auth/password/forgot",path);assertNull(token)
            assertEquals("qa@example.org",JSONObject(String(body!!)).getString("email"))
            calls++
            ApiResponse(200,"{\"message\":\"Проверьте почту\"}")
        })
        tap("Забыли пароль?");ready(m)
        ui.onNodeWithText("Email").performTextInput("qa@example.org")
        tap("Отправить ссылку");ready(m)
        ui.onNodeWithText("Проверьте почту").assertExists()
        assertEquals(1,calls)
        tap("Вернуться ко входу")
        ui.onNodeWithText("Войти").assertExists()
    }
}
