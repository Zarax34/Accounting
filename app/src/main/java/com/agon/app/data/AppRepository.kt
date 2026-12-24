package com.agon.app.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

class DomainException(message: String) : Exception(message)

data class SyncOutcome(val ok: Boolean, val processed: Int, val failed: Int, val message: String, val at: Long)

private data class PendingWork(val createdAt: Long, val kind: String, val id: String)

internal data class PostingPlan(
    val lines: List<JournalLineEntity>,
    val cashDeltas: Map<String, Long>,
    val baseTotal: Long,
    val entryCurrency: String,
    val entryRate: Long,
    val entryOriginal: Long,
    val returnedMinor: Long = 0L,
    val overrunMinor: Long = 0L,
    val spentMinor: Long = 0L,
)

/**
 * Single source of truth for the app: authentication, documents, posting to the ledger,
 * approvals, reversals, custody, debts, daily closing and the simulated cloud sync engine.
 * The sync engine enforces permissions, approval limits and official numbering "on the server".
 */
class AppRepository(val dao: AppDao) {
    private val syncMutex = Mutex()

    // ------------------------------------------------------------------ bootstrap & settings

    suspend fun bootstrap(deviceId: String, deviceName: String): DeviceEntity {
        if (dao.getSetting(K.SETTING_SEEDED) != "1") seedDatabase()
        var device = dao.getDevice(deviceId)
        val now = System.currentTimeMillis()
        if (device == null) {
            val existing = dao.getDevices()
            device = if (existing.isEmpty()) {
                DeviceEntity(
                    id = deviceId, name = deviceName, status = K.DEVICE_APPROVED, createdAt = now,
                    lastSeenAt = now, isCurrent = true, approvedBy = "system", approvedAt = now,
                )
            } else {
                DeviceEntity(
                    id = deviceId, name = deviceName, status = K.DEVICE_PENDING, oneTimeCode = Ids.otp(),
                    createdAt = now, lastSeenAt = now, isCurrent = true,
                )
            }
            dao.upsertDevice(device)
            auditRaw(
                device, "system", "النظام", "تجهيز الجهاز", "الأجهزة",
                if (device.status == K.DEVICE_APPROVED) "تم تجهيز الجهاز الأول وربطه بموافقة مسؤول النظام"
                else "طلب ربط جهاز جديد — بانتظار موافقة مسؤول النظام (رمز لمرة واحدة: ${device.oneTimeCode})",
                device.id.take(8), if (device.status == K.DEVICE_APPROVED) "INFO" else "WARN", now,
            )
        } else {
            device = device.copy(lastSeenAt = now, isCurrent = true, name = deviceName)
            dao.upsertDevice(device)
        }
        dao.getDevices().filter { it.id != deviceId && it.isCurrent }.forEach { dao.upsertDevice(it.copy(isCurrent = false)) }
        return device
    }

    suspend fun getSetting(key: String, default: String = ""): String = dao.getSetting(key) ?: default

    suspend fun setSetting(key: String, value: String) {
        dao.upsertSetting(SettingEntity(key, value))
    }

    suspend fun settingsMap(): Map<String, String> = dao.getSettings().associate { it.key to it.value }

    fun rateMicros(currency: String, settings: Map<String, String>): Long = rateMicrosOf(currency, settings)

    suspend fun rateMicros(currency: String): Long = rateMicros(currency, settingsMap())

    suspend fun preventSelfApproval(): Boolean = getSetting(K.SETTING_PREVENT_SELF, "false") == "true"

    // ------------------------------------------------------------------ audit

    suspend fun audit(
        user: UserEntity?,
        device: DeviceEntity?,
        action: String,
        module: String,
        details: String,
        ref: String = "",
        severity: String = "INFO",
    ) {
        val roleName = user?.let { dao.getRole(it.roleId)?.nameAr } ?: ""
        dao.insertAudit(
            AuditEntity(
                timestamp = System.currentTimeMillis(), userId = user?.id ?: "system", userName = user?.fullName ?: "النظام",
                roleName = roleName, deviceId = device?.id ?: "", deviceName = device?.name ?: "",
                action = action, module = module, details = details, entityRef = ref, severity = severity,
            )
        )
    }

    internal suspend fun auditRaw(
        device: DeviceEntity?, userId: String, userName: String, action: String, module: String,
        details: String, ref: String, severity: String, timestamp: Long, roleName: String = "",
    ) {
        dao.insertAudit(
            AuditEntity(
                timestamp = timestamp, userId = userId, userName = userName, roleName = roleName,
                deviceId = device?.id ?: "", deviceName = device?.name ?: "", action = action, module = module,
                details = details, entityRef = ref, severity = severity,
            )
        )
    }

    // ------------------------------------------------------------------ numbering

    internal suspend fun nextNumber(prefix: String, year: Int, digits: Int = 4): String {
        val key = "$prefix-$year"
        val seq = dao.getSequence(key) ?: SequenceEntity(key, 0)
        val n = seq.lastNumber + 1
        dao.upsertSequence(SequenceEntity(key, n))
        return "$prefix-$year-" + n.toString().padStart(digits, '0')
    }

    // ------------------------------------------------------------------ auth

    suspend fun authenticate(username: String, password: String): UserEntity {
        val u = dao.getUserByUsername(username.trim().lowercase()) ?: throw DomainException("اسم المستخدم غير موجود")
        if (!u.active) throw DomainException("الحساب موقوف — راجع مسؤول النظام")
        if (!Hash.verify(password, u.passwordHash)) throw DomainException("كلمة المرور غير صحيحة")
        return u
    }

    // ------------------------------------------------------------------ voucher builders

    fun buildVoucher(
        existing: VoucherEntity?, type: String, user: UserEntity, device: DeviceEntity,
        date: Long, currency: Currency, amountMinor: Long, rateMicros: Long,
        targetCurrency: Currency? = null, targetAmountMinor: Long = 0L, targetRateMicros: Long = 0L,
        partyId: String? = null, partyName: String = "", counterAccountId: String? = null,
        budgetLineId: String? = null, debtId: String? = null, custodyId: String? = null,
        custodyAction: String? = null, description: String = "", beneficiary: String = "",
        linesJson: String? = null, settlementJson: String? = null, attachmentUris: String = "",
        returnedMinor: Long = 0L, overrunMinor: Long = 0L, cashDeltaOverride: Long? = null,
    ): VoucherEntity {
        val base = if (type == K.MANUAL) amountMinor else Fmt.baseFrom(amountMinor, rateMicros)
        val delta = cashDeltaOverride ?: when (type) {
            K.RECEIPT -> amountMinor
            K.PAYMENT, K.EXCHANGE -> -amountMinor
            K.SETTLEMENT -> returnedMinor - overrunMinor
            else -> 0L
        }
        val v = existing ?: VoucherEntity(
            id = Ids.uuid(), type = type, docDate = date, currency = currency.code, amountMinor = amountMinor,
            rateMicros = rateMicros, baseAmountMinor = base, createdBy = user.id, createdByName = user.fullName,
            createdAt = System.currentTimeMillis(), clientRef = "مسودة-" + Ids.ref(),
        )
        return v.copy(
            type = type, docDate = date, currency = currency.code, amountMinor = amountMinor, rateMicros = rateMicros,
            baseAmountMinor = base, cashDeltaMinor = delta, targetCurrency = targetCurrency?.code,
            targetAmountMinor = targetAmountMinor, targetRateMicros = targetRateMicros, partyId = partyId,
            partyName = partyName, counterAccountId = counterAccountId, budgetLineId = budgetLineId,
            debtId = debtId, custodyId = custodyId, custodyAction = custodyAction, description = description,
            beneficiary = beneficiary, linesJson = linesJson, settlementJson = settlementJson,
            attachmentUris = attachmentUris, returnedMinor = returnedMinor, overrunMinor = overrunMinor,
            status = K.LOCAL_DRAFT, officialNo = null, syncError = null, rejectedReason = null,
            deviceId = device.id,
        )
    }

    suspend fun saveVoucherDraft(v: VoucherEntity, user: UserEntity, device: DeviceEntity): VoucherEntity {
        val module = moduleFor(v.type)
        val existing = dao.getVoucher(v.id)
        if (existing != null) {
            if (existing.status != K.LOCAL_DRAFT && existing.status != K.SYNC_FAILED) {
                throw DomainException("لا يمكن تعديل سند بعد إرساله للمزامنة — التصحيح بقيد عكسي بعد الاعتماد")
            }
            if (existing.createdBy != user.id && !user.can(module, Action.EDIT_DRAFT)) {
                throw DomainException("لا تملك صلاحية تعديل المسودة")
            }
            if (existing.createdBy != user.id) {
                // keep the original creator of the draft
                val saved = v.copy(createdBy = existing.createdBy, createdByName = existing.createdByName, createdAt = existing.createdAt, clientRef = existing.clientRef, status = K.LOCAL_DRAFT, syncError = null, deviceId = device.id)
                dao.upsertVoucher(saved)
                audit(user, device, "تعديل مسودة", module.label, "${voucherTypeLabel(v.type)} ${saved.clientRef} — ${v.description}", saved.clientRef, "INFO")
                return saved
            }
        } else {
            if (!user.can(module, Action.CREATE)) throw DomainException("لا تملك صلاحية الإنشاء على وحدة ${module.label}")
        }
        val saved = v.copy(status = K.LOCAL_DRAFT, syncError = null, deviceId = device.id)
        dao.upsertVoucher(saved)
        audit(
            user, device, if (existing == null) "إنشاء مسودة" else "تعديل مسودة", module.label,
            "${voucherTypeLabel(v.type)} ${saved.clientRef} بمبلغ ${Fmt.money(v.amountMinor, v.currency)}",
            saved.clientRef, "INFO",
        )
        return saved
    }

    suspend fun deleteDraftVoucher(id: String, user: UserEntity, device: DeviceEntity) {
        val v = dao.getVoucher(id) ?: return
        if (v.status != K.LOCAL_DRAFT && v.status != K.SYNC_FAILED) {
            throw DomainException("لا يمكن حذف سند بعد إرساله للمزامنة — التصحيح بقيد عكسي")
        }
        if (v.createdBy != user.id && !user.can(moduleFor(v.type), Action.EDIT_DRAFT)) {
            throw DomainException("لا تملك صلاحية حذف المسودة")
        }
        dao.deleteDraftVoucher(id)
        audit(user, device, "حذف مسودة", moduleFor(v.type).label, "حذف مسودة ${voucherTypeLabel(v.type)} ${v.clientRef}", v.clientRef, "WARN")
    }

    // ------------------------------------------------------------------ posting engine

    internal suspend fun buildPosting(v: VoucherEntity): PostingPlan {
        val accounts = dao.getAccounts().associateBy { it.id }
        val cashByCurrency = accounts.values.filter { it.isCash && it.currency != null }.associateBy { it.currency!! }
        fun cashAcct(c: String): AccountEntity = cashByCurrency[c] ?: throw DomainException("حساب الصندوق لعملة ${Currency.of(c).label} غير موجود")
        fun acc(id: String?, label: String): AccountEntity = accounts[id] ?: throw DomainException("$label غير محدد")
        val lines = mutableListOf<JournalLineEntity>()
        val deltas = mutableMapOf<String, Long>()
        var baseTotal = 0L
        var entryCurrency = v.currency
        var entryRate = v.rateMicros
        var entryOriginal = v.amountMinor
        var returned = 0L
        var overrun = 0L
        var spent = 0L

        fun line(a: AccountEntity, debit: Long, credit: Long, memo: String = "", budgetLineId: String? = null, partyId: String? = null, original: Long = 0L) {
            lines += JournalLineEntity(
                entryId = "", accountId = a.id, accountCode = a.code, accountName = a.nameAr,
                debitMinor = debit, creditMinor = credit, memo = memo, budgetLineId = budgetLineId,
                partyId = partyId, currency = v.currency, originalMinor = original,
            )
        }

        // Linked-document preconditions
        if (v.custodyId != null && v.custodyAction == "DISBURSE") {
            val c = dao.getCustody(v.custodyId) ?: throw DomainException("العهدة غير موجودة")
            if (c.status != K.APPROVED) throw DomainException("العهدة غير معتمدة أو تم صرفها مسبقاً")
        }
        if (v.debtId != null && v.custodyId == null && (v.type == K.RECEIPT || v.type == K.PAYMENT)) {
            val d = dao.getDebt(v.debtId) ?: throw DomainException("الدين غير موجود")
            if (d.status != K.OPEN && d.status != K.PARTIAL) throw DomainException("الدين مغلق أو غير معتمد")
            if (d.currency != v.currency) throw DomainException("عملة السداد يجب أن تطابق عملة الدين")
            val remaining = d.amountMinor - d.paidMinor
            if (v.amountMinor > remaining) throw DomainException("مبلغ السداد يتجاوز المتبقي من الدين (${Fmt.money(remaining, d.currency)})")
        }

        when (v.type) {
            K.RECEIPT -> {
                if (v.amountMinor <= 0) throw DomainException("المبلغ يجب أن يكون أكبر من صفر")
                if (v.rateMicros <= 0) throw DomainException("سعر الصرف غير صحيح")
                val cash = cashAcct(v.currency)
                val counter = acc(v.counterAccountId, "الحساب المقابل")
                if (counter.isCash) throw DomainException("لا يمكن استخدام حساب صندوق كحساب مقابل")
                line(cash, v.baseAmountMinor, 0, "قبض نقدية", original = v.amountMinor)
                line(counter, 0, v.baseAmountMinor, v.description.ifBlank { "قبض" }, partyId = v.partyId, original = v.amountMinor)
                deltas[v.currency] = (deltas[v.currency] ?: 0) + v.amountMinor
                baseTotal = v.baseAmountMinor
            }
            K.PAYMENT -> {
                if (v.amountMinor <= 0) throw DomainException("المبلغ يجب أن يكون أكبر من صفر")
                if (v.rateMicros <= 0) throw DomainException("سعر الصرف غير صحيح")
                val cash = cashAcct(v.currency)
                val counter = acc(v.counterAccountId, "حساب المصروف")
                if (counter.isCash) throw DomainException("لا يمكن استخدام حساب صندوق كحساب مصروف")
                line(counter, v.baseAmountMinor, 0, v.description.ifBlank { "صرف" }, budgetLineId = v.budgetLineId, partyId = v.partyId, original = v.amountMinor)
                line(cash, 0, v.baseAmountMinor, "صرف نقدية", original = v.amountMinor)
                deltas[v.currency] = (deltas[v.currency] ?: 0) - v.amountMinor
                baseTotal = v.baseAmountMinor
            }
            K.EXCHANGE -> {
                if (v.amountMinor <= 0 || v.targetAmountMinor <= 0) throw DomainException("مبالغ المصارفة غير صحيحة")
                val tgt = v.targetCurrency ?: throw DomainException("العملة الهدف غير محددة")
                if (tgt == v.currency) throw DomainException("اختر عملتين مختلفتين للمصارفة")
                if (v.rateMicros <= 0 || v.targetRateMicros <= 0) throw DomainException("سعر الصرف غير صحيح")
                val src = cashAcct(v.currency)
                val dst = cashAcct(tgt)
                val baseSrc = v.baseAmountMinor
                val baseDst = Fmt.baseFrom(v.targetAmountMinor, v.targetRateMicros)
                if (baseSrc <= 0 || baseDst <= 0) throw DomainException("مبالغ المصارفة غير صحيحة")
                line(dst, baseDst, 0, "مصارفة — استلام ${Currency.of(tgt).label}", original = v.targetAmountMinor)
                line(src, 0, baseSrc, "مصارفة — تسليم ${Currency.of(v.currency).label}", original = v.amountMinor)
                val diff = baseDst - baseSrc
                if (diff > 0) line(acc(K.ACC_FX_GAIN, "حساب أرباح فروق العملة"), 0, diff, "أرباح فروق عملة")
                else if (diff < 0) line(acc(K.ACC_FX_LOSS, "حساب خسائر فروق العملة"), -diff, 0, "خسائر فروق عملة")
                deltas[v.currency] = (deltas[v.currency] ?: 0) - v.amountMinor
                deltas[tgt] = (deltas[tgt] ?: 0) + v.targetAmountMinor
                baseTotal = maxOf(baseDst, baseSrc)
            }
            K.MANUAL -> {
                val ml = AppJson.manualLinesFromJson(v.linesJson)
                if (ml.size < 2) throw DomainException("القيد اليدوي يتطلب سطرين على الأقل")
                val td = ml.sumOf { it.debitMinor }
                val tc = ml.sumOf { it.creditMinor }
                if (td <= 0 || td != tc) throw DomainException("القيد غير متوازن: مجموع المدين يجب أن يساوي مجموع الدائن")
                ml.forEach { l ->
                    if (l.debitMinor < 0 || l.creditMinor < 0 || (l.debitMinor > 0 && l.creditMinor > 0)) throw DomainException("سطر قيد غير صحيح")
                    val a = acc(l.accountId, "حساب في القيد")
                    if (a.isCash) throw DomainException("لا يسمح بقيود يدوية على حسابات الصندوق — استخدم سندات القبض والصرف والمصارفة")
                    line(a, l.debitMinor, l.creditMinor, l.memo, l.budgetLineId)
                }
                baseTotal = td
                entryCurrency = "YER"
                entryRate = 1_000_000L
                entryOriginal = td
            }
            K.ADJUSTMENT -> {
                if (v.amountMinor <= 0) throw DomainException("قيمة التسوية غير صحيحة")
                val cash = cashAcct(v.currency)
                val base = Fmt.baseFrom(v.amountMinor, v.rateMicros)
                if (v.cashDeltaMinor < 0) {
                    line(acc(K.ACC_SHORTAGE, "حساب عجز الصندوق"), base, 0, "عجز جرد الصندوق", original = v.amountMinor)
                    line(cash, 0, base, "تسوية عجز", original = v.amountMinor)
                    deltas[v.currency] = (deltas[v.currency] ?: 0) - v.amountMinor
                } else {
                    line(cash, base, 0, "تسوية زيادة", original = v.amountMinor)
                    line(acc(K.ACC_EXCESS, "حساب زيادة الصندوق"), 0, base, "زيادة جرد الصندوق", original = v.amountMinor)
                    deltas[v.currency] = (deltas[v.currency] ?: 0) + v.amountMinor
                }
                baseTotal = base
            }
            K.SETTLEMENT -> {
                val custody = dao.getCustody(v.custodyId ?: throw DomainException("العهدة غير محددة")) ?: throw DomainException("العهدة غير موجودة")
                if (custody.status != K.DISBURSED) throw DomainException("العهدة غير مصروفة أو تمت تسويتها مسبقاً")
                val sl = AppJson.settlementLinesFromJson(v.settlementJson)
                val spentM = sl.sumOf { it.amountMinor }
                if (spentM < 0) throw DomainException("مبالغ التسوية غير صحيحة")
                val rate = custody.rateMicros
                val A = custody.amountMinor
                val custodyAcc = acc(K.ACC_CUSTODY, "حساب العهد")
                val cash = cashAcct(custody.currency)
                var spentBase = 0L
                sl.forEach { l ->
                    if (l.amountMinor <= 0) throw DomainException("مبلغ بند التسوية يجب أن يكون أكبر من صفر")
                    val a = acc(l.accountId, "حساب المصروف في التسوية")
                    if (a.isCash) throw DomainException("لا يمكن استخدام حساب صندوق في بنود التسوية")
                    val b = Fmt.baseFrom(l.amountMinor, rate)
                    spentBase += b
                    line(a, b, 0, l.description.ifBlank { "مصروف عهدة" }, budgetLineId = l.budgetLineId, original = l.amountMinor)
                }
                val baseA = Fmt.baseFrom(A, rate)
                if (spentM <= A) {
                    returned = A - spentM
                    if (returned == 0L) {
                        line(custodyAcc, 0, spentBase, "تسوية عهدة ${custody.officialNo ?: ""}", original = A)
                        baseTotal = spentBase
                    } else {
                        val baseR = (baseA - spentBase).coerceAtLeast(0L)
                        line(custodyAcc, 0, spentBase + baseR, "تسوية عهدة ${custody.officialNo ?: ""}", original = A)
                        line(cash, baseR, 0, "إرجاع متبقي عهدة", original = returned)
                        deltas[custody.currency] = (deltas[custody.currency] ?: 0) + returned
                        baseTotal = spentBase + baseR
                    }
                } else {
                    overrun = spentM - A
                    val baseO = (spentBase - baseA).coerceAtLeast(0L)
                    line(custodyAcc, 0, baseA, "تسوية عهدة ${custody.officialNo ?: ""}", original = A)
                    line(cash, 0, baseO, "صرف زيادة عن العهدة", original = overrun)
                    deltas[custody.currency] = (deltas[custody.currency] ?: 0) - overrun
                    baseTotal = spentBase
                }
                spent = spentM
                entryCurrency = custody.currency
                entryRate = rate
                entryOriginal = spentM
            }
            else -> throw DomainException("نوع مستند غير مدعوم")
        }

        for ((cur, delta) in deltas) {
            if (delta < 0) {
                val bal = dao.getCashBalance(cur)?.balanceMinor ?: 0L
                if (bal + delta < 0) {
                    throw DomainException("الرصيد غير كافٍ في ${Currency.of(cur).label}: المتاح ${Fmt.money(bal, cur)} والمطلوب ${Fmt.money(-delta, cur)}")
                }
            }
        }
        return PostingPlan(lines, deltas, baseTotal, entryCurrency, entryRate, entryOriginal, returned, overrun, spent)
    }

    internal suspend fun postVoucherInternal(v0: VoucherEntity, approver: UserEntity?, selfApproved: Boolean, now: Long): VoucherEntity {
        val plan = buildPosting(v0)
        val year = Fmt.yearOf(v0.docDate)
        val entryId = Ids.uuid()
        val entryNo = nextNumber("JE", year, 6)
        val lines = plan.lines.map { it.copy(entryId = entryId) }
        val entry = JournalEntryEntity(
            id = entryId, entryNo = entryNo, voucherId = v0.id, voucherType = v0.type, voucherNo = v0.officialNo,
            date = v0.docDate, description = v0.description.ifBlank { voucherTypeLabel(v0.type) },
            currency = plan.entryCurrency, rateMicros = plan.entryRate, originalAmountMinor = plan.entryOriginal,
            baseTotalMinor = plan.baseTotal, status = "POSTED", budgetLineId = v0.budgetLineId,
            createdBy = v0.createdBy, createdByName = v0.createdByName, approvedBy = approver?.id,
            approvedByName = approver?.fullName, createdAt = v0.createdAt, postedAt = now,
            selfApproved = selfApproved, deviceId = v0.deviceId, manual = v0.type == K.MANUAL,
        )
        dao.upsertEntry(entry)
        dao.insertLines(lines)
        for ((cur, delta) in plan.cashDeltas) {
            val bal = dao.getCashBalance(cur) ?: CashBalanceEntity(cur, 0L)
            dao.upsertCash(bal.copy(balanceMinor = bal.balanceMinor + delta, updatedAt = now))
        }
        val updated = v0.copy(
            status = K.APPROVED, entryId = entryId, approvedBy = approver?.id, approvedByName = approver?.fullName,
            approvedAt = now, selfApproved = selfApproved, syncedAt = v0.syncedAt ?: now, syncError = null,
            returnedMinor = plan.returnedMinor, overrunMinor = plan.overrunMinor,
            cashDeltaMinor = if (v0.type == K.MANUAL) 0L else (plan.cashDeltas[v0.currency] ?: 0L),
            baseAmountMinor = plan.baseTotal,
            amountMinor = if (v0.type == K.SETTLEMENT) plan.spentMinor else v0.amountMinor,
        )
        dao.upsertVoucher(updated)

        if (updated.debtId != null && updated.custodyId == null && (updated.type == K.RECEIPT || updated.type == K.PAYMENT)) {
            val debt = dao.getDebt(updated.debtId)
            if (debt != null) {
                val newPaid = (debt.paidMinor + updated.amountMinor).coerceAtMost(debt.amountMinor)
                val newStatus = if (newPaid >= debt.amountMinor) K.SETTLED else if (newPaid > 0) K.PARTIAL else K.OPEN
                dao.upsertDebt(debt.copy(paidMinor = newPaid, status = newStatus))
            }
        }
        if (updated.custodyId != null && updated.custodyAction == "DISBURSE") {
            val c = dao.getCustody(updated.custodyId)
            if (c != null) dao.upsertCustody(c.copy(status = K.DISBURSED, disbursedAt = now, disbursementVoucherId = updated.id))
        }
        if (updated.type == K.SETTLEMENT && updated.custodyId != null) {
            val c = dao.getCustody(updated.custodyId)
            if (c != null) {
                dao.upsertCustody(
                    c.copy(
                        status = K.SETTLED, settledAt = now, settlementVoucherId = updated.id, spentMinor = plan.spentMinor,
                        returnedMinor = plan.returnedMinor, settlementJson = updated.settlementJson,
                        attachmentUris = updated.attachmentUris,
                    )
                )
            }
        }
        return updated
    }

    // ------------------------------------------------------------------ approval helpers

    fun approvalBlockReason(approver: UserEntity, module: Module, currency: String, amountMinor: Long, creatorId: String, preventSelf: Boolean): String? {
        if (!approver.can(module, Action.APPROVE)) return "لا تملك صلاحية الاعتماد على وحدة ${module.label}"
        if (preventSelf && approver.id == creatorId) return "منع الاعتماد الذاتي مفعّل — يلزم معتمد آخر"
        val limit = approver.limitFor(currency)
        if (amountMinor > limit) return "المبلغ يتجاوز سقف اعتمادك (${Fmt.money(limit, currency)})"
        return null
    }

    fun voucherApprovalAmount(v: VoucherEntity, custody: CustodyEntity?): Long =
        if (v.type == K.SETTLEMENT) (custody?.amountMinor ?: v.amountMinor) else v.amountMinor

    // ------------------------------------------------------------------ approvals & reversal

    suspend fun approveVoucher(id: String, approver: UserEntity, device: DeviceEntity): VoucherEntity {
        val v = dao.getVoucher(id) ?: throw DomainException("السند غير موجود")
        if (v.status != K.PENDING_APPROVAL) throw DomainException("السند ليس بانتظار الاعتماد")
        val module = moduleFor(v.type)
        val custody = if (v.type == K.SETTLEMENT) dao.getCustody(v.custodyId ?: "") else null
        val amount = voucherApprovalAmount(v, custody)
        val reason = approvalBlockReason(approver, module, v.currency, amount, v.createdBy, preventSelfApproval())
        if (reason != null) throw DomainException(reason)
        val now = System.currentTimeMillis()
        val posted = postVoucherInternal(v, approver, false, now)
        audit(approver, device, "اعتماد", module.label, "اعتمد ${voucherTypeLabel(v.type)} ${v.officialNo ?: ""} بمبلغ ${Fmt.money(v.amountMinor, v.currency)}", v.officialNo ?: "", "INFO")
        return posted
    }

    suspend fun rejectVoucher(id: String, approver: UserEntity, reasonText: String, device: DeviceEntity): VoucherEntity {
        val v = dao.getVoucher(id) ?: throw DomainException("السند غير موجود")
        if (v.status != K.PENDING_APPROVAL) throw DomainException("السند ليس بانتظار الاعتماد")
        val module = moduleFor(v.type)
        if (!approver.can(module, Action.APPROVE)) throw DomainException("لا تملك صلاحية الاعتماد على وحدة ${module.label}")
        val updated = v.copy(status = K.REJECTED, rejectedReason = reasonText.ifBlank { "مرفوض" })
        dao.upsertVoucher(updated)
        audit(approver, device, "رفض", module.label, "رفض ${voucherTypeLabel(v.type)} ${v.officialNo ?: ""}: ${updated.rejectedReason}", v.officialNo ?: "", "WARN")
        return updated
    }

    suspend fun reverseVoucher(id: String, actor: UserEntity, reason: String, device: DeviceEntity): VoucherEntity {
        val orig = dao.getVoucher(id) ?: throw DomainException("السند غير موجود")
        if (orig.reversedByVoucherId != null) throw DomainException("تم عكس السند مسبقاً")
        if (orig.status != K.APPROVED) throw DomainException("لا يمكن عكس إلا سند معتمد")
        if (orig.type == K.SETTLEMENT) throw DomainException("لا يمكن عكس تسوية عهدة — تُعالج بعهدة جديدة")
        if (orig.reversesVoucherId != null) throw DomainException("لا يمكن عكس قيد عكسي")
        val module = moduleFor(orig.type)
        if (!actor.can(module, Action.REVERSE)) throw DomainException("لا تملك صلاحية عكس القيد على وحدة ${module.label}")
        val now = System.currentTimeMillis()
        val year = Fmt.yearOf(now)
        val origEntryId = orig.entryId ?: throw DomainException("لا يوجد قيد محاسبي مرتبط بالسند")
        val origLines = dao.getLinesForEntry(origEntryId)
        if (origLines.isEmpty()) throw DomainException("سطور القيد غير موجودة")
        val all = dao.getVouchers().associateBy { it.id }
        val effects = effectsOf(orig, all)
        for ((cur, delta) in effects) {
            val revDelta = -delta
            if (revDelta < 0) {
                val bal = dao.getCashBalance(cur)?.balanceMinor ?: 0L
                if (bal + revDelta < 0) throw DomainException("الرصيد غير كافٍ في ${Currency.of(cur).label} لعكس السند")
            }
        }
        val revId = Ids.uuid()
        val revNo = nextNumber("عكس", year)
        val entryId = Ids.uuid()
        val entryNo = nextNumber("JE", year, 6)
        val revLines = origLines.map { it.copy(id = 0L, entryId = entryId, debitMinor = it.creditMinor, creditMinor = it.debitMinor) }
        val revEntry = JournalEntryEntity(
            id = entryId, entryNo = entryNo, voucherId = revId, voucherType = K.REVERSAL, voucherNo = revNo, date = now,
            description = "قيد عكسي للسند ${orig.officialNo ?: ""}: ${reason.ifBlank { "تصحيح" }}", currency = orig.currency,
            rateMicros = orig.rateMicros, originalAmountMinor = orig.amountMinor, baseTotalMinor = orig.baseAmountMinor,
            status = "POSTED", reversesEntryId = origEntryId, createdBy = actor.id, createdByName = actor.fullName,
            approvedBy = actor.id, approvedByName = actor.fullName, createdAt = now, postedAt = now, deviceId = device.id,
        )
        dao.getEntry(origEntryId)?.let { dao.upsertEntry(it.copy(status = "REVERSED", reversedByEntryId = entryId)) }
        dao.upsertEntry(revEntry)
        dao.insertLines(revLines)
        for ((cur, delta) in effects) {
            val bal = dao.getCashBalance(cur) ?: CashBalanceEntity(cur, 0L)
            dao.upsertCash(bal.copy(balanceMinor = bal.balanceMinor - delta, updatedAt = now))
        }
        val revVoucher = orig.copy(
            id = revId, officialNo = revNo, clientRef = "", status = K.APPROVED, createdAt = now, syncedAt = now,
            createdBy = actor.id, createdByName = actor.fullName, approvedBy = actor.id, approvedByName = actor.fullName,
            approvedAt = now, selfApproved = false, entryId = entryId, reversesVoucherId = orig.id,
            reversedByVoucherId = null, description = "عكس: ${orig.description}", deviceId = device.id,
            cashDeltaMinor = -orig.cashDeltaMinor, rejectedReason = null, syncError = null,
        )
        dao.upsertVoucher(revVoucher)
        dao.upsertVoucher(orig.copy(status = K.REVERSED, reversedByVoucherId = revId))
        if (orig.debtId != null && orig.custodyId == null && (orig.type == K.RECEIPT || orig.type == K.PAYMENT)) {
            val debt = dao.getDebt(orig.debtId)
            if (debt != null) {
                val newPaid = (debt.paidMinor - orig.amountMinor).coerceAtLeast(0L)
                val newStatus = if (newPaid >= debt.amountMinor) K.SETTLED else if (newPaid > 0) K.PARTIAL else K.OPEN
                dao.upsertDebt(debt.copy(paidMinor = newPaid, status = newStatus))
            }
        }
        audit(actor, device, "عكس القيد", module.label, "عكس ${voucherTypeLabel(orig.type)} ${orig.officialNo ?: ""} بقيد عكسي $revNo — السبب: ${reason.ifBlank { "تصحيح" }}", revNo, "WARN")
        return revVoucher
    }

    // ------------------------------------------------------------------ cloud sync (simulated server)

    suspend fun syncPending(actor: UserEntity, device: DeviceEntity, trigger: String): SyncOutcome = syncMutex.withLock {
        val now = System.currentTimeMillis()
        if (getSetting(K.SETTING_OFFLINE, "false") == "true") {
            return@withLock SyncOutcome(false, 0, 0, "غير متصل — يُحفظ محلياً ويتم الاعتماد والترقيم عند المزامنة", now)
        }
        delay(450)
        val freshDevice = dao.getDevice(device.id)
        if (freshDevice == null || freshDevice.status != K.DEVICE_APPROVED) throw DomainException("الجهاز غير مصرّح به — راجع مسؤول النظام")
        val freshActor = dao.getUser(actor.id) ?: throw DomainException("المستخدم غير موجود")
        if (!freshActor.active) throw DomainException("الحساب موقوف")

        val pending = mutableListOf<PendingWork>()
        dao.getVouchers().filter { it.status == K.LOCAL_DRAFT }.forEach { pending += PendingWork(it.createdAt, "VOUCHER", it.id) }
        dao.getCustodies().filter { it.status == K.LOCAL_DRAFT }.forEach { pending += PendingWork(it.createdAt, "CUSTODY", it.id) }
        dao.getDebts().filter { it.status == K.LOCAL_DRAFT }.forEach { pending += PendingWork(it.createdAt, "DEBT", it.id) }
        dao.getCashCounts().filter { it.status == K.LOCAL_DRAFT }.forEach { pending += PendingWork(it.createdAt, "COUNT", it.id) }

        var processed = 0
        var failed = 0
        for (w in pending.sortedBy { it.createdAt }) {
            try {
                when (w.kind) {
                    "VOUCHER" -> processVoucherSync(w.id, now, freshDevice)
                    "CUSTODY" -> processCustodySync(w.id, now, freshDevice)
                    "DEBT" -> processDebtSync(w.id, now, freshDevice)
                    "COUNT" -> processCashCountSync(w.id, now, freshDevice)
                }
                processed++
            } catch (e: DomainException) {
                failed++
                markSyncFailed(w, e.message ?: "خطأ")
            } catch (e: Exception) {
                failed++
                markSyncFailed(w, e.message ?: "خطأ غير متوقع")
            }
        }
        setSetting(K.SETTING_LAST_SYNC, now.toString())
        audit(
            freshActor, freshDevice, "مزامنة سحابية", "النظام",
            "مزامنة ($trigger): تمت معالجة $processed مستنداً" + if (failed > 0) "، فشل $failed" else "",
            "", if (failed > 0) "WARN" else "INFO",
        )
        val msg = when {
            processed == 0 && failed == 0 -> "تمت المزامنة — لا توجد مستندات معلّقة"
            failed > 0 -> "تمت المزامنة: $processed مستنداً، وفشل $failed (راجع المسودات)"
            else -> "تمت المزامنة: $processed مستنداً"
        }
        SyncOutcome(true, processed, failed, msg, now)
    }

    private suspend fun markSyncFailed(w: PendingWork, msg: String) {
        when (w.kind) {
            "VOUCHER" -> dao.getVoucher(w.id)?.let { dao.upsertVoucher(it.copy(status = K.SYNC_FAILED, syncError = msg)) }
            "CUSTODY" -> dao.getCustody(w.id)?.let { dao.upsertCustody(it.copy(status = K.SYNC_FAILED, syncError = msg)) }
            "DEBT" -> dao.getDebt(w.id)?.let { dao.upsertDebt(it.copy(status = K.SYNC_FAILED, syncError = msg)) }
            "COUNT" -> dao.getCashCount(w.id)?.let { dao.upsertCashCount(it.copy(status = K.SYNC_FAILED, syncError = msg)) }
        }
        dao.insertAudit(
            AuditEntity(
                timestamp = System.currentTimeMillis(), userId = "system", userName = "الخدمة السحابية", roleName = "",
                action = "فشل مزامنة", module = "النظام", details = msg, entityRef = w.id.take(8), severity = "WARN",
            )
        )
    }

    private suspend fun processVoucherSync(id: String, now: Long, syncDevice: DeviceEntity) {
        val v = dao.getVoucher(id) ?: return
        val creator = dao.getUser(v.createdBy) ?: throw DomainException("منشئ المستند غير موجود")
        if (!creator.active) throw DomainException("حساب منشئ المستند موقوف")
        val module = moduleFor(v.type)
        if (!creator.can(module, Action.CREATE)) throw DomainException("لا تملك صلاحية الإنشاء على وحدة ${module.label}")
        if (dao.getClose(Fmt.dayKey(v.docDate)) != null) throw DomainException("اليوم ${Fmt.date(v.docDate)} مُقفل بإقفال يومي")
        if (v.type == K.MANUAL) {
            val ml = AppJson.manualLinesFromJson(v.linesJson)
            val td = ml.sumOf { it.debitMinor }
            val tc = ml.sumOf { it.creditMinor }
            if (ml.size < 2 || td <= 0 || td != tc) throw DomainException("القيد غير متوازن")
        } else if (v.amountMinor <= 0 && v.type != K.SETTLEMENT) {
            throw DomainException("المبلغ غير صحيح")
        }
        val preventSelf = preventSelfApproval()
        var limitAmount = v.amountMinor
        var limitCurrency = v.currency
        if (v.type == K.SETTLEMENT) {
            val c = dao.getCustody(v.custodyId ?: "") ?: throw DomainException("العهدة غير موجودة")
            limitAmount = c.amountMinor
            limitCurrency = c.currency
        }
        val auto = !preventSelf && creator.can(module, Action.APPROVE) && limitAmount <= creator.limitFor(limitCurrency)
        // Server-side validation (accounts, balance, linked documents) happens before an official
        // number is consumed, so rejected drafts never create gaps in the official sequence.
        buildPosting(v)
        val no = nextNumber(prefixFor(v.type), Fmt.yearOf(v.docDate))
        val numbered = v.copy(officialNo = no, syncedAt = now, syncError = null)
        val dev = dao.getDevice(v.deviceId) ?: syncDevice
        if (auto) {
            postVoucherInternal(numbered, creator, true, now)
            audit(creator, dev, "اعتماد ذاتي", module.label, "اعتمد ${voucherTypeLabel(v.type)} $no ذاتياً بمبلغ ${Fmt.money(v.amountMinor, v.currency)} ضمن سقفه", no, "WARN")
            audit(creator, dev, "مزامنة", module.label, "تمت مزامنة ${voucherTypeLabel(v.type)} $no", no, "INFO")
        } else {
            dao.upsertVoucher(numbered.copy(status = K.PENDING_APPROVAL))
            audit(creator, dev, "مزامنة", module.label, "تمت مزامنة ${voucherTypeLabel(v.type)} $no وإرساله للاعتماد", no, "INFO")
        }
    }

    private suspend fun processCustodySync(id: String, now: Long, syncDevice: DeviceEntity) {
        val c = dao.getCustody(id) ?: return
        val creator = dao.getUser(c.requestedBy) ?: throw DomainException("مقدم الطلب غير موجود")
        if (!creator.active) throw DomainException("حساب مقدم الطلب موقوف")
        if (!creator.can(Module.CUSTODY, Action.CREATE)) throw DomainException("لا تملك صلاحية إنشاء العهد")
        if (c.amountMinor <= 0) throw DomainException("مبلغ العهدة غير صحيح")
        val preventSelf = preventSelfApproval()
        val auto = !preventSelf && creator.can(Module.CUSTODY, Action.APPROVE) && c.amountMinor <= creator.limitFor(c.currency)
        val no = nextNumber("عهد", Fmt.yearOf(now))
        val dev = dao.getDevice(c.deviceId) ?: syncDevice
        if (auto) {
            dao.upsertCustody(c.copy(officialNo = no, status = K.APPROVED, approvedBy = creator.id, approvedByName = creator.fullName, approvedAt = now, selfApproved = true, syncedAt = now, syncError = null))
            audit(creator, dev, "اعتماد ذاتي", "العهد", "اعتمد طلب العهدة $no ذاتياً بمبلغ ${Fmt.money(c.amountMinor, c.currency)} ضمن سقفه", no, "WARN")
        } else {
            dao.upsertCustody(c.copy(officialNo = no, status = K.PENDING_APPROVAL, syncedAt = now, syncError = null))
            audit(creator, dev, "مزامنة", "العهد", "تمت مزامنة طلب العهدة $no وإرساله للاعتماد", no, "INFO")
        }
    }

    private suspend fun processDebtSync(id: String, now: Long, syncDevice: DeviceEntity) {
        val d = dao.getDebt(id) ?: return
        val creator = dao.getUser(d.createdBy) ?: throw DomainException("المنشئ غير موجود")
        if (!creator.active) throw DomainException("حساب المنشئ موقوف")
        if (!creator.can(Module.DEBTS, Action.CREATE)) throw DomainException("لا تملك صلاحية إنشاء الديون")
        if (d.amountMinor <= 0) throw DomainException("مبلغ الدين غير صحيح")
        val preventSelf = preventSelfApproval()
        val auto = !preventSelf && creator.can(Module.DEBTS, Action.APPROVE) && d.amountMinor <= creator.limitFor(d.currency)
        val no = nextNumber("دين", Fmt.yearOf(d.date))
        val numbered = d.copy(officialNo = no, syncedAt = now, syncError = null)
        if (auto) {
            postDebtAccrual(numbered, creator, true, now)
            audit(creator, dao.getDevice(d.deviceId) ?: syncDevice, "اعتماد ذاتي", "الديون", "اعتمد استحقاق الدين $no ذاتياً بمبلغ ${Fmt.money(d.amountMinor, d.currency)} ضمن سقفه", no, "WARN")
        } else {
            dao.upsertDebt(numbered.copy(status = K.PENDING_APPROVAL))
            audit(creator, dao.getDevice(d.deviceId) ?: syncDevice, "مزامنة", "الديون", "تمت مزامنة الدين $no وإرساله للاعتماد", no, "INFO")
        }
    }

    internal suspend fun postDebtAccrual(d: DebtEntity, approver: UserEntity?, selfApproved: Boolean, now: Long): DebtEntity {
        val accounts = dao.getAccounts().associateBy { it.id }
        val base = Fmt.baseFrom(d.amountMinor, d.rateMicros)
        val entryId = Ids.uuid()
        val lines = mutableListOf<JournalLineEntity>()
        if (d.direction == K.RECEIVABLE) {
            val ar = accounts[K.ACC_AR] ?: throw DomainException("حساب الذمم المدينة غير موجود")
            val counter = accounts[d.counterAccountId ?: K.ACC_REVENUE] ?: throw DomainException("الحساب المقابل غير موجود")
            if (counter.isCash) throw DomainException("لا يمكن استخدام حساب صندوق")
            lines += JournalLineEntity(entryId = entryId, accountId = ar.id, accountCode = ar.code, accountName = ar.nameAr, debitMinor = base, memo = "استحقاق على ${d.partyName}", partyId = d.partyId, currency = d.currency, originalMinor = d.amountMinor)
            lines += JournalLineEntity(entryId = entryId, accountId = counter.id, accountCode = counter.code, accountName = counter.nameAr, creditMinor = base, memo = d.description, partyId = d.partyId, currency = d.currency, originalMinor = d.amountMinor)
        } else {
            val ap = accounts[K.ACC_AP] ?: throw DomainException("حساب الذمم الدائنة غير موجود")
            val counter = accounts[d.counterAccountId ?: K.ACC_MISC_EXPENSE] ?: throw DomainException("حساب المصروف غير موجود")
            if (counter.isCash) throw DomainException("لا يمكن استخدام حساب صندوق")
            lines += JournalLineEntity(entryId = entryId, accountId = counter.id, accountCode = counter.code, accountName = counter.nameAr, debitMinor = base, memo = d.description, budgetLineId = d.budgetLineId, partyId = d.partyId, currency = d.currency, originalMinor = d.amountMinor)
            lines += JournalLineEntity(entryId = entryId, accountId = ap.id, accountCode = ap.code, accountName = ap.nameAr, creditMinor = base, memo = "استحقاق لـ ${d.partyName}", partyId = d.partyId, currency = d.currency, originalMinor = d.amountMinor)
        }
        val entryNo = nextNumber("JE", Fmt.yearOf(d.date), 6)
        dao.upsertEntry(
            JournalEntryEntity(
                id = entryId, entryNo = entryNo, voucherId = null, voucherType = "DEBT", voucherNo = d.officialNo, date = d.date,
                description = "استحقاق: ${d.description}", currency = d.currency, rateMicros = d.rateMicros,
                originalAmountMinor = d.amountMinor, baseTotalMinor = base, status = "POSTED", budgetLineId = d.budgetLineId,
                createdBy = d.createdBy, createdByName = d.createdByName, approvedBy = approver?.id,
                approvedByName = approver?.fullName, createdAt = d.createdAt, postedAt = now, selfApproved = selfApproved,
                deviceId = d.deviceId,
            )
        )
        dao.insertLines(lines)
        val updated = d.copy(status = K.OPEN, entryId = entryId, approvedBy = approver?.id, approvedByName = approver?.fullName, approvedAt = now, selfApproved = selfApproved, syncError = null)
        dao.upsertDebt(updated)
        return updated
    }

    private suspend fun processCashCountSync(id: String, now: Long, syncDevice: DeviceEntity) {
        val cc = dao.getCashCount(id) ?: return
        val creator = dao.getUser(cc.createdBy) ?: throw DomainException("المنشئ غير موجود")
        if (!creator.active) throw DomainException("حساب المنشئ موقوف")
        if (!creator.can(Module.FUND, Action.CREATE)) throw DomainException("لا تملك صلاحية جرد الصندوق")
        if (dao.getClose(Fmt.dayKey(cc.countDate)) != null) throw DomainException("اليوم ${Fmt.date(cc.countDate)} مُقفل مسبقاً")
        val lines = AppJson.cashCountLinesFromJson(cc.linesJson)
        if (lines.isEmpty()) throw DomainException("بيانات الجرد غير مكتملة")
        val settings = settingsMap()
        val totalAbsBase = lines.sumOf { Fmt.baseFrom(abs(it.countedMinor - it.systemMinor), rateMicros(it.currency, settings)) }
        val preventSelf = preventSelfApproval()
        val auto = !preventSelf && creator.can(Module.FUND, Action.APPROVE) && totalAbsBase <= creator.limitFor("YER")
        val no = nextNumber("محضر", Fmt.yearOf(cc.countDate))
        val numbered = cc.copy(officialNo = no, syncedAt = now, syncError = null)
        if (auto) {
            approveCashCountInternal(numbered, creator, true, now)
            audit(creator, dao.getDevice(cc.deviceId) ?: syncDevice, "اعتماد ذاتي", "الصندوق", "اعتمد محضر الجرد $no ذاتياً", no, "WARN")
        } else {
            dao.upsertCashCount(numbered.copy(status = K.PENDING_APPROVAL))
            audit(creator, dao.getDevice(cc.deviceId) ?: syncDevice, "مزامنة", "الصندوق", "تمت مزامنة محضر الجرد $no وإرساله للاعتماد", no, "INFO")
        }
    }

    internal suspend fun approveCashCountInternal(cc: CashCountEntity, approver: UserEntity, selfApproved: Boolean, now: Long): CashCountEntity {
        val lines = AppJson.cashCountLinesFromJson(cc.linesJson)
        val settings = settingsMap()
        val year = Fmt.yearOf(cc.countDate)
        // Pre-validate all adjustments before posting anything.
        val adjustments = lines.filter { it.countedMinor != it.systemMinor }
        val plans = adjustments.map { l ->
            val diff = l.countedMinor - l.systemMinor
            val rate = rateMicros(l.currency, settings)
            val v = VoucherEntity(
                id = Ids.uuid(), type = K.ADJUSTMENT, docDate = cc.countDate, currency = l.currency, amountMinor = abs(diff),
                rateMicros = rate, baseAmountMinor = Fmt.baseFrom(abs(diff), rate), cashDeltaMinor = diff, cashCountId = cc.id,
                description = "تسوية جرد الصندوق ${cc.officialNo ?: ""} — ${if (diff > 0) "زيادة" else "عجز"} ${Fmt.money(abs(diff), l.currency)}",
                status = K.LOCAL_DRAFT, clientRef = cc.officialNo ?: "", createdBy = cc.createdBy, createdByName = cc.createdByName,
                createdAt = cc.createdAt, syncedAt = now, deviceId = cc.deviceId,
            )
            v to buildPosting(v)
        }
        val voucherIds = mutableListOf<String>()
        for ((v0, _) in plans) {
            val v = v0.copy(officialNo = nextNumber("جرد", year))
            val posted = postVoucherInternal(v, approver, selfApproved, now)
            voucherIds += posted.id
        }
        dao.upsertClose(DailyCloseEntity(dateKey = Fmt.dayKey(cc.countDate), closedAt = now, closedBy = approver.id, closedByName = approver.fullName, countId = cc.id, officialNo = cc.officialNo ?: ""))
        val updated = cc.copy(
            status = K.APPROVED, voucherIds = voucherIds.joinToString(","), approvedBy = approver.id,
            approvedByName = approver.fullName, approvedAt = now, selfApproved = selfApproved, syncError = null,
        )
        dao.upsertCashCount(updated)
        audit(approver, dao.getDevice(cc.deviceId), "إقفال يومي", "الصندوق", "اعتماد محضر الجرد ${cc.officialNo ?: ""} وإقفال يوم ${Fmt.date(cc.countDate)}", cc.officialNo ?: "", "INFO")
        return updated
    }

    // ------------------------------------------------------------------ custody

    suspend fun approveCustody(id: String, approver: UserEntity, device: DeviceEntity): CustodyEntity {
        val c = dao.getCustody(id) ?: throw DomainException("العهدة غير موجودة")
        if (c.status != K.PENDING_APPROVAL) throw DomainException("العهدة ليست بانتظار الاعتماد")
        val reason = approvalBlockReason(approver, Module.CUSTODY, c.currency, c.amountMinor, c.requestedBy, preventSelfApproval())
        if (reason != null) throw DomainException(reason)
        val now = System.currentTimeMillis()
        val updated = c.copy(status = K.APPROVED, approvedBy = approver.id, approvedByName = approver.fullName, approvedAt = now, selfApproved = false)
        dao.upsertCustody(updated)
        audit(approver, device, "اعتماد", "العهد", "اعتمد طلب العهدة ${c.officialNo ?: ""} بمبلغ ${Fmt.money(c.amountMinor, c.currency)}", c.officialNo ?: "", "INFO")
        return updated
    }

    suspend fun rejectCustody(id: String, approver: UserEntity, reasonText: String, device: DeviceEntity): CustodyEntity {
        val c = dao.getCustody(id) ?: throw DomainException("العهدة غير موجودة")
        if (c.status != K.PENDING_APPROVAL) throw DomainException("العهدة ليست بانتظار الاعتماد")
        if (!approver.can(Module.CUSTODY, Action.APPROVE)) throw DomainException("لا تملك صلاحية اعتماد العهد")
        val updated = c.copy(status = K.REJECTED, rejectedReason = reasonText.ifBlank { "مرفوض" })
        dao.upsertCustody(updated)
        audit(approver, device, "رفض", "العهد", "رفض طلب العهدة ${c.officialNo ?: ""}: ${updated.rejectedReason}", c.officialNo ?: "", "WARN")
        return updated
    }

    suspend fun saveCustodyDraft(c: CustodyEntity, user: UserEntity, device: DeviceEntity): CustodyEntity {
        val existing = dao.getCustody(c.id)
        if (!user.can(Module.CUSTODY, Action.CREATE)) throw DomainException("لا تملك صلاحية إنشاء العهد")
        if (existing != null) {
            if (existing.status != K.LOCAL_DRAFT && existing.status != K.SYNC_FAILED) throw DomainException("لا يمكن تعديل طلب عهدة بعد إرساله")
            if (existing.requestedBy != user.id && !user.can(Module.CUSTODY, Action.EDIT_DRAFT)) throw DomainException("لا تملك صلاحية تعديل الطلب")
        }
        val saved = c.copy(status = K.LOCAL_DRAFT, syncError = null, deviceId = device.id)
        dao.upsertCustody(saved)
        audit(user, device, if (existing == null) "إنشاء مسودة" else "تعديل مسودة", "العهد", "طلب عهدة لـ ${c.beneficiaryName} بمبلغ ${Fmt.money(c.amountMinor, c.currency)}", c.beneficiaryName, "INFO")
        return saved
    }

    suspend fun deleteDraftCustody(id: String, user: UserEntity, device: DeviceEntity) {
        val c = dao.getCustody(id) ?: return
        if (c.status != K.LOCAL_DRAFT && c.status != K.SYNC_FAILED) throw DomainException("لا يمكن حذف طلب عهدة بعد إرساله")
        if (c.requestedBy != user.id && !user.can(Module.CUSTODY, Action.EDIT_DRAFT)) throw DomainException("لا تملك صلاحية حذف الطلب")
        dao.deleteDraftCustody(id)
        audit(user, device, "حذف مسودة", "العهد", "حذف مسودة طلب عهدة لـ ${c.beneficiaryName}", c.beneficiaryName, "WARN")
    }

    suspend fun disburseCustody(id: String, user: UserEntity, device: DeviceEntity): VoucherEntity {
        val c = dao.getCustody(id) ?: throw DomainException("العهدة غير موجودة")
        if (c.status != K.APPROVED) throw DomainException("العهدة يجب أن تكون معتمدة قبل الصرف")
        if (!user.can(Module.FUND, Action.CREATE)) throw DomainException("لا تملك صلاحية الصرف من الصندوق")
        if (dao.getVouchers().any { it.custodyId == c.id && it.custodyAction == "DISBURSE" && (it.status == K.PENDING_APPROVAL || it.status == K.LOCAL_DRAFT || it.status == K.SYNC_FAILED) }) {
            throw DomainException("يوجد سند صرف لهذه العهدة قيد الاعتماد أو المزامنة")
        }
        val bal = dao.getCashBalance(c.currency)?.balanceMinor ?: 0L
        if (bal < c.amountMinor) throw DomainException("الرصيد غير كافٍ في ${Currency.of(c.currency).label}: المتاح ${Fmt.money(bal, c.currency)}")
        val rate = rateMicros(c.currency)
        val v = buildVoucher(
            existing = null, type = K.PAYMENT, user = user, device = device, date = Fmt.todayNoon(),
            currency = Currency.of(c.currency), amountMinor = c.amountMinor, rateMicros = rate,
            counterAccountId = K.ACC_CUSTODY, custodyId = c.id, custodyAction = "DISBURSE",
            description = "صرف عهدة ${c.officialNo ?: ""} — ${c.purpose}", beneficiary = c.beneficiaryName,
        )
        return saveVoucherDraft(v, user, device)
    }

    suspend fun settleCustody(id: String, lines: List<SettlementLineDto>, attachments: List<String>, note: String, user: UserEntity, device: DeviceEntity): VoucherEntity {
        val c = dao.getCustody(id) ?: throw DomainException("العهدة غير موجودة")
        if (c.status != K.DISBURSED) throw DomainException("لا يمكن تسوية عهدة غير مصروفة")
        if (!user.can(Module.CUSTODY, Action.CREATE)) throw DomainException("لا تملك صلاحية تسوية العهد")
        if (dao.getVouchers().any { it.custodyId == c.id && it.custodyAction == "SETTLE" && (it.status == K.PENDING_APPROVAL || it.status == K.LOCAL_DRAFT || it.status == K.SYNC_FAILED) }) {
            throw DomainException("توجد تسوية لهذه العهدة قيد الاعتماد أو المزامنة")
        }
        if (attachments.isEmpty()) throw DomainException("أرفق مستند التسوية (إيصال أو فاتورة) قبل الإرسال")
        if (lines.any { it.amountMinor <= 0 || it.accountId.isBlank() }) throw DomainException("تحقق من بنود المصروف في التسوية")
        val spent = lines.sumOf { it.amountMinor }
        val returned = (c.amountMinor - spent).coerceAtLeast(0L)
        val overrun = (spent - c.amountMinor).coerceAtLeast(0L)
        if (overrun > 0) {
            val bal = dao.getCashBalance(c.currency)?.balanceMinor ?: 0L
            if (bal < overrun) throw DomainException("الرصيد غير كافٍ لتغطية الزيادة عن العهدة (${Fmt.money(overrun, c.currency)})")
        }
        val v = buildVoucher(
            existing = null, type = K.SETTLEMENT, user = user, device = device, date = Fmt.todayNoon(),
            currency = Currency.of(c.currency), amountMinor = spent, rateMicros = c.rateMicros, custodyId = c.id,
            custodyAction = "SETTLE", description = "تسوية عهدة ${c.officialNo ?: ""} — ${c.purpose}" + if (note.isNotBlank()) " ($note)" else "",
            settlementJson = AppJson.settlementLinesToJson(lines), attachmentUris = attachments.joinToString("|"),
            returnedMinor = returned, overrunMinor = overrun,
        )
        return saveVoucherDraft(v, user, device)
    }

    // ------------------------------------------------------------------ debts

    suspend fun saveDebtDraft(d: DebtEntity, user: UserEntity, device: DeviceEntity): DebtEntity {
        val existing = dao.getDebt(d.id)
        if (!user.can(Module.DEBTS, Action.CREATE)) throw DomainException("لا تملك صلاحية إنشاء الديون")
        if (existing != null) {
            if (existing.status != K.LOCAL_DRAFT && existing.status != K.SYNC_FAILED) throw DomainException("لا يمكن تعديل دين بعد إرساله")
            if (existing.createdBy != user.id && !user.can(Module.DEBTS, Action.EDIT_DRAFT)) throw DomainException("لا تملك صلاحية تعديل المسودة")
        }
        val saved = d.copy(status = K.LOCAL_DRAFT, syncError = null, deviceId = device.id)
        dao.upsertDebt(saved)
        audit(user, device, if (existing == null) "إنشاء مسودة" else "تعديل مسودة", "الديون", "دين على/لـ ${d.partyName} بمبلغ ${Fmt.money(d.amountMinor, d.currency)}", d.partyName, "INFO")
        return saved
    }

    suspend fun deleteDraftDebt(id: String, user: UserEntity, device: DeviceEntity) {
        val d = dao.getDebt(id) ?: return
        if (d.status != K.LOCAL_DRAFT && d.status != K.SYNC_FAILED) throw DomainException("لا يمكن حذف دين بعد إرساله")
        if (d.createdBy != user.id && !user.can(Module.DEBTS, Action.EDIT_DRAFT)) throw DomainException("لا تملك صلاحية حذف المسودة")
        dao.deleteDraftDebt(id)
        audit(user, device, "حذف مسودة", "الديون", "حذف مسودة دين ${d.partyName}", d.partyName, "WARN")
    }

    suspend fun approveDebt(id: String, approver: UserEntity, device: DeviceEntity): DebtEntity {
        val d = dao.getDebt(id) ?: throw DomainException("الدين غير موجود")
        if (d.status != K.PENDING_APPROVAL) throw DomainException("الدين ليس بانتظار الاعتماد")
        val reason = approvalBlockReason(approver, Module.DEBTS, d.currency, d.amountMinor, d.createdBy, preventSelfApproval())
        if (reason != null) throw DomainException(reason)
        val now = System.currentTimeMillis()
        val posted = postDebtAccrual(d, approver, false, now)
        audit(approver, device, "اعتماد", "الديون", "اعتمد استحقاق الدين ${d.officialNo ?: ""} بمبلغ ${Fmt.money(d.amountMinor, d.currency)}", d.officialNo ?: "", "INFO")
        return posted
    }

    suspend fun rejectDebt(id: String, approver: UserEntity, reasonText: String, device: DeviceEntity): DebtEntity {
        val d = dao.getDebt(id) ?: throw DomainException("الدين غير موجود")
        if (d.status != K.PENDING_APPROVAL) throw DomainException("الدين ليس بانتظار الاعتماد")
        if (!approver.can(Module.DEBTS, Action.APPROVE)) throw DomainException("لا تملك صلاحية اعتماد الديون")
        val updated = d.copy(status = K.REJECTED, rejectedReason = reasonText.ifBlank { "مرفوض" })
        dao.upsertDebt(updated)
        audit(approver, device, "رفض", "الديون", "رفض استحقاق الدين ${d.officialNo ?: ""}: ${updated.rejectedReason}", d.officialNo ?: "", "WARN")
        return updated
    }

    suspend fun payDebt(debtId: String, amountMinor: Long, date: Long, note: String, user: UserEntity, device: DeviceEntity): VoucherEntity {
        val d = dao.getDebt(debtId) ?: throw DomainException("الدين غير موجود")
        if (d.status != K.OPEN && d.status != K.PARTIAL) throw DomainException("الدين غير قابل للسداد في حالته الحالية")
        val remaining = d.amountMinor - d.paidMinor
        if (amountMinor <= 0 || amountMinor > remaining) throw DomainException("مبلغ السداد يجب أن يكون بين 0.01 والمتبقي ${Fmt.money(remaining, d.currency)}")
        if (!user.can(Module.FUND, Action.CREATE) && !user.can(Module.DEBTS, Action.CREATE)) throw DomainException("لا تملك صلاحية تسجيل السداد")
        val isRec = d.direction == K.RECEIVABLE
        val rate = rateMicros(d.currency)
        val v = buildVoucher(
            existing = null, type = if (isRec) K.RECEIPT else K.PAYMENT, user = user, device = device, date = date,
            currency = Currency.of(d.currency), amountMinor = amountMinor, rateMicros = rate, partyId = d.partyId, partyName = d.partyName,
            counterAccountId = if (isRec) K.ACC_AR else K.ACC_AP, debtId = d.id,
            description = (if (isRec) "سداد من " else "سداد إلى ") + d.partyName + " — " + d.description + if (note.isNotBlank()) " ($note)" else "",
            beneficiary = d.partyName,
        )
        return saveVoucherDraft(v, user, device)
    }

    // ------------------------------------------------------------------ cash count

    suspend fun saveCashCountDraft(date: Long, counted: Map<String, Long>, notes: String, user: UserEntity, device: DeviceEntity): CashCountEntity {
        if (!user.can(Module.FUND, Action.CREATE)) throw DomainException("لا تملك صلاحية جرد الصندوق")
        if (dao.getClose(Fmt.dayKey(date)) != null) throw DomainException("اليوم ${Fmt.date(date)} مُقفل مسبقاً")
        val lines = Currency.entries.map { c -> CashCountLineDto(c.code, dao.getCashBalance(c.code)?.balanceMinor ?: 0L, counted[c.code] ?: 0L) }
        val cc = CashCountEntity(
            id = Ids.uuid(), countDate = date, linesJson = AppJson.cashCountLinesToJson(lines), notes = notes,
            status = K.LOCAL_DRAFT, createdBy = user.id, createdByName = user.fullName, createdAt = System.currentTimeMillis(),
            deviceId = device.id,
        )
        dao.upsertCashCount(cc)
        audit(user, device, "إنشاء مسودة", "الصندوق", "محضر جرد الصندوق بتاريخ ${Fmt.date(date)}", Fmt.date(date), "INFO")
        return cc
    }

    suspend fun approveCashCount(id: String, approver: UserEntity, device: DeviceEntity): CashCountEntity {
        val cc = dao.getCashCount(id) ?: throw DomainException("محضر الجرد غير موجود")
        if (cc.status != K.PENDING_APPROVAL) throw DomainException("المحضر ليس بانتظار الاعتماد")
        val settings = settingsMap()
        val lines = AppJson.cashCountLinesFromJson(cc.linesJson)
        val totalAbsBase = lines.sumOf { Fmt.baseFrom(abs(it.countedMinor - it.systemMinor), rateMicros(it.currency, settings)) }
        val reason = approvalBlockReason(approver, Module.FUND, "YER", totalAbsBase, cc.createdBy, preventSelfApproval())
        if (reason != null) throw DomainException(reason)
        return approveCashCountInternal(cc, approver, false, System.currentTimeMillis())
    }

    suspend fun rejectCashCount(id: String, approver: UserEntity, reasonText: String, device: DeviceEntity): CashCountEntity {
        val cc = dao.getCashCount(id) ?: throw DomainException("محضر الجرد غير موجود")
        if (cc.status != K.PENDING_APPROVAL) throw DomainException("المحضر ليس بانتظار الاعتماد")
        if (!approver.can(Module.FUND, Action.APPROVE)) throw DomainException("لا تملك صلاحية اعتماد الجرد")
        val updated = cc.copy(status = K.REJECTED, rejectedReason = reasonText.ifBlank { "مرفوض" })
        dao.upsertCashCount(updated)
        audit(approver, device, "رفض", "الصندوق", "رفض محضر الجرد ${cc.officialNo ?: ""}: ${updated.rejectedReason}", cc.officialNo ?: "", "WARN")
        return updated
    }

    // ------------------------------------------------------------------ users, roles, devices, settings

    suspend fun saveUser(updated: UserEntity, actor: UserEntity, device: DeviceEntity) {
        if (!actor.can(Module.USERS, Action.EDIT_DRAFT)) throw DomainException("لا تملك صلاحية تعديل المستخدمين")
        val old = dao.getUser(updated.id) ?: throw DomainException("المستخدم غير موجود")
        val oldP = old.perms()
        val newP = updated.perms()
        val self = actor.id == updated.id
        val who = if (self) "مسؤول النظام نفسه" else updated.fullName
        for (m in Module.entries) {
            for (a in Action.entries) {
                val had = oldP[m]?.contains(a) == true
                val has = newP[m]?.contains(a) == true
                if (has && !had) audit(actor, device, "منح صلاحية", "المستخدمون", "منح $who صلاحية «${a.label}» على وحدة ${m.label}", updated.username, if (self) "CRITICAL" else "WARN")
                if (!has && had) audit(actor, device, "سحب صلاحية", "المستخدمون", "سحب من $who صلاحية «${a.label}» على وحدة ${m.label}", updated.username, if (self) "CRITICAL" else "WARN")
            }
        }
        val oldL = old.limits()
        val newL = updated.limits()
        for (c in Currency.entries) {
            val o = oldL[c] ?: 0L
            val n = newL[c] ?: 0L
            if (o != n) audit(actor, device, "تعديل سقف اعتماد", "المستخدمون", "تعديل سقف اعتماد $who (${c.label}) من ${Fmt.money(o, c.code)} إلى ${Fmt.money(n, c.code)}", updated.username, if (self) "CRITICAL" else "WARN")
        }
        if (old.active != updated.active) audit(actor, device, "تعديل مستخدم", "المستخدمون", (if (updated.active) "تفعيل حساب " else "إيقاف حساب ") + updated.fullName, updated.username, "WARN")
        if (old.roleId != updated.roleId) audit(actor, device, "تعديل مستخدم", "المستخدمون", "تغيير دور ${updated.fullName} إلى ${dao.getRole(updated.roleId)?.nameAr ?: updated.roleId}", updated.username, "WARN")
        if (old.fullName != updated.fullName || old.jobTitle != updated.jobTitle) audit(actor, device, "تعديل مستخدم", "المستخدمون", "تعديل بيانات ${updated.fullName} (${updated.jobTitle})", updated.username, "INFO")
        dao.upsertUser(updated)
    }

    suspend fun createUser(username: String, fullName: String, jobTitle: String, roleId: String, password: String, actor: UserEntity, device: DeviceEntity): UserEntity {
        if (!actor.can(Module.USERS, Action.CREATE)) throw DomainException("لا تملك صلاحية إضافة المستخدمين")
        val uname = username.trim().lowercase()
        if (uname.isBlank() || uname.length < 3) throw DomainException("اسم المستخدم يجب أن يكون 3 أحرف على الأقل")
        if (dao.getUserByUsername(uname) != null) throw DomainException("اسم المستخدم مستخدم مسبقاً")
        if (fullName.isBlank()) throw DomainException("أدخل الاسم الكامل")
        if (password.length < 6) throw DomainException("كلمة المرور يجب أن تكون 6 أحرف على الأقل")
        val role = dao.getRole(roleId) ?: throw DomainException("الدور غير موجود")
        val u = UserEntity(
            id = Ids.uuid(), username = uname, fullName = fullName.trim(), jobTitle = jobTitle.trim(), roleId = roleId,
            passwordHash = Hash.sha256(password), totpSecret = Totp.generateSecret(), permissionsJson = role.permissionsJson,
            limitsJson = AppJson.limitsToJson(emptyMap()), active = true, createdAt = System.currentTimeMillis(),
        )
        dao.upsertUser(u)
        audit(actor, device, "إضافة مستخدم", "المستخدمون", "أضاف المستخدم ${u.fullName} (@${u.username}) بدور ${role.nameAr}", u.username, "WARN")
        return u
    }

    suspend fun saveRole(role: RoleEntity, applyToUsers: Boolean, actor: UserEntity, device: DeviceEntity) {
        if (!actor.can(Module.USERS, Action.EDIT_DRAFT)) throw DomainException("لا تملك صلاحية تعديل الأدوار")
        val old = dao.getRole(role.id)
        val oldP = AppJson.permsFromJson(old?.permissionsJson)
        val newP = AppJson.permsFromJson(role.permissionsJson)
        dao.upsertRole(role)
        for (m in Module.entries) for (a in Action.entries) {
            val had = oldP[m]?.contains(a) == true
            val has = newP[m]?.contains(a) == true
            if (has && !had) audit(actor, device, "منح صلاحية", "المستخدمون", "منح قالب الدور «${role.nameAr}» صلاحية «${a.label}» على وحدة ${m.label}", role.id, "WARN")
            if (!has && had) audit(actor, device, "سحب صلاحية", "المستخدمون", "سحب من قالب الدور «${role.nameAr}» صلاحية «${a.label}» على وحدة ${m.label}", role.id, "WARN")
        }
        if (applyToUsers) {
            dao.getUsers().filter { it.roleId == role.id }.forEach { u ->
                dao.upsertUser(u.copy(permissionsJson = role.permissionsJson))
                audit(actor, device, "تعديل صلاحيات", "المستخدمون", "تطبيق قالب الدور «${role.nameAr}» على ${u.fullName}", u.username, "WARN")
            }
        }
    }

    suspend fun approveDevice(id: String, actor: UserEntity, device: DeviceEntity): DeviceEntity {
        if (!actor.can(Module.USERS, Action.APPROVE)) throw DomainException("لا تملك صلاحية اعتماد الأجهزة")
        val d = dao.getDevice(id) ?: throw DomainException("الجهاز غير موجود")
        val updated = d.copy(status = K.DEVICE_APPROVED, approvedBy = actor.fullName, approvedAt = System.currentTimeMillis(), oneTimeCode = "")
        dao.upsertDevice(updated)
        audit(actor, device, "اعتماد جهاز", "الأجهزة", "اعتمد ربط الجهاز «${d.name}» برمز لمرة واحدة", d.id.take(8), "WARN")
        return updated
    }

    suspend fun rejectDevice(id: String, actor: UserEntity, device: DeviceEntity) {
        if (!actor.can(Module.USERS, Action.APPROVE)) throw DomainException("لا تملك صلاحية رفض الأجهزة")
        val d = dao.getDevice(id) ?: throw DomainException("الجهاز غير موجود")
        dao.upsertDevice(d.copy(status = K.DEVICE_BLOCKED))
        audit(actor, device, "رفض جهاز", "الأجهزة", "رفض طلب ربط الجهاز «${d.name}»", d.id.take(8), "WARN")
    }

    suspend fun blockDevice(id: String, actor: UserEntity, device: DeviceEntity): DeviceEntity {
        if (!actor.can(Module.USERS, Action.REVERSE)) throw DomainException("لا تملك صلاحية إيقاف الأجهزة")
        val d = dao.getDevice(id) ?: throw DomainException("الجهاز غير موجود")
        val updated = d.copy(status = K.DEVICE_BLOCKED)
        dao.upsertDevice(updated)
        audit(actor, device, "إيقاف جهاز", "الأجهزة", "أوقف الجهاز «${d.name}» فوراً — تبقى بياناته المحلية مشفرة", d.id.take(8), "CRITICAL")
        return updated
    }

    suspend fun unblockDevice(id: String, actor: UserEntity, device: DeviceEntity): DeviceEntity {
        if (!actor.can(Module.USERS, Action.REVERSE)) throw DomainException("لا تملك صلاحية إدارة الأجهزة")
        val d = dao.getDevice(id) ?: throw DomainException("الجهاز غير موجود")
        val updated = d.copy(status = K.DEVICE_APPROVED)
        dao.upsertDevice(updated)
        audit(actor, device, "إعادة تفعيل جهاز", "الأجهزة", "أعاد تفعيل الجهاز «${d.name}»", d.id.take(8), "WARN")
        return updated
    }

    suspend fun createDeviceEnrollment(name: String, actor: UserEntity, device: DeviceEntity): DeviceEntity {
        if (!actor.can(Module.USERS, Action.CREATE)) throw DomainException("لا تملك صلاحية إضافة الأجهزة")
        val d = DeviceEntity(
            id = Ids.uuid(), name = name.ifBlank { "جهاز جديد" }, status = K.DEVICE_PENDING, oneTimeCode = Ids.otp(),
            requestedByUserId = actor.id, requestedByName = actor.fullName, createdAt = System.currentTimeMillis(),
        )
        dao.upsertDevice(d)
        audit(actor, device, "رمز ربط جهاز", "الأجهزة", "أنشأ رمز ربط لمرة واحدة للجهاز «${d.name}»", d.id.take(8), "WARN")
        return d
    }

    suspend fun saveSettingAudited(key: String, value: String, actor: UserEntity, device: DeviceEntity, action: String, details: String, severity: String = "WARN") {
        setSetting(key, value)
        audit(actor, device, action, "الإعدادات", details, key, severity)
    }
}

/** Cash effects of an approved/reversed voucher: list of (currencyCode, signedDeltaMinor). */
fun effectsOf(v: VoucherEntity, byId: Map<String, VoucherEntity>): List<Pair<String, Long>> {
    if (v.reversesVoucherId != null) {
        val orig = byId[v.reversesVoucherId] ?: return emptyList()
        return effectsOf(orig, emptyMap()).map { it.first to -it.second }
    }
    val out = mutableListOf<Pair<String, Long>>()
    if (v.cashDeltaMinor != 0L) out += v.currency to v.cashDeltaMinor
    if (v.type == K.EXCHANGE && v.targetCurrency != null && v.targetAmountMinor != 0L) out += v.targetCurrency to v.targetAmountMinor
    return out
}

fun voucherDisplayType(v: VoucherEntity): String = if (v.reversesVoucherId != null) "قيد عكسي" else voucherTypeLabel(v.type)
