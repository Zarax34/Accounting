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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import com.agon.app.data.DebtEntity
import com.agon.app.data.Fmt
import com.agon.app.data.K
import com.agon.app.data.Module
import com.agon.app.data.PartyEntity
import com.agon.app.data.ReportTable
import com.agon.app.data.UserEntity
import com.agon.app.data.VoucherEntity
import com.agon.app.data.can
import com.agon.app.data.rateMicrosOf
import com.agon.app.data.voucherDisplayType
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
import com.agon.app.ui.components.SegmentedTabs
import com.agon.app.ui.components.StatusBadge
import com.agon.app.ui.components.currencyColor
import com.agon.app.ui.components.semantic
import com.agon.app.viewmodel.AppViewModel
import com.agon.app.ui.components.NoPermission

@Composable
fun DebtsScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController) {
    if (!user.can(Module.DEBTS, Action.VIEW) && !user.can(Module.FUND, Action.VIEW)) {
        Column(Modifier.fillMaxSize()) { AppHeader(title = "الأطراف والديون"); NoPermission() }
        return
    }
    val debts by vm.debts.collectAsStateWithLifecycle()
    val parties by vm.parties.collectAsStateWithLifecycle()
    val vouchers by vm.vouchers.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(0) }
    var filter by remember { mutableStateOf("all") }
    var payDebtId by remember { mutableStateOf<String?>(null) }
    var rejectId by remember { mutableStateOf<String?>(null) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var showPartyDialog by remember { mutableStateOf(false) }
    var statementPartyId by remember { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()
    val preventSelf = settings[K.SETTING_PREVENT_SELF] == "true"
    val visibleDebts = debts.filter { (it.status != K.LOCAL_DRAFT && it.status != K.SYNC_FAILED) || it.createdBy == user.id }
    val active = visibleDebts.filter { it.status == K.OPEN || it.status == K.PARTIAL || it.status == K.SETTLED }

    fun remainingYer(d: DebtEntity): Long = Fmt.baseFrom((d.amountMinor - d.paidMinor).coerceAtLeast(0L), d.rateMicros)
    val receivableYer = active.filter { it.direction == K.RECEIVABLE }.sumOf { remainingYer(it) }
    val payableYer = active.filter { it.direction == K.PAYABLE }.sumOf { remainingYer(it) }
    val overdueYer = active.filter { (it.amountMinor - it.paidMinor) > 0 && it.dueDate < now }.sumOf { remainingYer(it) }

    val list = visibleDebts.filter { d ->
        when (filter) {
            "customer" -> d.direction == K.RECEIVABLE
            "supplier" -> d.direction == K.PAYABLE
            "overdue" -> (d.status == K.OPEN || d.status == K.PARTIAL) && d.dueDate < now
            "pending" -> d.status == K.PENDING_APPROVAL
            else -> true
        }
    }.sortedWith(compareBy({ if (it.status == K.PENDING_APPROVAL) 0 else 1 }, { it.dueDate }))

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AppHeader(
                title = "الأطراف والديون",
                subtitle = "العملاء والموردون والاستحقاقات والسداد الجزئي وكشف الحساب",
                actions = {
                    if (user.can(Module.DEBTS, Action.CREATE) || user.can(Module.FUND, Action.CREATE)) {
                        TextButton(onClick = { nav.navigate("debt_form/new") }) {
                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("دين جديد")
                        }
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            SegmentedTabs(listOf("الديون", "الأطراف", "كشف حساب"), tab, onSelect = { tab = it })
            Spacer(Modifier.height(8.dp))
            when (tab) {
                0 -> {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MiniStat("ذمم مدينة", Fmt.money(receivableYer, "YER"), "ok", Modifier.weight(1f))
                        MiniStat("ذمم دائنة", Fmt.money(payableYer, "YER"), "info", Modifier.weight(1f))
                        MiniStat("متأخر", Fmt.money(overdueYer, "YER"), "danger", Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("all" to "الكل", "customer" to "عملاء", "supplier" to "موردون", "overdue" to "متأخرة", "pending" to "بانتظار الاعتماد").forEach { (k, l) ->
                            FilterPill(l, filter == k, onClick = { filter = k })
                        }
                    }
                    if (list.isEmpty()) {
                        EmptyState(icon = Icons.Outlined.SwapHoriz, title = "لا توجد ديون", message = "أضف استحقاقاً على عميل أو لمورد، وسجّل السدادات الجزئية لتُربط بسندات القبض والصرف.")
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(list, key = { it.id }) { d ->
                                DebtCard(
                                    d = d, now = now, user = user,
                                    blockReason = vm.repo.approvalBlockReason(user, Module.DEBTS, d.currency, d.amountMinor, d.createdBy, preventSelf),
                                    onApprove = { vm.approveDebt(d.id) }, onReject = { rejectId = d.id },
                                    onPay = { payDebtId = d.id }, onEdit = { nav.navigate("debt_form/${d.id}") },
                                    onDelete = { deleteId = d.id }, onSync = { vm.syncNow("يدوي") },
                                )
                            }
                        }
                    }
                }
                1 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(parties, key = { it.id }) { p ->
                            val pDebts = active.filter { it.partyId == p.id }
                            val rem = pDebts.sumOf { remainingYer(it) }
                            SectionCard(modifier = Modifier.clickable { statementPartyId = p.id; tab = 2 }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                                        contentAlignment = Alignment.Center,
                                    ) { Text(p.name.take(1), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold) }
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(p.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${if (p.type == "CUSTOMER") "عميل" else "مورد"}" + if (p.phone.isNotBlank()) " • ${p.phone}" else "",
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(Fmt.money(rem, "YER"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                        Text("${pDebts.size} دين • الرصيد المتبقي", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        item {
                            OutlinedButton(onClick = { showPartyDialog = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                                Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("إضافة طرف جديد")
                            }
                        }
                    }
                }
                else -> {
                    val party = parties.firstOrNull { it.id == statementPartyId } ?: parties.firstOrNull()
                    if (party == null) {
                        EmptyState(icon = Icons.Outlined.People, title = "لا توجد أطراف", message = "أضف طرفاً من تبويب الأطراف لعرض كشف حسابه.")
                    } else {
                        PartyStatement(vm, user, party, parties, debts, vouchers, settings, onSelectParty = { statementPartyId = it })
                    }
                }
            }
        }
        if (tab == 0 && (user.can(Module.DEBTS, Action.CREATE) || user.can(Module.FUND, Action.CREATE))) {
            FloatingActionButton(
                onClick = { nav.navigate("debt_form/new") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Outlined.Add, contentDescription = "دين جديد") }
        }
    }

    payDebtId?.let { id ->
        val d = debts.firstOrNull { it.id == id }
        if (d != null) PaymentDialog(debt = d, onConfirm = { amount, date, note -> vm.payDebt(id, amount, date, note) }, onDismiss = { payDebtId = null })
    }
    rejectId?.let { id ->
        ReasonDialog(title = "رفض الاستحقاق", label = "سبب الرفض", confirmText = "رفض", danger = true, onConfirm = { vm.rejectDebt(id, it) }, onDismiss = { rejectId = null })
    }
    deleteId?.let { id ->
        ConfirmDialog(title = "حذف المسودة", message = "سيتم حذف مسودة الدين المحلية.", confirmText = "حذف", danger = true, onConfirm = { vm.deleteDraftDebt(id) }, onDismiss = { deleteId = null })
    }
    if (showPartyDialog) {
        PartyDialog(onConfirm = { name, type, phone -> vm.saveParty(name, type, phone) }, onDismiss = { showPartyDialog = false })
    }
}

@Composable
private fun MiniStat(label: String, value: String, kind: String, modifier: Modifier = Modifier) {
    val c = semantic(kind)
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.10f)).padding(10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DebtCard(
    d: DebtEntity,
    now: Long,
    user: UserEntity,
    blockReason: String?,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onPay: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSync: () -> Unit,
) {
    val remaining = (d.amountMinor - d.paidMinor).coerceAtLeast(0L)
    val overdue = remaining > 0 && d.dueDate < now && (d.status == K.OPEN || d.status == K.PARTIAL)
    val progress = if (d.amountMinor > 0) (d.paidMinor.toFloat() / d.amountMinor).coerceIn(0f, 1f) else 0f
    val cc = currencyColor(d.currency)
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(if (d.direction == K.RECEIVABLE) "ذمة مدينة — عميل" else "ذمة دائنة — مورد", cc.copy(alpha = 0.14f), cc)
                    if (overdue) Pill("متأخرة", semantic("danger").copy(alpha = 0.16f), semantic("danger"))
                }
                Spacer(Modifier.height(6.dp))
                Text(d.partyName, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${d.officialNo ?: "مسودة محلية"} • ${d.description}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.money(remaining, d.currency), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = cc)
                Text("المتبقي من ${Fmt.money(d.amountMinor, d.currency)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                StatusBadge(d.status)
            }
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
            color = cc, trackColor = cc.copy(alpha = 0.15f),
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("المسدد ${Fmt.money(d.paidMinor, d.currency)}", style = MaterialTheme.typography.labelSmall, color = semantic("ok"))
            Spacer(Modifier.weight(1f))
            Text("الاستحقاق ${Fmt.date(d.dueDate)}", style = MaterialTheme.typography.labelSmall, color = if (overdue) semantic("danger") else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (d.syncError != null) {
            Spacer(Modifier.height(6.dp))
            Text("سبب الفشل: ${d.syncError}", style = MaterialTheme.typography.labelSmall, color = semantic("danger"))
        }
        if (d.rejectedReason != null) {
            Spacer(Modifier.height(6.dp))
            Text("سبب الرفض: ${d.rejectedReason}", style = MaterialTheme.typography.labelSmall, color = semantic("danger"))
        }
        Spacer(Modifier.height(10.dp))
        when (d.status) {
            K.PENDING_APPROVAL -> {
                if (blockReason == null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onApprove, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Outlined.FactCheck, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("اعتماد الاستحقاق")
                        }
                        OutlinedButton(onClick = onReject, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text("رفض") }
                    }
                } else {
                    Pill(blockReason, semantic("warn").copy(alpha = 0.14f), semantic("warn"))
                }
            }
            K.OPEN, K.PARTIAL -> {
                if (user.can(Module.FUND, Action.CREATE) || user.can(Module.DEBTS, Action.CREATE)) {
                    Button(onClick = onPay, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.Payments, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("تسجيل سداد (جزئي أو كامل)")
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
private fun PaymentDialog(debt: DebtEntity, onConfirm: (Long, Long, String) -> Unit, onDismiss: () -> Unit) {
    val remaining = debt.amountMinor - debt.paidMinor
    var amountText by remember { mutableStateOf(Fmt.amount(remaining).replace(",", "")) }
    var date by remember { mutableStateOf(Fmt.todayNoon()) }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (debt.direction == K.RECEIVABLE) "تسجيل سداد من العميل" else "تسجيل سداد للمورد", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("${debt.partyName} — المتبقي ${Fmt.money(remaining, debt.currency)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                AppTextField(amountText, { amountText = it }, "مبلغ السداد (${Currency.of(debt.currency).symbol})", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(8.dp))
                DateField("تاريخ السداد", date, { date = it })
                Spacer(Modifier.height(8.dp))
                AppTextField(note, { note = it }, "ملاحظة (اختياري)")
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error ?: "", color = semantic("danger"), style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "ينشئ النظام ${if (debt.direction == K.RECEIVABLE) "سند قبض" else "سند صرف"} مرتبطاً بالدين ويُرحّل قيده عند الاعتماد.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amount = Fmt.parseMinor(amountText)
                if (amount == null || amount <= 0) { error = "أدخل مبلغاً صحيحاً"; return@TextButton }
                if (amount > remaining) { error = "المبلغ يتجاوز المتبقي من الدين"; return@TextButton }
                onConfirm(amount, date, note.trim())
                onDismiss()
            }) { Text("تسجيل السداد", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
private fun PartyDialog(onConfirm: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("CUSTOMER") }
    var phone by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة طرف جديد", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                AppTextField(name, { name = it }, "اسم الطرف")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterPill("عميل", type == "CUSTOMER", onClick = { type = "CUSTOMER" })
                    FilterPill("مورد", type == "SUPPLIER", onClick = { type = "SUPPLIER" })
                }
                Spacer(Modifier.height(8.dp))
                AppTextField(phone, { phone = it }, "رقم التواصل (اختياري)", keyboardType = KeyboardType.Phone)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) { onConfirm(name, type, phone); onDismiss() } }) { Text("إضافة", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
private fun PartyStatement(
    vm: AppViewModel,
    user: UserEntity,
    party: PartyEntity,
    parties: List<PartyEntity>,
    debts: List<DebtEntity>,
    vouchers: List<VoucherEntity>,
    settings: Map<String, String>,
    onSelectParty: (String) -> Unit,
) {
    data class StmtRow(val date: Long, val label: String, val ref: String, val amount: Long, val currency: String, val deltaBase: Long, val runningBase: Long)

    val partyDebts = debts.filter { it.partyId == party.id && (it.status == K.OPEN || it.status == K.PARTIAL || it.status == K.SETTLED) }
    val payments = vouchers.filter {
        it.partyId == party.id && it.debtId != null && (it.status == K.APPROVED || it.status == K.REVERSED) &&
            (it.reversesVoucherId != null || it.type == K.RECEIPT || it.type == K.PAYMENT)
    }
    val events = mutableListOf<Triple<Long, String, Triple<String, Long, Long>>>()
    partyDebts.forEach { d ->
        events += Triple(d.date, "استحقاق ${d.officialNo ?: ""}", Triple("استحقاق — ${d.description}", d.amountMinor, Fmt.baseFrom(d.amountMinor, d.rateMicros)))
    }
    payments.forEach { v ->
        val isReversal = v.reversesVoucherId != null
        val base = Fmt.baseFrom(v.amountMinor, v.rateMicros)
        events += Triple(v.docDate, "سداد ${v.officialNo ?: ""}", Triple((if (isReversal) "عكس سداد — " else "سداد — ") + voucherDisplayType(v), v.amountMinor, if (isReversal) base else -base))
    }
    val sorted = events.sortedBy { it.first }
    var running = 0L
    val rows = sorted.map { (date, ref, data) ->
        running += data.third
        StmtRow(date, data.first, ref, data.second, partyDebts.firstOrNull()?.currency ?: "YER", data.third, running)
    }
    val totalDebt = partyDebts.sumOf { Fmt.baseFrom(it.amountMinor, it.rateMicros) }
    val totalPaid = partyDebts.sumOf { Fmt.baseFrom(it.paidMinor, it.rateMicros) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            parties.forEach { p -> FilterPill(p.name, p.id == party.id, onClick = { onSelectParty(p.id) }) }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                SectionCard(title = "كشف حساب: ${party.name}", icon = Icons.Outlined.People, trailing = {
                    if (user.can(Module.REPORTS, Action.EXPORT)) {
                        TextButton(onClick = {
                            val table = ReportTable(
                                title = "كشف حساب طرف — ${party.name}",
                                subtitle = if (party.type == "CUSTOMER") "عميل — الذمم المدينة" else "مورد — الذمم الدائنة",
                                columns = listOf("التاريخ", "المرجع", "البيان", "المبلغ", "العملة", "الرصيد (ر.ي)"),
                                rows = rows.map { listOf(Fmt.date(it.date), it.ref, it.label, Fmt.amount(it.amount), Currency.of(it.currency).symbol, Fmt.amount(it.runningBase)) },
                                summary = listOf("إجمالي الاستحقاقات" to Fmt.money(totalDebt, "YER"), "إجمالي المسدد" to Fmt.money(totalPaid, "YER"), "الرصيد المتبقي" to Fmt.money(totalDebt - totalPaid, "YER")),
                                generatedBy = user.fullName,
                            )
                            vm.exportCustomTable(table, pdf = true)
                        }) { Text("PDF") }
                    }
                }) {
                    KeyValue("نوع الطرف", if (party.type == "CUSTOMER") "عميل (ذمة مدينة)" else "مورد (ذمة دائنة)")
                    KeyValue("إجمالي الاستحقاقات", Fmt.money(totalDebt, "YER"))
                    KeyValue("إجمالي المسدد", Fmt.money(totalPaid, "YER"), valueColor = semantic("ok"))
                    KeyValue("الرصيد المتبقي", Fmt.money(totalDebt - totalPaid, "YER"), valueColor = semantic("warn"), bold = true)
                }
            }
            if (rows.isEmpty()) {
                item { EmptyState(icon = Icons.Outlined.SwapHoriz, title = "لا توجد حركات", message = "لا توجد استحقاقات أو سدادات مسجلة لهذا الطرف.") }
            } else {
                items(rows.size) { idx ->
                    val r = rows[idx]
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("${Fmt.date(r.date)} • ${r.ref}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    (if (r.deltaBase >= 0) "+ " else "− ") + Fmt.money(r.amount, r.currency),
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                                    color = if (r.deltaBase >= 0) semantic("warn") else semantic("ok"),
                                )
                                Text("الرصيد ${Fmt.money(r.runningBase, "YER")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DebtFormScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController, id: String) {
    val debts by vm.debts.collectAsStateWithLifecycle()
    val parties by vm.parties.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val budgetLines by vm.budgetLines.collectAsStateWithLifecycle()
    val existing = if (id != "new") debts.firstOrNull { it.id == id } else null
    var direction by remember(existing?.id) { mutableStateOf(existing?.direction ?: K.RECEIVABLE) }
    var partyId by remember(existing?.id) { mutableStateOf(existing?.partyId ?: "") }
    var partyName by remember(existing?.id) { mutableStateOf(existing?.partyName ?: "") }
    var description by remember(existing?.id) { mutableStateOf(existing?.description ?: "") }
    var currency by remember(existing?.id) { mutableStateOf(Currency.of(existing?.currency ?: "YER")) }
    var amountText by remember(existing?.id) { mutableStateOf(existing?.let { Fmt.amount(it.amountMinor).replace(",", "") } ?: "") }
    var date by remember(existing?.id) { mutableStateOf(existing?.date ?: Fmt.todayNoon()) }
    var dueDate by remember(existing?.id) { mutableStateOf(existing?.dueDate ?: Fmt.addDays(Fmt.todayNoon(), 30)) }
    var counterAccountId by remember(existing?.id) { mutableStateOf(existing?.counterAccountId ?: "") }
    var budgetLineId by remember(existing?.id) { mutableStateOf(existing?.budgetLineId ?: "") }
    var newPartyName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val partyOptions = remember(parties, direction) {
        parties.filter { if (direction == K.RECEIVABLE) it.type == "CUSTOMER" else it.type == "SUPPLIER" }.map { it.id to it.name }
    }
    val counterOptions = remember(accounts, direction) {
        if (direction == K.RECEIVABLE) accounts.filter { it.type == "REVENUE" }.map { it.id to "${it.code} — ${it.nameAr}" }
        else accounts.filter { it.type == "EXPENSE" }.map { it.id to "${it.code} — ${it.nameAr}" }
    }
    val budgetOptions = remember(budgetLines) { listOf("" to "— بدون بند —") + budgetLines.filter { it.active }.map { it.id to "${it.code} — ${it.nameAr}" } }

    Column(Modifier.fillMaxSize()) {
        AppHeader(title = if (existing == null) "دين / استحقاق جديد" else "تعديل مسودة الدين", subtitle = "يُرحّل قيد الاستحقاق عند الاعتماد", onBack = { nav.popBackStack() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(title = "نوع الدين", icon = Icons.Outlined.SwapHoriz) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterPill("ذمة مدينة — عميل", direction == K.RECEIVABLE, onClick = { direction = K.RECEIVABLE; partyId = ""; partyName = ""; counterAccountId = "" })
                    FilterPill("ذمة دائنة — مورد", direction == K.PAYABLE, onClick = { direction = K.PAYABLE; partyId = ""; partyName = ""; counterAccountId = "" })
                }
                Spacer(Modifier.height(10.dp))
                DropdownField(if (direction == K.RECEIVABLE) "العميل" else "المورد", partyOptions, partyId.ifBlank { null }, onSelect = { pid ->
                    partyId = pid
                    partyName = parties.firstOrNull { it.id == pid }?.name ?: ""
                })
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(newPartyName, { newPartyName = it }, "أو أضف طرفاً جديداً", modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = {
                        if (newPartyName.isNotBlank()) {
                            vm.saveParty(newPartyName, if (direction == K.RECEIVABLE) "CUSTOMER" else "SUPPLIER", "")
                            newPartyName = ""
                        }
                    }, shape = RoundedCornerShape(12.dp)) { Text("إضافة") }
                }
                Spacer(Modifier.height(10.dp))
                AppTextField(description, { description = it }, "البيان", minLines = 2, singleLine = false)
            }
            SectionCard(title = "المبلغ والتواريخ", icon = Icons.Outlined.Payments) {
                Text("العملة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Currency.entries.forEach { c -> FilterPill(c.label, currency == c, onClick = { currency = c }) }
                }
                Spacer(Modifier.height(10.dp))
                AppTextField(amountText, { amountText = it }, "المبلغ", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(10.dp))
                DateField("تاريخ النشأة", date, { date = it })
                Spacer(Modifier.height(10.dp))
                DateField("تاريخ الاستحقاق", dueDate, { dueDate = it })
            }
            SectionCard(title = "الحساب المقابل", icon = Icons.Outlined.FactCheck) {
                DropdownField(if (direction == K.RECEIVABLE) "حساب الإيراد المقابل" else "حساب المصروف المقابل", counterOptions, counterAccountId.ifBlank { null }, onSelect = { counterAccountId = it })
                if (direction == K.PAYABLE) {
                    Spacer(Modifier.height(10.dp))
                    DropdownField("بند الموازنة", budgetOptions, budgetLineId.ifBlank { null }, onSelect = { budgetLineId = it })
                }
            }
            if (error != null) Text(error ?: "", color = semantic("danger"), style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = {
                    error = null
                    val amount = Fmt.parseMinor(amountText)
                    if (partyName.isBlank()) { error = "اختر الطرف أو أضف طرفاً جديداً"; return@Button }
                    if (description.isBlank()) { error = "أدخل بيان الدين"; return@Button }
                    if (amount == null || amount <= 0) { error = "أدخل مبلغاً صحيحاً"; return@Button }
                    if (dueDate < date) { error = "تاريخ الاستحقاق يجب أن يكون بعد تاريخ النشأة"; return@Button }
                    vm.saveDebt(existing?.id, partyId, partyName, direction, description.trim(), currency, amount, date, dueDate, counterAccountId.ifBlank { null }, budgetLineId.ifBlank { null })
                    nav.popBackStack()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Outlined.Save, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("حفظ وإرسال", fontWeight = FontWeight.Bold)
            }
            Text(
                "الاستحقاق يُرحَّل بقيد: ذمة مدينة → مدين ذمم العملاء / دائن الإيراد، وذمة دائنة → مدين المصروف / دائن ذمم الموردين. السداد يُسجَّل بسند قبض أو صرف مرتبط بالدين.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
