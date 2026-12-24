package com.agon.app.data

import java.util.Calendar

private fun dateOf(year: Int, month: Int, day: Int): Long {
    val c = Calendar.getInstance()
    c.set(year, month - 1, day, 12, 0, 0)
    c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

private const val SEED_DEVICE = "seed-device"

/**
 * Seeds the demo organization: five role templates, five users, a chart of accounts,
 * budget lines, parties, opening balances, sample vouchers, debts, custodies,
 * a daily cash count and representative audit entries. No salaries or warehouses.
 */
internal suspend fun AppRepository.seedDatabase() {
    val now = System.currentTimeMillis()

    mapOf(
        K.SETTING_PREVENT_SELF to "false",
        K.SETTING_OFFLINE to "false",
        K.SETTING_LAST_SYNC to now.toString(),
        K.SETTING_RATE_USD to "535000000",
        K.SETTING_RATE_SAR to "143000000",
        K.SETTING_LOCK to "false",
        K.SETTING_PIN to "",
        K.SETTING_LAST_BACKUP to "",
        K.SETTING_SEEDED to "1",
    ).forEach { (k, v) -> dao.upsertSetting(SettingEntity(k, v)) }

    // ---------------------------------------------------------------- roles
    fun perms(vararg pairs: Pair<Module, List<Action>>): String = AppJson.permsToJson(pairs.toMap().mapValues { it.value.toSet() })
    val all = Action.entries.toList()
    val viewOnly = listOf(Action.VIEW)
    val roleAdmin = RoleEntity("role-admin", "مسؤول النظام", "يدير المستخدمين والأجهزة والصلاحيات دون أي تعديل مالي", perms(Module.FUND to viewOnly, Module.ENTRIES to viewOnly, Module.DEBTS to viewOnly, Module.CUSTODY to viewOnly, Module.REPORTS to listOf(Action.VIEW, Action.EXPORT), Module.USERS to all), true)
    val roleCashier = RoleEntity("role-cashier", "أمين الصندوق", "ينشئ سندات القبض والصرف والمصارفة ويجري الجرد اليومي", perms(Module.FUND to listOf(Action.VIEW, Action.CREATE, Action.EDIT_DRAFT), Module.ENTRIES to viewOnly, Module.DEBTS to listOf(Action.VIEW, Action.CREATE, Action.EDIT_DRAFT), Module.CUSTODY to listOf(Action.VIEW, Action.CREATE, Action.EDIT_DRAFT), Module.REPORTS to listOf(Action.VIEW, Action.EXPORT)), true)
    val roleAccountant = RoleEntity("role-accountant", "المحاسب", "يراجع القيود ويعد التقارير ويدير دليل الحسابات والقيود اليدوية", perms(Module.FUND to viewOnly, Module.ENTRIES to listOf(Action.VIEW, Action.CREATE, Action.EDIT_DRAFT, Action.REVERSE), Module.DEBTS to listOf(Action.VIEW, Action.CREATE, Action.EDIT_DRAFT), Module.CUSTODY to viewOnly, Module.REPORTS to listOf(Action.VIEW, Action.EXPORT)), true)
    val roleManager = RoleEntity("role-manager", "المدير المخول", "ينشئ ويعتمد الصرف والعهد والديون ضمن سقف الاعتماد المحدد", perms(Module.FUND to listOf(Action.VIEW, Action.CREATE, Action.EDIT_DRAFT, Action.APPROVE, Action.REVERSE), Module.ENTRIES to listOf(Action.VIEW, Action.CREATE, Action.EDIT_DRAFT, Action.APPROVE, Action.REVERSE), Module.DEBTS to listOf(Action.VIEW, Action.CREATE, Action.EDIT_DRAFT, Action.APPROVE), Module.CUSTODY to listOf(Action.VIEW, Action.CREATE, Action.EDIT_DRAFT, Action.APPROVE), Module.REPORTS to listOf(Action.VIEW, Action.EXPORT)), true)
    val roleAuditor = RoleEntity("role-auditor", "المراجع", "يطلع على كل البيانات وسجل التدقيق دون أي صلاحية تعديل", perms(Module.FUND to viewOnly, Module.ENTRIES to viewOnly, Module.DEBTS to viewOnly, Module.CUSTODY to viewOnly, Module.REPORTS to viewOnly, Module.USERS to viewOnly), true)
    listOf(roleAdmin, roleCashier, roleAccountant, roleManager, roleAuditor).forEach { dao.upsertRole(it) }

    // ---------------------------------------------------------------- users
    fun limits(yer: Long, sar: Long, usd: Long): String = AppJson.limitsToJson(mapOf(Currency.YER to yer, Currency.SAR to sar, Currency.USD to usd))
    val admin = UserEntity("u-admin", "admin", "أحمد", "مسؤول النظام", "role-admin", Hash.sha256("123456"), Totp.generateSecret(), roleAdmin.permissionsJson, limits(0, 0, 0), true, now - 5_000_000)
    val cashier = UserEntity("u-cashier", "cashier", "خالد", "أمين الصندوق", "role-cashier", Hash.sha256("123456"), Totp.generateSecret(), roleCashier.permissionsJson, limits(0, 0, 0), true, now - 4_900_000)
    val accountant = UserEntity("u-accountant", "accountant", "سالم", "المحاسب", "role-accountant", Hash.sha256("123456"), Totp.generateSecret(), roleAccountant.permissionsJson, limits(0, 0, 0), true, now - 4_800_000)
    val manager = UserEntity("u-manager", "manager", "عبدالله", "المدير المخول", "role-manager", Hash.sha256("123456"), Totp.generateSecret(), roleManager.permissionsJson, limits(500_000_000L, 30_000_000L, 8_000_000L), true, now - 4_700_000)
    val auditor = UserEntity("u-auditor", "auditor", "فهد", "المراجع", "role-auditor", Hash.sha256("123456"), Totp.generateSecret(), roleAuditor.permissionsJson, limits(0, 0, 0), true, now - 4_600_000)
    listOf(admin, cashier, accountant, manager, auditor).forEach { dao.upsertUser(it) }

    // ---------------------------------------------------------------- chart of accounts
    val accounts = listOf(
        AccountEntity("acc-1000", "1000", "الأصول", "ASSET", null, isSystem = true),
        AccountEntity("acc-1010", "1010", "النقدية", "ASSET", "acc-1000", isSystem = true),
        AccountEntity(K.ACC_CASH_YER, "1011", "الصندوق — ريال يمني", "ASSET", "acc-1010", isCash = true, currency = "YER", isSystem = true),
        AccountEntity(K.ACC_CASH_SAR, "1012", "الصندوق — ريال سعودي", "ASSET", "acc-1010", isCash = true, currency = "SAR", isSystem = true),
        AccountEntity(K.ACC_CASH_USD, "1013", "الصندوق — دولار أمريكي", "ASSET", "acc-1010", isCash = true, currency = "USD", isSystem = true),
        AccountEntity("acc-1020", "1020", "العهد والذمم المدينة", "ASSET", "acc-1000", isSystem = true),
        AccountEntity(K.ACC_CUSTODY, "1021", "عهد مؤقتة", "ASSET", "acc-1020", isSystem = true),
        AccountEntity(K.ACC_AR, "1022", "ذمم العملاء", "ASSET", "acc-1020", isSystem = true),
        AccountEntity("acc-2000", "2000", "الالتزامات", "LIABILITY", null, isSystem = true),
        AccountEntity(K.ACC_AP, "2010", "ذمم الموردين", "LIABILITY", "acc-2000", isSystem = true),
        AccountEntity("acc-3000", "3000", "حقوق الملكية", "EQUITY", null, isSystem = true),
        AccountEntity(K.ACC_OPENING, "3010", "الأرصدة الافتتاحية", "EQUITY", "acc-3000", isSystem = true),
        AccountEntity("acc-4000", "4000", "الإيرادات", "REVENUE", null, isSystem = true),
        AccountEntity(K.ACC_REVENUE, "4010", "إيرادات عامة", "REVENUE", "acc-4000", isSystem = true),
        AccountEntity("acc-4020", "4020", "إيرادات متنوعة", "REVENUE", "acc-4000", isSystem = true),
        AccountEntity(K.ACC_EXCESS, "4030", "زيادة جرد الصندوق", "REVENUE", "acc-4000", isSystem = true),
        AccountEntity(K.ACC_FX_GAIN, "4040", "أرباح فروق العملة", "REVENUE", "acc-4000", isSystem = true),
        AccountEntity("acc-5000", "5000", "المصروفات", "EXPENSE", null, isSystem = true),
        AccountEntity("acc-5010", "5010", "مصروفات تشغيلية", "EXPENSE", "acc-5000", isSystem = true),
        AccountEntity("acc-5011", "5011", "مستلزمات مكتبية", "EXPENSE", "acc-5010"),
        AccountEntity("acc-5012", "5012", "وقود وطاقة", "EXPENSE", "acc-5010"),
        AccountEntity("acc-5013", "5013", "صيانة وإصلاح", "EXPENSE", "acc-5010"),
        AccountEntity("acc-5014", "5014", "اتصالات وإنترنت", "EXPENSE", "acc-5010"),
        AccountEntity("acc-5015", "5015", "نقل ومهام", "EXPENSE", "acc-5010"),
        AccountEntity("acc-5016", "5016", "ضيافة", "EXPENSE", "acc-5010"),
        AccountEntity(K.ACC_MISC_EXPENSE, "5019", "مصروفات نقدية أخرى", "EXPENSE", "acc-5010"),
        AccountEntity(K.ACC_SHORTAGE, "5020", "عجز جرد الصندوق", "EXPENSE", "acc-5000", isSystem = true),
        AccountEntity(K.ACC_FX_LOSS, "5030", "خسائر فروق العملة", "EXPENSE", "acc-5000", isSystem = true),
    )
    accounts.forEach { dao.upsertAccount(it) }

    // ---------------------------------------------------------------- budget lines (2026)
    listOf(
        BudgetLineEntity("b-0101", "01-01", "مستلزمات ومطبوعات", 2026, 300_000_000L),
        BudgetLineEntity("b-0102", "01-02", "وقود وصيانة", 2026, 450_000_000L),
        BudgetLineEntity("b-0103", "01-03", "اتصالات وإنترنت", 2026, 120_000_000L),
        BudgetLineEntity("b-0201", "02-01", "نقل ومهام", 2026, 200_000_000L),
        BudgetLineEntity("b-0202", "02-02", "ضيافة", 2026, 60_000_000L),
        BudgetLineEntity("b-0301", "03-01", "مصروفات نقدية أخرى", 2026, 150_000_000L),
    ).forEach { dao.upsertBudgetLine(it) }

    // ---------------------------------------------------------------- parties
    val partyCustomer1 = PartyEntity("p-1", "شركة الأمل للتجارة", "CUSTOMER", "777000111", "", now)
    val partyCustomer2 = PartyEntity("p-2", "مكتب الدراسات والاستشارات", "CUSTOMER", "777000222", "", now)
    val partySupplier1 = PartyEntity("p-3", "مؤسسة النور للتوريدات", "SUPPLIER", "777000333", "", now)
    val partySupplier2 = PartyEntity("p-4", "مؤسسة الصيانة المتكاملة", "SUPPLIER", "777000444", "", now)
    listOf(partyCustomer1, partyCustomer2, partySupplier1, partySupplier2).forEach { dao.upsertParty(it) }

    // ---------------------------------------------------------------- opening balances (01/01/2026)
    dao.upsertCash(CashBalanceEntity("YER", 1_250_000_000L, 1_250_000_000L, now))
    dao.upsertCash(CashBalanceEntity("SAR", 8_500_000L, 8_500_000L, now))
    dao.upsertCash(CashBalanceEntity("USD", 2_200_000L, 2_200_000L, now))
    val openDate = dateOf(2026, 1, 1)
    val openEntryId = Ids.uuid()
    val openNo = nextNumber("JE", 2026, 6)
    dao.upsertEntry(
        JournalEntryEntity(
            id = openEntryId, entryNo = openNo, voucherId = null, voucherType = "OPENING", voucherNo = "افتتاحي",
            date = openDate, description = "الأرصدة الافتتاحية للصندوق بثلاث عملات", currency = "YER",
            rateMicros = 1_000_000L, originalAmountMinor = 3_642_500_000L, baseTotalMinor = 3_642_500_000L,
            status = "POSTED", createdBy = accountant.id, createdByName = accountant.fullName,
            approvedBy = manager.id, approvedByName = manager.fullName, createdAt = openDate, postedAt = openDate,
            deviceId = SEED_DEVICE,
        )
    )
    dao.insertLines(
        listOf(
            JournalLineEntity(entryId = openEntryId, accountId = K.ACC_CASH_YER, accountCode = "1011", accountName = "الصندوق — ريال يمني", debitMinor = 1_250_000_000L, memo = "رصيد افتتاحي", currency = "YER", originalMinor = 1_250_000_000L),
            JournalLineEntity(entryId = openEntryId, accountId = K.ACC_CASH_SAR, accountCode = "1012", accountName = "الصندوق — ريال سعودي", debitMinor = 1_215_500_000L, memo = "رصيد افتتاحي (85,000.00 × 143)", currency = "SAR", originalMinor = 8_500_000L),
            JournalLineEntity(entryId = openEntryId, accountId = K.ACC_CASH_USD, accountCode = "1013", accountName = "الصندوق — دولار أمريكي", debitMinor = 1_177_000_000L, memo = "رصيد افتتاحي (22,000.00 × 535)", currency = "USD", originalMinor = 2_200_000L),
            JournalLineEntity(entryId = openEntryId, accountId = K.ACC_OPENING, accountCode = "3010", accountName = "الأرصدة الافتتاحية", creditMinor = 3_642_500_000L, memo = "رصيد افتتاحي", currency = "YER", originalMinor = 3_642_500_000L),
        )
    )

    // ---------------------------------------------------------------- helpers
    suspend fun seedVoucher(
        type: String, date: Long, currency: Currency, amountMinor: Long, rateMicros: Long,
        creator: UserEntity, approver: UserEntity?, selfApproved: Boolean = false, status: String = K.APPROVED,
        counterAccountId: String? = null, budgetLineId: String? = null, partyId: String? = null, partyName: String = "",
        description: String = "", beneficiary: String = "", targetCurrency: Currency? = null, targetAmountMinor: Long = 0L,
        targetRateMicros: Long = 0L, debtId: String? = null, custodyId: String? = null, custodyAction: String? = null,
        settlementJson: String? = null, attachmentUris: String = "", returnedMinor: Long = 0L, overrunMinor: Long = 0L,
    ): VoucherEntity {
        val base = Fmt.baseFrom(amountMinor, rateMicros)
        val delta = when (type) {
            K.RECEIPT -> amountMinor
            K.PAYMENT, K.EXCHANGE -> -amountMinor
            K.SETTLEMENT -> returnedMinor - overrunMinor
            else -> 0L
        }
        var v = VoucherEntity(
            id = Ids.uuid(), type = type, docDate = date, currency = currency.code, amountMinor = amountMinor,
            rateMicros = rateMicros, baseAmountMinor = base, cashDeltaMinor = delta, targetCurrency = targetCurrency?.code,
            targetAmountMinor = targetAmountMinor, targetRateMicros = targetRateMicros, partyId = partyId, partyName = partyName,
            counterAccountId = counterAccountId, budgetLineId = budgetLineId, debtId = debtId, custodyId = custodyId,
            custodyAction = custodyAction, description = description, beneficiary = beneficiary, settlementJson = settlementJson,
            attachmentUris = attachmentUris, returnedMinor = returnedMinor, overrunMinor = overrunMinor, status = status,
            clientRef = "مسودة-" + Ids.ref(), createdBy = creator.id, createdByName = creator.fullName,
            createdAt = date + 3_600_000L, syncedAt = date + 3_600_000L, deviceId = SEED_DEVICE,
        )
        when (status) {
            K.APPROVED -> {
                v = v.copy(officialNo = nextNumber(prefixFor(type), Fmt.yearOf(date)))
                v = postVoucherInternal(v, approver, selfApproved, date + 7_200_000L)
            }
            K.PENDING_APPROVAL -> {
                v = v.copy(officialNo = nextNumber(prefixFor(type), Fmt.yearOf(date)), status = K.PENDING_APPROVAL)
                dao.upsertVoucher(v)
            }
            else -> dao.upsertVoucher(v)
        }
        return v
    }

    suspend fun seedDebt(party: PartyEntity, direction: String, desc: String, currency: Currency, amountMinor: Long, date: Long, dueDate: Long, counterAccountId: String, budgetLineId: String? = null): DebtEntity {
        val rate = rateMicros(currency.code)
        val no = nextNumber("دين", Fmt.yearOf(date))
        val base = Fmt.baseFrom(amountMinor, rate)
        val accs = dao.getAccounts().associateBy { it.id }
        val entryId = Ids.uuid()
        val lines = mutableListOf<JournalLineEntity>()
        if (direction == K.RECEIVABLE) {
            val ar = accs[K.ACC_AR]!!
            val counter = accs[counterAccountId]!!
            lines += JournalLineEntity(entryId = entryId, accountId = ar.id, accountCode = ar.code, accountName = ar.nameAr, debitMinor = base, memo = "استحقاق على ${party.name}", partyId = party.id, currency = currency.code, originalMinor = amountMinor)
            lines += JournalLineEntity(entryId = entryId, accountId = counter.id, accountCode = counter.code, accountName = counter.nameAr, creditMinor = base, memo = desc, partyId = party.id, currency = currency.code, originalMinor = amountMinor)
        } else {
            val ap = accs[K.ACC_AP]!!
            val counter = accs[counterAccountId]!!
            lines += JournalLineEntity(entryId = entryId, accountId = counter.id, accountCode = counter.code, accountName = counter.nameAr, debitMinor = base, memo = desc, budgetLineId = budgetLineId, partyId = party.id, currency = currency.code, originalMinor = amountMinor)
            lines += JournalLineEntity(entryId = entryId, accountId = ap.id, accountCode = ap.code, accountName = ap.nameAr, creditMinor = base, memo = "استحقاق لـ ${party.name}", partyId = party.id, currency = currency.code, originalMinor = amountMinor)
        }
        val entryNo = nextNumber("JE", Fmt.yearOf(date), 6)
        dao.upsertEntry(
            JournalEntryEntity(
                id = entryId, entryNo = entryNo, voucherId = null, voucherType = "DEBT", voucherNo = no, date = date,
                description = "استحقاق: $desc", currency = currency.code, rateMicros = rate, originalAmountMinor = amountMinor,
                baseTotalMinor = base, status = "POSTED", budgetLineId = budgetLineId, createdBy = accountant.id,
                createdByName = accountant.fullName, approvedBy = manager.id, approvedByName = manager.fullName,
                createdAt = date, postedAt = date, deviceId = SEED_DEVICE,
            )
        )
        dao.insertLines(lines)
        val debt = DebtEntity(
            id = Ids.uuid(), officialNo = no, partyId = party.id, partyName = party.name, direction = direction,
            description = desc, currency = currency.code, amountMinor = amountMinor, rateMicros = rate, paidMinor = 0L,
            date = date, dueDate = dueDate, counterAccountId = counterAccountId, budgetLineId = budgetLineId,
            status = K.OPEN, entryId = entryId, createdBy = accountant.id, createdByName = accountant.fullName,
            createdAt = date, syncedAt = date, approvedBy = manager.id, approvedByName = manager.fullName,
            approvedAt = date, deviceId = SEED_DEVICE,
        )
        dao.upsertDebt(debt)
        return debt
    }

    suspend fun seedCustody(beneficiary: String, purpose: String, currency: Currency, amountMinor: Long, created: Long, due: Long, status: String): CustodyEntity {
        val rate = rateMicros(currency.code)
        val no = nextNumber("عهد", Fmt.yearOf(created))
        val approved = status != K.PENDING_APPROVAL
        val c = CustodyEntity(
            id = Ids.uuid(), officialNo = no, beneficiaryName = beneficiary, purpose = purpose, currency = currency.code,
            amountMinor = amountMinor, rateMicros = rate, dueDate = due, status = status, requestedBy = cashier.id,
            requestedByName = cashier.fullName, createdAt = created, syncedAt = created,
            approvedBy = if (approved) manager.id else null, approvedByName = if (approved) manager.fullName else null,
            approvedAt = if (approved) created + 3_600_000L else null, deviceId = SEED_DEVICE,
        )
        dao.upsertCustody(c)
        return c
    }

    // ---------------------------------------------------------------- operating vouchers (Nov - Dec 2026)
    seedVoucher(K.RECEIPT, dateOf(2026, 12, 2), Currency.YER, 125_000_000L, 1_000_000L, cashier, manager, counterAccountId = K.ACC_REVENUE, description = "إيراد نقدي — خدمات متنوعة", beneficiary = "موردون نقديون")
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 3), Currency.YER, 45_000_000L, 1_000_000L, cashier, manager, counterAccountId = "acc-5011", budgetLineId = "b-0101", description = "شراء مستلزمات مكتبية", beneficiary = "مؤسسة النور للتوريدات")
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 4), Currency.YER, 38_000_000L, 1_000_000L, cashier, manager, counterAccountId = "acc-5012", budgetLineId = "b-0102", description = "وقود وطاقة", beneficiary = "محطة الوقود")
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 5), Currency.YER, 12_000_000L, 1_000_000L, cashier, manager, counterAccountId = "acc-5014", budgetLineId = "b-0103", description = "سداد فاتورة اتصالات", beneficiary = "مزود الخدمة")
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 6), Currency.YER, 21_000_000L, 1_000_000L, cashier, manager, counterAccountId = "acc-5015", budgetLineId = "b-0201", description = "مصروفات نقل ومهام", beneficiary = "فريق المهام")
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 7), Currency.YER, 9_500_000L, 1_000_000L, cashier, manager, counterAccountId = "acc-5016", budgetLineId = "b-0202", description = "ضيافة زوار", beneficiary = "الضيافة")
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 9), Currency.USD, 120_000L, 535_000_000L, cashier, manager, counterAccountId = "acc-5013", budgetLineId = "b-0102", description = "صيانة أجهزة — بالدولار", beneficiary = "مؤسسة الصيانة المتكاملة")
    seedVoucher(K.RECEIPT, dateOf(2026, 12, 10), Currency.SAR, 1_500_000L, 143_000_000L, cashier, manager, counterAccountId = K.ACC_REVENUE, description = "إيراد نقدي بالريال السعودي", beneficiary = "متبرع")
    seedVoucher(K.EXCHANGE, dateOf(2026, 12, 11), Currency.USD, 500_000L, 535_000_000L, cashier, manager, targetCurrency = Currency.YER, targetAmountMinor = 267_500_000L, targetRateMicros = 1_000_000L, description = "مصارفة 5,000 دولار إلى ريال يمني", beneficiary = "الصراف")
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 16), Currency.YER, 15_000_000L, 1_000_000L, manager, manager, selfApproved = true, counterAccountId = "acc-5016", budgetLineId = "b-0202", description = "ضيافة اجتماع دوري — اعتماد ذاتي", beneficiary = "الضيافة")
    seedVoucher(K.RECEIPT, dateOf(2026, 12, 15), Currency.YER, 85_000_000L, 1_000_000L, cashier, manager, counterAccountId = K.ACC_REVENUE, description = "إيراد نقدي — خدمات", beneficiary = "موردون نقديون")
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 15), Currency.YER, 6_500_000L, 1_000_000L, cashier, manager, counterAccountId = "acc-5014", budgetLineId = "b-0103", description = "سداد فاتورة اتصالات", beneficiary = "مزود الخدمة")
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 16), Currency.YER, 4_000_000L, 1_000_000L, cashier, manager, counterAccountId = "acc-5015", budgetLineId = "b-0201", description = "مصروفات نقل", beneficiary = "فريق المهام")

    // ---------------------------------------------------------------- debts
    val debt1 = seedDebt(partyCustomer1, K.RECEIVABLE, "توريد تجهيزات مكتبية — دفعة أولى", Currency.YER, 800_000_000L, dateOf(2026, 11, 20), dateOf(2026, 12, 10), K.ACC_REVENUE)
    val debt2 = seedDebt(partyCustomer2, K.RECEIVABLE, "أعمال دراسات واستشارات", Currency.YER, 320_000_000L, dateOf(2026, 12, 8), dateOf(2027, 1, 15), K.ACC_REVENUE)
    val debt3 = seedDebt(partySupplier1, K.PAYABLE, "توريد مستلزمات مكتبية", Currency.YER, 450_000_000L, dateOf(2026, 11, 25), dateOf(2026, 12, 28), "acc-5011", "b-0101")
    val debt4 = seedDebt(partySupplier2, K.PAYABLE, "عقد صيانة أجهزة", Currency.USD, 180_000L, dateOf(2026, 11, 28), dateOf(2026, 12, 5), "acc-5013", "b-0102")
    seedVoucher(K.RECEIPT, dateOf(2026, 12, 5), Currency.YER, 250_000_000L, 1_000_000L, cashier, manager, counterAccountId = K.ACC_AR, partyId = debt1.partyId, partyName = debt1.partyName, debtId = debt1.id, description = "سداد جزئي من ${debt1.partyName} — ${debt1.description}", beneficiary = debt1.partyName)
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 12), Currency.YER, 150_000_000L, 1_000_000L, cashier, manager, counterAccountId = K.ACC_AP, partyId = debt3.partyId, partyName = debt3.partyName, debtId = debt3.id, description = "سداد جزئي إلى ${debt3.partyName} — ${debt3.description}", beneficiary = debt3.partyName)

    // ---------------------------------------------------------------- custodies
    // Settled custody with settlement attachments
    val cSettled = seedCustody("خالد", "مستلزمات مكتبية عاجلة", Currency.YER, 30_000_000L, dateOf(2026, 12, 2), dateOf(2026, 12, 12), K.APPROVED)
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 3), Currency.YER, 30_000_000L, 1_000_000L, cashier, manager, counterAccountId = K.ACC_CUSTODY, custodyId = cSettled.id, custodyAction = "DISBURSE", description = "صرف عهدة ${cSettled.officialNo} — ${cSettled.purpose}", beneficiary = cSettled.beneficiaryName)
    val settlementLines = listOf(
        SettlementLineDto("acc-5011", "b-0101", 18_000_000L, "مستلزمات مكتبية"),
        SettlementLineDto("acc-5015", "b-0201", 6_000_000L, "نقل ومهام"),
    )
    seedVoucher(
        K.SETTLEMENT, dateOf(2026, 12, 11), Currency.YER, 24_000_000L, 1_000_000L, cashier, manager,
        custodyId = cSettled.id, custodyAction = "SETTLE", description = "تسوية عهدة ${cSettled.officialNo} — ${cSettled.purpose}",
        settlementJson = AppJson.settlementLinesToJson(settlementLines), attachmentUris = "seed://receipt-1|seed://receipt-2",
        returnedMinor = 6_000_000L,
    )
    // Disbursed, overdue custody
    val cOverdue = seedCustody("فريق المصروفات الميدانية", "مصروفات تشغيلية طارئة", Currency.YER, 50_000_000L, dateOf(2026, 12, 8), dateOf(2026, 12, 18), K.APPROVED)
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 9), Currency.YER, 50_000_000L, 1_000_000L, cashier, manager, counterAccountId = K.ACC_CUSTODY, custodyId = cOverdue.id, custodyAction = "DISBURSE", description = "صرف عهدة ${cOverdue.officialNo} — ${cOverdue.purpose}", beneficiary = cOverdue.beneficiaryName)
    // Pending custody request
    seedCustody("سالم", "مصروفات اتصالات ونقل", Currency.YER, 25_000_000L, dateOf(2026, 12, 19), dateOf(2027, 1, 5), K.PENDING_APPROVAL)

    // ---------------------------------------------------------------- pending approval voucher (above cashier's authority)
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 20), Currency.YER, 350_000_000L, 1_000_000L, cashier, null, status = K.PENDING_APPROVAL, counterAccountId = "acc-5012", budgetLineId = "b-0102", description = "توريد وقود — بانتظار اعتماد المدير", beneficiary = "محطة الوقود")

    // ---------------------------------------------------------------- offline draft waiting for sync (created by cashier)
    seedVoucher(K.PAYMENT, dateOf(2026, 12, 20), Currency.YER, 7_500_000L, 1_000_000L, cashier, null, status = K.LOCAL_DRAFT, counterAccountId = "acc-5014", budgetLineId = "b-0103", description = "تجديد اشتراك اتصالات — مسودة محلية", beneficiary = "مزود الخدمة")

    // ---------------------------------------------------------------- daily cash count + closing (17/12/2026) with a small shortage
    val countDate = dateOf(2026, 12, 17)
    val countLines = Currency.entries.map { c ->
        val sys = dao.getCashBalance(c.code)?.balanceMinor ?: 0L
        CashCountLineDto(c.code, sys, if (c == Currency.YER) sys - 250_000L else sys)
    }
    val cc = CashCountEntity(
        id = Ids.uuid(), officialNo = nextNumber("محضر", 2026), countDate = countDate,
        linesJson = AppJson.cashCountLinesToJson(countLines), notes = "عجز نقدي بسيط في فئة صغيرة — تمت تسويته",
        status = K.PENDING_APPROVAL, createdBy = cashier.id, createdByName = cashier.fullName,
        createdAt = countDate + 6 * 3_600_000L, syncedAt = countDate + 6 * 3_600_000L, deviceId = SEED_DEVICE,
    )
    dao.upsertCashCount(cc)
    approveCashCountInternal(cc, manager, false, countDate + 8 * 3_600_000L)

    // ---------------------------------------------------------------- representative audit trail
    val dev = DeviceEntity(id = SEED_DEVICE, name = "جهاز التجهيز", status = K.DEVICE_APPROVED, createdAt = now - 86_400_000L * 30, lastSeenAt = now)
    auditRaw(dev, admin.id, admin.fullName, "تهيئة النظام", "النظام", "تهيئة قاعدة البيانات المحلية المشفرة وتجهيز الأدوار والمستخدمين", "", "INFO", now - 86_400_000L * 30, "مسؤول النظام")
    auditRaw(dev, admin.id, admin.fullName, "منح صلاحية", "المستخدمون", "منح مسؤول النظام نفسه صلاحية «تصدير» على وحدة التقارير", "admin", "CRITICAL", now - 86_400_000L * 3, "مسؤول النظام")
    auditRaw(dev, admin.id, admin.fullName, "سحب صلاحية", "المستخدمون", "سحب من مسؤول النظام نفسه صلاحية «تصدير» على وحدة التقارير", "admin", "CRITICAL", now - 86_400_000L * 3 + 900_000L, "مسؤول النظام")
    auditRaw(dev, manager.id, manager.fullName, "اعتماد ذاتي", "الصندوق", "اعتمد سند صرف ذاتياً بمبلغ 150,000.00 ر.ي ضمن سقفه (يظهر في تقرير المراجع)", "اعتماد ذاتي", "WARN", dateOf(2026, 12, 16) + 3_600_000L, "المدير المخول")
    auditRaw(dev, manager.id, manager.fullName, "اعتماد", "الصندوق", "اعتمد سند صرف تشغيلياً بمبلغ 450,000.00 ر.ي", "اعتماد", "INFO", dateOf(2026, 12, 3) + 7_200_000L, "المدير المخول")
    auditRaw(dev, manager.id, manager.fullName, "اعتماد", "العهد", "اعتمد طلب عهدة بمبلغ 250,000.00 ر.ي", "اعتماد", "INFO", dateOf(2026, 12, 19) + 7_200_000L, "المدير المخول")
    auditRaw(dev, cashier.id, cashier.fullName, "إنشاء مسودة", "الصندوق", "سند صرف مسودة-محلي بمبلغ 75,000.00 ر.ي — محفوظ بلا إنترنت", "مسودة", "INFO", now - 3_600_000L, "أمين الصندوق")
    auditRaw(dev, auditor.id, auditor.fullName, "دخول", "النظام", "اطلاع المراجع على سجل التدقيق", "", "INFO", now - 7_200_000L, "المراجع")
}
