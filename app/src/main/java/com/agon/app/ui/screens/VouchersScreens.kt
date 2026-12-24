package com.agon.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Inventory
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.agon.app.data.AccountEntity
import com.agon.app.data.Action
import com.agon.app.data.Currency
import com.agon.app.data.Fmt
import com.agon.app.data.JournalEntryEntity
import com.agon.app.data.JournalLineEntity
import com.agon.app.data.K
import com.agon.app.data.Module
import com.agon.app.data.UserEntity
import com.agon.app.data.VoucherEntity
import com.agon.app.data.can
import com.agon.app.data.moduleFor
import com.agon.app.data.rateMicrosOf
import com.agon.app.data.voucherDisplayType
import com.agon.app.ui.components.AppHeader
import com.agon.app.ui.components.AppTextField
import com.agon.app.ui.components.ConfirmDialog
import com.agon.app.ui.components.CurrencyBadge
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
import kotlin.math.roundToLong
import com.agon.app.ui.components.NoPermission

fun typeIcon(type: String): ImageVector = when (type) {
    K.RECEIPT -> Icons.Outlined.ReceiptLong
    K.PAYMENT -> Icons.Outlined.Payments
    K.EXCHANGE -> Icons.Outlined.CurrencyExchange
    K.ADJUSTMENT -> Icons.Outlined.Inventory
    K.SETTLEMENT -> Icons.Outlined.FactCheck
    else -> Icons.Outlined.ReceiptLong
}

@Composable
fun VouchersScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController, initialTab: String) {
    if (!user.can(Module.FUND, Action.VIEW)) {
        Column(Modifier.fillMaxSize()) { AppHeader(title = "السندات"); NoPermission() }
        return
    }
    val vouchers by vm.vouchers.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val lines by vm.lines.collectAsStateWithLifecycle()
    val custodies by vm.custodies.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var tab by remember(initialTab) { mutableStateOf(when (initialTab) { "payment" -> 1; "exchange" -> 2; else -> 0 }) }
    val types = listOf(K.RECEIPT, K.PAYMENT, K.EXCHANGE)
    val type = types[tab]
    var selectedId by remember { mutableStateOf<String?>(null) }
    val visible = vouchers.filter { (it.status != K.LOCAL_DRAFT && it.status != K.SYNC_FAILED) || it.createdBy == user.id }
    val list = visible.filter { it.type == type }.sortedByDescending { it.createdAt }
    val selected = selectedId?.let { id -> vouchers.firstOrNull { it.id == id } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AppHeader(
                title = "السندات",
                subtitle = "قبض وصرف ومصارفة — كل حركة مرتبطة بقيد محاسبي",
                actions = {
                    if (user.can(Module.FUND, Action.CREATE)) {
                        TextButton(onClick = { nav.navigate("voucher_form/$type/new") }) {
                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("جديد")
                        }
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            SegmentedTabsLocal(listOf("سند قبض", "سند صرف", "مصارفة"), tab) { tab = it }
            Spacer(Modifier.height(6.dp))
            if (list.isEmpty()) {
                EmptyState(
                    icon = typeIcon(type),
                    title = "لا توجد مستندات",
                    message = "أنشئ ${when (type) { K.RECEIPT -> "سند قبض"; K.PAYMENT -> "سند صرف"; else -> "سند مصارفة" }} جديداً — يُحفظ محلياً ويُزامن تلقائياً عند توفر الإنترنت.",
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(list, key = { it.id }) { v ->
                        VoucherCard(v) { selectedId = v.id }
                    }
                }
            }
        }
        if (user.can(Module.FUND, Action.CREATE)) {
            FloatingActionButton(
                onClick = { nav.navigate("voucher_form/$type/new") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Outlined.Add, contentDescription = "سند جديد") }
        }
    }

    if (selected != null) {
        VoucherDetailSheet(
            vm = vm, user = user, voucher = selected,
            entry = entries.firstOrNull { it.id == selected.entryId },
            lines = lines.filter { it.entryId == selected.entryId },
            settings = settings,
            onDismiss = { selectedId = null },
            onEdit = { nav.navigate("voucher_form/${selected.type}/${selected.id}"); selectedId = null },
            onReverse = { nav.navigate("report/ACCOUNT_STATEMENT") },
        )
    }
}

@Composable
fun SegmentedTabsLocal(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    com.agon.app.ui.components.SegmentedTabs(tabs, selected, onSelect)
}

@Composable
fun VoucherCard(v: VoucherEntity, onClick: () -> Unit) {
    val c = currencyColor(v.currency)
    val basePositive = v.type == K.RECEIPT || (v.type == K.SETTLEMENT && v.returnedMinor > 0L && v.overrunMinor == 0L) || (v.type == K.ADJUSTMENT && v.cashDeltaMinor > 0L)
    val positive = if (v.reversesVoucherId != null) !basePositive else basePositive
    SectionCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(c.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) { Icon(typeIcon(v.type), null, tint = c, modifier = Modifier.size(22.dp)) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${voucherDisplayType(v)} ${v.officialNo ?: v.clientRef}",
                    style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${Fmt.date(v.docDate)} — ${v.description.ifBlank { v.partyName.ifBlank { v.beneficiary.ifBlank { "—" } } }}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    (if (positive) "+ " else "− ") + Fmt.money(v.amountMinor, v.currency),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                    color = if (positive) semantic("ok") else semantic("danger"),
                )
                Spacer(Modifier.height(3.dp))
                StatusBadge(v.status)
            }
        }
        if (v.selfApproved || v.status == K.SYNC_FAILED || v.reversesVoucherId != null || v.reversedByVoucherId != null) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (v.selfApproved) Pill("اعتماد ذاتي", semantic("gold").copy(alpha = 0.16f), semantic("gold"))
                if (v.reversesVoucherId != null) Pill("قيد عكسي", semantic("warn").copy(alpha = 0.16f), semantic("warn"))
                if (v.reversedByVoucherId != null) Pill("تم عكسه", semantic("danger").copy(alpha = 0.16f), semantic("danger"))
            }
        }
        if (v.status == K.SYNC_FAILED && !v.syncError.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(v.syncError ?: "", style = MaterialTheme.typography.labelSmall, color = semantic("danger"))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoucherDetailSheet(
    vm: AppViewModel,
    user: UserEntity,
    voucher: VoucherEntity,
    entry: JournalEntryEntity?,
    lines: List<JournalLineEntity>,
    settings: Map<String, String>,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onReverse: () -> Unit,
) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val budgetLines by vm.budgetLines.collectAsStateWithLifecycle()
    val custodies by vm.custodies.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showReject by remember { mutableStateOf(false) }
    var showReverse by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    val module = moduleFor(voucher.type)
    val preventSelf = settings[K.SETTING_PREVENT_SELF] == "true"
    val custody = custodies.firstOrNull { it.id == voucher.custodyId }
    val amountForApproval = vm.repo.voucherApprovalAmount(voucher, custody)
    val blockReason = vm.repo.approvalBlockReason(user, module, voucher.currency, amountForApproval, voucher.createdBy, preventSelf)
    val isDraft = voucher.status == K.LOCAL_DRAFT || voucher.status == K.SYNC_FAILED
    val canEditDraft = isDraft && (voucher.createdBy == user.id || user.can(module, Action.EDIT_DRAFT))
    val counter = accounts.firstOrNull { it.id == voucher.counterAccountId }
    val budget = budgetLines.firstOrNull { it.id == voucher.budgetLineId }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(currencyColor(voucher.currency).copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(typeIcon(voucher.type), null, tint = currencyColor(voucher.currency), modifier = Modifier.size(24.dp)) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${voucherDisplayType(voucher)} ${voucher.officialNo ?: voucher.clientRef}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (voucher.officialNo != null) "رقم رسمي صادر من الخدمة السحابية" else "مسودة محلية — لم تُرقّم بعد",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusBadge(voucher.status)
            }
            Spacer(Modifier.height(14.dp))
            Text(Fmt.money(voucher.amountMinor, voucher.currency), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = currencyColor(voucher.currency))
            if (voucher.currency != "YER") {
                Text(
                    "ما يعادل ${Fmt.money(voucher.baseAmountMinor, "YER")} بسعر صرف ${Fmt.rate(voucher.rateMicros)}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(Modifier.height(8.dp))
            KeyValue("التاريخ", Fmt.date(voucher.docDate))
            KeyValue("العملة", Currency.of(voucher.currency).label)
            if (voucher.type == K.EXCHANGE && voucher.targetCurrency != null) {
                KeyValue("العملة المستلمة", Currency.of(voucher.targetCurrency).label)
                KeyValue("المبلغ المستلم", Fmt.money(voucher.targetAmountMinor, voucher.targetCurrency))
                KeyValue("سعر صرف العملة المستلمة", Fmt.rate(voucher.targetRateMicros))
            }
            if (voucher.partyName.isNotBlank()) KeyValue("الطرف", voucher.partyName)
            if (voucher.beneficiary.isNotBlank()) KeyValue(if (voucher.type == K.RECEIPT) "الدافع" else "المستفيد", voucher.beneficiary)
            if (counter != null) KeyValue("الحساب المقابل", "${counter.code} ${counter.nameAr}")
            if (budget != null) KeyValue("بند الموازنة", "${budget.code} ${budget.nameAr}")
            if (voucher.description.isNotBlank()) KeyValue("البيان", voucher.description)
            KeyValue("المنشئ", voucher.createdByName)
            KeyValue("تاريخ الإنشاء", Fmt.dateTime(voucher.createdAt))
            if (voucher.approvedByName != null) KeyValue(if (voucher.selfApproved) "المعتمد (ذاتياً)" else "المعتمد", voucher.approvedByName ?: "")
            if (voucher.approvedAt != null) KeyValue("تاريخ الاعتماد", Fmt.dateTime(voucher.approvedAt ?: 0L))
            if (entry != null) KeyValue("القيد المحاسبي", entry.entryNo)
            if (voucher.rejectedReason != null) KeyValue("سبب الرفض", voucher.rejectedReason ?: "", semantic("danger"))
            if (voucher.syncError != null) KeyValue("خطأ المزامنة", voucher.syncError ?: "", semantic("danger"))
            if (voucher.selfApproved) {
                Spacer(Modifier.height(8.dp))
                Pill("سند معتمد ذاتياً — يظهر في تقرير المراجع", semantic("gold").copy(alpha = 0.16f), semantic("gold"))
            }
            if (voucher.reversesVoucherId != null) {
                Spacer(Modifier.height(8.dp))
                Pill("قيد عكسي لتصحيح سند معتمد — لا حذف ولا تعديل بعد الاعتماد", semantic("warn").copy(alpha = 0.16f), semantic("warn"))
            }
            if (lines.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("سطور القيد المحاسبي", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                lines.forEach { l ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text("${l.accountCode} ${l.accountName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            if (l.memo.isNotBlank()) Text(l.memo, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            if (l.debitMinor > 0) Text("مدين ${Fmt.amount(l.debitMinor)}", style = MaterialTheme.typography.labelMedium, color = semantic("ok"))
                            if (l.creditMinor > 0) Text("دائن ${Fmt.amount(l.creditMinor)}", style = MaterialTheme.typography.labelMedium, color = semantic("danger"))
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            if (isDraft && canEditDraft) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onEdit, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("تعديل المسودة")
                    }
                    OutlinedButton(onClick = { showDelete = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.Delete, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("حذف")
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { vm.syncNow("يدوي") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("إعادة المزامنة الآن")
                }
            }
            if (voucher.status == K.PENDING_APPROVAL) {
                if (blockReason == null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.approveVoucher(voucher.id); onDismiss() }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Outlined.FactCheck, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("اعتماد")
                        }
                        OutlinedButton(onClick = { showReject = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text("رفض") }
                    }
                } else {
                    Pill(blockReason, semantic("warn").copy(alpha = 0.14f), semantic("warn"))
                    Spacer(Modifier.height(6.dp))
                    Text("يمكن لمعتمد أعلى بسقف كافٍ اعتماد هذا المستند.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (voucher.status == K.APPROVED && voucher.type != K.SETTLEMENT && voucher.reversesVoucherId == null && voucher.reversedByVoucherId == null && user.can(module, Action.REVERSE)) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { showReverse = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Outlined.Replay, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("عكس القيد (تصحيح)")
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (showReject) {
        ReasonDialog(
            title = "رفض المستند", label = "سبب الرفض", confirmText = "رفض", danger = true,
            onConfirm = { vm.rejectVoucher(voucher.id, it); onDismiss() }, onDismiss = { showReject = false },
        )
    }
    if (showReverse) {
        ReasonDialog(
            title = "عكس القيد", label = "سبب التصحيح", confirmText = "إنشاء القيد العكسي",
            onConfirm = { vm.reverseVoucher(voucher.id, it); onDismiss() }, onDismiss = { showReverse = false },
        )
    }
    if (showDelete) {
        ConfirmDialog(
            title = "حذف المسودة", message = "سيتم حذف المسودة المحلية نهائياً. لا يمكن حذف المستندات بعد إرسالها للمزامنة.", confirmText = "حذف", danger = true,
            onConfirm = { vm.deleteDraftVoucher(voucher.id); onDismiss() }, onDismiss = { showDelete = false },
        )
    }
}

@Composable
fun VoucherFormScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController, type: String, id: String) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val budgetLines by vm.budgetLines.collectAsStateWithLifecycle()
    val parties by vm.parties.collectAsStateWithLifecycle()
    val cash by vm.cashBalances.collectAsStateWithLifecycle()
    val vouchers by vm.vouchers.collectAsStateWithLifecycle()
    val existing = if (id != "new") vouchers.firstOrNull { it.id == id } else null

    val title = when (type) { K.RECEIPT -> "سند قبض"; K.PAYMENT -> "سند صرف"; K.EXCHANGE -> "مصارفة"; else -> "سند" }
    var date by remember(existing?.id) { mutableStateOf(existing?.docDate ?: Fmt.todayNoon()) }
    var currency by remember(existing?.id) { mutableStateOf(Currency.of(existing?.currency ?: "YER")) }
    var amountText by remember(existing?.id) { mutableStateOf(existing?.let { Fmt.amount(it.amountMinor).replace(",", "") } ?: "") }
    var rateText by remember(existing?.id) { mutableStateOf(existing?.let { Fmt.rate(it.rateMicros) } ?: Fmt.rate(rateMicrosOf(currency.code, settings))) }
    var targetCurrency by remember(existing?.id) { mutableStateOf(Currency.of(existing?.targetCurrency ?: "USD").let { if (it == currency) Currency.entries.first { c -> c != currency } else it }) }
    var targetAmountText by remember(existing?.id) { mutableStateOf(existing?.takeIf { it.type == K.EXCHANGE }?.let { Fmt.amount(it.targetAmountMinor).replace(",", "") } ?: "") }
    var targetRateText by remember(existing?.id) { mutableStateOf(existing?.takeIf { it.type == K.EXCHANGE }?.let { Fmt.rate(it.targetRateMicros) } ?: Fmt.rate(rateMicrosOf(targetCurrency.code, settings))) }
    var counterAccountId by remember(existing?.id) { mutableStateOf(existing?.counterAccountId ?: "") }
    var budgetLineId by remember(existing?.id) { mutableStateOf(existing?.budgetLineId ?: "") }
    var partyId by remember(existing?.id) { mutableStateOf(existing?.partyId ?: "") }
    var partyName by remember(existing?.id) { mutableStateOf(existing?.partyName ?: "") }
    var beneficiary by remember(existing?.id) { mutableStateOf(existing?.beneficiary ?: "") }
    var description by remember(existing?.id) { mutableStateOf(existing?.description ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    val balance = cash.firstOrNull { it.currency == currency.code }?.balanceMinor ?: 0L
    val counterOptions = remember(accounts, type) {
        val list = when (type) {
            K.RECEIPT -> accounts.filter { it.type == "REVENUE" || it.id == K.ACC_AR }
            else -> accounts.filter { it.type == "EXPENSE" || it.id == K.ACC_AP || it.id == K.ACC_CUSTODY }
        }
        list.map { it.id to "${it.code} — ${it.nameAr}" }
    }
    val budgetOptions = remember(budgetLines) { listOf("" to "— بدون بند —") + budgetLines.filter { it.active }.map { it.id to "${it.code} — ${it.nameAr}" } }
    val partyOptions = remember(parties) { listOf("" to "— بدون طرف —") + parties.map { it.id to "${it.name} (${if (it.type == "CUSTOMER") "عميل" else "مورد"})" } }

    fun recomputeTarget() {
        val amt = Fmt.parseMinor(amountText) ?: return
        val fr = Fmt.parseRate(rateText) ?: return
        val tr = Fmt.parseRate(targetRateText) ?: return
        if (fr <= 0 || tr <= 0) return
        val baseYer = Fmt.baseFrom(amt, fr)
        val target = (baseYer.toDouble() * 1_000_000.0 / tr).roundToLong()
        targetAmountText = Fmt.amount(target).replace(",", "")
    }

    Column(Modifier.fillMaxSize()) {
        AppHeader(title = if (existing == null) "$title — جديد" else "تعديل مسودة $title", subtitle = "الحفظ بلا إنترنت يحفظ المستند كمسودة محلية بمعرف فريد", onBack = { nav.popBackStack() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(title = "بيانات المستند", icon = typeIcon(type)) {
                DateField("التاريخ", date, { date = it })
                Spacer(Modifier.height(10.dp))
                Text("العملة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Currency.entries.forEach { c ->
                        FilterPill(c.label, currency == c, onClick = {
                            currency = c
                            rateText = Fmt.rate(rateMicrosOf(c.code, settings))
                            if (type == K.EXCHANGE) {
                                if (targetCurrency == c) targetCurrency = Currency.entries.first { it != c }
                                targetRateText = Fmt.rate(rateMicrosOf(targetCurrency.code, settings))
                                recomputeTarget()
                            }
                        })
                    }
                }
                Spacer(Modifier.height(10.dp))
                AppTextField(amountText, { amountText = it; if (type == K.EXCHANGE) recomputeTarget() }, "المبلغ", keyboardType = KeyboardType.Decimal, supportingText = "المتاح في ${currency.label}: ${Fmt.money(balance, currency.code)}")
                if (currency != Currency.YER) {
                    Spacer(Modifier.height(10.dp))
                    AppTextField(rateText, { rateText = it; if (type == K.EXCHANGE) recomputeTarget() }, "سعر الصرف (ريال يمني لكل 1 ${currency.symbol})", keyboardType = KeyboardType.Decimal, supportingText = "يُحفظ سعر الصرف مع العملية")
                }
                if (type == K.EXCHANGE) {
                    Spacer(Modifier.height(12.dp))
                    Text("العملة المستلمة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Currency.entries.filter { it != currency }.forEach { c ->
                            FilterPill(c.label, targetCurrency == c, onClick = {
                                targetCurrency = c
                                targetRateText = Fmt.rate(rateMicrosOf(c.code, settings))
                                recomputeTarget()
                            })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    AppTextField(targetAmountText, { targetAmountText = it }, "المبلغ المستلم بعملة ${targetCurrency.label}", keyboardType = KeyboardType.Decimal)
                    if (targetCurrency != Currency.YER) {
                        Spacer(Modifier.height(10.dp))
                        AppTextField(targetRateText, { targetRateText = it; recomputeTarget() }, "سعر صرف العملة المستلمة", keyboardType = KeyboardType.Decimal)
                    }
                }
            }

            SectionCard(title = "التصنيف المحاسبي", icon = Icons.Outlined.FactCheck) {
                if (type == K.RECEIPT) {
                    AppTextField(beneficiary, { beneficiary = it }, "اسم الدافع / الجهة", leadingIcon = Icons.Outlined.Person)
                    Spacer(Modifier.height(10.dp))
                    DropdownField("الطرف (اختياري)", partyOptions, partyId.ifBlank { null }, onSelect = { pid ->
                        partyId = pid
                        partyName = parties.firstOrNull { it.id == pid }?.name ?: ""
                        if (pid.isNotBlank()) beneficiary = partyName
                    })
                    Spacer(Modifier.height(10.dp))
                    DropdownField("الحساب المقابل (إيراد / ذمم عملاء)", counterOptions, counterAccountId.ifBlank { null }, onSelect = { counterAccountId = it })
                    Spacer(Modifier.height(10.dp))
                    DropdownField("بند الموازنة (اختياري)", budgetOptions, budgetLineId.ifBlank { null }, onSelect = { budgetLineId = it })
                } else {
                    AppTextField(beneficiary, { beneficiary = it }, "اسم المستفيد / الجهة", leadingIcon = Icons.Outlined.Person)
                    Spacer(Modifier.height(10.dp))
                    DropdownField("حساب المصروف / الالتزام", counterOptions, counterAccountId.ifBlank { null }, onSelect = { counterAccountId = it })
                    Spacer(Modifier.height(10.dp))
                    DropdownField("بند الموازنة", budgetOptions, budgetLineId.ifBlank { null }, onSelect = { budgetLineId = it })
                    Spacer(Modifier.height(10.dp))
                    DropdownField("الطرف (اختياري)", partyOptions, partyId.ifBlank { null }, onSelect = { pid ->
                        partyId = pid
                        partyName = parties.firstOrNull { it.id == pid }?.name ?: ""
                    })
                }
                Spacer(Modifier.height(10.dp))
                AppTextField(description, { description = it }, "البيان", minLines = 2, singleLine = false)
            }

            if (error != null) {
                Text(error ?: "", color = semantic("danger"), style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = {
                    error = null
                    val amount = Fmt.parseMinor(amountText)
                    if (amount == null || amount <= 0) { error = "أدخل مبلغاً صحيحاً أكبر من صفر"; return@Button }
                    val rate = if (currency == Currency.YER) 1_000_000L else Fmt.parseRate(rateText)
                    if (rate == null || rate <= 0) { error = "أدخل سعر صرف صحيحاً"; return@Button }
                    when (type) {
                        K.RECEIPT -> {
                            if (counterAccountId.isBlank()) { error = "اختر الحساب المقابل"; return@Button }
                            vm.saveReceipt(existing?.id, date, currency, amount, rate, partyId.ifBlank { null }, partyName, counterAccountId, budgetLineId.ifBlank { null }, description.trim(), beneficiary.trim())
                        }
                        K.PAYMENT -> {
                            if (counterAccountId.isBlank()) { error = "اختر حساب المصروف"; return@Button }
                            if (amount > balance) { error = "المبلغ يتجاوز رصيد ${currency.label} المتاح (${Fmt.money(balance, currency.code)})"; return@Button }
                            vm.savePayment(existing?.id, date, currency, amount, rate, partyId.ifBlank { null }, partyName, counterAccountId, budgetLineId.ifBlank { null }, description.trim(), beneficiary.trim())
                        }
                        K.EXCHANGE -> {
                            if (targetCurrency == currency) { error = "اختر عملتين مختلفتين"; return@Button }
                            val toAmount = Fmt.parseMinor(targetAmountText)
                            if (toAmount == null || toAmount <= 0) { error = "أدخل المبلغ المستلم"; return@Button }
                            val toRate = if (targetCurrency == Currency.YER) 1_000_000L else Fmt.parseRate(targetRateText)
                            if (toRate == null || toRate <= 0) { error = "أدخل سعر صرف العملة المستلمة"; return@Button }
                            if (amount > balance) { error = "المبلغ يتجاوز رصيد ${currency.label} المتاح (${Fmt.money(balance, currency.code)})"; return@Button }
                            vm.saveExchange(existing?.id, date, currency, amount, rate, targetCurrency, toAmount, toRate, description.trim())
                        }
                    }
                    nav.popBackStack()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Outlined.Save, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (vm.isOnline.value) "حفظ وإرسال للمزامنة" else "حفظ كمسودة محلية (بلا إنترنت)", fontWeight = FontWeight.Bold)
            }
            Text(
                "لا يمكن تعديل أو حذف المستند بعد إرساله للمزامنة — التصحيح يكون بقيد عكسي بعد الاعتماد. يصدر الترقيم الرسمي المتسلسل من الخدمة السحابية عند المزامنة.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
