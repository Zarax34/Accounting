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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Inventory
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.agon.app.data.Action
import com.agon.app.data.AppJson
import com.agon.app.data.CashCountEntity
import com.agon.app.data.Currency
import com.agon.app.data.Fmt
import com.agon.app.data.K
import com.agon.app.data.Module
import com.agon.app.data.ReportTable
import com.agon.app.data.UserEntity
import com.agon.app.data.can
import com.agon.app.data.rateMicrosOf
import com.agon.app.ui.components.AppHeader
import com.agon.app.ui.components.AppTextField
import com.agon.app.ui.components.DateField
import com.agon.app.ui.components.EmptyState
import com.agon.app.ui.components.Pill
import com.agon.app.ui.components.ReasonDialog
import com.agon.app.ui.components.SectionCard
import com.agon.app.ui.components.StatusBadge
import com.agon.app.ui.components.currencyColor
import com.agon.app.ui.components.semantic
import com.agon.app.viewmodel.AppViewModel
import kotlin.math.abs
import com.agon.app.ui.components.NoPermission

@Composable
fun CashCountScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController) {
    if (!user.can(Module.FUND, Action.VIEW)) {
        Column(Modifier.fillMaxSize()) { AppHeader(title = "جرد الصندوق", onBack = { nav.popBackStack() }); NoPermission() }
        return
    }
    val cash by vm.cashBalances.collectAsStateWithLifecycle()
    val counts by vm.cashCounts.collectAsStateWithLifecycle()
    val closes by vm.dailyCloses.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var date by remember { mutableStateOf(Fmt.todayNoon()) }
    var counted by remember { mutableStateOf(mapOf("YER" to "", "SAR" to "", "USD" to "")) }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var rejectId by remember { mutableStateOf<String?>(null) }
    val preventSelf = settings[K.SETTING_PREVENT_SELF] == "true"
    val dayClosed = closes.any { it.dateKey == Fmt.dayKey(date) }
    val canCreate = user.can(Module.FUND, Action.CREATE)

    fun systemBalance(code: String): Long = cash.firstOrNull { it.currency == code }?.balanceMinor ?: 0L
    fun diffOf(code: String): Long = (Fmt.parseMinor(counted[code] ?: "") ?: 0L) - systemBalance(code)
    val totalDiffYer = Currency.entries.sumOf { Fmt.baseFrom(abs(diffOf(it.code)), rateMicrosOf(it.code, settings)) }
    val visibleCounts = counts.filter { (it.status != K.LOCAL_DRAFT && it.status != K.SYNC_FAILED) || it.createdBy == user.id }

    Column(Modifier.fillMaxSize()) {
        AppHeader(title = "جرد الصندوق", subtitle = "إقفال يومي بمحضر جرد يوضح العجز أو الزيادة لكل عملة", onBack = { nav.popBackStack() })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (canCreate) {
                item {
                    SectionCard(title = "محضر جرد جديد", icon = Icons.Outlined.Inventory) {
                        DateField("تاريخ الجرد والإقفال", date, { date = it })
                        if (dayClosed) {
                            Spacer(Modifier.height(8.dp))
                            Pill("هذا اليوم مُقفل مسبقاً بإقفال يومي", semantic("warn").copy(alpha = 0.14f), semantic("warn"))
                        }
                        Spacer(Modifier.height(10.dp))
                        Currency.entries.forEach { c ->
                            val sys = systemBalance(c.code)
                            val diff = diffOf(c.code)
                            val entered = counted[c.code]?.isNotBlank() == true
                            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(c.label, style = MaterialTheme.typography.titleSmall, color = currencyColor(c.code), modifier = Modifier.weight(1f))
                                    Text("الرصيد الدفتري: ${Fmt.money(sys, c.code)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AppTextField(
                                        counted[c.code] ?: "", { v -> counted = counted + (c.code to v) }, "النقدية المجرودة (${c.symbol})",
                                        keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f),
                                    )
                                    if (entered) {
                                        val kind = when { diff > 0 -> "ok"; diff < 0 -> "danger"; else -> "muted" }
                                        Pill(
                                            when { diff > 0 -> "زيادة ${Fmt.money(diff, c.code)}"; diff < 0 -> "عجز ${Fmt.money(-diff, c.code)}"; else -> "مطابق" },
                                            semantic(kind).copy(alpha = 0.16f), semantic(kind),
                                        )
                                    }
                                }
                            }
                        }
                        AppTextField(notes, { notes = it }, "ملاحظات المحضر (اختياري)", minLines = 2, singleLine = false)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "إجمالي الفروق المطلقة: ${Fmt.money(totalDiffYer, "YER")} — تُرحَّل الفروق تلقائياً إلى حسابي عجز/زيادة جرد الصندوق عند الاعتماد ويُقفل اليوم.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (error != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(error ?: "", color = semantic("danger"), style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                error = null
                                if (dayClosed) { error = "اليوم مُقفل مسبقاً"; return@Button }
                                val map = mutableMapOf<String, Long>()
                                for (c in Currency.entries) {
                                    val v = Fmt.parseMinor(counted[c.code] ?: "")
                                    if (v == null) { error = "أدخل النقدية المجرودة لعملة ${c.label}"; return@Button }
                                    map[c.code] = v
                                }
                                vm.saveCashCount(date, map, notes.trim())
                                counted = mapOf("YER" to "", "SAR" to "", "USD" to "")
                                notes = ""
                            },
                            enabled = !dayClosed,
                            modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Outlined.Save, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("حفظ وإرسال للاعتماد", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("محاضر الجرد السابقة", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (closes.isNotEmpty()) {
                        Text("آخر إقفال: ${closes.first().dateKey}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (visibleCounts.isEmpty()) {
                item { EmptyState(icon = Icons.Outlined.Inventory, title = "لا توجد محاضر جرد", message = "أجرِ جرداً يومياً للصندوق؛ يُنشئ النظام محضراً بكل عملة ويُقفل اليوم بعد الاعتماد.") }
            }
            items(visibleCounts, key = { it.id }) { cc ->
                val lines = AppJson.cashCountLinesFromJson(cc.linesJson)
                val totalAbsBase = lines.sumOf { Fmt.baseFrom(abs(it.countedMinor - it.systemMinor), rateMicrosOf(it.currency, settings)) }
                val blockReason = vm.repo.approvalBlockReason(user, Module.FUND, "YER", totalAbsBase, cc.createdBy, preventSelf)
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("محضر جرد ${cc.officialNo ?: "مسودة محلية"}", style = MaterialTheme.typography.titleSmall)
                            Text("${Fmt.date(cc.countDate)} • ${cc.createdByName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusBadge(cc.status)
                    }
                    Spacer(Modifier.height(8.dp))
                    lines.forEach { l ->
                        val diff = l.countedMinor - l.systemMinor
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(Currency.of(l.currency).label, style = MaterialTheme.typography.labelMedium, color = currencyColor(l.currency), modifier = Modifier.width(96.dp))
                            Text("دفتري ${Fmt.amount(l.systemMinor)}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                            Text("مجرود ${Fmt.amount(l.countedMinor)}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                            Text(
                                when { diff > 0 -> "زيادة ${Fmt.amount(diff)}"; diff < 0 -> "عجز ${Fmt.amount(-diff)}"; else -> "مطابق" },
                                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                                color = when { diff > 0 -> semantic("ok"); diff < 0 -> semantic("danger"); else -> semantic("muted") },
                            )
                        }
                    }
                    if (cc.notes.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(cc.notes, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (cc.syncError != null) {
                        Spacer(Modifier.height(4.dp))
                        Text("سبب الفشل: ${cc.syncError}", style = MaterialTheme.typography.labelSmall, color = semantic("danger"))
                    }
                    if (cc.rejectedReason != null) {
                        Spacer(Modifier.height(4.dp))
                        Text("سبب الرفض: ${cc.rejectedReason}", style = MaterialTheme.typography.labelSmall, color = semantic("danger"))
                    }
                    Spacer(Modifier.height(8.dp))
                    if (cc.status == K.PENDING_APPROVAL) {
                        if (blockReason == null) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { vm.approveCashCount(cc.id) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                                    Icon(Icons.Outlined.FactCheck, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("اعتماد وإقفال اليوم")
                                }
                                OutlinedButton(onClick = { rejectId = cc.id }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text("رفض") }
                            }
                        } else {
                            Pill(blockReason, semantic("warn").copy(alpha = 0.14f), semantic("warn"))
                        }
                    }
                    if (cc.status == K.APPROVED || cc.status == K.PENDING_APPROVAL) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                val table = ReportTable(
                                    title = "محضر جرد وإقفال يومي — ${cc.officialNo ?: ""}",
                                    subtitle = "تاريخ الجرد: ${Fmt.date(cc.countDate)}" + if (cc.approvedByName != null) " — اعتماد: ${cc.approvedByName}" else "",
                                    columns = listOf("العملة", "الرصيد الدفتري", "النقدية المجرودة", "الفرق", "البيان"),
                                    rows = lines.map { l ->
                                        val diff = l.countedMinor - l.systemMinor
                                        listOf(Currency.of(l.currency).label, Fmt.amount(l.systemMinor), Fmt.amount(l.countedMinor), Fmt.amount(abs(diff)), if (diff > 0) "زيادة" else if (diff < 0) "عجز" else "مطابق")
                                    },
                                    summary = listOf("ملاحظات" to cc.notes.ifBlank { "—" }, "الحالة" to com.agon.app.data.statusLabel(cc.status), "أُعد بواسطة" to cc.createdByName),
                                    generatedBy = user.fullName,
                                )
                                vm.exportCustomTable(table, pdf = true)
                            }, shape = RoundedCornerShape(12.dp)) { Text("تصدير المحضر PDF") }
                        }
                    }
                }
            }
        }
    }

    rejectId?.let { id ->
        ReasonDialog(title = "رفض محضر الجرد", label = "سبب الرفض", confirmText = "رفض", danger = true, onConfirm = { vm.rejectCashCount(id, it) }, onDismiss = { rejectId = null })
    }
}
