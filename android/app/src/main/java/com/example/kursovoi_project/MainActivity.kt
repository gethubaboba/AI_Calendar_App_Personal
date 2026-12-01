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

val Emerald = Color(0xff10b981)
val Ink = Color(0xff0f172a)
val Muted = Color(0xff64748b)
val Mint = Color(0xffd1fae5)
private val palette = lightColorScheme(primary = Color(0xff047857), onPrimary = Color.White,
    background = Color(0xfff8fafc), surface = Color.White, onSurface = Ink, onBackground = Ink,
    outline = Color(0xffcbd5e1), secondaryContainer = Mint)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = ViewModelProvider(this)[PlannerModel::class.java]
        setContent { MaterialTheme(colorScheme = palette) { PlannerApp(model) } }
    }
}

@Composable fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = Color.White, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable fun Heading(text: String) { Text(text, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink) }
@Composable fun Hint(text: String) { Text(text, color = Muted, fontSize = 14.sp) }
@Composable fun Action(text: String, enabled: Boolean = true, click: () -> Unit) {
    Button(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp), colors = ButtonDefaults.buttonColors(containerColor = Emerald)) { Text(text, color = Color.White) }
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
                shape = RoundedCornerShape(8.dp), color = if(index == current) Mint else Color(0xfff1f5f9)) {
                Box(Modifier.heightIn(min = 44.dp).padding(2.dp),contentAlignment = Alignment.Center) {
                    Text(label,fontSize = 13.sp,color = if(index == current) Color(0xff047857) else Muted)
                }
            }
        }
    }
}

@Composable fun PlannerApp(m: PlannerModel) {
    val primary = m.page in listOf(Page.CALENDAR,Page.NOTES,Page.STATS,Page.INBOX,Page.SECURITY,Page.AGENT)
    BackHandler(enabled = m.busy || m.page == Page.EDIT || m.page in listOf(Page.NOTES,Page.STATS,Page.INBOX,Page.SECURITY,Page.AGENT,Page.MFA,Page.RECOVERY) ||
        m.page == Page.SERVER && m.host.isNotEmpty()) { m.back() }
    Scaffold(containerColor = palette.background, modifier = Modifier.imePadding(),
        topBar = { if(primary) Header(m) },
        bottomBar = {
            if(primary) Row(Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding(),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf(Page.CALENDAR,Page.NOTES,Page.STATS).forEach { p ->
                    TextButton(onClick = {m.navigate(p)}) {
                        Text(p.label, color = if(m.page == p) palette.primary else Muted)
                    }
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
                    Page.AGENT -> AgentScreen(m)
                }
            }
        }
    }
}

@Composable private fun Header(m: PlannerModel) {
    var menu by remember {mutableStateOf(false)}
    Row(Modifier.fillMaxWidth().background(Color.White).statusBarsPadding().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(Emerald,RoundedCornerShape(10.dp)),contentAlignment = Alignment.Center) {
            Text("УК",color = Color.White,fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.weight(1f))
        Box {
            TextButton(onClick = {menu = true}) { Text("Меню") }
            DropdownMenu(menu,{menu = false}) {
                if (m.userName.isNotBlank()) Text(m.userName, Modifier.padding(horizontal = 12.dp), color = Ink)
                val unread = m.notices.count { !it.read }
                DropdownMenuItem(text = {Text("Уведомления ($unread)")},onClick = {menu=false; m.navigate(Page.INBOX)})
                DropdownMenuItem(text = {Text("Ассистент")},onClick = {menu=false; m.navigate(Page.AGENT)})
                DropdownMenuItem(text = {Text("Безопасность")},onClick = {menu=false; m.navigate(Page.SECURITY)})
                DropdownMenuItem(text = {Text("Сервер")},onClick = {menu=false; m.settings()})
                DropdownMenuItem(text = {Text("Выйти")},onClick = {menu=false; m.logout()})
            }
        }
        if(m.page == Page.CALENDAR) FilledIconButton(onClick = {m.edit(Entry(false,date=m.day.toString()))},
            enabled = !m.busy, shape = RoundedCornerShape(10.dp),colors=IconButtonDefaults.filledIconButtonColors(containerColor=Emerald)) {
            Text("+",color=Color.White,fontSize=22.sp,modifier=Modifier.semantics { contentDescription = "Создать событие" })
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
        Field("Электронная почта",email,{email=it})
        Field("Пароль",password,{password=it},secret=true)
        if(register) Hint("От 12 символов, до 72 байт UTF-8. Используйте непростой пароль.")
        Action(if(register) "Зарегистрироваться" else "Войти",!m.busy) {m.authenticate(email,password,if(register) name else null)}
        TextButton({register=!register},enabled=!m.busy) {Text(if(register) "Есть аккаунт? Войти" else "Нет аккаунта? Зарегистрироваться")}
    }
    TextButton({m.navigate(Page.RECOVERY)}, enabled=!m.busy) {Text("Забыли пароль?")}
    TextButton(m::settings, enabled=!m.busy) {Text("Изменить сервер")}
}

