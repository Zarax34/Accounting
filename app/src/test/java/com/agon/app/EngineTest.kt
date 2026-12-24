package com.agon.app

import com.agon.app.data.Action
import com.agon.app.data.AppRepository
import com.agon.app.data.Ids
import com.agon.app.data.AppJson
import com.agon.app.data.Currency
import com.agon.app.data.DomainException
import com.agon.app.data.Fmt
import com.agon.app.data.K
import com.agon.app.data.ManualLineDto
import com.agon.app.data.Module
import com.agon.app.data.RoleEntity
import com.agon.app.data.SettlementLineDto
import com.agon.app.data.UserEntity
import com.agon.app.data.VoucherEntity
import com.agon.app.data.can
import com.agon.app.data.effectsOf
import com.agon.app.data.limits
import com.agon.app.data.perms
import com.agon.app.data.seedDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Calendar

class EngineTest {

    private class Env {
        val dao = FakeDao()
        val repo = AppRepository(dao)
        lateinit var device: com.agon.app.data.DeviceEntity
        lateinit var admin: UserEntity
        lateinit var cashier: UserEntity
        lateinit var accountant: UserEntity
        lateinit var manager: UserEntity
        lateinit var auditor: UserEntity
    }

    private fun env(): Env = runBlocking {
        val e = Env()
        e.device = e.repo.bootstrap("dev-test", "جهاز الاختبار")
        e.admin = e.dao.getUserByUsername("admin")!!
        e.cashier = e.dao.getUserByUsername("cashier")!!
        e.accountant = e.dao.getUserByUsername("accountant")!!
        e.manager = e.dao.getUserByUsername("manager")!!
        e.auditor = e.dao.getUserByUsername("auditor")!!
        e
    }

    private fun date(year: Int, month: Int, day: Int): Long {
        val c = Calendar.getInstance()
        c.set(year, month - 1, day, 12, 0, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    private fun balance(e: Env, currency: String): Long = runBlocking { e.dao.getCashBalance(currency)?.balanceMinor ?: 0L }

    private fun payment(e: Env, user: UserEntity, amountMinor: Long, day: Long, currency: Currency = Currency.YER, counter: String = "acc-5011", budget: String? = "b-0101"): VoucherEntity = runBlocking {
        e.repo.buildVoucher(
            null, K.PAYMENT, user, e.device, day, currency, amountMinor, e.repo.rateMicros(currency.code),
            counterAccountId = counter, budgetLineId = budget, description = "مصروف اختبار", beneficiary = "مستفيد اختبار",
        )
    }

    private fun receipt(e: Env, user: UserEntity, amountMinor: Long, day: Long, currency: Currency = Currency.YER, counter: String = K.ACC_REVENUE): VoucherEntity = runBlocking {
        e.repo.buildVoucher(
            null, K.RECEIPT, user, e.device, day, currency, amountMinor, e.repo.rateMicros(currency.code),
            counterAccountId = counter, description = "قبض اختبار", beneficiary = "دافع اختبار",
        )
    }

    @Test
    fun seedProducesConsistentBalancedBooks() = runBlocking {
        val e = env()
        // Opening 12,500,000.00 YER + seeded movements => 16,022,500.00 YER
        assertEquals(1_602_250_000L, balance(e, "YER"))
        assertEquals(10_000_000L, balance(e, "SAR"))
        assertEquals(1_580_000L, balance(e, "USD"))

        // Every journal entry is balanced
        val entries = e.dao.getEntries()
        assertTrue(entries.size > 10)
        val lines = e.dao.getLines()
        entries.forEach { en ->
            val ls = lines.filter { it.entryId == en.id }
            val d = ls.sumOf { it.debitMinor }
            val c = ls.sumOf { it.creditMinor }
            assertEquals("القيد ${en.entryNo} غير متوازن", d, c)
            assertTrue(d > 0)
        }

        // Cash balances equal opening + effects of approved/reversed vouchers
        val vouchers = e.dao.getVouchers()
        val byId = vouchers.associateBy { it.id }
        val opening = mapOf("YER" to 1_250_000_000L, "SAR" to 8_500_000L, "USD" to 2_200_000L)
        Currency.entries.forEach { cur ->
            val effects = vouchers.filter { it.status == K.APPROVED || it.status == K.REVERSED }
                .flatMap { effectsOf(it, byId) }.filter { it.first == cur.code }.sumOf { it.second }
            assertEquals("رصيد ${cur.code} لا يطابق القيود", (opening[cur.code] ?: 0L) + effects, balance(e, cur.code))
        }

        // Official numbers are unique and gap-free per prefix
        val numbers = vouchers.mapNotNull { it.officialNo }
        assertEquals(numbers.size, numbers.toSet().size)
        val paymentNos = vouchers.filter { it.type == K.PAYMENT && it.officialNo != null }.map { it.officialNo!! }.sorted()
        assertEquals("صرف-2026-0001", paymentNos.first())
        assertEquals((1..paymentNos.size).map { "صرف-2026-" + it.toString().padStart(4, '0') }, paymentNos)

        // Seed contains a pending approval, a local draft, a self-approved voucher and a closed day
        assertTrue(vouchers.any { it.status == K.PENDING_APPROVAL })
        assertTrue(vouchers.any { it.status == K.LOCAL_DRAFT })
        assertTrue(vouchers.any { it.selfApproved })
        assertNotNull(e.dao.getClose("2026-12-17"))
        assertTrue(e.dao.getCustodies().any { it.status == K.DISBURSED && it.dueDate < System.currentTimeMillis() })
        assertTrue(e.dao.getCustodies().any { it.status == K.SETTLED })
        assertTrue(e.dao.getDebts().any { it.status == K.PARTIAL })
    }

    @Test
    fun syncProcessesDraftAndManagerSelfApprovesWithinLimit() = runBlocking {
        val e = env()
        val outcome = e.repo.syncPending(e.admin, e.device, "اختبار")
        assertEquals(1, outcome.processed)
        assertEquals(0, outcome.failed)
        assertTrue(e.dao.getVouchers().none { it.status == K.LOCAL_DRAFT })
        val synced = e.dao.getVouchers().first { it.createdBy == e.cashier.id && it.description.contains("تجديد اشتراك") }
        assertEquals(K.PENDING_APPROVAL, synced.status)
        assertNotNull(synced.officialNo)

        val before = balance(e, "YER")
        val v = payment(e, e.manager, 10_000_000L, date(2026, 12, 21))
        e.repo.saveVoucherDraft(v, e.manager, e.device)
        e.repo.syncPending(e.manager, e.device, "اختبار")
        val posted = e.dao.getVoucher(v.id)!!
        assertEquals(K.APPROVED, posted.status)
        assertTrue(posted.selfApproved)
        assertEquals(e.manager.id, posted.approvedBy)
        assertNotNull(posted.entryId)
        assertEquals(before - 10_000_000L, balance(e, "YER"))
        assertTrue(e.dao.getAudit().any { it.action == "اعتماد ذاتي" && it.entityRef == posted.officialNo })
    }

    @Test
    fun preventSelfApprovalRequiresAnotherApprover() = runBlocking {
        val e = env()
        e.repo.setSetting(K.SETTING_PREVENT_SELF, "true")
        val v = payment(e, e.manager, 5_000_000L, date(2026, 12, 21))
        e.repo.saveVoucherDraft(v, e.manager, e.device)
        e.repo.syncPending(e.manager, e.device, "اختبار")
        val pending = e.dao.getVoucher(v.id)!!
        assertEquals(K.PENDING_APPROVAL, pending.status)
        assertFalse(pending.selfApproved)

        try {
            e.repo.approveVoucher(v.id, e.manager, e.device)
            fail("يجب منع الاعتماد الذاتي عند تفعيله")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("منع الاعتماد الذاتي"))
        }

        // A second authorized manager can approve
        val second = e.repo.createUser("manager2", "مدير ثانٍ", "المدير المخول", "role-manager", "123456", e.admin, e.device)
        e.repo.saveUser(second.copy(limitsJson = AppJson.limitsToJson(mapOf(Currency.YER to 500_000_000L))), e.admin, e.device)
        val secondMgr = e.dao.getUser(second.id)!!
        val approved = e.repo.approveVoucher(v.id, secondMgr, e.device)
        assertEquals(K.APPROVED, approved.status)
        assertFalse(approved.selfApproved)
    }

    @Test
    fun paymentOverBalanceFailsSyncWithReason() = runBlocking {
        val e = env()
        val before = balance(e, "YER")
        val v = payment(e, e.cashier, before + 100_000_000L, date(2026, 12, 21))
        e.repo.saveVoucherDraft(v, e.cashier, e.device)
        val outcome = e.repo.syncPending(e.cashier, e.device, "اختبار")
        assertEquals(1, outcome.failed)
        val failed = e.dao.getVoucher(v.id)!!
        assertEquals(K.SYNC_FAILED, failed.status)
        assertTrue(failed.syncError!!.contains("الرصيد غير كافٍ"))
        assertNull(failed.officialNo)
        assertEquals(before, balance(e, "YER"))
    }

    @Test
    fun approvalEnforcesPermissionsAndLimits() = runBlocking {
        val e = env()
        val v = payment(e, e.cashier, 300_000_000L, date(2026, 12, 21)) // 3,000,000.00 YER
        e.repo.saveVoucherDraft(v, e.cashier, e.device)
        e.repo.syncPending(e.cashier, e.device, "اختبار")
        assertEquals(K.PENDING_APPROVAL, e.dao.getVoucher(v.id)!!.status)

        try {
            e.repo.approveVoucher(v.id, e.cashier, e.device)
            fail("أمين الصندوق لا يملك صلاحية الاعتماد")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("صلاحية الاعتماد"))
        }
        try {
            e.repo.approveVoucher(v.id, e.auditor, e.device)
            fail("المراجع للاطلاع فقط")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("صلاحية الاعتماد"))
        }
        // A voucher above the manager's limit must be blocked for the manager too
        val big = payment(e, e.cashier, 600_000_000L, date(2026, 12, 21)) // 6,000,000 > 5,000,000 limit
        e.repo.saveVoucherDraft(big, e.cashier, e.device)
        e.repo.syncPending(e.cashier, e.device, "اختبار")
        try {
            e.repo.approveVoucher(big.id, e.manager, e.device)
            fail("المبلغ يتجاوز سقف المدير")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("سقف اعتمادك"))
        }
        val beforeApprove = balance(e, "YER")
        val approved = e.repo.approveVoucher(v.id, e.manager, e.device)
        assertEquals(K.APPROVED, approved.status)
        assertEquals(beforeApprove - 300_000_000L, balance(e, "YER"))
    }

    @Test
    fun reversalRestoresBalancesAndCannotBeRepeated() = runBlocking {
        val e = env()
        val before = balance(e, "YER")
        val v = payment(e, e.manager, 5_000_000L, date(2026, 12, 21))
        e.repo.saveVoucherDraft(v, e.manager, e.device)
        e.repo.syncPending(e.manager, e.device, "اختبار")
        val posted = e.dao.getVoucher(v.id)!!
        assertEquals(K.APPROVED, posted.status)
        assertEquals(before - 5_000_000L, balance(e, "YER"))

        val rev = e.repo.reverseVoucher(v.id, e.manager, "خطأ في المبلغ", e.device)
        assertEquals("عكس-2026-0001", rev.officialNo)
        assertEquals(v.id, rev.reversesVoucherId)
        assertEquals(K.REVERSED, e.dao.getVoucher(v.id)!!.status)
        assertEquals(rev.id, e.dao.getVoucher(v.id)!!.reversedByVoucherId)
        assertEquals(before, balance(e, "YER"))
        assertEquals("REVERSED", e.dao.getEntry(posted.entryId!!)!!.status)
        val revLines = e.dao.getLinesForEntry(rev.entryId!!)
        val origLines = e.dao.getLinesForEntry(posted.entryId!!)
        assertEquals(origLines.sumOf { it.debitMinor }, revLines.sumOf { it.creditMinor })
        assertEquals(origLines.sumOf { it.creditMinor }, revLines.sumOf { it.debitMinor })

        try {
            e.repo.reverseVoucher(v.id, e.manager, "مرة أخرى", e.device)
            fail("لا يجوز عكس السند مرتين")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("مسبقاً"))
        }
        // Cashier cannot reverse
        val v2 = payment(e, e.manager, 4_000_000L, date(2026, 12, 21))
        e.repo.saveVoucherDraft(v2, e.manager, e.device)
        e.repo.syncPending(e.manager, e.device, "اختبار")
        try {
            e.repo.reverseVoucher(v2.id, e.cashier, "محاولة", e.device)
            fail("أمين الصندوق لا يملك صلاحية العكس")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("صلاحية عكس القيد"))
        }
    }

    @Test
    fun custodyLifecycleRequestApproveDisburseSettle() = runBlocking {
        val e = env()
        val c = com.agon.app.data.CustodyEntity(
            id = Ids.uuid(), beneficiaryName = "مستفيد اختبار", purpose = "مصروفات ميدانية", currency = "YER",
            amountMinor = 20_000_000L, rateMicros = 1_000_000L, dueDate = Fmt.addDays(Fmt.todayNoon(), 10),
            requestedBy = e.cashier.id, requestedByName = e.cashier.fullName, createdAt = System.currentTimeMillis(),
        )
        e.repo.saveCustodyDraft(c, e.cashier, e.device)
        e.repo.syncPending(e.cashier, e.device, "اختبار")
        assertEquals(K.PENDING_APPROVAL, e.dao.getCustody(c.id)!!.status)
        assertNotNull(e.dao.getCustody(c.id)!!.officialNo)

        e.repo.approveCustody(c.id, e.manager, e.device)
        assertEquals(K.APPROVED, e.dao.getCustody(c.id)!!.status)

        val before = balance(e, "YER")
        val dv = e.repo.disburseCustody(c.id, e.cashier, e.device)
        e.repo.syncPending(e.cashier, e.device, "اختبار")
        assertEquals(K.PENDING_APPROVAL, e.dao.getVoucher(dv.id)!!.status)
        // duplicate disbursement is blocked while pending
        try {
            e.repo.disburseCustody(c.id, e.cashier, e.device)
            fail("يجب منع صرف العهدة مرتين")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("قيد الاعتماد"))
        }
        e.repo.approveVoucher(dv.id, e.manager, e.device)
        assertEquals(K.DISBURSED, e.dao.getCustody(c.id)!!.status)
        assertEquals(before - 20_000_000L, balance(e, "YER"))

        // Settlement requires attachments
        try {
            e.repo.settleCustody(c.id, listOf(SettlementLineDto("acc-5011", "b-0101", 15_000_000L, "مستلزمات")), emptyList(), "", e.cashier, e.device)
            fail("المرفقات إلزامية")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("مرفق") || ex.message!!.contains("مستند"))
        }

        val sv = e.repo.settleCustody(c.id, listOf(SettlementLineDto("acc-5011", "b-0101", 15_000_000L, "مستلزمات")), listOf("att-1"), "تسوية", e.cashier, e.device)
        e.repo.syncPending(e.cashier, e.device, "اختبار")
        assertEquals(K.PENDING_APPROVAL, e.dao.getVoucher(sv.id)!!.status)
        e.repo.approveVoucher(sv.id, e.manager, e.device)
        val settled = e.dao.getCustody(c.id)!!
        assertEquals(K.SETTLED, settled.status)
        assertEquals(15_000_000L, settled.spentMinor)
        assertEquals(5_000_000L, settled.returnedMinor)
        assertEquals(before - 15_000_000L, balance(e, "YER"))
        val entry = e.dao.getEntry(e.dao.getVoucher(sv.id)!!.entryId!!)!!
        val ls = e.dao.getLinesForEntry(entry.id)
        assertEquals(ls.sumOf { it.debitMinor }, ls.sumOf { it.creditMinor })
    }

    @Test
    fun debtLifecycleAccrualPartialAndFullSettlement() = runBlocking {
        val e = env()
        val d = com.agon.app.data.DebtEntity(
            id = Ids.uuid(), partyId = "p-1", partyName = "شركة الأمل للتجارة", direction = K.RECEIVABLE,
            description = "استحقاق اختبار", currency = "YER", amountMinor = 100_000_000L, rateMicros = 1_000_000L,
            date = date(2026, 12, 21), dueDate = date(2027, 1, 20), counterAccountId = K.ACC_REVENUE,
            createdBy = e.accountant.id, createdByName = e.accountant.fullName, createdAt = System.currentTimeMillis(),
        )
        e.repo.saveDebtDraft(d, e.accountant, e.device)
        e.repo.syncPending(e.accountant, e.device, "اختبار")
        assertEquals(K.PENDING_APPROVAL, e.dao.getDebt(d.id)!!.status)
        e.repo.approveDebt(d.id, e.manager, e.device)
        assertEquals(K.OPEN, e.dao.getDebt(d.id)!!.status)
        assertNotNull(e.dao.getDebt(d.id)!!.entryId)

        val before = balance(e, "YER")
        val pv = e.repo.payDebt(d.id, 40_000_000L, date(2026, 12, 21), "دفعة أولى", e.cashier, e.device)
        e.repo.syncPending(e.cashier, e.device, "اختبار")
        e.repo.approveVoucher(pv.id, e.manager, e.device)
        assertEquals(K.PARTIAL, e.dao.getDebt(d.id)!!.status)
        assertEquals(40_000_000L, e.dao.getDebt(d.id)!!.paidMinor)
        assertEquals(before + 40_000_000L, balance(e, "YER"))

        try {
            e.repo.payDebt(d.id, 70_000_000L, date(2026, 12, 21), "زيادة", e.cashier, e.device)
            fail("السداد يتجاوز المتبقي")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("المتبقي"))
        }
        val pv2 = e.repo.payDebt(d.id, 60_000_000L, date(2026, 12, 21), "سداد ختامي", e.cashier, e.device)
        e.repo.syncPending(e.cashier, e.device, "اختبار")
        e.repo.approveVoucher(pv2.id, e.manager, e.device)
        assertEquals(K.SETTLED, e.dao.getDebt(d.id)!!.status)
        assertEquals(100_000_000L, e.dao.getDebt(d.id)!!.paidMinor)
    }

    @Test
    fun cashCountClosesDayAndBlocksLaterMovements() = runBlocking {
        val e = env()
        val day = date(2026, 12, 20)
        val yerBefore = balance(e, "YER")
        val counted = mapOf("YER" to yerBefore - 1_000_000L, "SAR" to balance(e, "SAR"), "USD" to balance(e, "USD"))
        val cc = e.repo.saveCashCountDraft(day, counted, "عجز اختبار", e.cashier, e.device)
        e.repo.syncPending(e.cashier, e.device, "اختبار")
        assertEquals(K.PENDING_APPROVAL, e.dao.getCashCount(cc.id)!!.status)
        try {
            e.repo.approveCashCount(cc.id, e.cashier, e.device)
            fail("أمين الصندوق لا يملك صلاحية اعتماد الجرد")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("صلاحية الاعتماد"))
        }
        val approved = e.repo.approveCashCount(cc.id, e.manager, e.device)
        assertEquals(K.APPROVED, approved.status)
        assertNotNull(e.dao.getClose("2026-12-20"))
        assertEquals(yerBefore - 1_000_000L, balance(e, "YER"))
        val adj = e.dao.getVouchers().first { it.type == K.ADJUSTMENT && it.cashCountId == cc.id }
        assertEquals(K.APPROVED, adj.status)
        assertTrue(adj.officialNo!!.startsWith("جرد-2026-"))

        val late = payment(e, e.cashier, 1_000_000L, day)
        e.repo.saveVoucherDraft(late, e.cashier, e.device)
        val outcome = e.repo.syncPending(e.cashier, e.device, "اختبار")
        assertEquals(1, outcome.failed)
        assertTrue(e.dao.getVoucher(late.id)!!.syncError!!.contains("مُقفل"))
    }

    @Test
    fun offlineDraftsStayLocalUntilSync() = runBlocking {
        val e = env()
        e.repo.setSetting(K.SETTING_OFFLINE, "true")
        val v = payment(e, e.cashier, 2_000_000L, date(2026, 12, 21))
        e.repo.saveVoucherDraft(v, e.cashier, e.device)
        val offline = e.repo.syncPending(e.cashier, e.device, "اختبار")
        assertFalse(offline.ok)
        val draft = e.dao.getVoucher(v.id)!!
        assertEquals(K.LOCAL_DRAFT, draft.status)
        assertNull(draft.officialNo)

        e.repo.setSetting(K.SETTING_OFFLINE, "false")
        val online = e.repo.syncPending(e.cashier, e.device, "اختبار")
        assertTrue(online.ok)
        val synced = e.dao.getVoucher(v.id)!!
        assertEquals(K.PENDING_APPROVAL, synced.status)
        assertNotNull(synced.officialNo)
    }

    @Test
    fun manualEntriesMustBalanceAndAvoidCashAccounts() = runBlocking {
        val e = env()
        val lines = listOf(
            ManualLineDto("acc-5011", 5_000_000L, 0L, "مصروف", "b-0101"),
            ManualLineDto(K.ACC_REVENUE, 0L, 5_000_000L, "إيراد", null),
        )
        val v = e.repo.buildVoucher(null, K.MANUAL, e.accountant, e.device, date(2026, 12, 21), Currency.YER, 5_000_000L, 1_000_000L, description = "قيد يدوي اختبار", linesJson = AppJson.manualLinesToJson(lines))
        e.repo.saveVoucherDraft(v, e.accountant, e.device)
        e.repo.syncPending(e.accountant, e.device, "اختبار")
        assertEquals(K.PENDING_APPROVAL, e.dao.getVoucher(v.id)!!.status)
        assertTrue(e.dao.getVoucher(v.id)!!.officialNo!!.startsWith("قيد-2026-"))
        e.repo.approveVoucher(v.id, e.manager, e.device)
        assertEquals(K.APPROVED, e.dao.getVoucher(v.id)!!.status)

        // Unbalanced manual entry fails sync
        val bad = listOf(
            ManualLineDto("acc-5011", 5_000_000L, 0L, "", null),
            ManualLineDto(K.ACC_REVENUE, 0L, 4_000_000L, "", null),
        )
        val vb = e.repo.buildVoucher(null, K.MANUAL, e.accountant, e.device, date(2026, 12, 21), Currency.YER, 5_000_000L, 1_000_000L, description = "غير متوازن", linesJson = AppJson.manualLinesToJson(bad))
        e.repo.saveVoucherDraft(vb, e.accountant, e.device)
        e.repo.syncPending(e.accountant, e.device, "اختبار")
        assertTrue(e.dao.getVoucher(vb.id)!!.syncError!!.contains("متوازن"))

        // Manual entry touching a cash account is rejected
        val cashLines = listOf(
            ManualLineDto(K.ACC_CASH_YER, 5_000_000L, 0L, "", null),
            ManualLineDto(K.ACC_REVENUE, 0L, 5_000_000L, "", null),
        )
        val vc = e.repo.buildVoucher(null, K.MANUAL, e.accountant, e.device, date(2026, 12, 21), Currency.YER, 5_000_000L, 1_000_000L, description = "صندوق", linesJson = AppJson.manualLinesToJson(cashLines))
        e.repo.saveVoucherDraft(vc, e.accountant, e.device)
        e.repo.syncPending(e.accountant, e.device, "اختبار")
        assertTrue(e.dao.getVoucher(vc.id)!!.syncError!!.contains("حسابات الصندوق"))
    }

    @Test
    fun exchangeKeepsRateAndBalancesCurrencies() = runBlocking {
        val e = env()
        val usdBefore = balance(e, "USD")
        val yerBefore = balance(e, "YER")
        val v = e.repo.buildVoucher(
            null, K.EXCHANGE, e.cashier, e.device, date(2026, 12, 21), Currency.USD, 100_000L, 535_000_000L,
            targetCurrency = Currency.YER, targetAmountMinor = 53_500_000L, targetRateMicros = 1_000_000L, description = "مصارفة اختبار",
        )
        e.repo.saveVoucherDraft(v, e.cashier, e.device)
        e.repo.syncPending(e.cashier, e.device, "اختبار")
        e.repo.approveVoucher(v.id, e.manager, e.device)
        val posted = e.dao.getVoucher(v.id)!!
        assertEquals(K.APPROVED, posted.status)
        assertEquals(535_000_000L, posted.rateMicros)
        assertEquals(usdBefore - 100_000L, balance(e, "USD"))
        assertEquals(yerBefore + 53_500_000L, balance(e, "YER"))
        val ls = e.dao.getLinesForEntry(posted.entryId!!)
        assertEquals(ls.sumOf { it.debitMinor }, ls.sumOf { it.creditMinor })
    }

    @Test
    fun permissionGrantsAndRevocationsAreAuditedIncludingSelfGrants() = runBlocking {
        val e = env()
        val admin = e.dao.getUser(e.admin.id)!!
        val perms = admin.perms().toMutableMap()
        perms[Module.REPORTS] = (perms[Module.REPORTS] ?: emptySet()) + Action.EXPORT
        e.repo.saveUser(admin.copy(permissionsJson = AppJson.permsToJson(perms)), admin, e.device)
        val grant = e.dao.getAudit().firstOrNull { it.action == "منح صلاحية" && it.details.contains("مسؤول النظام نفسه") && it.details.contains("تصدير") }
        assertNotNull(grant)
        assertEquals("CRITICAL", grant!!.severity)

        val perms2 = perms.toMutableMap()
        perms2[Module.REPORTS] = (perms2[Module.REPORTS] ?: emptySet()) - Action.EXPORT
        e.repo.saveUser(admin.copy(permissionsJson = AppJson.permsToJson(perms2)), admin, e.device)
        assertTrue(e.dao.getAudit().any { it.action == "سحب صلاحية" && it.details.contains("مسؤول النظام نفسه") })

        // Limits change is audited too
        val cashier = e.dao.getUser(e.cashier.id)!!
        e.repo.saveUser(cashier.copy(limitsJson = AppJson.limitsToJson(mapOf(Currency.YER to 100_000_000L))), admin, e.device)
        assertTrue(e.dao.getAudit().any { it.action == "تعديل سقف اعتماد" && it.entityRef == "cashier" })
        // And the updated limit is enforced on the server side
        val updatedCashier = e.dao.getUser(e.cashier.id)!!
        assertEquals(100_000_000L, updatedCashier.limits()[Currency.YER])
        assertFalse(updatedCashier.can(Module.FUND, Action.APPROVE))
    }

    @Test
    fun userCreationAndRoleTemplatesWork() = runBlocking {
        val e = env()
        val u = e.repo.createUser("newcashier", "أمين جديد", "أمين الصندوق", "role-cashier", "secret1", e.admin, e.device)
        assertEquals("role-cashier", u.roleId)
        assertTrue(u.can(Module.FUND, Action.CREATE))
        assertFalse(u.can(Module.FUND, Action.APPROVE))
        try {
            e.repo.createUser("newcashier", "مكرر", "", "role-cashier", "secret1", e.admin, e.device)
            fail("اسم المستخدم مكرر")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("مستخدم مسبقاً"))
        }
        // Editing a role template and applying it updates assigned users
        val role = e.dao.getRole("role-auditor")!!
        val p = AppJson.permsFromJson(role.permissionsJson).toMutableMap()
        p[Module.REPORTS] = (p[Module.REPORTS] ?: emptySet()) + Action.EXPORT
        e.repo.saveRole(role.copy(permissionsJson = AppJson.permsToJson(p)), true, e.admin, e.device)
        assertTrue(e.dao.getUser(e.auditor.id)!!.can(Module.REPORTS, Action.EXPORT))
    }

    @Test
    fun deviceEnrollmentRequiresAdminApprovalAndBlockingStopsSync() = runBlocking {
        val e = env()
        val pending = e.repo.createDeviceEnrollment("جهاز جديد", e.admin, e.device)
        assertEquals(K.DEVICE_PENDING, pending.status)
        assertTrue(pending.oneTimeCode.length == 6)
        try {
            e.repo.syncPending(e.manager, pending, "اختبار")
            fail("الجهاز غير المصرح به لا يزامن")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("غير مصرّح"))
        }
        val approved = e.repo.approveDevice(pending.id, e.admin, e.device)
        assertEquals(K.DEVICE_APPROVED, approved.status)
        assertTrue(e.repo.syncPending(e.manager, approved, "اختبار").ok)

        // Blocking takes effect immediately
        val blocked = e.repo.blockDevice(pending.id, e.admin, e.device)
        assertEquals(K.DEVICE_BLOCKED, blocked.status)
        try {
            e.repo.syncPending(e.manager, blocked, "اختبار")
            fail("الجهاز الموقوف لا يزامن")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("غير مصرّح"))
        }
        // Non-admin cannot block
        try {
            e.repo.blockDevice(e.device.id, e.cashier, e.device)
            fail("أمين الصندوق لا يملك صلاحية إيقاف الأجهزة")
        } catch (ex: DomainException) {
            assertTrue(ex.message!!.contains("صلاحية"))
        }
    }
}
