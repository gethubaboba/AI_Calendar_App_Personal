package com.example.kursovoi_project

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

object ReminderScheduler {
    private const val CHANNEL="calendar_reminders"
    private fun prefs(c:Context)=c.getSharedPreferences("scheduled_reminders",Context.MODE_PRIVATE)
    private fun rows(c:Context)=runCatching{JSONArray(prefs(c).getString("entries","[]"))}.getOrElse{JSONArray()}
    private fun intent(c:Context,key:String)=Intent(c,ReminderReceiver::class.java).setData(Uri.parse("calendar-reminder://item/"+Uri.encode(key)))
    private fun pending(c:Context,key:String)=PendingIntent.getBroadcast(c,0,intent(c,key),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun alarm(c:Context)=c.getSystemService(AlarmManager::class.java)
    fun exactAllowed(c:Context)=Build.VERSION.SDK_INT<31 || alarm(c).canScheduleExactAlarms()
    fun notificationsAllowed(c:Context)=NotificationManagerCompat.from(c).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT<33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
    fun start(c:Context) {
        val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork("calendar-reminder-sync",ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReminderSyncWorker>(15,TimeUnit.MINUTES).setConstraints(constraints).build())
        refresh(c)
    }
    fun refresh(c:Context) {
        WorkManager.getInstance(c).enqueueUniqueWork("calendar-reminder-now",ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderSyncWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
    fun clear(c:Context,dismiss:Boolean=true)=synchronized(Credentials.sessionLock) {
        val old=rows(c);for(i in 0 until old.length())alarm(c).cancel(pending(c,old.getJSONObject(i).getString("key")))
        prefs(c).edit().clear().commit()
        if(dismiss)NotificationManagerCompat.from(c).cancelAll()
    }
    fun replace(c:Context, entries:JSONArray, revision:String)=synchronized(Credentials.sessionLock) {
        val vault=Credentials(c)
        if(vault.revision!=revision || vault.read()==null)return@synchronized
        clear(c,false)
        prefs(c).edit().putString("entries",entries.toString()).putString("revision",revision).commit()
        restore(c)
    }
    fun restore(c:Context)=synchronized(Credentials.sessionLock) {
        val vault=Credentials(c)
        if(vault.read()==null || prefs(c).getString("revision",null)!=vault.revision){clear(c);return@synchronized}
        val entries=rows(c)
        for(i in 0 until entries.length()){
            val row=entries.getJSONObject(i);val at=row.getLong("trigger_at")
            if(at<=System.currentTimeMillis())continue
            val operation=pending(c,row.getString("key"))
            try {
                if(exactAllowed(c))alarm(c).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,operation)
                else alarm(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,operation)
            }catch(_:SecurityException){alarm(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,operation)}
        }
    }
    fun deliver(c:Context,key:String)=synchronized(Credentials.sessionLock) {
        val vault=Credentials(c)
        if(vault.read()==null || prefs(c).getString("revision",null)!=vault.revision)return@synchronized
        val entries=rows(c);var selected:JSONObject?=null;val remaining=JSONArray()
        for(i in 0 until entries.length()){
            val row=entries.getJSONObject(i)
            if(row.getString("key")==key)selected=row else remaining.put(row)
        }
        val row=selected ?:return@synchronized
        if(row.getLong("trigger_at")>System.currentTimeMillis()+1000)return@synchronized
        prefs(c).edit().putString("entries",remaining.toString()).commit()
        if(!notificationsAllowed(c))return@synchronized
        if(Build.VERSION.SDK_INT>=26)c.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL,"События и заметки",NotificationManager.IMPORTANCE_HIGH))
        val open=PendingIntent.getActivity(c,key.hashCode(),Intent(c,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification=NotificationCompat.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(row.getString("title")).setContentText("Запланированная запись календаря")
            .setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPriority(NotificationCompat.PRIORITY_HIGH).build()
        try{NotificationManagerCompat.from(c).notify(key.hashCode(),notification)}catch(_:SecurityException){}
    }
}

class ReminderReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        val key=intent.data?.lastPathSegment ?:return
        ReminderScheduler.deliver(context,key)
    }
}
class ReminderRestoreReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED))return
        ReminderScheduler.restore(context);ReminderScheduler.start(context)
    }
}
class ReminderSyncWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
    override suspend fun doWork():Result {
        val vault=Credentials(applicationContext)
        if(vault.read()==null){ReminderScheduler.clear(applicationContext);return Result.success()}
        val revision=vault.revision
        return try{
            val rows=CalendarApi(vault).reminders()
            ReminderScheduler.replace(applicationContext,rows,revision)
            Result.success()
        }catch(e:CancellationException){throw e}
        catch(_:SessionExpired){synchronized(Credentials.sessionLock){if(vault.read()==null)ReminderScheduler.clear(applicationContext)};Result.success()}
        catch(_:Exception){Result.retry()}
    }
}
