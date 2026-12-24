package com.agon.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    // Users
    @Query("SELECT * FROM users ORDER BY createdAt")
    fun observeUsers(): Flow<List<UserEntity>>

    @Query("SELECT * FROM users ORDER BY createdAt")
    suspend fun getUsers(): List<UserEntity>

    @Query("SELECT * FROM users WHERE id = :id")
    suspend fun getUser(id: String): UserEntity?

    @Query("SELECT * FROM users WHERE username = :u")
    suspend fun getUserByUsername(u: String): UserEntity?

    @Upsert
    suspend fun upsertUser(u: UserEntity)

    // Roles
    @Query("SELECT * FROM roles ORDER BY id")
    fun observeRoles(): Flow<List<RoleEntity>>

    @Query("SELECT * FROM roles ORDER BY id")
    suspend fun getRoles(): List<RoleEntity>

    @Query("SELECT * FROM roles WHERE id = :id")
    suspend fun getRole(id: String): RoleEntity?

    @Upsert
    suspend fun upsertRole(r: RoleEntity)

    // Devices
    @Query("SELECT * FROM devices ORDER BY createdAt DESC")
    fun observeDevices(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices ORDER BY createdAt DESC")
    suspend fun getDevices(): List<DeviceEntity>

    @Query("SELECT * FROM devices WHERE id = :id")
    suspend fun getDevice(id: String): DeviceEntity?

    @Upsert
    suspend fun upsertDevice(d: DeviceEntity)

    // Accounts
    @Query("SELECT * FROM accounts ORDER BY code")
    fun observeAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY code")
    suspend fun getAccounts(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getAccount(id: String): AccountEntity?

    @Upsert
    suspend fun upsertAccount(a: AccountEntity)

    // Budget lines
    @Query("SELECT * FROM budget_lines ORDER BY code")
    fun observeBudgetLines(): Flow<List<BudgetLineEntity>>

    @Query("SELECT * FROM budget_lines ORDER BY code")
    suspend fun getBudgetLines(): List<BudgetLineEntity>

    @Upsert
    suspend fun upsertBudgetLine(b: BudgetLineEntity)

    // Parties
    @Query("SELECT * FROM parties ORDER BY name")
    fun observeParties(): Flow<List<PartyEntity>>

    @Query("SELECT * FROM parties ORDER BY name")
    suspend fun getParties(): List<PartyEntity>

    @Query("SELECT * FROM parties WHERE id = :id")
    suspend fun getParty(id: String): PartyEntity?

    @Upsert
    suspend fun upsertParty(p: PartyEntity)

    // Vouchers
    @Query("SELECT * FROM vouchers ORDER BY createdAt DESC")
    fun observeVouchers(): Flow<List<VoucherEntity>>

    @Query("SELECT * FROM vouchers ORDER BY createdAt DESC")
    suspend fun getVouchers(): List<VoucherEntity>

    @Query("SELECT * FROM vouchers WHERE id = :id")
    suspend fun getVoucher(id: String): VoucherEntity?

    @Upsert
    suspend fun upsertVoucher(v: VoucherEntity)

    @Query("DELETE FROM vouchers WHERE id = :id AND status IN ('LOCAL_DRAFT','SYNC_FAILED')")
    suspend fun deleteDraftVoucher(id: String)

    // Journal
    @Query("SELECT * FROM journal_entries ORDER BY postedAt DESC")
    fun observeEntries(): Flow<List<JournalEntryEntity>>

    @Query("SELECT * FROM journal_entries ORDER BY postedAt DESC")
    suspend fun getEntries(): List<JournalEntryEntity>

    @Query("SELECT * FROM journal_entries WHERE id = :id")
    suspend fun getEntry(id: String): JournalEntryEntity?

    @Upsert
    suspend fun upsertEntry(e: JournalEntryEntity)

    @Query("SELECT * FROM journal_lines")
    fun observeLines(): Flow<List<JournalLineEntity>>

    @Query("SELECT * FROM journal_lines")
    suspend fun getLines(): List<JournalLineEntity>

    @Query("SELECT * FROM journal_lines WHERE entryId = :entryId")
    suspend fun getLinesForEntry(entryId: String): List<JournalLineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLines(lines: List<JournalLineEntity>)

    // Cash balances
    @Query("SELECT * FROM cash_balances ORDER BY currency")
    fun observeCash(): Flow<List<CashBalanceEntity>>

    @Query("SELECT * FROM cash_balances")
    suspend fun getCash(): List<CashBalanceEntity>

    @Query("SELECT * FROM cash_balances WHERE currency = :c")
    suspend fun getCashBalance(c: String): CashBalanceEntity?

    @Upsert
    suspend fun upsertCash(b: CashBalanceEntity)

    // Debts
    @Query("SELECT * FROM debts ORDER BY createdAt DESC")
    fun observeDebts(): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts ORDER BY createdAt DESC")
    suspend fun getDebts(): List<DebtEntity>

    @Query("SELECT * FROM debts WHERE id = :id")
    suspend fun getDebt(id: String): DebtEntity?

    @Upsert
    suspend fun upsertDebt(d: DebtEntity)

    @Query("DELETE FROM debts WHERE id = :id AND status IN ('LOCAL_DRAFT','SYNC_FAILED')")
    suspend fun deleteDraftDebt(id: String)

    // Custody
    @Query("SELECT * FROM custodies ORDER BY createdAt DESC")
    fun observeCustodies(): Flow<List<CustodyEntity>>

    @Query("SELECT * FROM custodies ORDER BY createdAt DESC")
    suspend fun getCustodies(): List<CustodyEntity>

    @Query("SELECT * FROM custodies WHERE id = :id")
    suspend fun getCustody(id: String): CustodyEntity?

    @Upsert
    suspend fun upsertCustody(c: CustodyEntity)

    @Query("DELETE FROM custodies WHERE id = :id AND status IN ('LOCAL_DRAFT','SYNC_FAILED')")
    suspend fun deleteDraftCustody(id: String)

    // Cash counts
    @Query("SELECT * FROM cash_counts ORDER BY createdAt DESC")
    fun observeCashCounts(): Flow<List<CashCountEntity>>

    @Query("SELECT * FROM cash_counts ORDER BY createdAt DESC")
    suspend fun getCashCounts(): List<CashCountEntity>

    @Query("SELECT * FROM cash_counts WHERE id = :id")
    suspend fun getCashCount(id: String): CashCountEntity?

    @Upsert
    suspend fun upsertCashCount(c: CashCountEntity)

    // Daily closes
    @Query("SELECT * FROM daily_closes ORDER BY dateKey DESC")
    fun observeCloses(): Flow<List<DailyCloseEntity>>

    @Query("SELECT * FROM daily_closes ORDER BY dateKey DESC")
    suspend fun getCloses(): List<DailyCloseEntity>

    @Query("SELECT * FROM daily_closes WHERE dateKey = :k")
    suspend fun getClose(k: String): DailyCloseEntity?

    @Upsert
    suspend fun upsertClose(c: DailyCloseEntity)

    // Audit
    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 600")
    fun observeAudit(): Flow<List<AuditEntity>>

    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC")
    suspend fun getAudit(): List<AuditEntity>

    @Insert
    suspend fun insertAudit(a: AuditEntity)

    // Sequences
    @Query("SELECT * FROM sequences WHERE seq_key = :key")
    suspend fun getSequence(key: String): SequenceEntity?

    @Query("SELECT * FROM sequences")
    suspend fun getSequences(): List<SequenceEntity>

    @Upsert
    suspend fun upsertSequence(s: SequenceEntity)

    // Settings
    @Query("SELECT * FROM settings")
    fun observeSettings(): Flow<List<SettingEntity>>

    @Query("SELECT * FROM settings")
    suspend fun getSettings(): List<SettingEntity>

    @Query("SELECT value FROM settings WHERE setting_key = :key")
    suspend fun getSetting(key: String): String?

    @Upsert
    suspend fun upsertSetting(s: SettingEntity)
}
