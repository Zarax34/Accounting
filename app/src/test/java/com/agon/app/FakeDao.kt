package com.agon.app

import com.agon.app.data.AccountEntity
import com.agon.app.data.AppDao
import com.agon.app.data.AuditEntity
import com.agon.app.data.BudgetLineEntity
import com.agon.app.data.CashBalanceEntity
import com.agon.app.data.CashCountEntity
import com.agon.app.data.CustodyEntity
import com.agon.app.data.DailyCloseEntity
import com.agon.app.data.DebtEntity
import com.agon.app.data.DeviceEntity
import com.agon.app.data.JournalEntryEntity
import com.agon.app.data.JournalLineEntity
import com.agon.app.data.PartyEntity
import com.agon.app.data.RoleEntity
import com.agon.app.data.SequenceEntity
import com.agon.app.data.SettingEntity
import com.agon.app.data.UserEntity
import com.agon.app.data.VoucherEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory AppDao used by JVM tests to exercise the full business engine. */
class FakeDao : AppDao {
    private val users = MutableStateFlow<List<UserEntity>>(emptyList())
    private val roles = MutableStateFlow<List<RoleEntity>>(emptyList())
    private val devices = MutableStateFlow<List<DeviceEntity>>(emptyList())
    private val accounts = MutableStateFlow<List<AccountEntity>>(emptyList())
    private val budgetLines = MutableStateFlow<List<BudgetLineEntity>>(emptyList())
    private val parties = MutableStateFlow<List<PartyEntity>>(emptyList())
    private val vouchers = MutableStateFlow<List<VoucherEntity>>(emptyList())
    private val entries = MutableStateFlow<List<JournalEntryEntity>>(emptyList())
    private val lines = MutableStateFlow<List<JournalLineEntity>>(emptyList())
    private val cash = MutableStateFlow<List<CashBalanceEntity>>(emptyList())
    private val debts = MutableStateFlow<List<DebtEntity>>(emptyList())
    private val custodies = MutableStateFlow<List<CustodyEntity>>(emptyList())
    private val cashCounts = MutableStateFlow<List<CashCountEntity>>(emptyList())
    private val closes = MutableStateFlow<List<DailyCloseEntity>>(emptyList())
    private val audit = MutableStateFlow<List<AuditEntity>>(emptyList())
    private val sequences = MutableStateFlow<List<SequenceEntity>>(emptyList())
    private val settings = MutableStateFlow<List<SettingEntity>>(emptyList())
    private var lineId = 0L
    private var auditId = 0L

    override fun observeUsers(): Flow<List<UserEntity>> = users
    override suspend fun getUsers(): List<UserEntity> = users.value
    override suspend fun getUser(id: String): UserEntity? = users.value.firstOrNull { it.id == id }
    override suspend fun getUserByUsername(u: String): UserEntity? = users.value.firstOrNull { it.username == u }
    override suspend fun upsertUser(u: UserEntity) { users.value = users.value.filter { it.id != u.id } + u }

    override fun observeRoles(): Flow<List<RoleEntity>> = roles
    override suspend fun getRoles(): List<RoleEntity> = roles.value
    override suspend fun getRole(id: String): RoleEntity? = roles.value.firstOrNull { it.id == id }
    override suspend fun upsertRole(r: RoleEntity) { roles.value = roles.value.filter { it.id != r.id } + r }

    override fun observeDevices(): Flow<List<DeviceEntity>> = devices
    override suspend fun getDevices(): List<DeviceEntity> = devices.value
    override suspend fun getDevice(id: String): DeviceEntity? = devices.value.firstOrNull { it.id == id }
    override suspend fun upsertDevice(d: DeviceEntity) { devices.value = devices.value.filter { it.id != d.id } + d }

    override fun observeAccounts(): Flow<List<AccountEntity>> = accounts
    override suspend fun getAccounts(): List<AccountEntity> = accounts.value
    override suspend fun getAccount(id: String): AccountEntity? = accounts.value.firstOrNull { it.id == id }
    override suspend fun upsertAccount(a: AccountEntity) { accounts.value = accounts.value.filter { it.id != a.id } + a }

    override fun observeBudgetLines(): Flow<List<BudgetLineEntity>> = budgetLines
    override suspend fun getBudgetLines(): List<BudgetLineEntity> = budgetLines.value
    override suspend fun upsertBudgetLine(b: BudgetLineEntity) { budgetLines.value = budgetLines.value.filter { it.id != b.id } + b }

    override fun observeParties(): Flow<List<PartyEntity>> = parties
    override suspend fun getParties(): List<PartyEntity> = parties.value
    override suspend fun getParty(id: String): PartyEntity? = parties.value.firstOrNull { it.id == id }
    override suspend fun upsertParty(p: PartyEntity) { parties.value = parties.value.filter { it.id != p.id } + p }

    override fun observeVouchers(): Flow<List<VoucherEntity>> = vouchers
    override suspend fun getVouchers(): List<VoucherEntity> = vouchers.value
    override suspend fun getVoucher(id: String): VoucherEntity? = vouchers.value.firstOrNull { it.id == id }
    override suspend fun upsertVoucher(v: VoucherEntity) { vouchers.value = vouchers.value.filter { it.id != v.id } + v }
    override suspend fun deleteDraftVoucher(id: String) {
        vouchers.value = vouchers.value.filterNot { it.id == id && (it.status == "LOCAL_DRAFT" || it.status == "SYNC_FAILED") }
    }

    override fun observeEntries(): Flow<List<JournalEntryEntity>> = entries
    override suspend fun getEntries(): List<JournalEntryEntity> = entries.value
    override suspend fun getEntry(id: String): JournalEntryEntity? = entries.value.firstOrNull { it.id == id }
    override suspend fun upsertEntry(e: JournalEntryEntity) { entries.value = entries.value.filter { it.id != e.id } + e }

    override fun observeLines(): Flow<List<JournalLineEntity>> = lines
    override suspend fun getLines(): List<JournalLineEntity> = lines.value
    override suspend fun getLinesForEntry(entryId: String): List<JournalLineEntity> = lines.value.filter { it.entryId == entryId }
    override suspend fun insertLines(lines: List<JournalLineEntity>) {
        val withIds = lines.map { if (it.id == 0L) it.copy(id = ++lineId) else it }
        this.lines.value = this.lines.value + withIds
    }

    override fun observeCash(): Flow<List<CashBalanceEntity>> = cash
    override suspend fun getCash(): List<CashBalanceEntity> = cash.value
    override suspend fun getCashBalance(c: String): CashBalanceEntity? = cash.value.firstOrNull { it.currency == c }
    override suspend fun upsertCash(b: CashBalanceEntity) { cash.value = cash.value.filter { it.currency != b.currency } + b }

    override fun observeDebts(): Flow<List<DebtEntity>> = debts
    override suspend fun getDebts(): List<DebtEntity> = debts.value
    override suspend fun getDebt(id: String): DebtEntity? = debts.value.firstOrNull { it.id == id }
    override suspend fun upsertDebt(d: DebtEntity) { debts.value = debts.value.filter { it.id != d.id } + d }
    override suspend fun deleteDraftDebt(id: String) {
        debts.value = debts.value.filterNot { it.id == id && (it.status == "LOCAL_DRAFT" || it.status == "SYNC_FAILED") }
    }

    override fun observeCustodies(): Flow<List<CustodyEntity>> = custodies
    override suspend fun getCustodies(): List<CustodyEntity> = custodies.value
    override suspend fun getCustody(id: String): CustodyEntity? = custodies.value.firstOrNull { it.id == id }
    override suspend fun upsertCustody(c: CustodyEntity) { custodies.value = custodies.value.filter { it.id != c.id } + c }
    override suspend fun deleteDraftCustody(id: String) {
        custodies.value = custodies.value.filterNot { it.id == id && (it.status == "LOCAL_DRAFT" || it.status == "SYNC_FAILED") }
    }

    override fun observeCashCounts(): Flow<List<CashCountEntity>> = cashCounts
    override suspend fun getCashCounts(): List<CashCountEntity> = cashCounts.value
    override suspend fun getCashCount(id: String): CashCountEntity? = cashCounts.value.firstOrNull { it.id == id }
    override suspend fun upsertCashCount(c: CashCountEntity) { cashCounts.value = cashCounts.value.filter { it.id != c.id } + c }

    override fun observeCloses(): Flow<List<DailyCloseEntity>> = closes
    override suspend fun getCloses(): List<DailyCloseEntity> = closes.value
    override suspend fun getClose(k: String): DailyCloseEntity? = closes.value.firstOrNull { it.dateKey == k }
    override suspend fun upsertClose(c: DailyCloseEntity) { closes.value = closes.value.filter { it.dateKey != c.dateKey } + c }

    override fun observeAudit(): Flow<List<AuditEntity>> = audit
    override suspend fun getAudit(): List<AuditEntity> = audit.value
    override suspend fun insertAudit(a: AuditEntity) { audit.value = audit.value + a.copy(id = ++auditId) }

    override suspend fun getSequence(key: String): SequenceEntity? = sequences.value.firstOrNull { it.key == key }
    override suspend fun getSequences(): List<SequenceEntity> = sequences.value
    override suspend fun upsertSequence(s: SequenceEntity) { sequences.value = sequences.value.filter { it.key != s.key } + s }

    override fun observeSettings(): Flow<List<SettingEntity>> = settings
    override suspend fun getSettings(): List<SettingEntity> = settings.value
    override suspend fun getSetting(key: String): String? = settings.value.firstOrNull { it.key == key }?.value
    override suspend fun upsertSetting(s: SettingEntity) { settings.value = settings.value.filter { it.key != s.key } + s }
}
