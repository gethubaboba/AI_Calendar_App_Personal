package com.example.kursovoi_project

import android.app.Application
import android.app.NotificationManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.Before
import java.io.File
import java.time.LocalDate
import java.util.UUID

class AccountFeaturesTest {
    @get:Rule val ui=createComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private fun pair()=JSONObject().put("access_token","fixture").put("refresh_token","fixture")
    private fun entries(at:Long)=JSONArray().put(JSONObject().put("key","note:90001").put("title","Проверка напоминания").put("trigger_at",at))
    @Before fun allowTestNotifications() {
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        if(android.os.Build.VERSION.SDK_INT>=33)automation.grantRuntimePermission(context.packageName,android.Manifest.permission.POST_NOTIFICATIONS)
        if(android.os.Build.VERSION.SDK_INT>=31)automation.executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow").use{android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()}
    }

    @Test fun alarmDeliversAndLogoutClearsIt() {
        assumeTrue("Notification permission granted by test setup",ReminderScheduler.notificationsAllowed(context))
        assumeTrue("Exact alarm access granted by test setup",ReminderScheduler.exactAllowed(context))
        val vault=Credentials(context);val old=vault.read()
        try {
            vault.save(pair());ReminderScheduler.clear(context)
            ReminderScheduler.replace(context,entries(System.currentTimeMillis()+2500),vault.revision)
            val manager=context.getSystemService(NotificationManager::class.java)
            val deadline=System.currentTimeMillis()+20000
            while(manager.activeNotifications.isEmpty() && System.currentTimeMillis()<deadline)Thread.sleep(150)
            assertEquals(1,manager.activeNotifications.size)
            assertEquals("Проверка напоминания",manager.activeNotifications.single().notification.extras.getString("android.title"))
            vault.clear();ReminderScheduler.clear(context)
            assertTrue(manager.activeNotifications.isEmpty())
        } finally {ReminderScheduler.clear(context);if(old==null)vault.clear() else vault.save(old)}
    }

    @Test fun cancelledAndStaleSchedulesCannotNotify() {
        val vault=Credentials(context);val old=vault.read()
        try {
            vault.save(pair());val revision=vault.revision
            ReminderScheduler.replace(context,entries(System.currentTimeMillis()-1000),revision)
            ReminderScheduler.replace(context,JSONArray(),revision)
            ReminderScheduler.deliver(context,"note:90001")
            assertTrue(context.getSystemService(NotificationManager::class.java).activeNotifications.isEmpty())
            vault.clear();vault.save(pair())
            ReminderScheduler.replace(context,entries(System.currentTimeMillis()-1000),revision)
            ReminderScheduler.deliver(context,"note:90001")
            assertEquals("[]",context.getSharedPreferences("scheduled_reminders",0).getString("entries","[]"))
        } finally {ReminderScheduler.clear(context);if(old==null)vault.clear() else vault.save(old)}
    }

    @Test fun realAccountThemesAndTimedNote() = runBlocking {
        val server=InstrumentationRegistry.getArguments().getString("calendarTestUrl").orEmpty()
        assumeTrue(server.isNotEmpty())
        val app=context.applicationContext as Application
        val api=CalendarApi(Credentials(app,"account-ui-"+UUID.randomUUID()))
        api.connect(server)
        api.authenticate("account_"+UUID.randomUUID().toString().replace("-",""),"Account-TestPassword-42!","Николай")
        val m=PlannerModel(app,api)
        ui.setContent {CalendarTheme(m.themeMode){PlannerApp(m)}}
        ui.waitUntil(20000){!m.busy}
        ui.runOnIdle {m.navigate(Page.ACCOUNT)}
        ui.waitUntil(20000){!m.busy}
        assertEquals("Николай",m.account!!.getString("name"))
        ui.onNodeWithText("Тёмная").performScrollTo().performClick()
        ui.waitUntil(20000){!m.busy && m.themeMode=="dark"}
        screenshot("account-dark.png")
        ui.onNodeWithText("Светлая").performScrollTo().performClick()
        ui.waitUntil(20000){!m.busy && m.themeMode=="light"}
        screenshot("account-light.png")
        val day=LocalDate.now().plusDays(2).toString()
        api.save(Entry(true,title="Нужно убраться",text="Навести порядок",date=day,start="13:00"))
        assertEquals("13:00",api.records(true).single().start)
        ui.runOnIdle {m.day=LocalDate.parse(day);m.period=Period.WEEK;m.navigate(Page.CALENDAR)}
        ui.waitUntil(20000){!m.busy}
        ui.onNodeWithText("Нужно убраться").assertExists()
        screenshot("calendar-light.png")
        api.updateProfile(JSONObject().put("theme","dark"))
        ui.runOnIdle {m.navigate(Page.ACCOUNT)};ui.waitUntil(20000){!m.busy}
        ui.runOnIdle {m.navigate(Page.CALENDAR)};ui.waitUntil(20000){!m.busy}
        screenshot("calendar-dark.png")
        ui.runOnIdle {m.logout()}
    }
    private fun screenshot(name:String) {
        val folder=File(context.getExternalFilesDir(null),"account-review").apply{mkdirs()}
        File(folder,name).outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
    }
}
