package com.agon.app

import com.agon.app.data.AccountEntity
import com.agon.app.data.Action
import com.agon.app.data.AppJson
import com.agon.app.data.CashBalanceEntity
import com.agon.app.data.Currency
import com.agon.app.data.Fmt
import com.agon.app.data.JournalEntryEntity
import com.agon.app.data.JournalLineEntity
import com.agon.app.data.K
import com.agon.app.data.Module
import com.agon.app.data.ReportBuilder
import com.agon.app.data.ReportData
import com.agon.app.data.Totp
import com.agon.app.data.VoucherEntity
import com.agon.app.data.effectsOf
import com.agon.app.data.voucherDisplayType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {

    @Test
    fun totpMatchesRfc6238Vectors() {
        // RFC 6238 test key "12345678901234567890" (ASCII) encoded as Base32.
        val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        assertEquals("287082", Totp.code(secret, 59_000L))
        assertEquals("081804", Totp.code(secret, 1_111_111_109_000L))
        assertEquals("050471", Totp.code(secret, 1_111_111_111_000L))
        assertEquals("005924", Totp.code(secret, 1_234_567_890_000L))
        assertTrue(Totp.verify(secret, "287082", 59_000L))
        assertFalse(Totp.verify(secret, "000000", 59_000L))
    }

    @Test
    fun amountsAreParsedToMinorUnits() {
        assertEquals(125_050L, Fmt.parseMinor("1,250.50"))
        assertEquals(125_050L, Fmt.parseMinor("١٢٥٠٫٥٠"))
        assertEquals(100L, Fmt.parseMinor("1"))
        assertNull(Fmt.parseMinor("abc"))
        assertNull(Fmt.parseMinor("-5"))
        assertNull(Fmt.parseMinor(""))
        assertEquals("1,250.50", Fmt.amount(125_050L))
        assertEquals("0.05", Fmt.amount(5L))
    }

    @Test
    fun ratesAndBaseConversion() {
        assertEquals(535_000_000L, Fmt.parseRate("535"))
        assertEquals("535.00", Fmt.rate(535_000_000L))
        // 1,200.00 USD at 535 YER/USD = 642,000.00 YER
        assertEquals(64_200_000L, Fmt.baseFrom(120_000L, 535_000_000L))
        assertEquals(8_500_000L, Fmt.baseFrom(8_500_000L, 1_000_000L))
        val settings = mapOf(K.SETTING_RATE_USD to "535000000", K.SETTING_RATE_SAR to "143000000")
        assertEquals(1_000_000L, com.agon.app.data.rateMicrosOf("YER", settings))
        assertEquals(535_000_000L, com.agon.app.data.rateMicrosOf("USD", settings))
        assertEquals(143_000_000L, com.agon.app.data.rateMicrosOf("SAR", settings))
    }

    @Test
    fun permissionsAndLimitsRoundTrip() {
        val perms: Map<Module, Set<Action>> = mapOf(
            Module.FUND to setOf(Action.VIEW, Action.CREATE),
            Module.REPORTS to setOf(Action.VIEW, Action.EXPORT),
        )
        val json = AppJson.permsToJson(perms)
        assertEquals(perms, AppJson.permsFromJson(json))
        val limits = mapOf(Currency.YER to 500_000_000L, Currency.USD to 8_000_000L)
        assertEquals(limits, AppJson.limitsFromJson(AppJson.limitsToJson(limits)))
    }

    private fun voucher(
        id: String, type: String, date: Long, currency: String = "YER", amount: Long, delta: Long,
        targetCurrency: String? = null, targetAmount: Long = 0L, reverses: String? = null, status: String = K.APPROVED,
    ) = VoucherEntity(
        id = id, type = type, docDate = date, currency = currency, amountMinor = amount, rateMicros = 1_000_000L,
        baseAmountMinor = amount, cashDeltaMinor = delta, targetCurrency = targetCurrency, targetAmountMinor = targetAmount,
        status = status, createdBy = "u", createdByName = "مستخدم", createdAt = date, reversesVoucherId = reverses,
    )

    @Test
    fun cashEffectsHandleReceiptsExchangesAndReversals() {
        val receipt = voucher("v1", K.RECEIPT, 1000L, amount = 100_000L, delta = 100_000L)
        val exchange = voucher("v2", K.EXCHANGE, 2000L, currency = "USD", amount = 50_000L, delta = -50_000L, targetCurrency = "YER", targetAmount = 26_750_000L)
        val reversal = voucher("v3", K.RECEIPT, 3000L, amount = 100_000L, delta = -100_000L, reverses = "v1")
        val all = listOf(receipt, exchange, reversal).associateBy { it.id }

        assertEquals(listOf("YER" to 100_000L), effectsOf(receipt, all))
        assertEquals(listOf("USD" to -50_000L, "YER" to 26_750_000L), effectsOf(exchange, all))
        assertEquals(listOf("YER" to -100_000L), effectsOf(reversal, all))
        assertEquals("قيد عكسي", voucherDisplayType(reversal))
        assertEquals("سند قبض", voucherDisplayType(receipt))
    }

    @Test
    fun trialBalanceIsAlwaysBalanced() {
        val accounts = listOf(
            AccountEntity("a1", "1011", "الصندوق — ريال يمني", "ASSET", isCash = true, currency = "YER"),
            AccountEntity("a2", "4010", "إيرادات عامة", "REVENUE"),
            AccountEntity("a3", "5011", "مستلزمات مكتبية", "EXPENSE"),
        )
        val entries = listOf(
            JournalEntryEntity(id = "e1", entryNo = "JE-2026-000001", date = 1000L, description = "قبض", postedAt = 1000L),
            JournalEntryEntity(id = "e2", entryNo = "JE-2026-000002", date = 2000L, description = "صرف", postedAt = 2000L),
        )
        val lines = listOf(
            JournalLineEntity(entryId = "e1", accountId = "a1", accountCode = "1011", accountName = "الصندوق", debitMinor = 1_000_000L),
            JournalLineEntity(entryId = "e1", accountId = "a2", accountCode = "4010", accountName = "إيرادات", creditMinor = 1_000_000L),
            JournalLineEntity(entryId = "e2", accountId = "a3", accountCode = "5011", accountName = "مستلزمات", debitMinor = 300_000L),
            JournalLineEntity(entryId = "e2", accountId = "a1", accountCode = "1011", accountName = "الصندوق", creditMinor = 300_000L),
        )
        val data = ReportData(
            vouchers = emptyList(), entries = entries, lines = lines, accounts = accounts, budgetLines = emptyList(),
            custodies = emptyList(), debts = emptyList(), parties = emptyList(), cashBalances = listOf(CashBalanceEntity("YER", 700_000L)),
            settings = emptyMap(), users = emptyList(), audit = emptyList(),
        )
        val table = ReportBuilder.build(ReportBuilder.TRIAL_BALANCE, data, 0L, Long.MAX_VALUE, null, null, "مختبر")
        val diff = table.summary.first { it.first == "الفرق" }.second
        assertEquals("0.00 ر.ي", diff)
        assertEquals(3, table.rows.size)
    }

    @Test
    fun dailyCashShowsOpeningAndClosingBalances() {
        val day1 = Fmt.noon(1_767_225_600_000L) // 2026-01-01 (UTC noon-ish)
        val day2 = Fmt.addDays(day1, 1)
        val receipt = voucher("v1", K.RECEIPT, day1, amount = 100_000L, delta = 100_000L)
        val payment = voucher("v2", K.PAYMENT, day2, amount = 30_000L, delta = -30_000L)
        val data = ReportData(
            vouchers = listOf(receipt, payment), entries = emptyList(), lines = emptyList(),
            accounts = emptyList(), budgetLines = emptyList(), custodies = emptyList(), debts = emptyList(),
            parties = emptyList(), cashBalances = emptyList(), settings = emptyMap(), users = emptyList(), audit = emptyList(),
        )
        val table = ReportBuilder.build(ReportBuilder.DAILY_CASH, data, Fmt.startOfDay(day2), Fmt.endOfDay(day2), null, null, "مختبر")
        val sectionStart = table.rows.indexOfFirst { it[0] == "◆ ريال يمني" }
        val yerRows = table.rows.drop(sectionStart + 1).takeWhile { !it[0].startsWith("◆") }.filter { it[0] == Fmt.date(day2) }
        // Opening row + one payment row
        assertEquals(2, yerRows.size)
        assertEquals("1,000.00", yerRows[0][6])
        assertEquals("700.00", yerRows[1][6])
        assertTrue(table.summary.any { it.first == "رصيد ختامي — ريال يمني" && it.second == "700.00 ر.ي" })
    }

    @Test
    fun closingDayKeyUsesLocalDate() {
        val noon = Fmt.todayNoon()
        assertEquals(noon, Fmt.noon(noon))
        val picker = Fmt.noonToDatePicker(noon)
        assertEquals(noon, Fmt.datePickerToNoon(picker))
        assertEquals(Fmt.dayKey(noon), Fmt.dayKey(Fmt.datePickerToNoon(Fmt.noonToDatePicker(noon))))
    }
}
