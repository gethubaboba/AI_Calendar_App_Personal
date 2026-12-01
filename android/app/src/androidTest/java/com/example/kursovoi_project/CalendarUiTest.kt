package com.example.kursovoi_project

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class CalendarUiTest {
    @get:Rule val ui=createComposeRule()
    private val registry get()=InstrumentationRegistry.getInstrumentation()
    private fun start(): PlannerModel {
        val app=registry.targetContext.applicationContext as Application
        val model=PlannerModel(app,CalendarApi(Credentials(app,"qa-"+UUID.randomUUID())))
        model.settings()
        ui.setContent {MaterialTheme {PlannerApp(model)}}
        return model
    }
    private fun tap(text:String) = ui.onNodeWithText(text).performScrollTo().performClick()
    private fun waitFor(text:String) {
        ui.waitUntil(30000) {ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()}
    }
    @Test fun invalidAddressKeepsServerFormOpen() {
        start()
        ui.onNodeWithText("Адрес сервера").performTextReplacement("localhost")
        tap("Проверить и подключиться")
        ui.onNodeWithText("Введите адрес сервера со схемой и портом, без пути /api").assertExists()
    }

    // Run against a disposable backend via -Pandroid.testInstrumentationRunnerArguments.calendarTestUrl=...
    @Test fun createEventAndNoteOnTestServer() {
        val url=InstrumentationRegistry.getArguments().getString("calendarTestUrl").orEmpty()
        assumeTrue("Requires a disposable backend",url.isNotEmpty())
        val m=start()
        ui.onNodeWithText("Адрес сервера").performTextReplacement(url)
        tap("Проверить и подключиться"); waitFor("Войти")
        tap("Нет аккаунта? Зарегистрироваться")
        ui.onNodeWithText("Имя").performTextInput("QA")
        val email="qa-"+UUID.randomUUID()+"@example.org"
        ui.onNodeWithText("Электронная почта").performTextInput(email)
        ui.onNodeWithText("Пароль").performTextInput("calendar-qa-password")
        tap("Зарегистрироваться"); waitFor("События дня")
        ui.waitUntil(30000){!m.busy}
        ui.onNodeWithContentDescription("Создать событие").performClick()
        ui.onNodeWithText("Название").performTextInput("Test meeting")
        tap("Сохранить событие"); ui.waitUntil(30000){m.page==Page.CALENDAR && !m.busy}; waitFor("Test meeting")
        tap("Неделя"); tap("День"); ui.onNodeWithText("Test meeting").assertExists()
        tap("Изменить"); ui.onNodeWithText("Название").performTextReplacement("Edited meeting")
        tap("Сохранить событие"); ui.waitUntil(30000){m.page==Page.CALENDAR && !m.busy}; waitFor("Edited meeting")
        ui.onNodeWithText("Заметки").performClick(); waitFor("Новая заметка")
        ui.waitUntil(30000){!m.busy}
        tap("Новая заметка"); ui.onNodeWithText("Текст заметки").performTextInput("Draft note")
        tap("Сохранить заметку"); ui.waitUntil(30000){m.page==Page.NOTES && !m.busy}; waitFor("Draft note")
        tap("Удалить"); ui.onNodeWithText("Удалить запись?").assertExists()
        ui.onAllNodesWithText("Удалить").onLast().performClick()
        waitFor("Пока нет заметок")
        ui.onNodeWithText("Аналитика").performClick(); waitFor("Событий за период: 1")
        ui.onNodeWithText("Меню").performClick()
        ui.onNodeWithText("Выйти").performClick(); waitFor("Войти")
        assertFalse(m.busy)
    }
}


