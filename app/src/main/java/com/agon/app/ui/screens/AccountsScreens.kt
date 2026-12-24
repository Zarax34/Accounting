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
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ListAlt
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.agon.app.data.ManualLineDto
import com.agon.app.data.Module
import com.agon.app.data.ReportBuilder
import com.agon.app.data.UserEntity
import com.agon.app.data.VoucherEntity
import com.agon.app.data.can
import com.agon.app.data.moduleFor
import com.agon.app.data.voucherDisplayType
import com.agon.app.ui.components.AppHeader
import com.agon.app.ui.components.AppTextField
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
import com.agon.app.ui.components.semantic
import com.agon.app.viewmodel.AppViewModel
import com.agon.app.ui.components.NoPermission

val ACCOUNT_TYPES = listOf("ASSET" to "أصول", "LIABILITY" to "التزامات", "EQUITY" to "حقوق ملكية", "REVENUE" to "إيرادات", "EXPENSE" to "مصروفات")

fun accountTypeLabel(type: String): String = ACCOUNT_TYPES.firstOrNull { it.first == type }?.second ?: type

@Composable
fun AccountsScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController) {
    if (!user.can(Module.ENTRIES, Action.VIEW) && !user.can(Module.FUND, Action.VIEW)) {
        Column(Modifier.fillMaxSize()) { AppHeader(title = "دليل الحسابات والقيود"); NoPermission() }
        return
    }
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val lines by vm.lines.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val vouchers by vm.vouchers.collectAsStateWithLifecycle()
    val budgetLines by vm.budgetLines.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(0) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var selectedEntryId by remember { mutableStateOf<String?>(null) }
    var reverseVoucherId by remember { mutableStateOf<String?>(null) }

    val byAccount = remember(lines) { lines.groupBy { it.accountId } }
    fun balanceOf(accId: String): Long = (byAccount[accId] ?: emptyList()).sumOf { it.debitMinor - it.creditMinor }
    fun levelOf(acc: AccountEntity): Int {
        var lvl = 0
        var cur: AccountEntity? = acc
        var guard = 0
        while (cur?.parentId != null && guard < 8) {
            cur = accounts.firstOrNull { it.id == cur?.parentId }
            lvl++
            guard++
        }
        return lvl
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AppHeader(
                title = "دليل الحسابات والقيود",
                subtitle = "القيود المتولدة من السندات والقيود اليدوية وميزان المراجعة",
                actions = {
                    if (tab == 0 && user.can(Module.ENTRIES, Action.CREATE)) {
                        TextButton(onClick = { showAccountDialog = true }) {
                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("حساب")
                        }
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            SegmentedTabs(listOf("دليل الحسابات", "ميزان المراجعة", "القيود (${entries.size})"), tab, onSelect = { tab = it })
            Spacer(Modifier.height(8.dp))
            when (tab) {
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item(key = "hint") {
                            Text("اضغط على أي حساب لعرض كشف حركته (دفتر الأستاذ) مع الرصيد الجاري.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        ACCOUNT_TYPES.forEach { (type, label) ->
                            val list = accounts.filter { it.type == type }.sortedBy { it.code }
                            if (list.isNotEmpty()) {
                                item(key = "hdr-$type") {
                                    Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                                }
                                items(list, key = { it.id }) { acc ->
                                    val bal = balanceOf(acc.id)
                                    val lvl = levelOf(acc)
                                    SectionCard(modifier = Modifier.clickable { nav.navigate("report/ACCOUNT_STATEMENT?accountId=${acc.id}") }) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                acc.code, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.width(46.dp),
                                            )
                                            Column(Modifier.weight(1f).padding(start = (lvl * 8).dp)) {
                                                Text(acc.nameAr, style = MaterialTheme.typography.bodyMedium, fontWeight = if (acc.parentId == null) FontWeight.Bold else FontWeight.Normal)
                                                if (acc.isCash) Text("حساب صندوق — ${Currency.of(acc.currency).label}", style = MaterialTheme.typography.labelSmall, color = semantic("info"))
                                            }
                                            if (bal != 0L) {
                                                Text(
                                                    Fmt.amount(kotlin.math.abs(bal)), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                                                    color = if (bal > 0) semantic("ok") else semantic("danger"),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Spacer(Modifier.height(8.dp))
                            SectionCard(title = "بنود الموازنة 2026", icon = Icons.Outlined.AccountTree, trailing = {
                                if (user.can(Module.ENTRIES, Action.CREATE)) {
                                    TextButton(onClick = { showBudgetDialog = true }) { Text("إضافة بند") }
                                }
                            }) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    budgetLines.sortedBy { it.code }.forEach { b ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(b.code, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(50.dp))
                                            Text(b.nameAr, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                            Text(Fmt.money(b.allocatedMinor, "YER"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    val table = vm.buildReport(ReportBuilder.TRIAL_BALANCE, 0L, Long.MAX_VALUE, null, null)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            SectionCard(title = "ميزان المراجعة", icon = Icons.Outlined.Balance, trailing = {
                                if (user.can(Module.REPORTS, Action.EXPORT)) {
                                    Row {
                                        TextButton(onClick = { vm.exportReport(table, pdf = true) }) { Text("PDF") }
                                        TextButton(onClick = { vm.exportReport(table, pdf = false) }) { Text("Excel") }
                                    }
                                }
                            }) {
                                Text("جميع القيود المُرحّلة — بالريال اليمني (العملة الأساس) — كل قيد متوازن", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)).padding(vertical = 6.dp)) {
                                    Text("الحساب", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.6f).padding(horizontal = 4.dp))
                                    Text("مدين", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    Text("دائن", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    Text("الرصيد", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                }
                                table.rows.forEach { r ->
                                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                        Text("${r.getOrElse(0) { "" }} ${r.getOrElse(1) { "" }}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1.6f).padding(horizontal = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(r.getOrElse(2) { "" }, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                                        Text(r.getOrElse(3) { "" }, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                                        Text(r.getOrElse(4) { "" }, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                }
                            }
                        }
                        items(table.summary.size) { i ->
                            val (k, v) = table.summary[i]
                            SectionCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(k, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text(v, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (k.contains("الفرق")) semantic("ok") else MaterialTheme.colorScheme.primary)
                                }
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
                        if (entries.isEmpty()) {
                            item { EmptyState(icon = Icons.Outlined.ListAlt, title = "لا توجد قيود", message = "تُنشأ القيود تلقائياً من السندات المعتمدة أو يدوياً من المحاسب.") }
                        }
                        items(entries, key = { it.id }) { e ->
                            val canReverse = e.voucherId != null && e.voucherType != K.SETTLEMENT && e.status == "POSTED" && e.reversesEntryId == null &&
                                user.can(moduleFor(e.voucherType), Action.REVERSE)
                            SectionCard(modifier = Modifier.clickable { selectedEntryId = e.id }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(e.entryNo, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                            if (e.manual) Pill("يدوي", semantic("info").copy(alpha = 0.14f), semantic("info"))
                                            if (e.selfApproved) Pill("اعتماد ذاتي", semantic("gold").copy(alpha = 0.14f), semantic("gold"))
                                            if (e.reversesEntryId != null) Pill("قيد عكسي", semantic("warn").copy(alpha = 0.14f), semantic("warn"))
                                        }
                                        Spacer(Modifier.height(3.dp))
                                        Text(e.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${Fmt.date(e.date)} • ${e.voucherNo ?: "—"} • بواسطة ${e.createdByName}",
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(Fmt.money(e.baseTotalMinor, "YER"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                        Text(if (e.status == "REVERSED") "معكوس" else "مُرحّل", style = MaterialTheme.typography.labelSmall, color = if (e.status == "REVERSED") semantic("danger") else semantic("ok"))
                                    }
                                }
                                if (canReverse) {
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(onClick = { reverseVoucherId = e.voucherId }, shape = RoundedCornerShape(12.dp)) {
                                        Icon(Icons.Outlined.Replay, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("عكس القيد")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (tab == 2 && user.can(Module.ENTRIES, Action.CREATE)) {
            FloatingActionButton(
                onClick = { nav.navigate("manual_entry/new") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Outlined.EditNote, contentDescription = "قيد يدوي") }
        }
    }

    val selEntry = selectedEntryId?.let { id -> entries.firstOrNull { it.id == id } }
    if (selEntry != null) {
        EntryDetailSheet(entry = selEntry, lines = lines.filter { it.entryId == selEntry.id }, onDismiss = { selectedEntryId = null })
    }
    reverseVoucherId?.let { vid ->
        val v = vouchers.firstOrNull { it.id == vid }
        ReasonDialog(
            title = "عكس القيد ${v?.officialNo ?: ""}", label = "سبب التصحيح", confirmText = "إنشاء القيد العكسي",
            onConfirm = { vm.reverseVoucher(vid, it) }, onDismiss = { reverseVoucherId = null },
        )
    }
    if (showAccountDialog) {
        AccountDialog(accounts = accounts, onConfirm = { code, name, type, parentId -> vm.saveAccount(code, name, type, parentId) }, onDismiss = { showAccountDialog = false })
    }
    if (showBudgetDialog) {
        BudgetDialog(onConfirm = { code, name, amount -> vm.saveBudgetLine(code, name, 2026, amount) }, onDismiss = { showBudgetDialog = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntryDetailSheet(entry: JournalEntryEntity, lines: List<JournalLineEntity>, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(entry.entryNo, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            Text(entry.description, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            KeyValue("التاريخ", Fmt.date(entry.date))
            KeyValue("نوع المستند", voucherDisplayType(VoucherEntity(id = "", type = entry.voucherType, docDate = 0, currency = "YER", amountMinor = 0, rateMicros = 1_000_000, baseAmountMinor = 0, createdBy = "", createdByName = "", createdAt = 0)))
            KeyValue("رقم المستند", entry.voucherNo ?: "—")
            KeyValue("العملة الأصلية", Currency.of(entry.currency).label)
            KeyValue("سعر الصرف المحفوظ", Fmt.rate(entry.rateMicros))
            KeyValue("المبلغ الأصلي", Fmt.money(entry.originalAmountMinor, entry.currency))
            KeyValue("إجمالي القيد (ر.ي)", Fmt.money(entry.baseTotalMinor, "YER"), bold = true)
            KeyValue("الحالة", if (entry.status == "REVERSED") "معكوس بقيد عكسي" else "مُرحّل")
            if (entry.selfApproved) KeyValue("ملاحظة", "اعتماد ذاتي — مُدرج في تقرير المراجع", semantic("gold"))
            Spacer(Modifier.height(12.dp))
            Text("السطور", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            lines.forEach { l ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text("${l.accountCode} ${l.accountName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        if (l.memo.isNotBlank()) Text(l.memo, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        if (l.debitMinor > 0) Text("مدين ${Fmt.amount(l.debitMinor)}", style = MaterialTheme.typography.labelMedium, color = semantic("ok"))
                        if (l.creditMinor > 0) Text("دائن ${Fmt.amount(l.creditMinor)}", style = MaterialTheme.typography.labelMedium, color = semantic("danger"))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
            Spacer(Modifier.height(8.dp))
            val td = lines.sumOf { it.debitMinor }
            val tc = lines.sumOf { it.creditMinor }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("مجموع المدين ${Fmt.amount(td)} — مجموع الدائن ${Fmt.amount(tc)}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                Pill(if (td == tc) "متوازن" else "غير متوازن", semantic(if (td == tc) "ok" else "danger").copy(alpha = 0.14f), semantic(if (td == tc) "ok" else "danger"))
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun AccountDialog(accounts: List<AccountEntity>, onConfirm: (String, String, String, String?) -> Unit, onDismiss: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("EXPENSE") }
    var parentId by remember { mutableStateOf("") }
    val parentOptions = remember(accounts, type) { listOf("" to "— بدون حساب أب —") + accounts.filter { it.type == type }.map { it.id to "${it.code} — ${it.nameAr}" } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة حساب إلى الدليل", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                AppTextField(code, { code = it.filter { ch -> ch.isDigit() }.take(8) }, "رمز الحساب", keyboardType = KeyboardType.Number)
                Spacer(Modifier.height(8.dp))
                AppTextField(name, { name = it }, "اسم الحساب")
                Spacer(Modifier.height(8.dp))
                Text("النوع", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ACCOUNT_TYPES.forEach { (t, l) -> FilterPill(l, type == t, onClick = { type = t; parentId = "" }) }
                }
                Spacer(Modifier.height(8.dp))
                DropdownField("الحساب الأب (اختياري)", parentOptions, parentId.ifBlank { null }, onSelect = { parentId = it })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (code.isNotBlank() && name.isNotBlank()) { onConfirm(code, name, type, parentId.ifBlank { null }); onDismiss() }
            }) { Text("إضافة", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
private fun BudgetDialog(onConfirm: (String, String, Long) -> Unit, onDismiss: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة بند موازنة 2026", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                AppTextField(code, { code = it }, "رمز البند (مثال 04-01)")
                Spacer(Modifier.height(8.dp))
                AppTextField(name, { name = it }, "اسم البند")
                Spacer(Modifier.height(8.dp))
                AppTextField(amountText, { amountText = it }, "المبلغ المخصص (ر.ي)", keyboardType = KeyboardType.Decimal)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amount = Fmt.parseMinor(amountText)
                if (code.isNotBlank() && name.isNotBlank() && amount != null && amount > 0) { onConfirm(code, name, amount); onDismiss() }
            }) { Text("إضافة", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

private data class ManualDraft(
    val key: Long,
    val accountId: String = "",
    val debitText: String = "",
    val creditText: String = "",
    val memo: String = "",
    val budgetLineId: String = "",
)

@Composable
fun ManualEntryScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController, id: String) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val budgetLines by vm.budgetLines.collectAsStateWithLifecycle()
    val vouchers by vm.vouchers.collectAsStateWithLifecycle()
    val existing = if (id != "new") vouchers.firstOrNull { it.id == id && it.type == K.MANUAL } else null
    val initialLines = remember(existing?.id) {
        val saved = com.agon.app.data.AppJson.manualLinesFromJson(existing?.linesJson)
        if (saved.isEmpty()) listOf(ManualDraft(0L), ManualDraft(1L))
        else saved.mapIndexed { i, l ->
            ManualDraft(
                key = i.toLong(), accountId = l.accountId, debitText = if (l.debitMinor > 0) Fmt.amount(l.debitMinor).replace(",", "") else "",
                creditText = if (l.creditMinor > 0) Fmt.amount(l.creditMinor).replace(",", "") else "", memo = l.memo, budgetLineId = l.budgetLineId ?: "",
            )
        }
    }
    var date by remember(existing?.id) { mutableStateOf(existing?.docDate ?: Fmt.todayNoon()) }
    var description by remember(existing?.id) { mutableStateOf(existing?.description ?: "") }
    var lines by remember(existing?.id) { mutableStateOf(initialLines) }
    var nextKey by remember(existing?.id) { mutableStateOf((initialLines.maxOfOrNull { it.key } ?: 0L) + 1) }
    var error by remember { mutableStateOf<String?>(null) }

    val accountOptions = remember(accounts) { accounts.filter { !it.isCash }.map { it.id to "${it.code} — ${it.nameAr}" } }
    val budgetOptions = remember(budgetLines) { listOf("" to "— بدون بند —") + budgetLines.filter { it.active }.map { it.id to "${it.code} — ${it.nameAr}" } }
    val totalDebit = lines.sumOf { Fmt.parseMinor(it.debitText) ?: 0L }
    val totalCredit = lines.sumOf { Fmt.parseMinor(it.creditText) ?: 0L }
    val balanced = totalDebit > 0 && totalDebit == totalCredit

    fun update(key: Long, transform: (ManualDraft) -> ManualDraft) {
        lines = lines.map { if (it.key == key) transform(it) else it }
    }

    Column(Modifier.fillMaxSize()) {
        AppHeader(title = if (existing == null) "قيد يدوي جديد" else "تعديل مسودة القيد اليدوي", subtitle = "قيد مزدوج متوازن — لا يشمل حسابات الصندوق", onBack = { nav.popBackStack() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(title = "بيانات القيد", icon = Icons.Outlined.EditNote) {
                DateField("تاريخ القيد", date, { date = it })
                Spacer(Modifier.height(10.dp))
                AppTextField(description, { description = it }, "بيان القيد", minLines = 2, singleLine = false)
            }
            SectionCard(title = "سطور القيد", icon = Icons.Outlined.ListAlt) {
                lines.forEachIndexed { idx, line ->
                    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("سطر ${idx + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            if (lines.size > 2) {
                                IconButton(onClick = { lines = lines.filter { it.key != line.key } }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "حذف السطر", tint = semantic("danger"))
                                }
                            }
                        }
                        DropdownField("الحساب", accountOptions, line.accountId.ifBlank { null }, onSelect = { v -> update(line.key) { it.copy(accountId = v) } })
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppTextField(line.debitText, { v -> update(line.key) { it.copy(debitText = v, creditText = if (v.isNotBlank()) "" else it.creditText) } }, "مدين", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                            AppTextField(line.creditText, { v -> update(line.key) { it.copy(creditText = v, debitText = if (v.isNotBlank()) "" else it.debitText) } }, "دائن", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppTextField(line.memo, { v -> update(line.key) { it.copy(memo = v) } }, "ملاحظة السطر", modifier = Modifier.weight(1f))
                            DropdownField("بند الموازنة", budgetOptions, line.budgetLineId.ifBlank { null }, onSelect = { v -> update(line.key) { it.copy(budgetLineId = v) } }, modifier = Modifier.weight(1f))
                        }
                    }
                }
                OutlinedButton(onClick = { lines = lines + ManualDraft(nextKey); nextKey += 1 }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("إضافة سطر")
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background((if (balanced) semantic("ok") else semantic("warn")).copy(alpha = 0.12f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("مجموع المدين: ${Fmt.amount(totalDebit)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text("مجموع الدائن: ${Fmt.amount(totalCredit)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    Pill(if (balanced) "متوازن ✓" else "غير متوازن", (if (balanced) semantic("ok") else semantic("warn")).copy(alpha = 0.18f), if (balanced) semantic("ok") else semantic("warn"))
                }
            }
            if (error != null) Text(error ?: "", color = semantic("danger"), style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = {
                    error = null
                    if (description.isBlank()) { error = "أدخل بيان القيد"; return@Button }
                    val clean = lines.filter { it.accountId.isNotBlank() && ((Fmt.parseMinor(it.debitText) ?: 0L) > 0 || (Fmt.parseMinor(it.creditText) ?: 0L) > 0) }
                    if (clean.size < 2) { error = "القيد يتطلب سطرين على الأقل"; return@Button }
                    val td = clean.sumOf { Fmt.parseMinor(it.debitText) ?: 0L }
                    val tc = clean.sumOf { Fmt.parseMinor(it.creditText) ?: 0L }
                    if (td <= 0 || td != tc) { error = "القيد غير متوازن: المدين ${Fmt.amount(td)} والدائن ${Fmt.amount(tc)}"; return@Button }
                    val dtos = clean.map { ManualLineDto(it.accountId, Fmt.parseMinor(it.debitText) ?: 0L, Fmt.parseMinor(it.creditText) ?: 0L, it.memo.trim(), it.budgetLineId.ifBlank { null }) }
                    vm.saveManualEntry(existing?.id, date, description.trim(), dtos)
                    nav.popBackStack()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Outlined.Save, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("حفظ وإرسال للاعتماد", fontWeight = FontWeight.Bold)
            }
            Text(
                "القيد اليدوي يُرقّم رسمياً بعد المزامنة ويحتاج اعتماد من يملك صلاحية اعتماد القيود ضمن سقفه. لا يسمح بإدخال قيود يدوية على حسابات الصندوق.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
