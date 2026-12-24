package com.agon.app.data

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class ReportTable(
    val title: String,
    val subtitle: String,
    val columns: List<String>,
    val rows: List<List<String>>,
    val summary: List<Pair<String, String>> = emptyList(),
    val generatedAt: Long = System.currentTimeMillis(),
    val generatedBy: String = "",
    val weights: List<Float>? = null,
)

data class ReportData(
    val vouchers: List<VoucherEntity>,
    val entries: List<JournalEntryEntity>,
    val lines: List<JournalLineEntity>,
    val accounts: List<AccountEntity>,
    val budgetLines: List<BudgetLineEntity>,
    val custodies: List<CustodyEntity>,
    val debts: List<DebtEntity>,
    val cashCounts: List<CashCountEntity> = emptyList(),
    val parties: List<PartyEntity>,
    val cashBalances: List<CashBalanceEntity>,
    val settings: Map<String, String>,
    val users: List<UserEntity>,
    val audit: List<AuditEntity>,
)

object ReportBuilder {
    const val DAILY_CASH = "DAILY_CASH"
    const val ACCOUNT_STATEMENT = "ACCOUNT_STATEMENT"
    const val TRIAL_BALANCE = "TRIAL_BALANCE"
    const val EXPENSES_BUDGET = "EXPENSES_BUDGET"
    const val CUSTODY_OUTSTANDING = "CUSTODY_OUTSTANDING"
    const val DEBTS = "DEBTS"
    const val SELF_APPROVED = "SELF_APPROVED"
    const val AUDIT = "AUDIT"

    fun build(type: String, data: ReportData, from: Long, to: Long, accountId: String?, partyId: String?, generatedBy: String): ReportTable {
        val approved = data.vouchers.filter { it.status == K.APPROVED || it.status == K.REVERSED }
        val byId = data.vouchers.associateBy { it.id }
        val today = System.currentTimeMillis()
        return when (type) {
            DAILY_CASH -> dailyCash(data, approved, byId, from, to, generatedBy)
            ACCOUNT_STATEMENT -> accountStatement(data, accountId, from, to, generatedBy)
            TRIAL_BALANCE -> trialBalance(data, generatedBy)
            EXPENSES_BUDGET -> expensesByBudget(data, from, to, generatedBy)
            CUSTODY_OUTSTANDING -> custodyOutstanding(data, today, generatedBy)
            DEBTS -> debtsReport(data, today, generatedBy)
            SELF_APPROVED -> selfApprovedReport(data, generatedBy)
            AUDIT -> auditReport(data, generatedBy)
            else -> ReportTable("تقرير", "", listOf("—"), emptyList(), generatedBy = generatedBy)
        }
    }

    private fun dailyCash(data: ReportData, approved: List<VoucherEntity>, byId: Map<String, VoucherEntity>, from: Long, to: Long, by: String): ReportTable {
        val rows = mutableListOf<List<String>>()
        val summary = mutableListOf<Pair<String, String>>()
        var totalYer = 0L
        for (cur in Currency.entries) {
            val effects = approved.mapNotNull { v -> effectsOf(v, byId).firstOrNull { it.first == cur.code }?.let { v to it.second } }
                .sortedWith(compareBy({ it.first.docDate }, { it.first.createdAt }))
            var running = effects.filter { it.first.docDate < from }.sumOf { it.second }
            rows += listOf("◆ ${cur.label}", "", "", "", "", "", "")
            rows += listOf(Fmt.date(from), "—", "—", "رصيد افتتاحي", "—", "—", Fmt.amount(running))
            effects.filter { it.first.docDate in from..to }.forEach { (v, delta) ->
                running += delta
                rows += listOf(
                    Fmt.date(v.docDate), v.officialNo ?: v.clientRef, voucherDisplayType(v),
                    v.description.ifBlank { v.partyName.ifBlank { "—" } },
                    if (delta > 0) Fmt.amount(delta) else "—",
                    if (delta < 0) Fmt.amount(-delta) else "—",
                    Fmt.amount(running),
                )
            }
            summary += "رصيد ختامي — ${cur.label}" to Fmt.money(running, cur.code)
            totalYer += Fmt.baseFrom(running, rateMicrosOf(cur.code, data.settings))
        }
        summary += "إجمالي قيمة الصندوق (بالريال اليمني)" to Fmt.money(totalYer, "YER")
        return ReportTable(
            "يومية الصندوق", "${Fmt.date(from)} — ${Fmt.date(to)}",
            listOf("التاريخ", "المرجع", "النوع", "البيان", "وارد", "صادر", "الرصيد"), rows, summary, generatedBy = by,
            weights = listOf(0.9f, 1.1f, 0.9f, 2.2f, 1f, 1f, 1.1f),
        )
    }

    private fun accountStatement(data: ReportData, accountId: String?, from: Long, to: Long, by: String): ReportTable {
        val acc = data.accounts.firstOrNull { it.id == accountId }
            ?: return ReportTable("كشف حساب", "اختر حساباً من دليل الحسابات", listOf("التاريخ", "رقم القيد", "البيان", "مدين", "دائن", "الرصيد"), emptyList(), generatedBy = by)
        val entryById = data.entries.associateBy { it.id }
        val rowsL = data.lines.filter { it.accountId == acc.id }.mapNotNull { l -> entryById[l.entryId]?.let { e -> e to l } }
            .filter { it.first.date in from..to }
            .sortedWith(compareBy({ it.first.date }, { it.first.postedAt }))
        var running = 0L
        var td = 0L
        var tc = 0L
        val rows = rowsL.map { (e, l) ->
            running += l.debitMinor - l.creditMinor
            td += l.debitMinor
            tc += l.creditMinor
            listOf(
                Fmt.date(e.date), e.entryNo, e.description + if (l.memo.isNotBlank()) " — ${l.memo}" else "",
                if (l.debitMinor > 0) Fmt.amount(l.debitMinor) else "—",
                if (l.creditMinor > 0) Fmt.amount(l.creditMinor) else "—",
                Fmt.amount(running),
            )
        }
        return ReportTable(
            "كشف حساب: ${acc.code} ${acc.nameAr}", "${Fmt.date(from)} — ${Fmt.date(to)}",
            listOf("التاريخ", "رقم القيد", "البيان", "مدين", "دائن", "الرصيد"), rows,
            listOf("إجمالي المدين" to Fmt.money(td, "YER"), "إجمالي الدائن" to Fmt.money(tc, "YER"), "الرصيد" to Fmt.money(running, "YER")),
            generatedBy = by, weights = listOf(0.9f, 1.1f, 2.6f, 1f, 1f, 1.1f),
        )
    }

    private fun trialBalance(data: ReportData, by: String): ReportTable {
        val entryIds = data.entries.map { it.id }.toSet()
        val agg = data.lines.filter { it.entryId in entryIds }.groupBy { it.accountId }
        var td = 0L
        var tc = 0L
        val rows = data.accounts.mapNotNull { acc ->
            val ls = agg[acc.id] ?: return@mapNotNull null
            val d = ls.sumOf { it.debitMinor }
            val c = ls.sumOf { it.creditMinor }
            if (d == 0L && c == 0L) return@mapNotNull null
            td += d
            tc += c
            listOf(acc.code, acc.nameAr, Fmt.amount(d), Fmt.amount(c), Fmt.amount(d - c))
        }
        return ReportTable(
            "ميزان المراجعة", "جميع القيود المُرحّلة — بالريال اليمني (العملة الأساس)",
            listOf("الرمز", "الحساب", "مدين", "دائن", "الرصيد"), rows,
            listOf("إجمالي المدين" to Fmt.money(td, "YER"), "إجمالي الدائن" to Fmt.money(tc, "YER"), "الفرق" to Fmt.money(td - tc, "YER")),
            generatedBy = by, weights = listOf(0.8f, 2.4f, 1.2f, 1.2f, 1.2f),
        )
    }

    private fun expensesByBudget(data: ReportData, from: Long, to: Long, by: String): ReportTable {
        val expenseIds = data.accounts.filter { it.type == "EXPENSE" }.map { it.id }.toSet()
        val entryById = data.entries.associateBy { it.id }
        val sums = mutableMapOf<String, Long>()
        data.lines.forEach { l ->
            if (l.accountId in expenseIds && l.budgetLineId != null) {
                val e = entryById[l.entryId] ?: return@forEach
                if (e.date in from..to) sums[l.budgetLineId!!] = (sums[l.budgetLineId!!] ?: 0L) + l.debitMinor
            }
        }
        var ta = 0L
        var ts = 0L
        val rows = data.budgetLines.sortedBy { it.code }.map { b ->
            val spent = sums[b.id] ?: 0L
            ta += b.allocatedMinor
            ts += spent
            val pct = if (b.allocatedMinor > 0) spent * 100.0 / b.allocatedMinor else 0.0
            listOf(b.code, b.nameAr, Fmt.amount(b.allocatedMinor), Fmt.amount(spent), Fmt.amount(b.allocatedMinor - spent), String.format(Locale.US, "%.1f%%", pct))
        }
        return ReportTable(
            "المصروفات حسب بنود الموازنة", "${Fmt.date(from)} — ${Fmt.date(to)} — بالريال اليمني",
            listOf("رمز البند", "بند الموازنة", "المخصص", "المصروف", "المتبقي", "النسبة"), rows,
            listOf("إجمالي المخصص" to Fmt.money(ta, "YER"), "إجمالي المصروف" to Fmt.money(ts, "YER"), "إجمالي المتبقي" to Fmt.money(ta - ts, "YER")),
            generatedBy = by, weights = listOf(0.8f, 2.2f, 1.1f, 1.1f, 1.1f, 0.8f),
        )
    }

    private fun custodyOutstanding(data: ReportData, today: Long, by: String): ReportTable {
        val list = data.custodies.filter { it.status == K.DISBURSED }.sortedBy { it.dueDate }
        var totalYer = 0L
        var overdueCount = 0
        val rows = list.map { c ->
            val overdue = c.dueDate < today
            if (overdue) overdueCount++
            val days = if (overdue) ((today - c.dueDate) / 86_400_000L).toInt() else 0
            totalYer += Fmt.baseFrom(c.amountMinor, c.rateMicros)
            listOf(
                c.officialNo ?: "—", c.beneficiaryName, c.purpose, Currency.of(c.currency).label,
                Fmt.amount(c.amountMinor), Fmt.date(c.dueDate), if (overdue) "متأخرة" else "جارية",
                if (overdue) "$days يوم" else "—",
            )
        }
        return ReportTable(
            "العهد القائمة", "العهد المصروفة وغير المسواة حتى ${Fmt.date(today)}",
            listOf("رقم العهدة", "المستفيد", "الغرض", "العملة", "المبلغ", "الاستحقاق", "الحالة", "التأخير"), rows,
            listOf("عدد العهد القائمة" to "${list.size}", "العهد المتأخرة" to "$overdueCount", "إجمالي القيمة (بالريال اليمني)" to Fmt.money(totalYer, "YER")),
            generatedBy = by, weights = listOf(1f, 1.4f, 2f, 0.9f, 1f, 1f, 0.8f, 0.8f),
        )
    }

    private fun debtsReport(data: ReportData, today: Long, by: String): ReportTable {
        val list = data.debts.filter { it.status == K.OPEN || it.status == K.PARTIAL || it.status == K.SETTLED }.sortedBy { it.dueDate }
        var recYer = 0L
        var payYer = 0L
        var overdueYer = 0L
        val rows = list.map { d ->
            val remaining = (d.amountMinor - d.paidMinor).coerceAtLeast(0L)
            val overdue = remaining > 0 && d.dueDate < today
            val remYer = Fmt.baseFrom(remaining, d.rateMicros)
            if (d.direction == K.RECEIVABLE) recYer += remYer else payYer += remYer
            if (overdue) overdueYer += remYer
            val age = if (remaining > 0) (((today - d.dueDate).coerceAtLeast(0L)) / 86_400_000L).toInt() else 0
            listOf(
                if (d.direction == K.RECEIVABLE) "ذمة مدينة (عميل)" else "ذمة دائنة (مورد)",
                d.partyName, d.description, Currency.of(d.currency).symbol, Fmt.amount(d.amountMinor), Fmt.amount(d.paidMinor),
                Fmt.amount(remaining), Fmt.date(d.dueDate), statusLabel(d.status), if (age > 0 && remaining > 0) "$age يوم" else "—",
            )
        }
        return ReportTable(
            "تقرير الديون والأطراف", "الذمم المدينة والدائنة وأعمارها حتى ${Fmt.date(today)}",
            listOf("النوع", "الطرف", "البيان", "العملة", "المبلغ", "المسدد", "المتبقي", "الاستحقاق", "الحالة", "التأخير"), rows,
            listOf("إجمالي الذمم المدينة المتبقية" to Fmt.money(recYer, "YER"), "إجمالي الذمم الدائنة المتبقية" to Fmt.money(payYer, "YER"), "المتأخر (بالريال اليمني)" to Fmt.money(overdueYer, "YER")),
            generatedBy = by, weights = listOf(1.3f, 1.4f, 1.8f, 0.6f, 1f, 1f, 1f, 0.9f, 0.8f, 0.7f),
        )
    }

    private fun selfApprovedReport(data: ReportData, by: String): ReportTable {
        val rows = mutableListOf<List<String>>()
        var count = 0
        data.vouchers.filter { it.selfApproved }.sortedBy { it.docDate }.forEach { v ->
            count++
            rows += listOf("سند — ${voucherDisplayType(v)}", v.officialNo ?: v.clientRef, v.createdByName, Fmt.date(v.docDate), Fmt.money(v.amountMinor, v.currency), "معتمد ذاتياً")
        }
        data.custodies.filter { it.selfApproved }.forEach { c ->
            count++
            rows += listOf("عهدة", c.officialNo ?: "—", c.requestedByName, Fmt.date(c.createdAt), Fmt.money(c.amountMinor, c.currency), "معتمد ذاتياً")
        }
        data.debts.filter { it.selfApproved }.forEach { d ->
            count++
            rows += listOf("استحقاق دين", d.officialNo ?: "—", d.createdByName, Fmt.date(d.date), Fmt.money(d.amountMinor, d.currency), "معتمد ذاتياً")
        }
        data.cashCounts.filter { it.selfApproved }.forEach { c ->
            count++
            rows += listOf("محضر جرد", c.officialNo ?: "—", c.createdByName, Fmt.date(c.countDate), "—", "معتمد ذاتياً")
        }
        val permChanges = data.audit.filter { it.action == "منح صلاحية" || it.action == "سحب صلاحية" }
        permChanges.sortedByDescending { it.timestamp }.forEach { a ->
            rows += listOf("تغيير صلاحية — ${a.action}", a.entityRef.ifBlank { "—" }, a.userName, Fmt.dateTime(a.timestamp), "—", a.details)
        }
        return ReportTable(
            "تقرير الاعتماد الذاتي وتغييرات الصلاحيات", "السندات المعتمدة ذاتياً وكل منح أو سحب للصلاحيات (للمراجع)",
            listOf("النوع", "المرجع", "المستخدم", "التاريخ", "المبلغ", "التفاصيل"), rows,
            listOf("عدد الاعتمادات الذاتية" to "$count", "عدد تغييرات الصلاحيات" to "${permChanges.size}"),
            generatedBy = by, weights = listOf(1.4f, 1.1f, 0.9f, 1f, 1f, 2.6f),
        )
    }

    private fun auditReport(data: ReportData, by: String): ReportTable {
        val rows = data.audit.sortedByDescending { it.timestamp }.map { a ->
            listOf(Fmt.dateTime(a.timestamp), a.userName, a.roleName, a.deviceName.ifBlank { "—" }, a.action, a.module, a.details)
        }
        return ReportTable(
            "سجل التدقيق", "كل العمليات: من، متى، ومن أي جهاز",
            listOf("الوقت", "المستخدم", "الدور", "الجهاز", "الإجراء", "الوحدة", "التفاصيل"), rows,
            listOf("عدد السجلات" to "${rows.size}"), generatedBy = by,
            weights = listOf(1.2f, 0.9f, 0.9f, 0.9f, 0.9f, 0.8f, 3f),
        )
    }
}

object Exporter {
    fun exportDir(context: Context): File = File(context.filesDir, "exports").apply { mkdirs() }

    private fun xmlEscape(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    fun exportPdf(context: Context, table: ReportTable): File {
        val doc = PdfDocument()
        val pageW = 595
        val pageH = 842
        val margin = 26f
        val contentW = pageW - margin * 2
        val weights = table.weights?.takeIf { it.size == table.columns.size } ?: List(table.columns.size) { 1f }
        val totalW = weights.sum().coerceAtLeast(0.01f)
        val colW = weights.map { it / totalW * contentW }
        val rowH = 17f
        val titlePaint = TextPaint().apply { color = Color.rgb(15, 76, 92); textSize = 15f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.RIGHT }
        val subPaint = TextPaint().apply { color = Color.rgb(90, 100, 105); textSize = 8.5f; textAlign = Paint.Align.RIGHT }
        val leftPaint = TextPaint().apply { color = Color.rgb(90, 100, 105); textSize = 8.5f; textAlign = Paint.Align.LEFT }
        val hdrPaint = TextPaint().apply { color = Color.WHITE; textSize = 8.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.RIGHT }
        val cellPaint = TextPaint().apply { color = Color.rgb(30, 35, 38); textSize = 8f; textAlign = Paint.Align.RIGHT }
        val boldCell = TextPaint().apply { color = Color.rgb(15, 76, 92); textSize = 8f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.RIGHT }
        val footerPaint = TextPaint().apply { color = Color.rgb(120, 125, 130); textSize = 7.5f; textAlign = Paint.Align.RIGHT }
        val footerLeft = TextPaint().apply { color = Color.rgb(120, 125, 130); textSize = 7.5f; textAlign = Paint.Align.LEFT }
        val headerBg = Paint().apply { color = Color.rgb(15, 76, 92) }
        val altBg = Paint().apply { color = Color.rgb(243, 247, 246) }
        val sectionBg = Paint().apply { color = Color.rgb(226, 238, 235) }
        val rule = Paint().apply { color = Color.rgb(15, 76, 92); strokeWidth = 1.2f }
        val grid = Paint().apply { color = Color.rgb(215, 222, 220); strokeWidth = 0.6f }

        var pageNo = 0
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var y = 0f

        fun drawCells(c: Canvas, cells: List<String>, top: Float, paint: TextPaint) {
            var xRight = pageW - margin
            for (i in cells.indices) {
                val w = colW.getOrElse(i) { 0f }
                val txt = TextUtils.ellipsize(cells[i], paint, (w - 6f).coerceAtLeast(4f), TextUtils.TruncateAt.END).toString()
                c.drawText(txt, xRight - 3f, top + 12f, paint)
                xRight -= w
            }
        }

        fun startPage() {
            pageNo++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
            page = p
            val c = p.canvas
            canvas = c
            c.drawColor(Color.WHITE)
            c.drawText("نظام إدارة الصندوق", pageW - margin, margin + 12f, titlePaint)
            c.drawText(table.title, pageW - margin, margin + 28f, TextPaint(titlePaint).apply { textSize = 12f })
            c.drawText(table.subtitle, pageW - margin, margin + 40f, subPaint)
            c.drawText("تاريخ الإصدار: ${Fmt.dateTime(table.generatedAt)}", margin, margin + 12f, leftPaint)
            if (table.generatedBy.isNotBlank()) c.drawText("أُعد بواسطة: ${table.generatedBy}", margin, margin + 24f, leftPaint)
            c.drawLine(margin, margin + 46f, pageW - margin, margin + 46f, rule)
            y = margin + 54f
            c.drawRect(margin, y, pageW - margin, y + rowH, headerBg)
            drawCells(c, table.columns, y, hdrPaint)
            y += rowH
        }

        fun finishPage() {
            val p = page ?: return
            val c = p.canvas
            c.drawLine(margin, pageH - margin - 16f, pageW - margin, pageH - margin - 16f, grid)
            c.drawText("نظام إدارة الصندوق — إعداد أحمد، ديسمبر 2026", pageW - margin, pageH - margin - 4f, footerPaint)
            c.drawText("صفحة $pageNo", margin, pageH - margin - 4f, footerLeft)
            doc.finishPage(p)
        }

        startPage()
        val c0 = canvas!!
        if (table.rows.isEmpty()) {
            c0.drawText("لا توجد بيانات ضمن النطاق المحدد", pageW - margin - 4f, y + 16f, cellPaint)
            y += rowH
        }
        table.rows.forEachIndexed { idx, row ->
            if (y + rowH > pageH - margin - 26f) {
                finishPage()
                startPage()
            }
            val c = canvas!!
            val isSection = row.isNotEmpty() && row[0].startsWith("◆")
            if (isSection) {
                c.drawRect(margin, y, pageW - margin, y + rowH, sectionBg)
                c.drawText(row[0], pageW - margin - 4f, y + 12f, boldCell)
            } else {
                if (idx % 2 == 1) c.drawRect(margin, y, pageW - margin, y + rowH, altBg)
                drawCells(c, row, y, cellPaint)
            }
            c.drawLine(margin, y + rowH, pageW - margin, y + rowH, grid)
            y += rowH
        }
        if (table.summary.isNotEmpty()) {
            if (y + rowH * (table.summary.size + 1) > pageH - margin - 26f) {
                finishPage()
                startPage()
            }
            val c = canvas!!
            y += 6f
            table.summary.forEach { (k, v) ->
                if (y + rowH > pageH - margin - 26f) {
                    finishPage()
                    startPage()
                }
                val cc = canvas!!
                cc.drawText(k, pageW - margin - 4f, y + 12f, boldCell)
                cc.drawText(v, margin + 4f, y + 12f, boldCell)
                y += rowH
            }
        }
        finishPage()
        val f = File(exportDir(context), "report-${System.currentTimeMillis()}.pdf")
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        return f
    }

    fun exportExcel(context: Context, table: ReportTable): File {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<?mso-application progid=\"Excel.Sheet\"?>\n")
        sb.append("<Workbook xmlns=\"urn:schemas-microsoft-com:office:spreadsheet\" xmlns:ss=\"urn:schemas-microsoft-com:office:spreadsheet\">\n")
        sb.append("<Styles>")
        sb.append("<Style ss:ID=\"t\"><Font ss:Bold=\"1\" ss:Size=\"14\" ss:Color=\"#0F4C5C\"/></Style>")
        sb.append("<Style ss:ID=\"s\"><Font ss:Size=\"10\" ss:Color=\"#555555\"/></Style>")
        sb.append("<Style ss:ID=\"h\"><Font ss:Bold=\"1\" ss:Color=\"#FFFFFF\"/><Interior ss:Color=\"#0F4C5C\" ss:Pattern=\"Solid\"/><Alignment ss:Horizontal=\"Right\" ss:Vertical=\"Center\"/></Style>")
        sb.append("<Style ss:ID=\"c\"><Alignment ss:Horizontal=\"Right\" ss:Vertical=\"Center\"/><Borders><Border ss:Position=\"Bottom\" ss:LineStyle=\"Continuous\" ss:Weight=\"1\" ss:Color=\"#DDE5E2\"/></Borders></Style>")
        sb.append("<Style ss:ID=\"b\"><Font ss:Bold=\"1\" ss:Color=\"#0F4C5C\"/><Alignment ss:Horizontal=\"Right\"/></Style>")
        sb.append("</Styles>\n<Worksheet ss:Name=\"التقرير\"><Table>\n")
        repeat(table.columns.size) { sb.append("<Column ss:Width=\"115\"/>\n") }
        fun row(cells: List<String>, style: String) {
            sb.append("<Row>")
            cells.forEach { cell -> sb.append("<Cell ss:StyleID=\"").append(style).append("\"><Data ss:Type=\"String\">").append(xmlEscape(cell)).append("</Data></Cell>") }
            sb.append("</Row>\n")
        }
        row(listOf(table.title), "t")
        row(listOf(table.subtitle), "s")
        row(listOf("تاريخ الإصدار: ${Fmt.dateTime(table.generatedAt)}" + if (table.generatedBy.isNotBlank()) " — أُعد بواسطة: ${table.generatedBy}" else ""), "s")
        row(listOf(""), "c")
        row(table.columns, "h")
        table.rows.forEach { row(it, "c") }
        row(listOf(""), "c")
        table.summary.forEach { (k, v) -> row(listOf(k, v), "b") }
        sb.append("</Table><WorksheetOptions xmlns=\"urn:schemas-microsoft-com:office:excel\"><DisplayRightToLeft/></WorksheetOptions></Worksheet></Workbook>")
        val f = File(exportDir(context), "report-${System.currentTimeMillis()}.xls")
        f.writeText(sb.toString(), Charsets.UTF_8)
        return f
    }

    fun shareFile(context: Context, file: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "مشاركة الملف").apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(chooser)
        } catch (t: Throwable) {
            // ignore share failures (no share target available)
        }
    }
}

@Serializable
data class BackupBundle(
    val version: Int = 1,
    val exportedAt: Long = 0L,
    val users: List<UserEntity> = emptyList(),
    val roles: List<RoleEntity> = emptyList(),
    val devices: List<DeviceEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val budgetLines: List<BudgetLineEntity> = emptyList(),
    val parties: List<PartyEntity> = emptyList(),
    val vouchers: List<VoucherEntity> = emptyList(),
    val entries: List<JournalEntryEntity> = emptyList(),
    val lines: List<JournalLineEntity> = emptyList(),
    val cashBalances: List<CashBalanceEntity> = emptyList(),
    val debts: List<DebtEntity> = emptyList(),
    val custodies: List<CustodyEntity> = emptyList(),
    val cashCounts: List<CashCountEntity> = emptyList(),
    val dailyCloses: List<DailyCloseEntity> = emptyList(),
    val audit: List<AuditEntity> = emptyList(),
    val sequences: List<SequenceEntity> = emptyList(),
    val settings: List<SettingEntity> = emptyList(),
)

object BackupManager {
    fun backupDir(context: Context): File = File(context.filesDir, "backups").apply { mkdirs() }

    suspend fun buildJson(dao: AppDao): String {
        val bundle = BackupBundle(
            exportedAt = System.currentTimeMillis(),
            users = dao.getUsers(), roles = dao.getRoles(), devices = dao.getDevices(), accounts = dao.getAccounts(),
            budgetLines = dao.getBudgetLines(), parties = dao.getParties(), vouchers = dao.getVouchers(),
            entries = dao.getEntries(), lines = dao.getLines(), cashBalances = dao.getCash(),
            debts = dao.getDebts(), custodies = dao.getCustodies(), cashCounts = dao.getCashCounts(),
            dailyCloses = dao.getCloses(), audit = dao.getAudit(), sequences = dao.getSequences(), settings = dao.getSettings(),
        )
        return AppJson.json.encodeToString(bundle)
    }

    /** Daily encrypted backup kept in app-private storage (AES-GCM keyed by Android Keystore). */
    suspend fun writeDailyBackup(context: Context, dao: AppDao): File {
        val json = buildJson(dao)
        val enc = KeystoreHelper.encrypt(json.toByteArray(Charsets.UTF_8))
        val f = File(backupDir(context), "backup-${Fmt.dayKey(System.currentTimeMillis())}.enc")
        f.writeBytes(enc)
        backupDir(context).listFiles()?.filter { it.name.startsWith("backup-") }?.sortedByDescending { it.name }?.drop(7)?.forEach { it.delete() }
        return f
    }

    /** Plain exported copy (JSON) that the entity keeps outside the app. */
    suspend fun writeExportCopy(context: Context, dao: AppDao): File {
        val json = buildJson(dao)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val f = File(Exporter.exportDir(context), "fund-export-$stamp.json")
        f.writeText(json, Charsets.UTF_8)
        return f
    }
}
