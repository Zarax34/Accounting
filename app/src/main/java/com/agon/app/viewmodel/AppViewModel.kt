package com.agon.app.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.agon.app.data.AccountEntity
import com.agon.app.data.Action
import com.agon.app.data.AppDatabase
import com.agon.app.data.AppJson
import com.agon.app.data.AppRepository
import com.agon.app.data.BudgetLineEntity
import com.agon.app.data.Currency
import com.agon.app.data.CustodyEntity
import com.agon.app.data.DebtEntity
import com.agon.app.data.DomainException
import com.agon.app.data.Exporter
import com.agon.app.data.Fmt
import com.agon.app.data.Hash
import com.agon.app.data.Ids
import com.agon.app.data.K
import com.agon.app.data.ManualLineDto
import com.agon.app.data.Module
import com.agon.app.data.PartyEntity
import com.agon.app.data.ReportBuilder
import com.agon.app.data.ReportData
import com.agon.app.data.ReportTable
import com.agon.app.data.RoleEntity
import com.agon.app.data.SettlementLineDto
import com.agon.app.data.Totp
import com.agon.app.data.UserEntity
import com.agon.app.data.VoucherEntity
import com.agon.app.data.BackupManager
import com.agon.app.data.can
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class AuthStage { LOADING, LOGIN, TWO_FACTOR, DEVICE_PENDING, DEVICE_BLOCKED, ACTIVE }

data class SessionState(
    val stage: AuthStage = AuthStage.LOADING,
    val user: UserEntity? = null,
    val pendingUser: UserEntity? = null,
    val device: com.agon.app.data.DeviceEntity? = null,
    val locked: Boolean = false,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("agon_session", Context.MODE_PRIVATE)
    val repo = AppRepository(AppDatabase.get(app).dao())
    val dao = repo.dao
    val dbEncrypted: Boolean get() = AppDatabase.encrypted

    private val deviceId: String = prefs.getString("device_id", null) ?: Ids.uuid().also { prefs.edit().putString("device_id", it).apply() }
    private val deviceName: String = (Build.MANUFACTURER + " " + Build.MODEL).trim().ifBlank { "جهاز أندرويد" }

    private val _session = MutableStateFlow(SessionState())
    val session: StateFlow<SessionState> = _session.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _networkAvailable = MutableStateFlow(true)
    private val _offlineMode = MutableStateFlow(false)
    private var backgroundAt = 0L

    val settings: StateFlow<Map<String, String>> = repo.dao.observeSettings()
        .map { list -> list.associate { it.key to it.value } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val isOnline: StateFlow<Boolean> = combine(_networkAvailable, _offlineMode) { net, off -> net && !off }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val users: StateFlow<List<UserEntity>> = repo.dao.observeUsers().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val roles: StateFlow<List<RoleEntity>> = repo.dao.observeRoles().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val devices: StateFlow<List<com.agon.app.data.DeviceEntity>> = repo.dao.observeDevices().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val accounts: StateFlow<List<AccountEntity>> = repo.dao.observeAccounts().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val budgetLines: StateFlow<List<BudgetLineEntity>> = repo.dao.observeBudgetLines().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val parties: StateFlow<List<PartyEntity>> = repo.dao.observeParties().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val vouchers: StateFlow<List<VoucherEntity>> = repo.dao.observeVouchers().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val entries: StateFlow<List<com.agon.app.data.JournalEntryEntity>> = repo.dao.observeEntries().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val lines: StateFlow<List<com.agon.app.data.JournalLineEntity>> = repo.dao.observeLines().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val cashBalances: StateFlow<List<com.agon.app.data.CashBalanceEntity>> = repo.dao.observeCash().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val debts: StateFlow<List<DebtEntity>> = repo.dao.observeDebts().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val custodies: StateFlow<List<CustodyEntity>> = repo.dao.observeCustodies().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val cashCounts: StateFlow<List<com.agon.app.data.CashCountEntity>> = repo.dao.observeCashCounts().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val dailyCloses: StateFlow<List<com.agon.app.data.DailyCloseEntity>> = repo.dao.observeCloses().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val auditLogs: StateFlow<List<com.agon.app.data.AuditEntity>> = repo.dao.observeAudit().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        // The cloud service is simulated inside the app, so the connection state is
        // controlled by the "offline mode" toggle (محاكاة انقطاع الإنترنت) instead of the
        // device's physical connectivity. This keeps sync behaviour identical everywhere.
        _networkAvailable.value = true

        viewModelScope.launch {
            repo.dao.observeSettings().collect { list ->
                val map = list.associate { it.key to it.value }
                _offlineMode.value = map[K.SETTING_OFFLINE] == "true"
            }
        }

        viewModelScope.launch {
            try {
                val device = repo.bootstrap(deviceId, deviceName)
                restoreSession(device)
            } catch (t: Throwable) {
                _events.tryEmit("تعذر تهيئة التطبيق: ${t.message}")
                _session.update { it.copy(stage = AuthStage.LOGIN) }
            }
        }

        viewModelScope.launch {
            while (isActive) {
                delay(45_000)
                if (_session.value.stage == AuthStage.ACTIVE && isOnline.value) syncNow("تلقائي")
            }
        }
    }

    private suspend fun restoreSession(device: com.agon.app.data.DeviceEntity) {
        val uid = prefs.getString("userId", null)
        val user = uid?.let { repo.dao.getUser(it) }
        if (user == null || !user.active) {
            _session.value = SessionState(stage = AuthStage.LOGIN, device = device)
            return
        }
        when (device.status) {
            K.DEVICE_APPROVED -> _session.value = SessionState(stage = AuthStage.ACTIVE, user = user, device = device)
            K.DEVICE_BLOCKED -> _session.value = SessionState(stage = AuthStage.DEVICE_BLOCKED, pendingUser = user, device = device)
            else -> _session.value = SessionState(stage = AuthStage.DEVICE_PENDING, pendingUser = user, device = device)
        }
    }

    private fun emit(msg: String) {
        _events.tryEmit(msg)
    }

    // ------------------------------------------------------------------ auth

    fun login(username: String, password: String) {
        if (username.isBlank() || password.isBlank()) {
            emit("أدخل اسم المستخدم وكلمة المرور")
            return
        }
        viewModelScope.launch {
            try {
                val u = repo.authenticate(username, password)
                _session.update { it.copy(stage = AuthStage.TWO_FACTOR, pendingUser = u) }
            } catch (e: DomainException) {
                emit(e.message ?: "تعذر الدخول")
            } catch (t: Throwable) {
                emit("خطأ غير متوقع: ${t.message}")
            }
        }
    }

    fun cancelTwoFactor() {
        _session.update { it.copy(stage = AuthStage.LOGIN, pendingUser = null) }
    }

    fun verifyTwoFactor(code: String) {
        val pending = _session.value.pendingUser ?: return
        viewModelScope.launch {
            if (!Totp.verify(pending.totpSecret, code, System.currentTimeMillis())) {
                emit("رمز التحقق غير صحيح — استخدم الرمز المعروض حالياً")
                return@launch
            }
            val device = repo.dao.getDevice(deviceId)
            when (device?.status) {
                K.DEVICE_APPROVED -> activateSession(pending, device)
                K.DEVICE_PENDING -> _session.update { it.copy(stage = AuthStage.DEVICE_PENDING, device = device) }
                K.DEVICE_BLOCKED -> _session.update { it.copy(stage = AuthStage.DEVICE_BLOCKED, device = device) }
                else -> {
                    emit("الجهاز غير مسجل — أعد تشغيل التطبيق")
                    _session.update { it.copy(stage = AuthStage.LOGIN, pendingUser = null) }
                }
            }
        }
    }

    private suspend fun activateSession(user: UserEntity, device: com.agon.app.data.DeviceEntity) {
        prefs.edit().putString("userId", user.id).apply()
        _session.value = SessionState(stage = AuthStage.ACTIVE, user = user, device = device, locked = false)
        repo.audit(user, device, "دخول", "النظام", "تسجيل دخول بعد التحقق بخطوتين من الجهاز «${device.name}»", "", "INFO")
        maybeDailyBackup(user, device)
        syncNow("عند الدخول")
    }

    fun refreshDeviceStatus() {
        val pending = _session.value.pendingUser ?: return
        viewModelScope.launch {
            val device = repo.dao.getDevice(deviceId) ?: return@launch
            when (device.status) {
                K.DEVICE_APPROVED -> activateSession(pending, device)
                K.DEVICE_BLOCKED -> _session.update { it.copy(stage = AuthStage.DEVICE_BLOCKED, device = device) }
                else -> emit("ما زال الجهاز بانتظار موافقة مسؤول النظام")
            }
        }
    }

    fun logout() {
        val s = _session.value
        viewModelScope.launch {
            s.user?.let { repo.audit(it, s.device, "خروج", "النظام", "تسجيل خروج", "", "INFO") }
            prefs.edit().remove("userId").apply()
            _session.value = SessionState(stage = AuthStage.LOGIN, device = repo.dao.getDevice(deviceId))
        }
    }

    fun onAppBackground() {
        backgroundAt = System.currentTimeMillis()
    }

    fun onAppForeground() {
        val s = _session.value
        if (s.stage != AuthStage.ACTIVE || s.locked) return
        if (settings.value[K.SETTING_LOCK] == "true" && backgroundAt > 0 && System.currentTimeMillis() - backgroundAt > 60_000L) {
            _session.update { it.copy(locked = true) }
        }
    }

    fun lockNow() {
        if (settings.value[K.SETTING_LOCK] == "true") _session.update { it.copy(locked = true) }
        else emit("قفل التطبيق غير مفعّل — فعّله من الإعدادات")
    }

    fun unlock(pin: String) {
        val stored = settings.value[K.SETTING_PIN] ?: ""
        if (stored.isNotBlank() && Hash.verify(Fmt.normalizeDigits(pin).trim(), stored)) {
            _session.update { it.copy(locked = false) }
        } else {
            emit("رمز القفل غير صحيح")
        }
    }

    // ------------------------------------------------------------------ sync & backup

    fun syncNow(trigger: String = "يدوي") {
        val s = _session.value
        val user = s.user ?: return
        val device = s.device ?: return
        if (_syncing.value) return
        if (_offlineMode.value || !_networkAvailable.value) {
            if (trigger == "يدوي") emit("لا يوجد اتصال — تُحفظ المستندات محلياً وتُزامن تلقائياً عند توفر الإنترنت")
            return
        }
        viewModelScope.launch {
            _syncing.value = true
            try {
                val outcome = repo.syncPending(user, device, trigger)
                refreshSession()
                if (trigger == "يدوي" || outcome.processed > 0 || outcome.failed > 0) emit(outcome.message)
            } catch (e: DomainException) {
                emit(e.message ?: "تعذرت المزامنة")
                refreshSession()
            } catch (t: Throwable) {
                emit("تعذرت المزامنة: ${t.message}")
            } finally {
                _syncing.value = false
            }
        }
    }

    private suspend fun refreshSession() {
        val s = _session.value
        val d = repo.dao.getDevice(deviceId)
        if (d != null && d.status == K.DEVICE_BLOCKED) {
            _session.update { it.copy(stage = AuthStage.DEVICE_BLOCKED, device = d) }
            return
        }
        val u = s.user?.let { repo.dao.getUser(it.id) }
        if (u == null || !u.active) {
            prefs.edit().remove("userId").apply()
            _session.value = SessionState(stage = AuthStage.LOGIN, device = d)
            return
        }
        _session.update { it.copy(user = u, device = d) }
    }

    private suspend fun maybeDailyBackup(user: UserEntity, device: com.agon.app.data.DeviceEntity) {
        val today = Fmt.dayKey(System.currentTimeMillis())
        if (repo.getSetting(K.SETTING_LAST_BACKUP) == today) return
        try {
            val f = BackupManager.writeDailyBackup(getApplication(), repo.dao)
            repo.setSetting(K.SETTING_LAST_BACKUP, today)
            repo.audit(user, device, "نسخ احتياطي يومي", "النظام", "نسخة احتياطية مشفرة تلقائية: ${f.name}", f.name, "INFO")
        } catch (t: Throwable) {
            // backup failure must not block login
        }
    }

    fun runBackupNow() {
        val s = _session.value
        val user = s.user ?: return
        val device = s.device ?: return
        viewModelScope.launch {
            try {
                val f = withContext(Dispatchers.IO) { BackupManager.writeDailyBackup(getApplication(), repo.dao) }
                repo.setSetting(K.SETTING_LAST_BACKUP, Fmt.dayKey(System.currentTimeMillis()))
                repo.audit(user, device, "نسخ احتياطي", "النظام", "نسخة احتياطية مشفرة: ${f.name}", f.name, "INFO")
                emit("تم إنشاء نسخة احتياطية مشفرة: ${f.name}")
            } catch (t: Throwable) {
                emit("تعذر النسخ الاحتياطي: ${t.message}")
            }
        }
    }

    fun exportBackupCopy() {
        val s = _session.value
        val user = s.user ?: return
        val device = s.device ?: return
        viewModelScope.launch {
            try {
                val f = withContext(Dispatchers.IO) { BackupManager.writeExportCopy(getApplication(), repo.dao) }
                repo.audit(user, device, "تصدير نسخة", "النظام", "نسخة مصدّرة يحتفظ بها الجهة: ${f.name}", f.name, "WARN")
                Exporter.shareFile(getApplication(), f, "application/json")
                emit("تم إنشاء النسخة المصدّرة: ${f.name}")
            } catch (t: Throwable) {
                emit("تعذر التصدير: ${t.message}")
            }
        }
    }

    // ------------------------------------------------------------------ vouchers

    private fun withSession(block: suspend (UserEntity, com.agon.app.data.DeviceEntity) -> Unit) {
        val s = _session.value
        val user = s.user ?: return
        val device = s.device ?: return
        viewModelScope.launch {
            try {
                block(user, device)
            } catch (e: DomainException) {
                emit(e.message ?: "خطأ")
            } catch (t: Throwable) {
                emit("خطأ غير متوقع: ${t.message}")
            }
        }
    }

    private fun requireOnline(): Boolean {
        if (_offlineMode.value || !_networkAvailable.value) {
            emit("يتطلب اتصالاً بالخدمة السحابية — سيتم الحفظ محلياً فقط")
            return false
        }
        return true
    }

    private fun savedMessage(label: String): String =
        if (isOnline.value) "تم حفظ $label — جارٍ المزامنة" else "حُفظ $label كمسودة محلية — ستتم المزامنة عند توفر الإنترنت"

    fun saveReceipt(existingId: String?, date: Long, currency: Currency, amountMinor: Long, rateMicros: Long, partyId: String?, partyName: String, counterAccountId: String, budgetLineId: String?, description: String, payerName: String) {
        withSession { user, device ->
            if (amountMinor <= 0) throw DomainException("أدخل مبلغاً صحيحاً أكبر من صفر")
            if (counterAccountId.isBlank()) throw DomainException("اختر الحساب المقابل")
            val existing = existingId?.let { repo.dao.getVoucher(it) }
            val v = repo.buildVoucher(existing, K.RECEIPT, user, device, date, currency, amountMinor, rateMicros, partyId = partyId, partyName = partyName, counterAccountId = counterAccountId, budgetLineId = budgetLineId, description = description, beneficiary = payerName)
            repo.saveVoucherDraft(v, user, device)
            emit(savedMessage("سند القبض"))
            syncNow("تلقائي")
        }
    }

    fun savePayment(existingId: String?, date: Long, currency: Currency, amountMinor: Long, rateMicros: Long, partyId: String?, partyName: String, counterAccountId: String, budgetLineId: String?, description: String, beneficiary: String) {
        withSession { user, device ->
            if (amountMinor <= 0) throw DomainException("أدخل مبلغاً صحيحاً أكبر من صفر")
            if (counterAccountId.isBlank()) throw DomainException("اختر حساب المصروف")
            val bal = cashBalances.value.firstOrNull { it.currency == currency.code }?.balanceMinor ?: 0L
            if (amountMinor > bal) throw DomainException("المبلغ يتجاوز رصيد ${currency.label} المتاح (${Fmt.money(bal, currency.code)})")
            val existing = existingId?.let { repo.dao.getVoucher(it) }
            val v = repo.buildVoucher(existing, K.PAYMENT, user, device, date, currency, amountMinor, rateMicros, partyId = partyId, partyName = partyName, counterAccountId = counterAccountId, budgetLineId = budgetLineId, description = description, beneficiary = beneficiary)
            repo.saveVoucherDraft(v, user, device)
            emit(savedMessage("سند الصرف"))
            syncNow("تلقائي")
        }
    }

    fun saveExchange(existingId: String?, date: Long, from: Currency, amountMinor: Long, fromRateMicros: Long, to: Currency, toAmountMinor: Long, toRateMicros: Long, description: String) {
        withSession { user, device ->
            if (from == to) throw DomainException("اختر عملتين مختلفتين")
            if (amountMinor <= 0 || toAmountMinor <= 0) throw DomainException("أدخل مبالغ صحيحة للمصارفة")
            val bal = cashBalances.value.firstOrNull { it.currency == from.code }?.balanceMinor ?: 0L
            if (amountMinor > bal) throw DomainException("المبلغ يتجاوز رصيد ${from.label} المتاح (${Fmt.money(bal, from.code)})")
            val existing = existingId?.let { repo.dao.getVoucher(it) }
            val v = repo.buildVoucher(existing, K.EXCHANGE, user, device, date, from, amountMinor, fromRateMicros, targetCurrency = to, targetAmountMinor = toAmountMinor, targetRateMicros = toRateMicros, description = description.ifBlank { "مصارفة ${from.label} إلى ${to.label}" }, beneficiary = "مصارفة")
            repo.saveVoucherDraft(v, user, device)
            emit(savedMessage("سند المصارفة"))
            syncNow("تلقائي")
        }
    }

    fun saveManualEntry(existingId: String?, date: Long, description: String, lines: List<ManualLineDto>) {
        withSession { user, device ->
            val clean = lines.filter { it.accountId.isNotBlank() && (it.debitMinor > 0 || it.creditMinor > 0) }
            val td = clean.sumOf { it.debitMinor }
            val tc = clean.sumOf { it.creditMinor }
            if (clean.size < 2) throw DomainException("القيد اليدوي يتطلب سطرين على الأقل")
            if (td <= 0 || td != tc) throw DomainException("القيد غير متوازن: المدين ${Fmt.amount(td)} والدائن ${Fmt.amount(tc)}")
            if (description.isBlank()) throw DomainException("أدخل بيان القيد")
            val existing = existingId?.let { repo.dao.getVoucher(it) }
            val v = repo.buildVoucher(existing, K.MANUAL, user, device, date, Currency.YER, td, 1_000_000L, description = description.trim(), linesJson = AppJson.manualLinesToJson(clean))
            repo.saveVoucherDraft(v, user, device)
            emit(savedMessage("القيد اليدوي"))
            syncNow("تلقائي")
        }
    }

    fun deleteDraftVoucher(id: String) {
        withSession { user, device ->
            repo.deleteDraftVoucher(id, user, device)
            emit("تم حذف المسودة")
        }
    }

    fun approveVoucher(id: String) {
        if (!requireOnline()) return
        withSession { user, device ->
            repo.approveVoucher(id, user, device)
            emit("تم اعتماد السند وترحيل القيد المحاسبي")
        }
    }

    fun rejectVoucher(id: String, reason: String) {
        if (!requireOnline()) return
        withSession { user, device ->
            repo.rejectVoucher(id, user, reason, device)
            emit("تم رفض السند")
        }
    }

    fun reverseVoucher(id: String, reason: String) {
        if (!requireOnline()) return
        withSession { user, device ->
            val rev = repo.reverseVoucher(id, user, reason, device)
            emit("تم إنشاء القيد العكسي ${rev.officialNo ?: ""}")
        }
    }

    // ------------------------------------------------------------------ custody

    fun saveCustody(existingId: String?, beneficiaryName: String, purpose: String, currency: Currency, amountMinor: Long, dueDate: Long) {
        withSession { user, device ->
            if (beneficiaryName.isBlank()) throw DomainException("أدخل اسم المستفيد")
            if (purpose.isBlank()) throw DomainException("أدخل الغرض من العهدة")
            if (amountMinor <= 0) throw DomainException("أدخل مبلغاً صحيحاً")
            if (dueDate < Fmt.startOfDay(System.currentTimeMillis())) throw DomainException("تاريخ الاستحقاق يجب أن يكون اليوم أو لاحقاً")
            val existing = existingId?.let { repo.dao.getCustody(it) }
            val base = existing ?: CustodyEntity(
                id = Ids.uuid(), beneficiaryName = "", purpose = "", currency = currency.code, amountMinor = 0L,
                rateMicros = 1_000_000L, dueDate = dueDate, requestedBy = user.id, requestedByName = user.fullName,
                createdAt = System.currentTimeMillis(),
            )
            val c = base.copy(beneficiaryName = beneficiaryName.trim(), purpose = purpose.trim(), currency = currency.code, amountMinor = amountMinor, rateMicros = repo.rateMicros(currency.code), dueDate = dueDate, status = K.LOCAL_DRAFT, syncError = null)
            repo.saveCustodyDraft(c, user, device)
            emit(savedMessage("طلب العهدة"))
            syncNow("تلقائي")
        }
    }

    fun deleteDraftCustody(id: String) {
        withSession { user, device ->
            repo.deleteDraftCustody(id, user, device)
            emit("تم حذف المسودة")
        }
    }

    fun approveCustody(id: String) {
        if (!requireOnline()) return
        withSession { user, device ->
            repo.approveCustody(id, user, device)
            emit("تم اعتماد طلب العهدة")
        }
    }

    fun rejectCustody(id: String, reason: String) {
        if (!requireOnline()) return
        withSession { user, device ->
            repo.rejectCustody(id, user, reason, device)
            emit("تم رفض طلب العهدة")
        }
    }

    fun disburseCustody(id: String) {
        withSession { user, device ->
            repo.disburseCustody(id, user, device)
            emit(savedMessage("سند صرف العهدة"))
            syncNow("تلقائي")
        }
    }

    fun settleCustody(id: String, lines: List<SettlementLineDto>, attachments: List<String>, note: String) {
        withSession { user, device ->
            repo.settleCustody(id, lines, attachments, note, user, device)
            emit(savedMessage("تسوية العهدة"))
            syncNow("تلقائي")
        }
    }

    // ------------------------------------------------------------------ debts

    fun saveDebt(existingId: String?, partyId: String, partyName: String, direction: String, description: String, currency: Currency, amountMinor: Long, date: Long, dueDate: Long, counterAccountId: String?, budgetLineId: String?) {
        withSession { user, device ->
            if (partyName.isBlank()) throw DomainException("اختر الطرف أو أضف طرفاً جديداً")
            if (description.isBlank()) throw DomainException("أدخل بيان الدين")
            if (amountMinor <= 0) throw DomainException("أدخل مبلغاً صحيحاً")
            if (dueDate < date) throw DomainException("تاريخ الاستحقاق يجب أن يكون بعد تاريخ الاستحقاق/النشأة")
            val existing = existingId?.let { repo.dao.getDebt(it) }
            val base = existing ?: DebtEntity(
                id = Ids.uuid(), partyId = partyId, partyName = partyName, direction = direction, description = "",
                currency = currency.code, amountMinor = 0L, rateMicros = 1_000_000L, date = date, dueDate = dueDate,
                createdBy = user.id, createdByName = user.fullName, createdAt = System.currentTimeMillis(),
            )
            val d = base.copy(partyId = partyId, partyName = partyName.trim(), direction = direction, description = description.trim(), currency = currency.code, amountMinor = amountMinor, rateMicros = repo.rateMicros(currency.code), date = date, dueDate = dueDate, counterAccountId = counterAccountId, budgetLineId = budgetLineId, status = K.LOCAL_DRAFT, syncError = null)
            repo.saveDebtDraft(d, user, device)
            emit(savedMessage("الدين"))
            syncNow("تلقائي")
        }
    }

    fun deleteDraftDebt(id: String) {
        withSession { user, device ->
            repo.deleteDraftDebt(id, user, device)
            emit("تم حذف المسودة")
        }
    }

    fun approveDebt(id: String) {
        if (!requireOnline()) return
        withSession { user, device ->
            repo.approveDebt(id, user, device)
            emit("تم اعتماد الدين وترحيل قيد الاستحقاق")
        }
    }

    fun rejectDebt(id: String, reason: String) {
        if (!requireOnline()) return
        withSession { user, device ->
            repo.rejectDebt(id, user, reason, device)
            emit("تم رفض الدين")
        }
    }

    fun payDebt(debtId: String, amountMinor: Long, date: Long, note: String) {
        withSession { user, device ->
            repo.payDebt(debtId, amountMinor, date, note, user, device)
            emit(savedMessage("سند السداد"))
            syncNow("تلقائي")
        }
    }

    fun saveParty(name: String, type: String, phone: String) {
        withSession { user, device ->
            if (name.isBlank()) throw DomainException("أدخل اسم الطرف")
            val p = PartyEntity(id = Ids.uuid(), name = name.trim(), type = type, phone = phone.trim(), createdAt = System.currentTimeMillis())
            repo.dao.upsertParty(p)
            repo.audit(user, device, "إضافة طرف", "الديون", "أضاف الطرف ${p.name} (${if (type == "CUSTOMER") "عميل" else "مورد"})", p.name, "INFO")
            emit("تمت إضافة الطرف")
        }
    }

    // ------------------------------------------------------------------ cash count

    fun saveCashCount(date: Long, counted: Map<String, Long>, notes: String) {
        withSession { user, device ->
            repo.saveCashCountDraft(date, counted, notes, user, device)
            emit(savedMessage("محضر الجرد"))
            syncNow("تلقائي")
        }
    }

    fun approveCashCount(id: String) {
        if (!requireOnline()) return
        withSession { user, device ->
            repo.approveCashCount(id, user, device)
            emit("تم اعتماد محضر الجرد وإقفال اليوم")
        }
    }

    fun rejectCashCount(id: String, reason: String) {
        if (!requireOnline()) return
        withSession { user, device ->
            repo.rejectCashCount(id, user, reason, device)
            emit("تم رفض محضر الجرد")
        }
    }

    // ------------------------------------------------------------------ accounts & budget

    fun saveAccount(code: String, name: String, type: String, parentId: String?) {
        withSession { user, device ->
            if (!user.can(Module.ENTRIES, Action.CREATE)) throw DomainException("لا تملك صلاحية إضافة حسابات")
            val c = code.trim()
            if (c.isBlank() || name.isBlank()) throw DomainException("أدخل رمز واسم الحساب")
            if (accounts.value.any { it.code == c }) throw DomainException("رمز الحساب مستخدم مسبقاً")
            val acc = AccountEntity(id = "acc-$c-" + Ids.ref().take(3).lowercase(), code = c, nameAr = name.trim(), type = type, parentId = parentId, active = true)
            repo.dao.upsertAccount(acc)
            repo.audit(user, device, "إضافة حساب", "القيود", "أضاف حساب ${acc.code} ${acc.nameAr}", acc.code, "INFO")
            emit("تمت إضافة الحساب")
        }
    }

    fun saveBudgetLine(code: String, name: String, year: Int, allocatedMinor: Long) {
        withSession { user, device ->
            if (!user.can(Module.ENTRIES, Action.CREATE)) throw DomainException("لا تملك صلاحية تعديل بنود الموازنة")
            if (code.isBlank() || name.isBlank()) throw DomainException("أدخل رمز واسم البند")
            if (allocatedMinor <= 0) throw DomainException("أدخل مبلغاً مخصصاً صحيحاً")
            val b = BudgetLineEntity(id = "b-" + Ids.ref().lowercase(), code = code.trim(), nameAr = name.trim(), fiscalYear = year, allocatedMinor = allocatedMinor)
            repo.dao.upsertBudgetLine(b)
            repo.audit(user, device, "إضافة بند موازنة", "القيود", "أضاف بند الموازنة ${b.code} ${b.nameAr}", b.code, "INFO")
            emit("تمت إضافة بند الموازنة")
        }
    }

    // ------------------------------------------------------------------ users, roles, devices

    fun saveUser(updated: UserEntity) {
        withSession { user, device ->
            repo.saveUser(updated, user, device)
            emit("تم حفظ صلاحيات المستخدم — كل تغيير مُسجَّل في سجل التدقيق")
            refreshSession()
        }
    }

    fun createUser(username: String, fullName: String, jobTitle: String, roleId: String, password: String) {
        withSession { user, device ->
            repo.createUser(username, fullName, jobTitle, roleId, password, user, device)
            emit("تمت إضافة المستخدم — يمكنه الدخول بكلمة المرور والتحقق بخطوتين")
        }
    }

    fun saveRole(role: RoleEntity, applyToUsers: Boolean) {
        withSession { user, device ->
            repo.saveRole(role, applyToUsers, user, device)
            emit("تم حفظ قالب الدور")
        }
    }

    fun approveDevice(id: String) {
        withSession { user, device ->
            repo.approveDevice(id, user, device)
            emit("تم اعتماد الجهاز")
        }
    }

    fun rejectDevice(id: String) {
        withSession { user, device ->
            repo.rejectDevice(id, user, device)
            emit("تم رفض الجهاز")
        }
    }

    fun blockDevice(id: String) {
        withSession { user, device ->
            repo.blockDevice(id, user, device)
            emit("تم إيقاف الجهاز فوراً")
            refreshSession()
        }
    }

    fun unblockDevice(id: String) {
        withSession { user, device ->
            repo.unblockDevice(id, user, device)
            emit("تمت إعادة تفعيل الجهاز")
        }
    }

    fun createDeviceEnrollment(name: String) {
        withSession { user, device ->
            val d = repo.createDeviceEnrollment(name, user, device)
            emit("رمز الربط لمرة واحدة: ${d.oneTimeCode}")
        }
    }

    // ------------------------------------------------------------------ settings

    fun setOfflineMode(enabled: Boolean) {
        val s = _session.value
        val user = s.user ?: return
        val device = s.device ?: return
        viewModelScope.launch {
            repo.setSetting(K.SETTING_OFFLINE, enabled.toString())
            _offlineMode.value = enabled
            repo.audit(user, device, "تغيير وضع الاتصال", "الإعدادات", if (enabled) "تفعيل وضع عدم الاتصال" else "إلغاء وضع عدم الاتصال", "", "INFO")
            emit(if (enabled) "وضع عدم الاتصال مفعّل — ستُحفظ المستندات محلياً" else "عاد الاتصال — جارٍ المزامنة")
            if (!enabled) syncNow("عودة الاتصال")
        }
    }

    fun setPreventSelfApproval(enabled: Boolean) {
        withSession { user, device ->
            if (!user.can(Module.USERS, Action.EDIT_DRAFT)) throw DomainException("لا تملك صلاحية تعديل إعدادات النظام")
            repo.saveSettingAudited(
                K.SETTING_PREVENT_SELF, enabled.toString(), user, device, "تعديل إعداد",
                if (enabled) "تفعيل منع الاعتماد الذاتي — يلزم معتمد آخر لكل اعتماد" else "إغلاق منع الاعتماد الذاتي — يُعلَّم السند المعتمد ذاتياً ويظهر في تقرير المراجع",
                "CRITICAL",
            )
            emit(if (enabled) "تم تفعيل منع الاعتماد الذاتي" else "تم إغلاق منع الاعتماد الذاتي")
        }
    }

    fun setRate(currency: Currency, micros: Long) {
        withSession { user, device ->
            if (!user.can(Module.USERS, Action.EDIT_DRAFT) && !user.can(Module.ENTRIES, Action.CREATE)) throw DomainException("لا تملك صلاحية تعديل أسعار الصرف")
            if (micros <= 0) throw DomainException("سعر الصرف غير صحيح")
            val key = if (currency == Currency.USD) K.SETTING_RATE_USD else K.SETTING_RATE_SAR
            val old = repo.getSetting(key)
            repo.saveSettingAudited(key, micros.toString(), user, device, "تعديل سعر الصرف", "تعديل سعر صرف ${currency.label} من ${Fmt.rate(old.toLongOrNull() ?: 0L)} إلى ${Fmt.rate(micros)} ر.ي")
            emit("تم تحديث سعر الصرف")
        }
    }

    fun setLockEnabled(enabled: Boolean, pin: String) {
        withSession { user, device ->
            val p = Fmt.normalizeDigits(pin).trim()
            if (enabled) {
                if (p.length !in 4..6 || p.any { !it.isDigit() }) throw DomainException("رمز القفل يجب أن يكون من 4 إلى 6 أرقام")
                repo.setSetting(K.SETTING_PIN, Hash.sha256(p))
                repo.setSetting(K.SETTING_LOCK, "true")
                repo.audit(user, device, "تفعيل قفل التطبيق", "الإعدادات", "تفعيل قفل التطبيق برمز PIN", "", "WARN")
                emit("تم تفعيل قفل التطبيق")
            } else {
                if (!Hash.verify(p, repo.getSetting(K.SETTING_PIN))) throw DomainException("رمز القفل الحالي غير صحيح")
                repo.setSetting(K.SETTING_LOCK, "false")
                repo.setSetting(K.SETTING_PIN, "")
                repo.audit(user, device, "إلغاء قفل التطبيق", "الإعدادات", "إلغاء قفل التطبيق", "", "WARN")
                emit("تم إلغاء قفل التطبيق")
            }
        }
    }

    // ------------------------------------------------------------------ reports & export

    fun buildReport(type: String, from: Long, to: Long, accountId: String?, partyId: String?): ReportTable {
        val data = ReportData(
            vouchers = vouchers.value, entries = entries.value, lines = lines.value, accounts = accounts.value,
            budgetLines = budgetLines.value, custodies = custodies.value, debts = debts.value, cashCounts = cashCounts.value, parties = parties.value,
            cashBalances = cashBalances.value, settings = settings.value, users = users.value, audit = auditLogs.value,
        )
        return ReportBuilder.build(type, data, from, to, accountId, partyId, _session.value.user?.fullName ?: "")
    }

    fun exportReport(table: ReportTable, pdf: Boolean) = exportCustomTable(table, pdf)

    fun exportCustomTable(table: ReportTable, pdf: Boolean) = exportWithPermission(table, pdf, Module.REPORTS)

    private fun exportWithPermission(table: ReportTable, pdf: Boolean, module: Module) {
        val s = _session.value
        val user = s.user ?: return
        if (!user.can(module, Action.EXPORT)) {
            emit("لا تملك صلاحية التصدير")
            return
        }
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    if (pdf) Exporter.exportPdf(getApplication(), table) else Exporter.exportExcel(getApplication(), table)
                }
                repo.audit(user, s.device, "تصدير", "التقارير", "تصدير «${table.title}» بصيغة ${if (pdf) "PDF" else "Excel"}", table.title, "INFO")
                Exporter.shareFile(getApplication(), file, if (pdf) "application/pdf" else "application/vnd.ms-excel")
                emit("تم إنشاء الملف: ${file.name}")
            } catch (t: Throwable) {
                emit("تعذر التصدير: ${t.message}")
            }
        }
    }

    fun exportAuditLog() {
        val s = _session.value
        val user = s.user ?: return
        if (!user.can(Module.USERS, Action.EXPORT)) {
            emit("لا تملك صلاحية تصدير سجل التدقيق")
            return
        }
        val table = buildReport(ReportBuilder.AUDIT, 0L, Long.MAX_VALUE, null, null)
        exportWithPermission(table, pdf = false, module = Module.USERS)
    }

    // ------------------------------------------------------------------ attachments

    suspend fun importAttachment(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val dir = File(getApplication<Application>().filesDir, "attachments").apply { mkdirs() }
            val ext = getApplication<Application>().contentResolver.getType(uri)?.substringAfter("/")?.take(5) ?: "bin"
            val f = File(dir, "att-${System.currentTimeMillis()}.$ext")
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(f).use { out -> input.copyTo(out) }
            }
            if (f.exists() && f.length() > 0) f.absolutePath else null
        } catch (t: Throwable) {
            null
        }
    }

    fun addAttachmentFromUri(uri: Uri, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val path = importAttachment(uri)
            if (path == null) emit("تعذر إرفاق الملف") else emit("تم إرفاق المستند")
            onDone(path)
        }
    }

    suspend fun createDemoReceiptAttachment(amountLabel: String): String? = withContext(Dispatchers.IO) {
        try {
            val dir = File(getApplication<Application>().filesDir, "attachments").apply { mkdirs() }
            val f = File(dir, "receipt-${System.currentTimeMillis()}.png")
            val bmp = Bitmap.createBitmap(720, 460, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(Color.WHITE)
            val border = Paint().apply { color = Color.rgb(15, 76, 92); style = Paint.Style.STROKE; strokeWidth = 6f }
            c.drawRect(24f, 24f, 696f, 436f, border)
            val title = Paint().apply { color = Color.rgb(15, 76, 92); textSize = 40f; isAntiAlias = true; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.RIGHT }
            val body = Paint().apply { color = Color.rgb(40, 48, 52); textSize = 30f; isAntiAlias = true; textAlign = Paint.Align.RIGHT }
            c.drawText("إيصال مصروف", 660f, 100f, title)
            c.drawText("نظام إدارة الصندوق", 660f, 160f, body)
            c.drawText("المبلغ: $amountLabel", 660f, 230f, body)
            c.drawText("التاريخ: ${Fmt.date(System.currentTimeMillis())}", 660f, 290f, body)
            c.drawText("مستند تسوية عهدة — نسخة إلكترونية", 660f, 350f, body)
            c.drawText("إعداد أحمد — ديسمبر 2026", 660f, 405f, Paint(body).apply { textSize = 22f; color = Color.rgb(110, 120, 125) })
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 92, it) }
            f.absolutePath
        } catch (t: Throwable) {
            null
        }
    }

    fun createDemoAttachment(amountLabel: String, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val path = createDemoReceiptAttachment(amountLabel)
            if (path == null) emit("تعذر إنشاء الإيصال التجريبي") else emit("تم إرفاق إيصال تجريبي")
            onDone(path)
        }
    }

    fun attachmentName(path: String): String = File(path).name
}
