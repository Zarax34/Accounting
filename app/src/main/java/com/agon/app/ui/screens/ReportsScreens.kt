package com.agon.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TableChart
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.agon.app.data.Action
import com.agon.app.data.Fmt
import com.agon.app.data.Module
import com.agon.app.data.ReportBuilder
import com.agon.app.data.UserEntity
import com.agon.app.data.can
import com.agon.app.ui.components.AppHeader
import com.agon.app.ui.components.DateField
import com.agon.app.ui.components.DropdownField
import com.agon.app.ui.components.KeyValue
import com.agon.app.ui.components.Pill
import com.agon.app.ui.components.ReportTableView
import com.agon.app.ui.components.SectionCard
import com.agon.app.ui.components.semantic
import com.agon.app.viewmodel.AppViewModel
import com.agon.app.ui.components.NoPermission

data class ReportInfo(val type: String, val title: String, val description: String, val icon: ImageVector)

val ALL_REPORTS = listOf(
    ReportInfo(ReportBuilder.DAILY_CASH, "يومية الصندوق", "حركة الوارد والصادر لكل عملة مع الرصيد الجاري", Icons.Outlined.ReceiptLong),
    ReportInfo(ReportBuilder.ACCOUNT_STATEMENT, "كشف حساب", "حركات أي حساب من دليل الحسابات مع الرصيد", Icons.Outlined.Description),
    ReportInfo(ReportBuilder.TRIAL_BALANCE, "ميزان المراجعة", "أرصدة كل الحسابات والتأكد من توازن القيود", Icons.Outlined.Balance),
    ReportInfo(ReportBuilder.EXPENSES_BUDGET, "المصروفات حسب البند", "المصروف مقابل المخصص لكل بند موازنة", Icons.Outlined.Assessment),
    ReportInfo(ReportBuilder.CUSTODY_OUTSTANDING, "العهد القائمة", "العهد المصروفة وغير المسواة والمتأخرة", Icons.Outlined.Schedule),
    ReportInfo(ReportBuilder.DEBTS, "الديون والأطراف", "الذمم المدينة والدائنة وأعمارها", Icons.Outlined.SwapHoriz),
    ReportInfo(ReportBuilder.SELF_APPROVED, "الاعتماد الذاتي والصلاحيات", "السندات المعتمدة ذاتياً وكل منح أو سحب للصلاحيات", Icons.Outlined.FactCheck),
    ReportInfo(ReportBuilder.AUDIT, "سجل التدقيق", "كل عملية: من، متى، ومن أي جهاز", Icons.Outlined.TableChart),
)

fun reportTitle(type: String): String = ALL_REPORTS.firstOrNull { it.type == type }?.title ?: "تقرير"

@Composable
fun ReportsScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController) {
    if (!user.can(Module.REPORTS, Action.VIEW)) {
        Column(Modifier.fillMaxSize()) { AppHeader(title = "التقارير"); NoPermission() }
        return
    }
    Column(Modifier.fillMaxSize()) {
        AppHeader(title = "التقارير", subtitle = "تقارير الصندوق والقيود والعهد والديون — تصدير PDF وExcel")
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(ALL_REPORTS.size) { idx ->
                val r = ALL_REPORTS[idx]
                SectionCard(modifier = Modifier.clickable { nav.navigate("report/${r.type}") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.foundation.layout.Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(r.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp)) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title, style = MaterialTheme.typography.titleSmall)
                            Text(r.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!user.can(Module.REPORTS, Action.EXPORT)) {
                            Pill("عرض فقط", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReportViewerScreen(vm: AppViewModel, user: UserEntity, nav: NavHostController, type: String, initialAccountId: String = "") {
    if (!user.can(Module.REPORTS, Action.VIEW)) {
        Column(Modifier.fillMaxSize()) { AppHeader(title = reportTitle(type), onBack = { nav.popBackStack() }); NoPermission() }
        return
    }
    val vouchers by vm.vouchers.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val lines by vm.lines.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val budgetLines by vm.budgetLines.collectAsStateWithLifecycle()
    val custodies by vm.custodies.collectAsStateWithLifecycle()
    val debts by vm.debts.collectAsStateWithLifecycle()
    val counts by vm.cashCounts.collectAsStateWithLifecycle()
    val parties by vm.parties.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val auditLogs by vm.auditLogs.collectAsStateWithLifecycle()
    val users by vm.users.collectAsStateWithLifecycle()

    val today = remember { Fmt.todayNoon() }
    var from by remember(type) { mutableStateOf(Fmt.addDays(Fmt.startOfDay(today), -30)) }
    var to by remember(type) { mutableStateOf(Fmt.endOfDay(today)) }
    var accountId by remember(type, initialAccountId) { mutableStateOf<String?>(initialAccountId.takeIf { it.isNotBlank() }) }
    val needsRange = type == ReportBuilder.DAILY_CASH || type == ReportBuilder.EXPENSES_BUDGET || type == ReportBuilder.ACCOUNT_STATEMENT
    val needsAccount = type == ReportBuilder.ACCOUNT_STATEMENT
    val effectiveAccount = accountId ?: accounts.firstOrNull { it.isCash }?.id ?: accounts.firstOrNull()?.id

    val table = remember(type, from, to, effectiveAccount, vouchers, entries, lines, accounts, budgetLines, custodies, debts, counts, parties, settings, auditLogs, users) {
        vm.buildReport(type, from, to, effectiveAccount, null)
    }
    val canExport = user.can(Module.REPORTS, Action.EXPORT)

    Column(Modifier.fillMaxSize()) {
        AppHeader(title = reportTitle(type), subtitle = table.subtitle, onBack = { nav.popBackStack() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (needsRange || needsAccount) {
                SectionCard(title = "نطاق التقرير", icon = Icons.Outlined.Assessment) {
                    if (needsRange) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DateField("من تاريخ", from, { from = Fmt.startOfDay(it) }, modifier = Modifier.weight(1f))
                            DateField("إلى تاريخ", to, { to = Fmt.endOfDay(it) }, modifier = Modifier.weight(1f))
                        }
                    }
                    if (needsAccount) {
                        Spacer(Modifier.height(10.dp))
                        val options = remember(accounts) { accounts.map { it.id to "${it.code} — ${it.nameAr}" } }
                        DropdownField("الحساب", options, effectiveAccount, onSelect = { accountId = it })
                    }
                }
            }
            if (table.summary.isNotEmpty()) {
                SectionCard(title = "الملخص", icon = Icons.Outlined.Balance) {
                    table.summary.forEach { (k, v) -> KeyValue(k, v, bold = true) }
                }
            }
            SectionCard(title = "بيانات التقرير", icon = Icons.Outlined.TableChart, trailing = {
                Pill("${table.rows.size} سطر", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
            }) {
                ReportTableView(table)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.exportReport(table, pdf = true) }, enabled = canExport,
                    modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.PictureAsPdf, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("تصدير PDF")
                }
                OutlinedButton(
                    onClick = { vm.exportReport(table, pdf = false) }, enabled = canExport,
                    modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.TableChart, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("تصدير Excel")
                }
            }
            if (!canExport) {
                Text("التصدير يتطلب صلاحية «تصدير» على وحدة التقارير — يمكنك الاطلاع فقط.", style = MaterialTheme.typography.labelSmall, color = semantic("warn"))
            }
            Text(
                "تُنشأ الملفات داخل التطبيق وتُشارك عبر نافذة المشاركة لحفظها أو إرسالها. تُسجَّل كل عملية تصدير في سجل التدقيق.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
