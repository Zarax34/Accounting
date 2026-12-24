package com.agon.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.agon.app.data.Currency
import com.agon.app.data.CustodyEntity
import com.agon.app.data.Fmt
import com.agon.app.data.K
import com.agon.app.data.Module
import com.agon.app.data.SettlementLineDto
import com.agon.app.data.UserEntity
import com.agon.app.data.can
import com.agon.app.ui.components.AppHeader
import com.agon.app.ui.components.AppTextField
import com.agon.app.ui.components.ConfirmDialog
import com.agon.app.ui.components.DateField
import com.agon.app.ui.components.DropdownField
import com.agon.app.ui.components.EmptyState
import com.agon.app.ui.components.FilterPill
import com.agon.app.ui.components.KeyValue
import com.agon.app.ui.components.Pill
import com.agon.app.ui.components.ReasonDialog
import com.agon.app.ui.components.SectionCard
import com.agon.app.ui.components.StatusBadge
import com.agon.app.ui.components.currencyColor
import com.agon.app.ui.components.semantic
import com.agon.app.viewmodel.AppViewModel
import java.io.File
import com.agon.app.ui.components.NoPermission

@Composable
fun CustodyScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController) {
    if (!user.can(Module.CUSTODY, Action.VIEW) && !user.can(Module.FUND, Action.VIEW)) {
        Column(Modifier.fillMaxSize()) { AppHeader(title = "العهد"); NoPermission() }
        return
    }
    val custodies by vm.custodies.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf("all") }
    var rejectId by remember { mutableStateOf<String?>(null) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()
    val visible = custodies.filter { (it.status != K.LOCAL_DRAFT && it.status != K.SYNC_FAILED) || it.requestedBy == user.id }
    val preventSelf = settings[K.SETTING_PREVENT_SELF] == "true"
    val filters = listOf(
        "all" to "الكل", "pending" to "بانتظار الاعتماد", "approved" to "معتمدة", "disbursed" to "مصروفة",
        "overdue" to "متأخرة", "settled" to "مسواة",
    )
    val list = visible.filter { c ->
        when (filter) {
            "pending" -> c.status == K.PENDING_APPROVAL
            "approved" -> c.status == K.APPROVED
            "disbursed" -> c.status == K.DISBURSED
            "overdue" -> c.status == K.DISBURSED && c.dueDate < now
            "settled" -> c.status == K.SETTLED
            else -> true
        }
    }.sortedByDescending { it.createdAt }
    val overdueCount = visible.count { it.status == K.DISBURSED && it.dueDate < now }
    val openCount = visible.count { it.status == K.DISBURSED }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AppHeader(
                title = "العهد",
                subtitle = "الطلب والاعتماد والصرف والتسوية بالمرفقات وإرجاع المتبقي",
                actions = {
                    if (overdueCount > 0) Pill("$overdueCount متأخرة", semantic("danger").copy(alpha = 0.16f), semantic("danger"))
                },
            )
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filters.forEach { (key, label) -> FilterPill(label, filter == key, onClick = { filter = key }) }
            }
            if (openCount > 0) {
                Text(
                    "العهد القائمة: $openCount — منها $overdueCount متأخرة عن تاريخ الاستحقاق",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (list.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.Schedule, title = "لا توجد عهد",
                    message = "أنشئ طلب عهدة جديداً؛ يُعتمد ثم يُصرف من الصندوق ويُسوّى بالمرفقات مع إرجاع المتبقي تلقائياً.",
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(list, key = { it.id }) { c ->
                        CustodyCard(
                            c = c, now = now, user = user, preventSelf = preventSelf,
                            blockReason = vm.repo.approvalBlockReason(user, Module.CUSTODY, c.currency, c.amountMinor, c.requestedBy, preventSelf),
                            onApprove = { vm.approveCustody(c.id) },
                            onReject = { rejectId = c.id },
                            onDisburse = { vm.disburseCustody(c.id) },
                            onSettle = { nav.navigate("custody_settle/${c.id}") },
                            onEdit = { nav.navigate("custody_form/${c.id}") },
                            onDelete = { deleteId = c.id },
                            onSync = { vm.syncNow("يدوي") },
                        )
                    }
                }
            }
        }
        if (user.can(Module.CUSTODY, Action.CREATE)) {
            FloatingActionButton(
                onClick = { nav.navigate("custody_form/new") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Outlined.Add, contentDescription = "طلب عهدة") }
        }
    }

    rejectId?.let { id ->
        ReasonDialog(
            title = "رفض طلب العهدة", label = "سبب الرفض", confirmText = "رفض", danger = true,
            onConfirm = { vm.rejectCustody(id, it) }, onDismiss = { rejectId = null },
        )
    }
    deleteId?.let { id ->
        ConfirmDialog(
            title = "حذف المسودة", message = "سيتم حذف مسودة طلب العهدة المحلية.", confirmText = "حذف", danger = true,
            onConfirm = { vm.deleteDraftCustody(id) }, onDismiss = { deleteId = null },
        )
    }
}

@Composable
private fun CustodyCard(
    c: CustodyEntity,
    now: Long,
    user: UserEntity,
    preventSelf: Boolean,
    blockReason: String?,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onDisburse: () -> Unit,
    onSettle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSync: () -> Unit,
) {
    val overdue = c.status == K.DISBURSED && c.dueDate < now
    val cc = currencyColor(c.currency)
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(cc.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Schedule, null, tint = cc, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("عهدة ${c.officialNo ?: "مسودة محلية"}", style = MaterialTheme.typography.titleSmall)
                Text("${c.beneficiaryName} — ${c.purpose}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.money(c.amountMinor, c.currency), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = cc)
                Spacer(Modifier.height(3.dp))
                StatusBadge(c.status)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (overdue) {
                val days = ((now - c.dueDate) / 86_400_000L).toInt()
                Pill("متأخرة $days يوم", semantic("danger").copy(alpha = 0.16f), semantic("danger"))
            }
            if (c.selfApproved) Pill("اعتماد ذاتي", semantic("gold").copy(alpha = 0.16f), semantic("gold"))
            Pill("الاستحقاق ${Fmt.date(c.dueDate)}", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (c.status == K.SETTLED) {
            Spacer(Modifier.height(6.dp))
            Text(
                "المصروف: ${Fmt.money(c.spentMinor, c.currency)} • المُعاد: ${Fmt.money(c.returnedMinor, c.currency)} • التسوية: ${Fmt.date(c.settledAt ?: 0L)}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (c.status == K.DISBURSED) {
            Spacer(Modifier.height(6.dp))
            Text("مصروفة بتاريخ ${Fmt.date(c.disbursedAt ?: 0L)} — بانتظار التسوية بالمرفقات", style = MaterialTheme.typography.labelSmall, color = semantic("info"))
        }
        if (c.syncError != null) {
            Spacer(Modifier.height(6.dp))
            Text("سبب الفشل: ${c.syncError}", style = MaterialTheme.typography.labelSmall, color = semantic("danger"))
        }
        if (c.rejectedReason != null) {
            Spacer(Modifier.height(6.dp))
            Text("سبب الرفض: ${c.rejectedReason}", style = MaterialTheme.typography.labelSmall, color = semantic("danger"))
        }
        Spacer(Modifier.height(10.dp))
        when (c.status) {
            K.PENDING_APPROVAL -> {
                if (blockReason == null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onApprove, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Outlined.FactCheck, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("اعتماد")
                        }
                        OutlinedButton(onClick = onReject, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text("رفض") }
                    }
                } else {
                    Pill(blockReason, semantic("warn").copy(alpha = 0.14f), semantic("warn"))
                }
            }
            K.APPROVED -> {
                if (user.can(Module.FUND, Action.CREATE)) {
                    Button(onClick = onDisburse, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.Payments, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("صرف العهدة من الصندوق")
                    }
                } else {
                    Text("بانتظار الصرف من أمين الصندوق", style = MaterialTheme.typography.labelSmall, color = semantic("info"))
                }
            }
            K.DISBURSED -> {
                if (user.can(Module.CUSTODY, Action.CREATE)) {
                    Button(onClick = onSettle, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.Description, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("تسوية العهدة وإرجاع المتبقي")
                    }
                }
            }
            K.LOCAL_DRAFT, K.SYNC_FAILED -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("تعديل")
                    }
                    OutlinedButton(onClick = onSync, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("مزامنة")
                    }
                    OutlinedButton(onClick = onDelete, shape = RoundedCornerShape(12.dp)) { Icon(Icons.Outlined.Delete, null, modifier = Modifier.size(16.dp)) }
                }
            }
        }
    }
}

@Composable
fun CustodyFormScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController, id: String) {
    val custodies by vm.custodies.collectAsStateWithLifecycle()
    val existing = if (id != "new") custodies.firstOrNull { it.id == id } else null
    var beneficiary by remember(existing?.id) { mutableStateOf(existing?.beneficiaryName ?: "") }
    var purpose by remember(existing?.id) { mutableStateOf(existing?.purpose ?: "") }
    var currency by remember(existing?.id) { mutableStateOf(Currency.of(existing?.currency ?: "YER")) }
    var amountText by remember(existing?.id) { mutableStateOf(existing?.let { Fmt.amount(it.amountMinor).replace(",", "") } ?: "") }
    var dueDate by remember(existing?.id) { mutableStateOf(existing?.dueDate ?: Fmt.addDays(Fmt.todayNoon(), 14)) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        AppHeader(title = if (existing == null) "طلب عهدة جديد" else "تعديل مسودة العهدة", subtitle = "يُعتمد الطلب ثم يُصرف ثم يُسوّى بالمرفقات", onBack = { nav.popBackStack() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(title = "بيانات العهدة", icon = Icons.Outlined.Schedule) {
                AppTextField(beneficiary, { beneficiary = it }, "اسم المستفيد", leadingIcon = Icons.Outlined.FactCheck)
                Spacer(Modifier.height(10.dp))
                AppTextField(purpose, { purpose = it }, "الغرض من العهدة", minLines = 2, singleLine = false)
                Spacer(Modifier.height(10.dp))
                Text("العملة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Currency.entries.forEach { c -> FilterPill(c.label, currency == c, onClick = { currency = c }) }
                }
                Spacer(Modifier.height(10.dp))
                AppTextField(amountText, { amountText = it }, "مبلغ العهدة", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(10.dp))
                DateField("تاريخ الاستحقاق (التسوية)", dueDate, { dueDate = it })
            }
            if (error != null) Text(error ?: "", color = semantic("danger"), style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = {
                    error = null
                    val amount = Fmt.parseMinor(amountText)
                    if (beneficiary.isBlank()) { error = "أدخل اسم المستفيد"; return@Button }
                    if (purpose.isBlank()) { error = "أدخل الغرض من العهدة"; return@Button }
                    if (amount == null || amount <= 0) { error = "أدخل مبلغاً صحيحاً"; return@Button }
                    vm.saveCustody(existing?.id, beneficiary.trim(), purpose.trim(), currency, amount, dueDate)
                    nav.popBackStack()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Outlined.Save, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("حفظ وإرسال", fontWeight = FontWeight.Bold)
            }
            Text(
                "طلب العهدة يُرقّم ويُعتمد بعد المزامنة. من يملك صلاحية اعتماد العهد ضمن سقفه يعتمد طلبه فوراً (يُعلَّم كاعتماد ذاتي)، وما يتجاوز سقفه ينتظر معتمداً أعلى.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private data class SettleDraft(
    val key: Long,
    val accountId: String = "",
    val budgetLineId: String = "",
    val amountText: String = "",
    val description: String = "",
)

@Composable
fun CustodySettleScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController, id: String) {
    val custodies by vm.custodies.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val budgetLines by vm.budgetLines.collectAsStateWithLifecycle()
    val cash by vm.cashBalances.collectAsStateWithLifecycle()
    val c = custodies.firstOrNull { it.id == id }
    var lines by remember { mutableStateOf(listOf(SettleDraft(0L))) }
    var nextKey by remember { mutableStateOf(1L) }
    var attachments by remember { mutableStateOf(listOf<String>()) }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            vm.addAttachmentFromUri(uri) { path -> if (path != null) attachments = attachments + path }
        }
    }

    if (c == null) {
        Column(Modifier.fillMaxSize()) {
            AppHeader(title = "تسوية العهدة", onBack = { nav.popBackStack() })
            EmptyState(icon = Icons.Outlined.Schedule, title = "العهدة غير موجودة", message = "ربما تم حذفها أو لم تتم مزامنتها بعد.")
        }
        return
    }

    val accountOptions = remember(accounts) { accounts.filter { it.type == "EXPENSE" }.map { it.id to "${it.code} — ${it.nameAr}" } }
    val budgetOptions = remember(budgetLines) { listOf("" to "— بدون بند —") + budgetLines.filter { it.active }.map { it.id to "${it.code} — ${it.nameAr}" } }
    val spent = lines.sumOf { Fmt.parseMinor(it.amountText) ?: 0L }
    val returned = (c.amountMinor - spent).coerceAtLeast(0L)
    val overrun = (spent - c.amountMinor).coerceAtLeast(0L)
    val balance = cash.firstOrNull { it.currency == c.currency }?.balanceMinor ?: 0L

    fun update(key: Long, transform: (SettleDraft) -> SettleDraft) {
        lines = lines.map { if (it.key == key) transform(it) else it }
    }

    Column(Modifier.fillMaxSize()) {
        AppHeader(title = "تسوية العهدة ${c.officialNo ?: ""}", subtitle = "${c.beneficiaryName} — ${c.purpose}", onBack = { nav.popBackStack() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(title = "ملخص العهدة", icon = Icons.Outlined.Schedule) {
                KeyValue("مبلغ العهدة", Fmt.money(c.amountMinor, c.currency), bold = true)
                KeyValue("تاريخ الصرف", Fmt.date(c.disbursedAt ?: 0L))
                KeyValue("تاريخ الاستحقاق", Fmt.date(c.dueDate), valueColor = if (c.dueDate < System.currentTimeMillis()) semantic("danger") else MaterialTheme.colorScheme.onSurface)
                KeyValue("مصروف حتى الآن", Fmt.money(spent, c.currency))
                KeyValue(
                    if (overrun > 0) "زيادة تُصرف من الصندوق" else "المتبقي المُعاد إلى الصندوق",
                    Fmt.money(if (overrun > 0) overrun else returned, c.currency),
                    valueColor = if (overrun > 0) semantic("warn") else semantic("ok"), bold = true,
                )
                if (overrun > 0 && overrun > balance) {
                    Text("الرصيد غير كافٍ لتغطية الزيادة (المتاح ${Fmt.money(balance, c.currency)})", style = MaterialTheme.typography.labelSmall, color = semantic("danger"))
                }
            }

            SectionCard(title = "بنود المصروف", icon = Icons.Outlined.Description) {
                lines.forEachIndexed { lineIdx, line ->
                    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("بند ${lineIdx + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            if (lines.size > 1) {
                                IconButton(onClick = { lines = lines.filter { it.key != line.key } }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "حذف البند", tint = semantic("danger"))
                                }
                            }
                        }
                        DropdownField("حساب المصروف", accountOptions, line.accountId.ifBlank { null }, onSelect = { v -> update(line.key) { it.copy(accountId = v) } })
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppTextField(line.amountText, { v -> update(line.key) { it.copy(amountText = v) } }, "المبلغ", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                            DropdownField("بند الموازنة", budgetOptions, line.budgetLineId.ifBlank { null }, onSelect = { v -> update(line.key) { it.copy(budgetLineId = v) } }, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        AppTextField(line.description, { v -> update(line.key) { it.copy(description = v) } }, "وصف المصروف")
                    }
                }
                OutlinedButton(
                    onClick = { lines = lines + SettleDraft(nextKey); nextKey += 1 },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("إضافة بند مصروف")
                }
                Spacer(Modifier.height(6.dp))
                Text("اترك البنود فارغة إذا لم يُصرف شيء من العهدة وسيُعاد كامل المبلغ إلى الصندوق.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            SectionCard(title = "المرفقات (إلزامية)", icon = Icons.Outlined.AttachFile) {
                if (attachments.isEmpty()) {
                    Text("لم تُرفق مستندات بعد — أرفق إيصالات الصرف أو الفواتير.", style = MaterialTheme.typography.bodySmall, color = semantic("warn"))
                }
                attachments.forEachIndexed { idx, path ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Description, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(File(path).name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { attachments = attachments.filterIndexed { i, _ -> i != idx } }) {
                            Icon(Icons.Outlined.Close, contentDescription = "إزالة", tint = semantic("danger"))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { picker.launch("*/*") }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.AttachFile, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("إرفاق مستند")
                    }
                    OutlinedButton(
                        onClick = {
                            vm.createDemoAttachment(Fmt.money(spent, c.currency)) { path -> if (path != null) attachments = attachments + path }
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Outlined.Description, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("إيصال تجريبي")
                    }
                }
                Spacer(Modifier.height(10.dp))
                AppTextField(note, { note = it }, "ملاحظات التسوية (اختياري)", minLines = 2, singleLine = false)
            }

            if (error != null) Text(error ?: "", color = semantic("danger"), style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = {
                    error = null
                    if (attachments.isEmpty()) { error = "أرفق مستند التسوية قبل الإرسال"; return@Button }
                    val invalid = lines.any { it.accountId.isBlank() && (Fmt.parseMinor(it.amountText) ?: 0L) > 0 }
                    if (invalid) { error = "اختر حساب المصروف لكل بند"; return@Button }
                    val clean = lines.filter { it.accountId.isNotBlank() && (Fmt.parseMinor(it.amountText) ?: 0L) > 0 }.map {
                        SettlementLineDto(it.accountId, it.budgetLineId.ifBlank { null }, Fmt.parseMinor(it.amountText) ?: 0L, it.description.trim())
                    }
                    if (overrun > 0 && overrun > balance) { error = "الرصيد غير كافٍ لتغطية الزيادة عن العهدة"; return@Button }
                    vm.settleCustody(c.id, clean, attachments, note.trim())
                    nav.popBackStack()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Outlined.Save, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text("إرسال التسوية للاعتماد", fontWeight = FontWeight.Bold)
            }
            Text(
                "تُرحَّل التسوية بقيد: مدين حسابات المصروفات + مدين الصندوق بالمتبقي المُعاد (أو دائن الصندوق بالزيادة)، دائن حساب العهد المؤقتة. تُعتمد حسب صلاحية اعتماد العهد وسقفها.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
