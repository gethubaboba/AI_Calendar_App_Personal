package com.example.kursovoi_project

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import java.net.URI
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = ViewModelProvider(this)[PlannerModel::class.java]
        ReminderScheduler.start(applicationContext)
        setContent { CalendarTheme(model.themeMode) { PlannerApp(model) } }
    }
    override fun onResume(){super.onResume();ReminderScheduler.restore(applicationContext);ReminderScheduler.refresh(applicationContext)}
}

@Composable fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = palette.surface, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable fun Heading(text: String) { Text(text, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink) }
@Composable fun Hint(text: String) { Text(text, color = Muted, fontSize = 14.sp) }
@Composable fun Action(text: String, enabled: Boolean = true, click: () -> Unit) {
    Button(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(containerColor = Emerald)) { Text(text, color = palette.onPrimary) }
}
@Composable fun Field(label: String, value: String, update: (String) -> Unit, secret: Boolean = false, multiline: Boolean = false) {
    OutlinedTextField(value,update,label = {Text(label)}, singleLine = !multiline, minLines = if(multiline) 3 else 1,
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp),
        visualTransformation = if(secret) PasswordVisualTransformation() else VisualTransformation.None)
}
@Composable fun Choices(labels: List<String>, current: Int, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { index,label ->
            Surface(onClick = {select(index)}, modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp), color = if(index == current) Mint else palette.surfaceVariant) {
                Box(Modifier.heightIn(min = 44.dp).padding(2.dp),contentAlignment = Alignment.Center) {
                    Text(label,fontSize = 13.sp,color = if(index == current) Emerald else Muted)
                }
            }
        }
    }
}

@Composable fun PlannerApp(m: PlannerModel) {
    val primary = m.page in listOf(Page.CALENDAR,Page.NOTES,Page.STATS,Page.INBOX,Page.ACCOUNT,Page.SECURITY,Page.AGENT)
    BackHandler(enabled = m.busy || m.page == Page.EDIT || m.page in listOf(Page.NOTES,Page.STATS,Page.INBOX,Page.ACCOUNT,Page.SECURITY,Page.AGENT,Page.MFA,Page.RECOVERY) ||
        m.page == Page.SERVER && m.host.isNotEmpty()) { m.back() }
    Scaffold(containerColor = palette.background, modifier = Modifier.imePadding(),
        topBar = { if(primary) Header(m) },
        bottomBar = {
            if(primary) NavigationBar(containerColor=palette.surface) {
                listOf(Page.CALENDAR,Page.NOTES,Page.STATS,Page.ACCOUNT).forEach { p ->
                    NavigationBarItem(selected=m.page==p,onClick={m.navigate(p)},label={Text(p.label,fontSize=11.sp)},
                        icon={when(p){
                            Page.CALENDAR->Icon(Icons.Default.DateRange,contentDescription=null)
                            Page.NOTES->Icon(Icons.Default.Edit,contentDescription=null)
                            Page.ACCOUNT->Icon(Icons.Default.Person,contentDescription=null)
                            else->{val color=if(m.page==p)Emerald else Muted;Canvas(Modifier.size(24.dp)){listOf(0.5f,0.8f,1f).forEachIndexed{i,h->drawRoundRect(color,Offset(size.width*(0.1f+i*0.3f),size.height*(1-h)),Size(size.width*0.2f,size.height*h),androidx.compose.ui.geometry.CornerRadius(2f))}}}
                        }})
                }
            }
        }
    ) { padding ->
        key(m.page) {
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if(m.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick = m::cancelRequest) { Text("Прекратить ожидание") }
                }
                if(m.error.isNotEmpty()) Surface(color = Color(0xffffeded),shape = RoundedCornerShape(10.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(m.error,color = Color(0xff991b1b))
                        if(primary) TextButton(onClick = m::refresh) {Text("Обновить")}
                    }
                }
                when(m.page) {
                    Page.SERVER -> ServerScreen(m)
                    Page.AUTH -> AuthScreen(m)
                    Page.CALENDAR -> CalendarScreen(m)
                    Page.NOTES -> NotesScreen(m)
                    Page.EDIT -> Editor(m)
                    Page.STATS -> Stats(m)
                    Page.INBOX -> Inbox(m)
                    Page.MFA -> MfaScreen(m)
                    Page.RECOVERY -> RecoveryScreen(m)
                    Page.SECURITY -> SecurityScreen(m)
                    Page.ACCOUNT -> AccountScreen(m)
                    Page.AGENT -> AgentScreen(m)
                }
            }
        }
    }
}

@Composable private fun Header(m: PlannerModel) {
    var menu by remember {mutableStateOf(false)}
    Row(Modifier.fillMaxWidth().background(palette.surface).statusBarsPadding().padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box {
            TextButton(onClick = {menu = true}) { Text("Меню") }
            DropdownMenu(menu,{menu = false}) {
                if (m.userName.isNotBlank()) Text(m.userName, Modifier.padding(horizontal = 12.dp), color = Ink)
                val unread = m.notices.count { !it.read }
                DropdownMenuItem(text = {Text("Уведомления ($unread)")},onClick = {menu=false; m.navigate(Page.INBOX)})
                DropdownMenuItem(text = {Text("Ассистент")},onClick = {menu=false; m.navigate(Page.AGENT)})
                DropdownMenuItem(text = {Text("Аккаунт")},onClick = {menu=false; m.navigate(Page.ACCOUNT)})
                DropdownMenuItem(text = {Text("Сервер")},onClick = {menu=false; m.settings()})
                DropdownMenuItem(text = {Text("Выйти")},onClick = {menu=false; m.logout()})
            }
        }
        Box(Modifier.size(36.dp).background(Emerald,RoundedCornerShape(10.dp)),contentAlignment = Alignment.Center) {
            Text("УК",color = palette.onPrimary,fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick={m.navigate(Page.INBOX)}) {
            BadgedBox(badge={val unread=m.notices.count{!it.read};if(unread>0) Badge {Text(unread.toString())}}) {
                Icon(Icons.Default.Notifications,contentDescription="Уведомления")
            }
        }
        if(m.page == Page.CALENDAR) FilledIconButton(onClick = {m.edit(Entry(false,date=m.day.toString()))},
            enabled = !m.busy, shape = RoundedCornerShape(10.dp),colors=IconButtonDefaults.filledIconButtonColors(containerColor=Emerald)) {
            Text("+",color=palette.onPrimary,fontSize=22.sp,modifier=Modifier.semantics { contentDescription = "Создать событие" })
        }
    }
}

@Composable private fun ServerScreen(m: PlannerModel) {
    val context = LocalContext.current
    var url by rememberSaveable {mutableStateOf(m.host)}
    var message by rememberSaveable {mutableStateOf("")}
    val permission = "android.permission.ACCESS_LOCAL_NETWORK"
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if(granted) m.connect(url) else message = "Разрешите доступ к локальной сети в настройках приложения."
    }
    Panel {
        Heading("Подключение к календарю")
        Hint("Версия ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        Hint("Используйте публичный API календаря или адрес компьютера в общей сети Wi-Fi.")
        Field("Адрес сервера",url,{url=it;message=""})
        TextButton({url=PUBLIC_API}, enabled=!m.busy) {Text("Публичный сервер")}
        if(message.isNotBlank()) Text(message,color=MaterialTheme.colorScheme.error)
        Action("Проверить и подключиться",!m.busy && url.isNotBlank()) {
            val base = runCatching { serverUrl(url,BuildConfig.DEBUG) }.getOrElse { message=it.message.orEmpty(); return@Action }
            val host=URI(base).host
            if(Build.VERSION.SDK_INT >= 37 && (privateHost(host) || host.endsWith(".local") || !host.contains(".")) &&
                context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) launcher.launch(permission)
            else m.connect(base)
        }
        if(m.host.isNotEmpty()) TextButton({m.back()},enabled=!m.busy) {Text("Назад")}
    }
}
@Composable private fun AuthScreen(m: PlannerModel) {
    var register by rememberSaveable {mutableStateOf(false)}
    var email by rememberSaveable {mutableStateOf("")}
    var name by rememberSaveable {mutableStateOf("")}
    var password by remember {mutableStateOf("")}
    Spacer(Modifier.height(32.dp))
    Panel {
        Spacer(Modifier.fillMaxWidth().height(6.dp).background(Emerald))
        Heading(if(register) "Регистрация" else "Добро пожаловать")
        Hint("Войдите, чтобы управлять событиями и заметками")
        if(register) Field("Имя",name,{name=it})
        Field(if(register)"Логин" else "Логин или почта",email,{email=it})
        if(register) Hint("От 3 до 64 латинских букв, цифры, точка, дефис или _. Почту можно привязать позже.")
        Field("Пароль",password,{password=it},secret=true)
        if(register) Hint("От 12 символов, до 72 байт UTF-8. Используйте непростой пароль.")
        Action(if(register) "Зарегистрироваться" else "Войти",!m.busy) {m.authenticate(email,password,if(register) name else null)}
        TextButton({register=!register},enabled=!m.busy) {Text(if(register) "Есть аккаунт? Войти" else "Нет аккаунта? Зарегистрироваться")}
    }
    TextButton({m.navigate(Page.RECOVERY)}, enabled=!m.busy) {Text("Забыли пароль?")}
    TextButton(m::settings, enabled=!m.busy) {Text("Изменить сервер")}
}
