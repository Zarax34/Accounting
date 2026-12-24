package com.agon.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.agon.app.data.Currency
import com.agon.app.data.Qr
import com.agon.app.data.Totp
import com.agon.app.ui.components.AppTextField
import com.agon.app.ui.components.SectionCard
import com.agon.app.ui.components.semantic
import com.agon.app.ui.theme.Brass500
import com.agon.app.ui.theme.Teal700
import com.agon.app.ui.theme.Teal800
import com.agon.app.ui.theme.Teal900
import com.agon.app.viewmodel.AppViewModel
import com.agon.app.viewmodel.AuthStage
import com.agon.app.viewmodel.SessionState
import kotlinx.coroutines.delay

@Composable
fun SplashScreen() {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(84.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.AccountBalanceWallet, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text("صندوق النقد", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(18.dp))
            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            Spacer(Modifier.height(10.dp))
            Text("جارٍ فتح قاعدة البيانات المشفرة...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun LoginScreen(vm: AppViewModel, session: SessionState) {
    when (session.stage) {
        AuthStage.TWO_FACTOR -> TwoFactorScreen(vm, session)
        AuthStage.DEVICE_PENDING -> DevicePendingScreen(vm, session)
        AuthStage.DEVICE_BLOCKED -> DeviceBlockedScreen(vm)
        else -> LoginForm(vm)
    }
}

@Composable
private fun LoginForm(vm: AppViewModel) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val demo = listOf(
        Triple("admin", "أحمد", "مسؤول النظام"),
        Triple("cashier", "خالد", "أمين الصندوق"),
        Triple("accountant", "سالم", "المحاسب"),
        Triple("manager", "عبدالله", "المدير المخول"),
        Triple("auditor", "فهد", "المراجع"),
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Teal900, Teal800, Teal700)))
                .padding(top = 44.dp, bottom = 26.dp, start = 22.dp, end = 22.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.AccountBalanceWallet, null, tint = Brass500, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("صندوق النقد", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                        Text("نظام إدارة الصندوق بثلاث عملات", color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Currency.YER, Currency.SAR, Currency.USD).forEach { c ->
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(Brass500))
                            Spacer(Modifier.width(6.dp))
                            Text(c.label, color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(title = "تسجيل الدخول", icon = Icons.Outlined.Lock) {
                AppTextField(username, { username = it }, "اسم المستخدم", leadingIcon = Icons.Outlined.Person, keyboardType = KeyboardType.Ascii)
                Spacer(Modifier.height(10.dp))
                AppTextField(
                    password, { password = it }, "كلمة المرور", leadingIcon = Icons.Outlined.Lock,
                    keyboardType = KeyboardType.Password,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, contentDescription = "إظهار كلمة المرور")
                        }
                    },
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { focus.clearFocus(); vm.login(username, password) },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                ) { Text("متابعة إلى التحقق بخطوتين", fontWeight = FontWeight.Bold) }
            }

            SectionCard(title = "حسابات تجريبية", icon = Icons.Outlined.Security) {
                Text(
                    "كلمة المرور للجميع: 123456 — اضغط على أي حساب لتعبئة البيانات، ثم أدخل رمز التحقق الظاهر في الشاشة التالية.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                demo.forEach { (u, name, role) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { username = u; password = "123456" }
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(34.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) { Text(name.take(1), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("$name — $role", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("$u / 123456", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Outlined.Key, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Text(
                "إعداد أحمد — ديسمبر 2026", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TwoFactorScreen(vm: AppViewModel, session: SessionState) {
    val pending = session.pendingUser ?: return
    var code by remember { mutableStateOf("") }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val currentCode = Totp.code(pending.totpSecret, now)
    val remaining = Totp.secondsRemaining(now)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Spacer(Modifier.height(20.dp))
        Box(
            Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Security, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(34.dp)) }
        Spacer(Modifier.height(14.dp))
        Text("التحقق بخطوتين", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(4.dp))
        Text(
            "أدخل رمز المصادقة المكوّن من 6 أرقام للحساب ${pending.fullName} (@${pending.username}).",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        SectionCard(title = "رمز المصادقة", icon = Icons.Outlined.Lock) {
            AppTextField(
                code, { code = it.filter { ch -> ch.isDigit() }.take(6) }, "رمز التحقق",
                keyboardType = KeyboardType.NumberPassword, leadingIcon = Icons.Outlined.Key,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("رمز المصادقة الحالي (للتجربة)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text("يتجدد خلال $remaining ثانية", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f))
                }
                Text(currentCode, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { vm.verifyTwoFactor(code) },
                modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(12.dp),
            ) { Text("تأكيد الدخول", fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { vm.cancelTwoFactor() }, modifier = Modifier.fillMaxWidth()) { Text("رجوع") }
        }
    }
}

@Composable
private fun DevicePendingScreen(vm: AppViewModel, session: SessionState) {
    val device = session.device
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Box(
            Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(semantic("warn").copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.PhonelinkLock, null, tint = semantic("warn"), modifier = Modifier.size(34.dp)) }
        Spacer(Modifier.height(12.dp))
        Text("الجهاز بانتظار موافقة مسؤول النظام", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            "لا يُسمح بالدخول من جهاز جديد إلا بموافقة مسؤول النظام عبر رمز لمرة واحدة أو رمز QR. اعرض الرمز التالي على مسؤول النظام ليعتمده.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        SectionCard(title = "رمز الربط لمرة واحدة", icon = Icons.Outlined.QrCode2) {
            Text(
                device?.oneTimeCode ?: "------", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            val qr = remember(device?.oneTimeCode) {
                Qr.bitmap("agon://enroll?device=${device?.id ?: ""}&code=${device?.oneTimeCode ?: ""}", 520)
            }
            if (qr != null) {
                Image(
                    bitmap = qr, contentDescription = "رمز QR للربط",
                    modifier = Modifier.size(220.dp).align(Alignment.CenterHorizontally).clip(RoundedCornerShape(12.dp)),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "الجهاز: ${device?.name ?: ""}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = { vm.refreshDeviceStatus() },
            modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("تحقق من حالة الموافقة")
        }
        TextButton(onClick = { vm.logout() }) { Text("تسجيل الخروج") }
    }
}

@Composable
private fun DeviceBlockedScreen(vm: AppViewModel) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(semantic("danger").copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Block, null, tint = semantic("danger"), modifier = Modifier.size(38.dp)) }
        Spacer(Modifier.height(16.dp))
        Text("تم إيقاف هذا الجهاز", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "أوقف مسؤول النظام هذا الجهاز فوراً. تبقى البيانات المحلية مشفرة على الجهاز ولا يمكن الوصول إليها. راجع مسؤول النظام لإعادة التفعيل.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = { vm.logout() }, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp)) {
            Text("تسجيل الخروج")
        }
    }
}

@Composable
fun LockScreen(vm: AppViewModel) {
    var pin by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(36.dp)) }
        Spacer(Modifier.height(16.dp))
        Text("التطبيق مقفل", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text("أدخل رمز القفل للمتابعة", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        AppTextField(
            pin, { pin = it.filter { ch -> ch.isDigit() }.take(6) }, "رمز القفل",
            keyboardType = KeyboardType.NumberPassword, leadingIcon = Icons.Outlined.Key, modifier = Modifier.width(240.dp),
        )
        Spacer(Modifier.height(14.dp))
        Button(onClick = { vm.unlock(pin) }, modifier = Modifier.width(240.dp).height(48.dp), shape = RoundedCornerShape(12.dp)) {
            Text("فتح التطبيق", fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = { vm.logout() }) { Text("تسجيل الخروج") }
    }
}
