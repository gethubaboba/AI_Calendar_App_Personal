package com.example.kursovoi_project

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalContext
import android.view.WindowManager
import android.app.Activity

@Composable private fun ProtectSecrets() {
    val activity = LocalContext.current as? Activity
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

@Composable fun MfaScreen(m: PlannerModel) {
    ProtectSecrets()
    var code by remember { mutableStateOf("") }
    Panel {
        Heading("Подтверждение входа")
        Hint("Введите код приложения-аутентификатора или один из резервных кодов.")
        Field("Код", code, {code = it})
        Action("Подтвердить вход", !m.busy && code.isNotBlank()) {m.verify(code)}
        TextButton({m.back()}, enabled=!m.busy) {Text("Ввести пароль заново")}
    }
}

@Composable fun RecoveryScreen(m: PlannerModel) {
    ProtectSecrets()
    var reset by remember {mutableStateOf(false)}
    var email by remember {mutableStateOf("")}
    var link by remember {mutableStateOf("")}
    var password by remember {mutableStateOf("")}
    var confirmation by remember {mutableStateOf("")}
    LaunchedEffect(m.authMessage) {
        if (m.authMessage.isNotEmpty()) {link="";password="";confirmation=""}
    }
    Panel {
        Heading("Восстановление пароля")
        Choices(listOf("Запросить письмо","Есть ссылка"), if(reset) 1 else 0) {if(!m.busy) reset=it==1}
        if (m.authMessage.isNotBlank()) Text(m.authMessage)
        if(reset) {
            Hint("Скопируйте ссылку из письма и вставьте её сюда. Код находится после #token=. Ссылка действует 15 минут.")
            Field("Ссылка из письма",link,{link=it},secret=true)
            Field("Новый пароль",password,{password=it},secret=true)
            Field("Повторите пароль",confirmation,{confirmation=it},secret=true)
            Hint("От 12 символов, до 72 байт UTF-8. После сброса войдите заново; включённая 2FA продолжит действовать.")
            Action("Сохранить новый пароль",!m.busy && link.isNotBlank()) {m.recover(link,password,confirmation)}
        } else {
            Field("Email",email,{email=it})
            Action("Отправить ссылку",!m.busy && email.isNotBlank()) {m.forgot(email)}
        }
        TextButton(m::back,enabled=!m.busy) {Text("Вернуться ко входу")}
    }
}

@Composable fun SecurityScreen(m: PlannerModel) {
    ProtectSecrets()
    var password by remember {mutableStateOf("")}
    var code by remember {mutableStateOf("")}
    LaunchedEffect(m.factorSecret, m.security) {password="";code=""}
    Panel {
        Heading("Безопасность")
        val status=m.security
        if(status==null) {
            if(!m.busy) TextButton(m::refresh) {Text("Загрузить статус")}
        } else {
            val enabled=status.optBoolean("enabled")
            Text(if(enabled) "Двухфакторная аутентификация включена" else "Двухфакторная аутентификация выключена")
            if(enabled) {
                Hint("Резервных кодов осталось: "+status.optInt("recovery_codes_remaining"))
                if(m.recoveryCodes.isNotEmpty()) {
                    Hint("Сохраните резервные коды. Каждый действует один раз. При выходе с этого экрана список будет скрыт.")
                    SelectionContainer {Text(m.recoveryCodes.joinToString("\n"))}
                }
                Field("Пароль",password,{password=it},secret=true)
                Field("Код приложения или резервный код",code,{code=it})
                if(m.canRecoverFactor) Hint("Вы вошли резервным кодом. В течение 5 минут можно отключить утраченный фактор по паролю, оставив поле кода пустым. Затем настройте новый аутентификатор и сохраните новые резервные коды.")
                Action("Выключить 2FA",!m.busy && password.isNotEmpty() && (code.isNotBlank() || m.canRecoverFactor)) {m.disableFactor(password,code)}
            } else if(m.factorSecret.isNotEmpty()) {
                Hint("Добавьте ключ в приложение-аутентификатор вручную. Тип — TOTP, 6 цифр, период 30 секунд.")
                SelectionContainer {Text(m.factorSecret)}
                Field("Код приложения",code,{code=it})
                Action("Включить 2FA",!m.busy && code.isNotBlank()) {m.enableFactor(code)}
                TextButton(m::restartFactorSetup, enabled=!m.busy) {Text("Начать настройку заново")}
            } else {
                Field("Подтвердите пароль",password,{password=it},secret=true)
                Action("Настроить 2FA",!m.busy && password.isNotEmpty()) {m.setupFactor(password)}
            }
        }
    }
}
