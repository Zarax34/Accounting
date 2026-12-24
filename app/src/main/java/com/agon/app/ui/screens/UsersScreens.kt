package com.agon.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.agon.app.data.Action
import com.agon.app.data.AppJson
import com.agon.app.data.Currency
import com.agon.app.data.DeviceEntity
import com.agon.app.data.Fmt
import com.agon.app.data.K
import com.agon.app.data.Module
import com.agon.app.data.Perms
import com.agon.app.data.Qr
import com.agon.app.data.RoleEntity
import com.agon.app.data.UserEntity
import com.agon.app.data.can
import com.agon.app.data.limits
import com.agon.app.data.perms
import com.agon.app.ui.components.AppHeader
import com.agon.app.ui.components.AppTextField
import com.agon.app.ui.components.ConfirmDialog
import com.agon.app.ui.components.DropdownField
import com.agon.app.ui.components.EmptyState
import com.agon.app.ui.components.FilterPill
import com.agon.app.ui.components.KeyValue
import com.agon.app.ui.components.Pill
import com.agon.app.ui.components.SectionCard
import com.agon.app.ui.components.SegmentedTabs
import com.agon.app.ui.components.StatusBadge
import com.agon.app.ui.components.semantic
import com.agon.app.viewmodel.AppViewModel
import com.agon.app.ui.components.NoPermission

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PermissionMatrix(perms: Perms, onChange: (Perms) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Module.entries.forEach { m ->
            val set = perms[m] ?: emptySet()
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)).padding(10.dp)
            ) {
                Text(m.label, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Action.entries.forEach { a ->
                        FilterPill(a.label, set.contains(a), onClick = {
                            val ns = if (set.contains(a)) set - a else set + a
                            onChange(perms + (m to ns))
                        })
                    }
                }
            }
        }
    }
}

@Composable
fun UsersScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController) {
    if (!user.can(Module.USERS, Action.VIEW)) {
        Column(Modifier.fillMaxSize()) { AppHeader(title = "المستخدمون والأجهزة"); NoPermission() }
        return
    }
    val users by vm.users.collectAsStateWithLifecycle()
    val roles by vm.roles.collectAsStateWithLifecycle()
    val devices by vm.devices.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(0) }
    var editRole by remember { mutableStateOf<RoleEntity?>(null) }
    var showEnroll by remember { mutableStateOf(false) }
    var qrDevice by remember { mutableStateOf<DeviceEntity?>(null) }
    var blockId by remember { mutableStateOf<String?>(null) }
    var deleteDeviceId by remember { mutableStateOf<String?>(null) }
    val canEdit = user.can(Module.USERS, Action.EDIT_DRAFT)
    val canCreate = user.can(Module.USERS, Action.CREATE)
    val canApprove = user.can(Module.USERS, Action.APPROVE)
    val canBlock = user.can(Module.USERS, Action.REVERSE)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AppHeader(title = "المستخدمون والأجهزة", subtitle = "الأدوار قوالب قابلة للتعديل لكل مستخدم — وكل تغيير صلاحية مُسجَّل للمراجع")
            Spacer(Modifier.height(10.dp))
            SegmentedTabs(listOf("المستخدمون (${users.size})", "قوالب الأدوار (${roles.size})", "الأجهزة (${devices.size})"), tab, onSelect = { tab = it })
            Spacer(Modifier.height(8.dp))
            when (tab) {
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(users, key = { it.id }) { u ->
                            val role = roles.firstOrNull { it.id == u.roleId }
                            val lim = u.limits()
                            SectionCard(modifier = Modifier.clickable(enabled = canEdit) { nav.navigate("user_edit/${u.id}") }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                                        contentAlignment = Alignment.Center,
                                    ) { Text(u.fullName.take(1), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold) }
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(u.fullName, style = MaterialTheme.typography.titleSmall)
                                            if (u.id == user.id) Pill("أنت", semantic("info").copy(alpha = 0.14f), semantic("info"))
                                        }
                                        Text("${u.jobTitle} • @${u.username} • ${role?.nameAr ?: ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Pill(if (u.active) "نشط" else "موقوف", semantic(if (u.active) "ok" else "danger").copy(alpha = 0.14f), semantic(if (u.active) "ok" else "danger"))
                                        if (canEdit) {
                                            Spacer(Modifier.height(4.dp))
                                            Icon(Icons.Outlined.Edit, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "سقف الاعتماد: ر.ي ${Fmt.amount(lim[Currency.YER] ?: 0L)} • ر.س ${Fmt.amount(lim[Currency.SAR] ?: 0L)} • $ ${Fmt.amount(lim[Currency.USD] ?: 0L)}",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val p = u.perms()
                                Text(
                                    p.entries.filter { it.value.isNotEmpty() }.joinToString(" | ") { "${it.key.label}: ${it.value.joinToString("، ") { a -> a.label }}" },
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                1 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(roles, key = { it.id }) { r ->
                            val p = AppJson.permsFromJson(r.permissionsJson)
                            SectionCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(r.nameAr, style = MaterialTheme.typography.titleSmall)
                                        Text(r.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (canEdit) {
                                        OutlinedButton(onClick = { editRole = r }, shape = RoundedCornerShape(50.dp)) { Text("تعديل") }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    p.entries.filter { it.value.isNotEmpty() }.joinToString(" | ") { "${it.key.label}: ${it.value.joinToString("، ") { a -> a.label }}" },
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            SectionCard(title = "ربط جهاز جديد", icon = Icons.Outlined.PhonelinkLock) {
                                Text(
                                    "لا يدخل جهاز جديد إلا بموافقة مسؤول النظام عبر رمز لمرة واحدة أو رمز QR. أنشئ رمز ربط ثم أدخله في الجهاز الجديد، أو اعتمد الطلب الظاهر من الجهاز.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(onClick = { showEnroll = true }, enabled = canCreate, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                                    Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("توليد رمز ربط لمرة واحدة")
                                }
                            }
                        }
                        items(devices, key = { it.id }) { d ->
                            SectionCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                                        contentAlignment = Alignment.Center,
                                    ) { Icon(Icons.Outlined.Devices, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(d.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (d.isCurrent) Pill("هذا الجهاز", semantic("info").copy(alpha = 0.14f), semantic("info"))
                                        }
                                        Text(
                                            "${d.id.take(8)} • آخر ظهور ${Fmt.dateTime(d.lastSeenAt)}" + if (d.approvedBy != null) " • اعتماد: ${d.approvedBy}" else "",
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    StatusBadge(d.status)
                                }
                                if (d.status == K.DEVICE_PENDING) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Column(Modifier.weight(1f)) {
                                            Text("رمز الربط لمرة واحدة", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(d.oneTimeCode, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                        OutlinedButton(onClick = { qrDevice = d }, shape = RoundedCornerShape(12.dp)) {
                                            Icon(Icons.Outlined.QrCode2, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("QR")
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { vm.approveDevice(d.id) }, enabled = canApprove, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                                            Icon(Icons.Outlined.CheckCircle, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("اعتماد الجهاز")
                                        }
                                        OutlinedButton(onClick = { vm.rejectDevice(d.id) }, enabled = canApprove, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text("رفض") }
                                    }
                                }
                                if (d.status == K.DEVICE_APPROVED) {
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(onClick = { blockId = d.id }, enabled = canBlock, shape = RoundedCornerShape(12.dp)) {
                                        Icon(Icons.Outlined.Block, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("إيقاف الجهاز فوراً (مفقود)")
                                    }
                                }
                                if (d.status == K.DEVICE_BLOCKED) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("الجهاز موقوف — بياناته المحلية تبقى مشفرة", style = MaterialTheme.typography.labelSmall, color = semantic("danger"), modifier = Modifier.weight(1f))
                                        OutlinedButton(onClick = { vm.unblockDevice(d.id) }, enabled = canBlock, shape = RoundedCornerShape(12.dp)) { Text("إعادة تفعيل") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (tab == 0 && canCreate) {
            FloatingActionButton(
                onClick = { nav.navigate("user_new") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Outlined.PersonAdd, contentDescription = "مستخدم جديد") }
        }
    }

    editRole?.let { r ->
        RoleEditDialog(role = r, onSave = { updated, apply -> vm.saveRole(updated, apply) }, onDismiss = { editRole = null })
    }
    if (showEnroll) {
        EnrollDialog(onConfirm = { name -> vm.createDeviceEnrollment(name) }, onDismiss = { showEnroll = false })
    }
    qrDevice?.let { d ->
        AlertDialog(
            onDismissRequest = { qrDevice = null },
            title = { Text("رمز QR لربط الجهاز", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val qr = remember(d.oneTimeCode) { Qr.bitmap("agon://enroll?device=${d.id}&code=${d.oneTimeCode}", 520) }
                    if (qr != null) Image(bitmap = qr, contentDescription = "QR", modifier = Modifier.size(220.dp).clip(RoundedCornerShape(12.dp)))
                    Spacer(Modifier.height(8.dp))
                    Text("رمز لمرة واحدة: ${d.oneTimeCode}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text("الجهاز: ${d.name}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { qrDevice = null }) { Text("إغلاق") } },
        )
    }
    blockId?.let { id ->
        ConfirmDialog(
            title = "إيقاف الجهاز فوراً", message = "سيمنع الجهاز من الدخول والمزامنة فوراً، وتبقى بياناته المحلية مشفرة. هل أنت متأكد؟",
            confirmText = "إيقاف الجهاز", danger = true, onConfirm = { vm.blockDevice(id) }, onDismiss = { blockId = null },
        )
    }
}

@Composable
private fun RoleEditDialog(role: RoleEntity, onSave: (RoleEntity, Boolean) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(role.nameAr) }
    var desc by remember { mutableStateOf(role.description) }
    var perms by remember { mutableStateOf(AppJson.permsFromJson(role.permissionsJson)) }
    var apply by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تعديل قالب الدور", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                AppTextField(name, { name = it }, "اسم الدور")
                Spacer(Modifier.height(8.dp))
                AppTextField(desc, { desc = it }, "الوصف", minLines = 2, singleLine = false)
                Spacer(Modifier.height(10.dp))
                PermissionMatrix(perms, { perms = it })
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = apply, onCheckedChange = { apply = it })
                    Spacer(Modifier.width(8.dp))
                    Text("تطبيق القالب على المستخدمين الحاليين بهذا الدور", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(role.copy(nameAr = name.trim(), description = desc.trim(), permissionsJson = AppJson.permsToJson(perms)), apply)
                onDismiss()
            }) { Text("حفظ", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
private fun EnrollDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("توليد رمز ربط جهاز جديد", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Text("سيُنشأ طلب ربط بحالة «بانتظار الموافقة» مع رمز لمرة واحدة ورمز QR. اعتمد الطلب من قائمة الأجهزة.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                AppTextField(name, { name = it }, "اسم الجهاز (مثال: جهاز أمين الصندوق)")
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(name.trim()); onDismiss() }) { Text("توليد الرمز", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
fun UserEditScreen(vm: AppViewModel, actor: UserEntity, nav: NavHostController, userId: String) {
    if (!actor.can(Module.USERS, Action.EDIT_DRAFT)) {
        Column(Modifier.fillMaxSize()) { AppHeader(title = "صلاحيات المستخدم", onBack = { nav.popBackStack() }); NoPermission("تعديل المستخدمين يتطلب صلاحية «تعديل مسودة» على وحدة المستخدمين") }
        return
    }
    val users by vm.users.collectAsStateWithLifecycle()
    val roles by vm.roles.collectAsStateWithLifecycle()
    val target = users.firstOrNull { it.id == userId }
    if (target == null) {
        Column(Modifier.fillMaxSize()) {
            AppHeader(title = "صلاحيات المستخدم", onBack = { nav.popBackStack() })
            EmptyState(icon = Icons.Outlined.Group, title = "المستخدم غير موجود", message = "ربما تم حذفه.")
        }
        return
    }
    val roleName = roles.firstOrNull { it.id == target.roleId }?.nameAr ?: ""
    var fullName by remember(target.id) { mutableStateOf(target.fullName) }
    var jobTitle by remember(target.id) { mutableStateOf(target.jobTitle) }
    var active by remember(target.id) { mutableStateOf(target.active) }
    var roleId by remember(target.id) { mutableStateOf(target.roleId) }
    var perms by remember(target.id) { mutableStateOf(target.perms()) }
    val initLimits = remember(target.id) { target.limits() }
    var limitYer by remember(target.id) { mutableStateOf(Fmt.amount(initLimits[Currency.YER] ?: 0L).replace(",", "")) }
    var limitSar by remember(target.id) { mutableStateOf(Fmt.amount(initLimits[Currency.SAR] ?: 0L).replace(",", "")) }
    var limitUsd by remember(target.id) { mutableStateOf(Fmt.amount(initLimits[Currency.USD] ?: 0L).replace(",", "")) }
    var error by remember { mutableStateOf<String?>(null) }
    val roleOptions = remember(roles) { roles.map { it.id to it.nameAr } }
    val isSelf = actor.id == target.id

    Column(Modifier.fillMaxSize()) {
        AppHeader(title = "صلاحيات ${target.fullName}", subtitle = "@${target.username} — $roleName", onBack = { nav.popBackStack() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (isSelf) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(semantic("danger").copy(alpha = 0.10f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Security, null, tint = semantic("danger"), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("أنت تعدل صلاحياتك بنفسك — سيُسجَّل كل منح أو سحب في سجل التدقيق بدرجة حرجة ويظهر للمراجع.", style = MaterialTheme.typography.labelSmall, color = semantic("danger"))
                }
            }
            SectionCard(title = "بيانات المستخدم", icon = Icons.Outlined.Group) {
                AppTextField(fullName, { fullName = it }, "الاسم الكامل")
                Spacer(Modifier.height(8.dp))
                AppTextField(jobTitle, { jobTitle = it }, "المسمى الوظيفي")
                Spacer(Modifier.height(8.dp))
                DropdownField("قالب الدور", roleOptions, roleId, onSelect = { rid ->
                    roleId = rid
                    roles.firstOrNull { it.id == rid }?.let { perms = AppJson.permsFromJson(it.permissionsJson) }
                })
                Spacer(Modifier.height(6.dp))
                Text("اختيار القالب يعبئ الصلاحيات من القالب ويمكن تعديلها لكل مستخدم على حدة.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = active, onCheckedChange = { active = it })
                    Spacer(Modifier.width(8.dp))
                    Text(if (active) "الحساب نشط" else "الحساب موقوف", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
            SectionCard(title = "سقف الاعتماد لكل عملة", icon = Icons.Outlined.Security) {
                Text("من يملك صلاحية الاعتماد يعتمد ما ينشئه فوراً ضمن سقفه، وما يتجاوز السقف ينتظر معتمداً أعلى. صفر = لا صلاحية اعتماد.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                AppTextField(limitYer, { limitYer = it }, "سقف الريال اليمني (ر.ي)", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(8.dp))
                AppTextField(limitSar, { limitSar = it }, "سقف الريال السعودي (ر.س)", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(8.dp))
                AppTextField(limitUsd, { limitUsd = it }, "سقف الدولار الأمريكي ($)", keyboardType = KeyboardType.Decimal)
            }
            SectionCard(title = "مصفوفة الصلاحيات", icon = Icons.Outlined.Security) {
                Text("عرض • إنشاء • تعديل مسودة • اعتماد • عكس القيد • تصدير — لكل من الصندوق والقيود والديون والعهد والتقارير والمستخدمين.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                PermissionMatrix(perms, { perms = it })
            }
            if (error != null) Text(error ?: "", color = semantic("danger"), style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = {
                    error = null
                    val ly = Fmt.parseMinor(limitYer) ?: -1L
                    val ls = Fmt.parseMinor(limitSar) ?: -1L
                    val lu = Fmt.parseMinor(limitUsd) ?: -1L
                    if (ly < 0 || ls < 0 || lu < 0) { error = "أدخل قيماً صحيحة لسقوف الاعتماد"; return@Button }
                    if (fullName.isBlank()) { error = "أدخل الاسم الكامل"; return@Button }
                    val updated = target.copy(
                        fullName = fullName.trim(), jobTitle = jobTitle.trim(), active = active, roleId = roleId,
                        permissionsJson = AppJson.permsToJson(perms),
                        limitsJson = AppJson.limitsToJson(mapOf(Currency.YER to ly, Currency.SAR to ls, Currency.USD to lu)),
                    )
                    vm.saveUser(updated)
                    nav.popBackStack()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Outlined.Save, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("حفظ الصلاحيات", fontWeight = FontWeight.Bold)
            }
            Text("يُسجَّل كل منح أو سحب للصلاحيات وتعديل السقوف في سجل التدقيق مع المنفذ والوقت والجهاز — ويظهر في تقرير المراجع.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun UserNewScreen(vm: AppViewModel, actor: UserEntity, nav: NavHostController) {
    if (!actor.can(Module.USERS, Action.CREATE)) {
        Column(Modifier.fillMaxSize()) { AppHeader(title = "مستخدم جديد", onBack = { nav.popBackStack() }); NoPermission("إضافة المستخدمين تتطلب صلاحية «إنشاء» على وحدة المستخدمين") }
        return
    }
    val roles by vm.roles.collectAsStateWithLifecycle()
    var username by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var jobTitle by remember { mutableStateOf("") }
    var roleId by remember { mutableStateOf(roles.firstOrNull()?.id ?: "") }
    var password by remember { mutableStateOf("123456") }
    var error by remember { mutableStateOf<String?>(null) }
    val roleOptions = remember(roles) { roles.map { it.id to it.nameAr } }

    Column(Modifier.fillMaxSize()) {
        AppHeader(title = "مستخدم جديد", subtitle = "حساب خاص لكل مستخدم مع تحقق بخطوتين وربط جهاز", onBack = { nav.popBackStack() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(title = "بيانات الحساب", icon = Icons.Outlined.PersonAdd) {
                AppTextField(username, { username = it.filter { ch -> ch.isLetterOrDigit() || ch == '.' || ch == '_' } }, "اسم المستخدم (بالإنجليزية)")
                Spacer(Modifier.height(10.dp))
                AppTextField(fullName, { fullName = it }, "الاسم الكامل")
                Spacer(Modifier.height(10.dp))
                AppTextField(jobTitle, { jobTitle = it }, "المسمى الوظيفي")
                Spacer(Modifier.height(10.dp))
                DropdownField("قالب الدور", roleOptions, roleId.ifBlank { null }, onSelect = { roleId = it })
                Spacer(Modifier.height(10.dp))
                AppTextField(password, { password = it }, "كلمة المرور (6 أحرف على الأقل)", keyboardType = KeyboardType.Password)
                Spacer(Modifier.height(6.dp))
                Text("يُولَّد سر المصادقة الثنائية (TOTP) تلقائياً لكل مستخدم، ويُطلب رمز التحقق عند كل دخول.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (error != null) Text(error ?: "", color = semantic("danger"), style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = {
                    error = null
                    if (username.isBlank() || fullName.isBlank()) { error = "أدخل اسم المستخدم والاسم الكامل"; return@Button }
                    if (password.length < 6) { error = "كلمة المرور 6 أحرف على الأقل"; return@Button }
                    vm.createUser(username, fullName, jobTitle, roleId, password)
                    nav.popBackStack()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Outlined.Save, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("إنشاء المستخدم", fontWeight = FontWeight.Bold)
            }
            Text("بعد الإنشاء يمكنك تعديل الصلاحيات والسقوف لكل مستخدم من شاشة المستخدمين.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
