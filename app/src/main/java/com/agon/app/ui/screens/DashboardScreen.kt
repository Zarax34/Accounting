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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Inventory
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.agon.app.data.Currency
import com.agon.app.data.Fmt
import com.agon.app.data.K
import com.agon.app.data.UserEntity
import com.agon.app.data.can
import com.agon.app.data.effectsOf
import com.agon.app.data.rateMicrosOf
import com.agon.app.data.voucherDisplayType
import com.agon.app.ui.components.AppHeader
import com.agon.app.ui.components.CashFlowChart
import com.agon.app.ui.components.CurrencyBadge
import com.agon.app.ui.components.SectionCard
import com.agon.app.ui.components.StatusBadge
import com.agon.app.ui.components.SyncChip
import com.agon.app.ui.components.currencyColor
import com.agon.app.ui.components.semantic
import com.agon.app.ui.theme.Brass500
import com.agon.app.ui.theme.Teal700
import com.agon.app.ui.theme.Teal800
import com.agon.app.ui.theme.Teal900
import com.agon.app.viewmodel.AppViewModel
import kotlin.math.abs

@Composable
fun DashboardScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController) {
    val vouchers by vm.vouchers.collectAsStateWithLifecycle()
    val custodies by vm.custodies.collectAsStateWithLifecycle()
    val debts by vm.debts.collectAsStateWithLifecycle()
    val cash by vm.cashBalances.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val isOnline by vm.isOnline.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val roles by vm.roles.collectAsStateWithLifecycle()
    val counts by vm.cashCounts.collectAsStateWithLifecycle()
    val roleName = roles.firstOrNull { it.id == user.roleId }?.nameAr ?: ""
    val lastSync = settings[K.SETTING_LAST_SYNC]?.toLongOrNull() ?: 0L
    val now = System.currentTimeMillis()

    val visibleVouchers = vouchers.filter { (it.status != K.LOCAL_DRAFT && it.status != K.SYNC_FAILED) || it.createdBy == user.id }
    val visibleCustodies = custodies.filter { (it.status != K.LOCAL_DRAFT && it.status != K.SYNC_FAILED) || it.requestedBy == user.id }
    val visibleDebts = debts.filter { (it.status != K.LOCAL_DRAFT && it.status != K.SYNC_FAILED) || it.createdBy == user.id }
    val visibleCounts = counts.filter { (it.status != K.LOCAL_DRAFT && it.status != K.SYNC_FAILED) || it.createdBy == user.id }

    val pendingApprovals = visibleVouchers.count { it.status == K.PENDING_APPROVAL } + visibleCustodies.count { it.status == K.PENDING_APPROVAL } +
        visibleDebts.count { it.status == K.PENDING_APPROVAL } + visibleCounts.count { it.status == K.PENDING_APPROVAL }
    val overdueCustody = visibleCustodies.count { it.status == K.DISBURSED && it.dueDate < now }
    val failedSync = visibleVouchers.count { it.status == K.SYNC_FAILED } + visibleCustodies.count { it.status == K.SYNC_FAILED } + visibleDebts.count { it.status == K.SYNC_FAILED } + visibleCounts.count { it.status == K.SYNC_FAILED }
    val localDrafts = visibleVouchers.count { it.status == K.LOCAL_DRAFT } + visibleCustodies.count { it.status == K.LOCAL_DRAFT } + visibleDebts.count { it.status == K.LOCAL_DRAFT } + visibleCounts.count { it.status == K.LOCAL_DRAFT }
    val selfApproved = visibleVouchers.count { it.selfApproved } + visibleCustodies.count { it.selfApproved } + visibleDebts.count { it.selfApproved } + visibleCounts.count { it.selfApproved }

    val balances = Currency.entries.associateWith { c -> cash.firstOrNull { it.currency == c.code }?.balanceMinor ?: 0L }
    val totalYer = Currency.entries.sumOf { c -> Fmt.baseFrom(balances[c] ?: 0L, rateMicrosOf(c.code, settings)) }

    val chartData = remember(visibleVouchers, settings) {
        val today = Fmt.startOfDay(System.currentTimeMillis())
        val byId = visibleVouchers.associateBy { it.id }
        (6 downTo 0).map { offset ->
            val dayStart = Fmt.addDays(today, -offset)
            val dayEnd = dayStart + 86_400_000L - 1
            var vin = 0L
            var vout = 0L
            visibleVouchers.filter { (it.status == K.APPROVED || it.status == K.REVERSED) && it.docDate in dayStart..dayEnd }.forEach { v ->
                effectsOf(v, byId).forEach { (cur, delta) ->
                    val base = Fmt.baseFrom(abs(delta), rateMicrosOf(cur, settings))
                    if (delta > 0) vin += base else vout += base
                }
            }
            Triple(Fmt.monthDay(dayStart), vin, vout)
        }
    }

    val recent = visibleVouchers.sortedByDescending { it.createdAt }.take(5)
    val canCreate = user.can(com.agon.app.data.Module.FUND, com.agon.app.data.Action.CREATE)

    Column(Modifier.fillMaxSize()) {
        AppHeader(
            title = "لوحة الأرصدة",
            subtitle = "أهلاً ${user.fullName} — $roleName",
            actions = { SyncChip(isOnline, syncing, onClick = { vm.syncNow("يدوي") }) },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(listOf(Teal900, Teal800, Teal700))).padding(18.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("إجمالي قيمة الصندوق", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
                                Spacer(Modifier.height(4.dp))
                                Text("${Fmt.amount(totalYer)} ر.ي", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                                Text("ما يعادل العملات الثلاث بسعر الصرف المحفوظ", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
                            }
                            Box(
                                Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Outlined.AccountBalanceWallet, null, tint = Brass500, modifier = Modifier.size(26.dp)) }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (isOnline) Icons.Outlined.Schedule else Icons.Outlined.SyncProblem, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (lastSync > 0) "آخر مزامنة: ${Fmt.dateTime(lastSync)}" else "لم تتم مزامنة بعد",
                                color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (syncing) "جارٍ المزامنة..." else if (isOnline) "المزامنة تلقائية" else "غير متصل — حفظ محلي",
                                color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }

            items(Currency.entries.size) { idx ->
                val c = Currency.entries[idx]
                val bal = balances[c] ?: 0L
                val base = Fmt.baseFrom(bal, rateMicrosOf(c.code, settings))
                BalanceCard(currency = c, balanceMinor = bal, baseMinor = base)
            }

            if (canCreate) {
                item {
                    SectionCard(title = "إجراءات سريعة", icon = Icons.Outlined.Payments) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuickAction("سند قبض", Icons.Outlined.ReceiptLong, Modifier.weight(1f)) { nav.navigate("voucher_form/RECEIPT/new") }
                            QuickAction("سند صرف", Icons.Outlined.Payments, Modifier.weight(1f)) { nav.navigate("voucher_form/PAYMENT/new") }
                            QuickAction("مصارفة", Icons.Outlined.CurrencyExchange, Modifier.weight(1f)) { nav.navigate("voucher_form/EXCHANGE/new") }
                            QuickAction("جرد الصندوق", Icons.Outlined.Inventory, Modifier.weight(1f)) { nav.navigate("cashcount") }
                        }
                    }
                }
            }

            if (pendingApprovals > 0 || overdueCustody > 0 || failedSync > 0 || localDrafts > 0 || selfApproved > 0) {
                item {
                    SectionCard(title = "تنبيهات ومتابعة", icon = Icons.Outlined.Warning) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (pendingApprovals > 0) AlertRow("طلبات بانتظار الاعتماد", "$pendingApprovals مستنداً", "warn", Icons.Outlined.FactCheck) { nav.navigate("approvals") }
                            if (overdueCustody > 0) AlertRow("عهد متأخرة عن التسوية", "$overdueCustody عهدة", "danger", Icons.Outlined.Schedule) { nav.navigate("custody") }
                            if (failedSync > 0) AlertRow("مستندات فشلت مزامنتها", "$failedSync مستنداً — راجع المسودات", "danger", Icons.Outlined.SyncProblem) { nav.navigate("approvals") }
                            if (localDrafts > 0) AlertRow("مسودات محلية غير مرئية للآخرين قبل المزامنة", "$localDrafts مسودة", "info", Icons.Outlined.Schedule) { nav.navigate("approvals") }
                            if (selfApproved > 0) AlertRow("سندات معتمدة ذاتياً (تقرير المراجع)", "$selfApproved مستنداً", "gold", Icons.Outlined.Assessment) { nav.navigate("report/SELF_APPROVED") }
                        }
                    }
                }
            }

            item {
                SectionCard(title = "حركة الصندوق — آخر 7 أيام", icon = Icons.Outlined.Assessment) {
                    CashFlowChart(chartData)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        LegendDot(semantic("ok"), "وارد")
                        LegendDot(semantic("danger"), "صادر")
                        Text("القيم محوّلة إلى الريال اليمني", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                SectionCard(title = "أحدث الحركات", icon = Icons.Outlined.ReceiptLong, trailing = {
                    Text(
                        "عرض الكل", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { nav.navigate("vouchers/receipt") }.padding(6.dp),
                    )
                }) {
                    if (recent.isEmpty()) {
                        Text("لا توجد حركات بعد", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            recent.forEach { v ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(currencyColor(v.currency).copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center,
                                    ) { Text(Currency.of(v.currency).symbol, color = currencyColor(v.currency), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) }
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "${voucherDisplayType(v)} ${v.officialNo ?: v.clientRef}",
                                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "${Fmt.date(v.docDate)} — ${v.description.ifBlank { v.partyName.ifBlank { "—" } }}",
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(Fmt.money(v.amountMinor, v.currency), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                        StatusBadge(v.status)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    "نظام إدارة الصندوق بثلاث عملات — إعداد أحمد، ديسمبر 2026",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun BalanceCard(currency: Currency, balanceMinor: Long, baseMinor: Long) {
    val c = currencyColor(currency.code)
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(currency.symbol, color = c, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(currency.label, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(8.dp))
                    CurrencyBadge(currency.code)
                }
                Spacer(Modifier.height(2.dp))
                Text("رصيد مستقل بعملة ${currency.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("${Fmt.amount(balanceMinor)} ${currency.symbol}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = c)
        if (currency != Currency.YER) {
            Text("ما يعادل ${Fmt.amount(baseMinor)} ر.ي", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun QuickAction(label: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun AlertRow(title: String, value: String, kind: String, icon: ImageVector, onClick: () -> Unit) {
    val c = semantic(kind)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = 0.10f)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
        Text(value, style = MaterialTheme.typography.labelMedium, color = c, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(RoundedCornerShape(50)).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
