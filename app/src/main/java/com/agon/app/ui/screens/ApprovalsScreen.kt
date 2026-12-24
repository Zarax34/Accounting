package com.agon.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.agon.app.data.Action
import com.agon.app.data.AppJson
import com.agon.app.data.CashCountEntity
import com.agon.app.data.CustodyEntity
import com.agon.app.data.DebtEntity
import com.agon.app.data.Fmt
import com.agon.app.data.K
import com.agon.app.data.Module
import com.agon.app.data.UserEntity
import com.agon.app.data.VoucherEntity
import com.agon.app.data.can
import com.agon.app.data.moduleFor
import com.agon.app.data.rateMicrosOf
import com.agon.app.data.voucherDisplayType
import com.agon.app.ui.components.AppHeader
import com.agon.app.ui.components.EmptyState
import com.agon.app.ui.components.Pill
import com.agon.app.ui.components.ReasonDialog
import com.agon.app.ui.components.SectionCard
import com.agon.app.ui.components.SegmentedTabs
import com.agon.app.ui.components.StatusBadge
import com.agon.app.ui.components.semantic
import com.agon.app.viewmodel.AppViewModel
import kotlin.math.abs

data class ApprovalItem(
    val id: String,
    val kind: String, // VOUCHER / CUSTODY / DEBT / COUNT
    val title: String,
    val officialNo: String?,
    val amountMinor: Long,
    val currency: String,
    val requester: String,
    val requesterId: String,
    val date: Long,
    val description: String,
    val status: String,
    val selfApproved: Boolean,
    val module: Module,
    val syncError: String?,
    val limitAmountMinor: Long,
    val limitCurrency: String,
)

fun buildApprovalItems(
    vouchers: List<VoucherEntity>,
    custodies: List<CustodyEntity>,
    debts: List<DebtEntity>,
    counts: List<CashCountEntity>,
    settings: Map<String, String>,
): List<ApprovalItem> {
    val out = mutableListOf<ApprovalItem>()
    vouchers.forEach { v ->
        val custody = custodies.firstOrNull { it.id == v.custodyId }
        out += ApprovalItem(
            id = v.id, kind = "VOUCHER", title = voucherDisplayType(v), officialNo = v.officialNo,
            amountMinor = v.amountMinor, currency = v.currency, requester = v.createdByName, requesterId = v.createdBy,
            date = v.docDate, description = v.description.ifBlank { v.partyName.ifBlank { v.beneficiary } },
            status = v.status, selfApproved = v.selfApproved, module = moduleFor(v.type), syncError = v.syncError,
            limitAmountMinor = if (v.type == K.SETTLEMENT) (custody?.amountMinor ?: v.amountMinor) else v.amountMinor,
            limitCurrency = v.currency,
        )
    }
    custodies.forEach { c ->
        out += ApprovalItem(
            id = c.id, kind = "CUSTODY", title = "طلب عهدة", officialNo = c.officialNo, amountMinor = c.amountMinor,
            currency = c.currency, requester = c.requestedByName, requesterId = c.requestedBy, date = c.createdAt,
            description = "${c.beneficiaryName} — ${c.purpose}", status = c.status, selfApproved = c.selfApproved,
            module = Module.CUSTODY, syncError = c.syncError, limitAmountMinor = c.amountMinor, limitCurrency = c.currency,
        )
    }
    debts.forEach { d ->
        out += ApprovalItem(
            id = d.id, kind = "DEBT", title = if (d.direction == K.RECEIVABLE) "استحقاق دين (عميل)" else "استحقاق دين (مورد)",
            officialNo = d.officialNo, amountMinor = d.amountMinor, currency = d.currency, requester = d.createdByName,
            requesterId = d.createdBy, date = d.date, description = "${d.partyName} — ${d.description}", status = d.status,
            selfApproved = d.selfApproved, module = Module.DEBTS, syncError = d.syncError,
            limitAmountMinor = d.amountMinor, limitCurrency = d.currency,
        )
    }
    counts.forEach { c ->
        val lines = AppJson.cashCountLinesFromJson(c.linesJson)
        val totalAbsBase = lines.sumOf { Fmt.baseFrom(abs(it.countedMinor - it.systemMinor), rateMicrosOf(it.currency, settings)) }
        out += ApprovalItem(
            id = c.id, kind = "COUNT", title = "محضر جرد وإقفال يومي", officialNo = c.officialNo,
            amountMinor = totalAbsBase, currency = "YER", requester = c.createdByName, requesterId = c.createdBy,
            date = c.countDate, description = "جرد الصندوق بتاريخ ${Fmt.date(c.countDate)}" + if (c.notes.isNotBlank()) " — ${c.notes}" else "",
            status = c.status, selfApproved = c.selfApproved, module = Module.FUND, syncError = c.syncError,
            limitAmountMinor = totalAbsBase, limitCurrency = "YER",
        )
    }
    return out
}

@Composable
fun ApprovalsScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController) {
    val vouchers by vm.vouchers.collectAsStateWithLifecycle()
    val custodies by vm.custodies.collectAsStateWithLifecycle()
    val debts by vm.debts.collectAsStateWithLifecycle()
    val counts by vm.cashCounts.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val isOnline by vm.isOnline.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(0) }
    var rejectItem by remember { mutableStateOf<ApprovalItem?>(null) }

    val visible = buildApprovalItems(vouchers, custodies, debts, counts, settings).filter {
        (it.status != K.LOCAL_DRAFT && it.status != K.SYNC_FAILED) || it.requesterId == user.id
    }
    val pending = visible.filter { it.status == K.PENDING_APPROVAL }.sortedByDescending { it.date }
    val drafts = visible.filter { it.status == K.LOCAL_DRAFT || it.status == K.SYNC_FAILED }.sortedByDescending { it.date }
    val selfApproved = visible.filter { it.selfApproved }.sortedByDescending { it.date }
    val preventSelf = settings[K.SETTING_PREVENT_SELF] == "true"
    val list = when (tab) { 0 -> pending; 1 -> drafts; else -> selfApproved }

    Column(Modifier.fillMaxSize()) {
        AppHeader(
            title = "طلبات الاعتماد",
            subtitle = if (isOnline) "الاعتماد يُفرض على الخادم حسب السقف والصلاحيات" else "غير متصل — الاعتماد يتطلب اتصالاً بالخدمة السحابية",
            actions = {
                if (tab == 1) {
                    OutlinedButton(onClick = { vm.syncNow("يدوي") }, enabled = !syncing, shape = RoundedCornerShape(50.dp)) {
                        Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("مزامنة")
                    }
                }
            },
        )
        Spacer(Modifier.height(10.dp))
        SegmentedTabs(listOf("بانتظار الاعتماد (${pending.size})", "بانتظار المزامنة (${drafts.size})", "معتمد ذاتياً (${selfApproved.size})"), tab, onSelect = { tab = it })
        Spacer(Modifier.height(6.dp))
        if (list.isEmpty()) {
            EmptyState(
                icon = when (tab) { 0 -> Icons.Outlined.FactCheck; 1 -> Icons.Outlined.Schedule; else -> Icons.Outlined.Assessment },
                title = when (tab) { 0 -> "لا توجد طلبات اعتماد"; 1 -> "لا توجد مستندات بانتظار المزامنة"; else -> "لا توجد اعتمادات ذاتية" },
                message = when (tab) {
                    0 -> "كل المستندات المُرحّلة معتمدة. المستندات التي تتجاوز سقف منشئها تظهر هنا للمعتمد الأعلى."
                    1 -> "المستندات المحفوظة بلا إنترنت تظهر هنا كمسودات محلية ولا يراها الآخرون قبل المزامنة."
                    else -> "السندات المعتمدة ذاتياً تظهر هنا وتُدرج في تقرير المراجع."
                },
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (tab == 2) {
                    item {
                        SectionCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("الاعتماد الذاتي مسموح حالياً ويُعلَّم السند ويظهر في تقرير المراجع.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                if (user.can(Module.REPORTS, Action.VIEW)) {
                                    OutlinedButton(onClick = { nav.navigate("report/SELF_APPROVED") }, shape = RoundedCornerShape(50.dp)) { Text("التقرير") }
                                }
                            }
                        }
                    }
                }
                items(list, key = { it.kind + it.id }) { item ->
                    ApprovalCard(
                        item = item, tab = tab, user = user, preventSelf = preventSelf, isOnline = isOnline,
                        blockReason = vm.repo.approvalBlockReason(user, item.module, item.limitCurrency, item.limitAmountMinor, item.requesterId, preventSelf),
                        onApprove = {
                            when (item.kind) {
                                "VOUCHER" -> vm.approveVoucher(item.id)
                                "CUSTODY" -> vm.approveCustody(item.id)
                                "DEBT" -> vm.approveDebt(item.id)
                                "COUNT" -> vm.approveCashCount(item.id)
                            }
                        },
                        onReject = { rejectItem = item },
                        onSync = { vm.syncNow("يدوي") },
                    )
                }
            }
        }
    }

    val r = rejectItem
    if (r != null) {
        ReasonDialog(
            title = "رفض ${r.title}", label = "سبب الرفض", confirmText = "رفض", danger = true,
            onConfirm = { reason ->
                when (r.kind) {
                    "VOUCHER" -> vm.rejectVoucher(r.id, reason)
                    "CUSTODY" -> vm.rejectCustody(r.id, reason)
                    "DEBT" -> vm.rejectDebt(r.id, reason)
                    "COUNT" -> vm.rejectCashCount(r.id, reason)
                }
            },
            onDismiss = { rejectItem = null },
        )
    }
}

@Composable
private fun ApprovalCard(
    item: ApprovalItem,
    tab: Int,
    user: UserEntity,
    preventSelf: Boolean,
    isOnline: Boolean,
    blockReason: String?,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onSync: () -> Unit,
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center,
            ) { Icon(if (item.kind == "COUNT") Icons.Outlined.Schedule else typeIcon(if (item.kind == "VOUCHER") item.titleToType() else K.PAYMENT), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("${item.title} ${item.officialNo ?: ""}".trim(), style = MaterialTheme.typography.titleSmall)
                Text("${item.requester} • ${Fmt.date(item.date)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            StatusBadge(item.status)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (item.kind == "COUNT") "إجمالي فروق الجرد: ${Fmt.money(item.amountMinor, item.currency)}" else Fmt.money(item.amountMinor, item.currency),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
        )
        if (item.description.isNotBlank()) {
            Text(item.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (item.selfApproved) {
            Spacer(Modifier.height(6.dp))
            Pill("معتمد ذاتياً — مُدرج في تقرير المراجع", semantic("gold").copy(alpha = 0.16f), semantic("gold"))
        }
        if (item.syncError != null) {
            Spacer(Modifier.height(6.dp))
            Text("سبب الفشل: ${item.syncError}", style = MaterialTheme.typography.labelSmall, color = semantic("danger"))
        }
        if (tab == 0) {
            Spacer(Modifier.height(10.dp))
            if (blockReason == null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onApprove, enabled = isOnline, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.FactCheck, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("اعتماد")
                    }
                    OutlinedButton(onClick = onReject, enabled = isOnline, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text("رفض") }
                }
            } else {
                Pill(blockReason, semantic("warn").copy(alpha = 0.14f), semantic("warn"))
            }
            if (!isOnline) {
                Spacer(Modifier.height(6.dp))
                Text("يتطلب الاعتماد اتصالاً بالخدمة السحابية — سيُطبَّق الاعتماد والترقيم عند المزامنة.", style = MaterialTheme.typography.labelSmall, color = semantic("warn"))
            }
        }
        if (tab == 1) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onSync, enabled = isOnline, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("مزامنة الآن")
            }
        }
    }
}

private fun ApprovalItem.titleToType(): String = when {
    title.contains("قبض") -> K.RECEIPT
    title.contains("مصارفة") -> K.EXCHANGE
    title.contains("تسوية عهدة") -> K.SETTLEMENT
    title.contains("قيد يدوي") -> K.MANUAL
    title.contains("جرد") -> K.ADJUSTMENT
    title.contains("عكس") -> K.REVERSAL
    else -> K.PAYMENT
}
