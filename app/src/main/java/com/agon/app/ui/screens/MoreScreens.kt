package com.agon.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.agon.app.data.Action
import com.agon.app.data.AuditEntity
import com.agon.app.data.Currency
import com.agon.app.data.Fmt
import com.agon.app.data.K
import com.agon.app.data.Module
import com.agon.app.data.UserEntity
import com.agon.app.data.can
import com.agon.app.data.rateMicrosOf
import com.agon.app.ui.components.AppHeader
import com.agon.app.ui.components.AppTextField
import com.agon.app.ui.components.ConfirmDialog
import com.agon.app.ui.components.EmptyState
import com.agon.app.ui.components.FilterPill
import com.agon.app.ui.components.KeyValue
import com.agon.app.ui.components.Pill
import com.agon.app.ui.components.SectionCard
import com.agon.app.ui.components.semantic
import com.agon.app.viewmodel.AppViewModel
import com.agon.app.ui.components.NoPermission

@Composable
fun MoreScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val isOnline by vm.isOnline.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val vouchers by vm.vouchers.collectAsStateWithLifecycle()
    val custodies by vm.custodies.collectAsStateWithLifecycle()
    val debts by vm.debts.collectAsStateWithLifecycle()
    val counts by vm.cashCounts.collectAsStateWithLifecycle()
    val roles by vm.roles.collectAsStateWithLifecycle()
    val auditLogs by vm.auditLogs.collectAsStateWithLifecycle()
    var showPinSet by remember { mutableStateOf(false) }
    var showPinDisable by remember { mutableStateOf(false) }
    var rateCurrency by remember { mutableStateOf<Currency?>(null) }
    var showLogout by remember { mutableStateOf(false) }

    val roleName = roles.firstOrNull { it.id == user.roleId }?.nameAr ?: ""
    val offlineMode = settings[K.SETTING_OFFLINE] == "true"
    val lockEnabled = settings[K.SETTING_LOCK] == "true"
    val preventSelf = settings[K.SETTING_PREVENT_SELF] == "true"
    val lastSync = settings[K.SETTING_LAST_SYNC]?.toLongOrNull() ?: 0L
    val lastBackup = settings[K.SETTING_LAST_BACKUP] ?: ""
    val pendingCount = vouchers.count { it.status == K.LOCAL_DRAFT || it.status == K.SYNC_FAILED } +
        custodies.count { it.status == K.LOCAL_DRAFT || it.status == K.SYNC_FAILED } +
        debts.count { it.status == K.LOCAL_DRAFT || it.status == K.SYNC_FAILED } +
        counts.count { it.status == K.LOCAL_DRAFT || it.status == K.SYNC_FAILED }
    val canEditSettings = user.can(Module.USERS, Action.EDIT_DRAFT)

    Column(Modifier.fillMaxSize()) {
        AppHeader(title = "المزيد", subtitle = "المزامنة والنسخ والأمان والوحدات")
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) { Text(user.fullName.take(1), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(user.fullName, style = MaterialTheme.typography.titleMedium)
                        Text("$roleName • @${user.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("الجهاز: ${session.device?.name ?: "—"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { showLogout = true }, shape = RoundedCornerShape(50.dp)) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("خروج")
                    }
                }
            }
        }
        item {
            SectionCard(title = "المزامنة السحابية", icon = Icons.Outlined.CloudSync, trailing = {
                Pill(if (syncing) "جارٍ المزامنة" else if (isOnline) "متصل" else "غير متصل", semantic(if (isOnline) "ok" else "warn").copy(alpha = 0.14f), semantic(if (isOnline) "ok" else "warn"))
            }) {
                KeyValue("آخر مزامنة", if (lastSync > 0) Fmt.dateTime(lastSync) else "لم تتم بعد")
                KeyValue("مستندات معلّقة (مسودات/فشل)", "$pendingCount")
                KeyValue("وضع عدم الاتصال (محاكاة)", if (offlineMode) "مفعّل" else "مغلق", valueColor = if (offlineMode) semantic("warn") else MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("محاكاة انقطاع الإنترنت", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = offlineMode, onCheckedChange = { vm.setOfflineMode(it) })
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = { vm.syncNow("يدوي") }, enabled = !syncing, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(if (syncing) "جارٍ المزامنة..." else "مزامنة الآن")
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "المستندات المحفوظة بلا إنترنت تبقى مسودات محلية بمعرف فريد يمنع التكرار، ولا تظهر للآخرين قبل المزامنة. الترقيم الرسمي والاعتماد والتحقق من الصلاحيات والأرصدة يتم على الخادم عند المزامنة، مع تحديث تلقائي عند توفر الإنترنت.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(title = "النسخ الاحتياطي", icon = Icons.Outlined.Backup) {
                KeyValue("آخر نسخة احتياطية يومية", if (lastBackup.isBlank()) "لم تُنشأ بعد" else lastBackup)
                KeyValue("نوع النسخة اليومية", "مشفرة AES-GCM بمفتاح Android Keystore")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.runBackupNow() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.Backup, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("نسخ احتياطي الآن")
                    }
                    OutlinedButton(onClick = { vm.exportBackupCopy() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.TableChart, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("نسخة مصدّرة")
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("نسخة JSON مصدّرة يحتفظ بها الجهة خارج التطبيق. تُنشأ النسخة اليومية تلقائياً عند أول دخول كل يوم ويُحتفظ بآخر 7 نسخ.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            SectionCard(title = "الأمان والصلاحيات", icon = Icons.Outlined.Security) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("قفل التطبيق برمز PIN", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(if (lockEnabled) "مفعّل — يُطلب الرمز عند العودة بعد دقيقة في الخلفية" else "غير مفعّل", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = lockEnabled, onCheckedChange = { if (it) showPinSet = true else showPinDisable = true })
                }
                if (lockEnabled) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { vm.lockNow() }, shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.Lock, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("قفل الآن")
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("منع الاعتماد الذاتي", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (preventSelf) "مفعّل — يلزم معتمد آخر لكل اعتماد" else "مغلق (الافتراضي) — يُعلَّم السند المعتمد ذاتياً ويظهر في تقرير المراجع",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = preventSelf, enabled = canEditSettings, onCheckedChange = { vm.setPreventSelfApproval(it) })
                }
                Spacer(Modifier.height(10.dp))
                Text("أسعار الصرف المحفوظة مع كل عملية", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                listOf(Currency.USD, Currency.SAR).forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("1 ${c.label} = ${Fmt.rate(rateMicrosOf(c.code, settings))} ر.ي", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { rateCurrency = c }, enabled = canEditSettings || user.can(Module.ENTRIES, Action.CREATE), shape = RoundedCornerShape(50.dp)) { Text("تعديل") }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("التحقق بخطوتين (TOTP) إلزامي لكل مستخدم، وربط الأجهزة بموافقة مسؤول النظام عبر QR أو رمز لمرة واحدة، والصلاحيات تُفرض على الخادم.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            SectionCard(title = "الوحدات", icon = Icons.Outlined.AccountTree) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ModuleRow("العهد", "طلب واعتماد وصرف وتسوية بالمرفقات", Icons.Outlined.Schedule) { nav.navigate("custody") }
                    ModuleRow("الأطراف والديون", "عملاء وموردون واستحقاقات وسداد جزئي", Icons.Outlined.SwapHoriz) { nav.navigate("debts") }
                    ModuleRow("دليل الحسابات والقيود", "دليل الحسابات وميزان المراجعة والقيود اليدوية", Icons.Outlined.TableChart) { nav.navigate("accounts") }
                    ModuleRow("جرد الصندوق", "إقفال يومي ومحضر جرد بالعجز أو الزيادة", Icons.Outlined.Inventory) { nav.navigate("cashcount") }
                    if (user.can(Module.USERS, Action.VIEW)) {
                        ModuleRow("المستخدمون والأجهزة", "الأدوار والصلاحيات والسقوف وربط الأجهزة", Icons.Outlined.Devices) { nav.navigate("users") }
                        ModuleRow("سجل التدقيق", "من ومتى ومن أي جهاز لكل عملية", Icons.Outlined.History) { nav.navigate("audit") }
                    }
                }
            }
        }
        item {
            SectionCard(title = "حول النظام", icon = Icons.Outlined.Security) {
                KeyValue("التطبيق", "صندوق النقد — إدارة صندوق بثلاث عملات")
                KeyValue("الإصدار", "1.0 (النسخة الأولى — بدون الرواتب والمخازن)")
                KeyValue("قاعدة البيانات المحلية", if (vm.dbEncrypted) "Room مشفرة بالكامل (SQLCipher + Android Keystore)" else "Room محلية (تعذر تحميل التشفير على هذا الجهاز)")
                KeyValue("المزامنة السحابية", "PostgreSQL مُدارة (نمط Supabase) مع صلاحيات على مستوى الصفوف RLS")
                KeyValue("الترقيم الرسمي", "متسلسل بلا فجوات — يصدر من الخادم عند المزامنة")
                KeyValue("المبالغ", "أعداد صحيحة بأصغر وحدة (×100) مع حفظ سعر الصرف")
                Spacer(Modifier.height(8.dp))
                Text("إعداد أحمد — ديسمبر 2026", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showPinSet) {
        PinDialog(title = "تعيين رمز قفل التطبيق", confirmText = "تفعيل القفل", onConfirm = { pin -> vm.setLockEnabled(true, pin) }, onDismiss = { showPinSet = false })
    }
    if (showPinDisable) {
        PinDialog(title = "إلغاء قفل التطبيق — أدخل الرمز الحالي", confirmText = "إلغاء القفل", onConfirm = { pin -> vm.setLockEnabled(false, pin) }, onDismiss = { showPinDisable = false })
    }
    rateCurrency?.let { c ->
        RateDialog(currency = c, currentMicros = rateMicrosOf(c.code, settings), onConfirm = { micros -> vm.setRate(c, micros) }, onDismiss = { rateCurrency = null })
    }
    if (showLogout) {
        ConfirmDialog(title = "تسجيل الخروج", message = "سيتم إنهاء الجلسة الحالية. البيانات المحلية تبقى مشفرة على الجهاز.", confirmText = "خروج", danger = true, onConfirm = { vm.logout() }, onDismiss = { showLogout = false })
    }
}

@Composable
private fun ModuleRow(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp)) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PinDialog(title: String, confirmText: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val isSetMode = confirmText.contains("تفعيل")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                AppTextField(pin, { pin = it.filter { ch -> ch.isDigit() }.take(6) }, "رمز PIN (4 إلى 6 أرقام)", keyboardType = KeyboardType.NumberPassword, visualTransformation = PasswordVisualTransformation())
                if (isSetMode) {
                    Spacer(Modifier.height(8.dp))
                    AppTextField(confirm, { confirm = it.filter { ch -> ch.isDigit() }.take(6) }, "تأكيد الرمز", keyboardType = KeyboardType.NumberPassword, visualTransformation = PasswordVisualTransformation())
                }
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error ?: "", color = semantic("danger"), style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (pin.length !in 4..6) { error = "الرمز من 4 إلى 6 أرقام"; return@TextButton }
                if (isSetMode && pin != confirm) { error = "الرمزان غير متطابقين"; return@TextButton }
                onConfirm(pin)
                onDismiss()
            }) { Text(confirmText, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
private fun RateDialog(currency: Currency, currentMicros: Long, onConfirm: (Long) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(Fmt.rate(currentMicros)) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("سعر صرف ${currency.label}", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Text("عدد الريالات اليمنية لكل 1 ${currency.label}. يُحفظ السعر مع كل عملية ولا يتغير بأثر رجعي.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                AppTextField(text, { text = it }, "سعر الصرف (ر.ي)", keyboardType = KeyboardType.Decimal)
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error ?: "", color = semantic("danger"), style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val micros = Fmt.parseRate(text)
                if (micros == null || micros <= 0) { error = "أدخل سعراً صحيحاً"; return@TextButton }
                onConfirm(micros)
                onDismiss()
            }) { Text("حفظ", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

private val AUDIT_FILTERS = listOf(
    "all" to "الكل",
    "perm" to "الصلاحيات",
    "self" to "الاعتماد الذاتي",
    "approve" to "الاعتمادات والرفض",
    "reverse" to "عكس القيد",
    "devices" to "الأجهزة",
    "sync" to "المزامنة والنسخ",
    "users" to "المستخدمون",
)

private fun auditMatches(a: AuditEntity, filter: String): Boolean = when (filter) {
    "perm" -> a.action == "منح صلاحية" || a.action == "سحب صلاحية" || a.action == "تعديل سقف اعتماد" || a.action == "تعديل قالب دور"
    "self" -> a.action == "اعتماد ذاتي"
    "approve" -> a.action == "اعتماد" || a.action == "رفض"
    "reverse" -> a.action == "عكس القيد"
    "devices" -> a.module == "الأجهزة" || a.action == "تجهيز الجهاز"
    "sync" -> a.action.contains("مزامنة") || a.action.contains("نسخ") || a.action.contains("تصدير") || a.action.contains("اتصال")
    "users" -> a.action.contains("مستخدم") || a.action.contains("صلاحيات")
    else -> true
}

@Composable
fun AuditScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController) {
    if (!user.can(Module.USERS, Action.VIEW)) {
        Column(Modifier.fillMaxSize()) { AppHeader(title = "سجل التدقيق", onBack = { nav.popBackStack() }); NoPermission("سجل التدقيق متاح لمن يملك صلاحية العرض على وحدة المستخدمين (المراجع ومسؤول النظام)") }
        return
    }
    val logs by vm.auditLogs.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf("all") }
    val filtered = logs.filter { auditMatches(it, filter) }

    Column(Modifier.fillMaxSize()) {
        AppHeader(
            title = "سجل التدقيق",
            subtitle = "كل عملية: من، متى، ومن أي جهاز — يطّلع عليه المراجع",
            onBack = { nav.popBackStack() },
            actions = {
                if (user.can(Module.USERS, Action.EXPORT)) {
                    TextButton(onClick = { vm.exportAuditLog() }) { Text("تصدير") }
                }
            },
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AUDIT_FILTERS.forEach { (k, l) -> FilterPill(l, filter == k, onClick = { filter = k }) }
        }
        Spacer(Modifier.height(6.dp))
        if (filtered.isEmpty()) {
            EmptyState(icon = Icons.Outlined.History, title = "لا توجد سجلات", message = "لم تُسجَّل عمليات ضمن هذا التصنيف بعد.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.id }) { a ->
                    val kind = when (a.severity) { "CRITICAL" -> "danger"; "WARN" -> "warn"; else -> "info" }
                    val c = semantic(kind)
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Pill(a.action, c.copy(alpha = 0.16f), c)
                            Spacer(Modifier.width(6.dp))
                            Pill(a.module, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.weight(1f))
                            if (a.severity == "CRITICAL") Pill("حرج", semantic("danger").copy(alpha = 0.16f), semantic("danger"))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(a.details, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${Fmt.dateTime(a.timestamp)} • ${a.userName}" + (if (a.roleName.isNotBlank()) " (${a.roleName})" else "") + " • الجهاز: ${a.deviceName.ifBlank { "—" }}",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
