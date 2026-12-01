package com.example.kursovoi_project

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.net.Uri
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable fun AccountScreen(m:PlannerModel) {
    val context=LocalContext.current
    val profile=m.account
    Text("Аккаунт",fontSize=30.sp,fontWeight=FontWeight.Bold,color=Ink)
    Hint("Профиль, настройки и безопасность")
    if(profile==null){if(!m.busy)Action("Загрузить аккаунт",click=m::refresh);return}
    var name by remember(profile.optInt("id")){mutableStateOf(profile.optString("name"))}
    var login by remember(profile.optInt("id")){mutableStateOf(profile.optString("username"))}
    var email by remember(profile.optInt("id")){mutableStateOf(profile.optString("email").takeUnless{it=="null"}.orEmpty())}
    var password by remember{mutableStateOf("")}
    var factor by remember{mutableStateOf("")}
    var emailCode by remember{mutableStateOf("")}
    var next by remember{mutableStateOf("")}
    var confirmation by remember{mutableStateOf("")}
    var securityOpen by remember{mutableStateOf(m.canRecoverFactor)}
    LaunchedEffect(m.accountMessage){if(m.accountMessage.isNotBlank()){password="";factor="";next="";confirmation=""}}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->if(uri!=null)m.avatar(uri)}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        if(granted)m.updateAccount(JSONObject().put("reminders_enabled",true))
    }
    val avatar=remember(profile.optString("avatar_url")){
        runCatching {val data=profile.optString("avatar_url").substringAfter("base64,","");val bytes=Base64.decode(data,Base64.DEFAULT);BitmapFactory.decodeByteArray(bytes,0,bytes.size)}.getOrNull()
    }
    if(m.accountMessage.isNotBlank())Text(m.accountMessage,color=Emerald)
    Panel {
        Row(horizontalArrangement=Arrangement.spacedBy(16.dp)){
            if(avatar!=null)Image(avatar.asImageBitmap(),contentDescription="Ваш аватар",modifier=Modifier.size(64.dp).clip(CircleShape))
            Column{Heading(profile.optString("name"));Hint("@"+profile.optString("username"))}
        }
        TextButton({picker.launch("image/*")},enabled=!m.busy){Text("Изменить фото")}
        if(avatar!=null)TextButton({m.avatar(null)},enabled=!m.busy){Text("Удалить аватар")}
        Field("Отображаемое имя",name,{name=it})
        Field("Логин",login,{login=it})
        if(login!=profile.optString("username"))Hint("Для изменения логина введите текущий пароль в блоке входа ниже.")
        Action("Сохранить профиль",!m.busy){
            val data=JSONObject().put("name",name.trim()).put("username",login.trim())
            if(login!=profile.optString("username"))data.put("password",password).put("code",factor)
            m.updateAccount(data)
        }
    }
    Panel {
        Heading("Оформление")
        Choices(listOf("Светлая","Тёмная","Системная"),listOf("light","dark","system").indexOf(m.themeMode)){
            if(!m.busy)m.updateAccount(JSONObject().put("theme",listOf("light","dark","system")[it]))
        }
    }
    Panel {
        Heading("Напоминания")
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Text("События и заметки")
            Switch(checked=profile.optBoolean("reminders_enabled"),enabled=!m.busy,onCheckedChange={enabled->
                if(enabled && Build.VERSION.SDK_INT>=33 && !ReminderScheduler.notificationsAllowed(context))permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else m.updateAccount(JSONObject().put("reminders_enabled",enabled))
            })
        }
        val minutes=listOf(0,5,15,30,60,1440)
        var select by remember{mutableStateOf(false)}
        TextButton({select=true},enabled=!m.busy){Text(if(profile.optInt("reminder_minutes")==0)"В назначенное время" else "За ${profile.optInt("reminder_minutes")} минут")}
        DropdownMenu(select,{select=false}){minutes.forEach{n->DropdownMenuItem(text={Text(if(n==0)"В назначенное время" else if(n==1440)"За сутки" else "За $n минут")},onClick={select=false;m.updateAccount(JSONObject().put("reminder_minutes",n))})}}
        Hint("Сохранённые напоминания работают без открытого приложения. Новые записи с других устройств поступают при фоновой синхронизации: обычно раз в 15 минут, возможны задержки Android.")
        if(!ReminderScheduler.notificationsAllowed(context)){
            Hint("Уведомления запрещены системой. Разрешите их для этого приложения.")
            TextButton({context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))}){Text("Настройки уведомлений Android")}
        }
        if(Build.VERSION.SDK_INT>=31 && !ReminderScheduler.exactAllowed(context)){
            Hint("Без разрешения точных напоминаний Android может задерживать уведомления.")
            TextButton({context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+context.packageName)))}){Text("Разрешить точное время")}
        }
        Hint("Часовой пояс: "+profile.optString("timezone"))
        TextButton({m.updateAccount(JSONObject().put("timezone",java.time.ZoneId.systemDefault().id))},enabled=!m.busy){Text("Использовать часовой пояс устройства")}
    }
    Panel {
        Heading("Вход и почта")
        Hint(if(profile.isNull("email"))"Почта не привязана. Для входа достаточно логина и пароля." else profile.optString("email")+if(profile.optBoolean("email_verified"))" · подтверждена" else " · подтвердите почту")
        Hint("Без подтверждённой почты восстановление забытого пароля по письму недоступно.")
        Field("Текущий пароль",password,{password=it},secret=true)
        if(m.security?.optBoolean("enabled")==true)Field("Код 2FA",factor,{factor=it})
        Field("Почта для привязки",email,{email=it})
        Action("Получить код подтверждения",!m.busy && email.isNotBlank() && password.isNotBlank()){m.bindEmail(email,password,factor)}
        Field("Восьмизначный код из письма",emailCode,{emailCode=it})
        Action("Подтвердить почту",!m.busy && emailCode.length==8){m.confirmEmail(emailCode)}
    }
    Panel {
        Heading("Изменить пароль")
        Hint("Используется текущий пароль и код 2FA из блока выше. После смены остальные сеансы завершатся.")
        Field("Новый пароль",next,{next=it},secret=true)
        Field("Повторите новый пароль",confirmation,{confirmation=it},secret=true)
        Action("Изменить пароль",!m.busy && password.isNotEmpty() && next.isNotEmpty()){m.changePassword(password,next,confirmation,factor)}
    }
    Panel{TextButton({securityOpen=!securityOpen}){Text("Двухфакторная защита")}}
    if(securityOpen)SecurityScreen(m)
    Panel{TextButton(m::settings){Text("Сервер подключения")};TextButton(m::logout){Text("Выйти из аккаунта")}}
}
