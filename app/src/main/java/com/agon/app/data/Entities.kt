package com.agon.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val username: String,
    val fullName: String,
    val jobTitle: String,
    val roleId: String,
    val passwordHash: String,
    val totpSecret: String,
    val permissionsJson: String,
    val limitsJson: String,
    val active: Boolean = true,
    val createdAt: Long = 0L,
)

@Serializable
@Entity(tableName = "roles")
data class RoleEntity(
    @PrimaryKey val id: String,
    val nameAr: String,
    val description: String,
    val permissionsJson: String,
    val isSystem: Boolean = false,
)

@Serializable
@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val status: String = K.DEVICE_PENDING,
    val oneTimeCode: String = "",
    val requestedByUserId: String? = null,
    val requestedByName: String? = null,
    val approvedBy: String? = null,
    val approvedAt: Long? = null,
    val createdAt: Long,
    val lastSeenAt: Long = 0L,
    val isCurrent: Boolean = false,
)

@Serializable
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val code: String,
    val nameAr: String,
    val type: String, // ASSET, LIABILITY, EQUITY, REVENUE, EXPENSE
    val parentId: String? = null,
    val isCash: Boolean = false,
    val currency: String? = null,
    val isSystem: Boolean = false,
    val active: Boolean = true,
)

@Serializable
@Entity(tableName = "budget_lines")
data class BudgetLineEntity(
    @PrimaryKey val id: String,
    val code: String,
    val nameAr: String,
    val fiscalYear: Int,
    val allocatedMinor: Long,
    val active: Boolean = true,
)

@Serializable
@Entity(tableName = "parties")
data class PartyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String, // CUSTOMER / SUPPLIER
    val phone: String = "",
    val notes: String = "",
    val createdAt: Long = 0L,
)

@Serializable
@Entity(tableName = "vouchers", indices = [Index("status"), Index("createdBy"), Index("type")])
data class VoucherEntity(
    @PrimaryKey val id: String,
    val type: String,
    val docDate: Long,
    val currency: String,
    val amountMinor: Long,
    val rateMicros: Long,
    val baseAmountMinor: Long,
    val cashDeltaMinor: Long = 0L,
    val targetCurrency: String? = null,
    val targetAmountMinor: Long = 0L,
    val targetRateMicros: Long = 0L,
    val returnedMinor: Long = 0L,
    val overrunMinor: Long = 0L,
    val partyId: String? = null,
    val partyName: String = "",
    val counterAccountId: String? = null,
    val budgetLineId: String? = null,
    val debtId: String? = null,
    val custodyId: String? = null,
    val custodyAction: String? = null,
    val cashCountId: String? = null,
    val description: String = "",
    val beneficiary: String = "",
    val linesJson: String? = null,
    val settlementJson: String? = null,
    val attachmentUris: String = "",
    val status: String = K.LOCAL_DRAFT,
    val officialNo: String? = null,
    val clientRef: String = "",
    val entryId: String? = null,
    val createdBy: String,
    val createdByName: String,
    val createdAt: Long,
    val syncedAt: Long? = null,
    val approvedBy: String? = null,
    val approvedByName: String? = null,
    val approvedAt: Long? = null,
    val selfApproved: Boolean = false,
    val rejectedReason: String? = null,
    val reversesVoucherId: String? = null,
    val reversedByVoucherId: String? = null,
    val syncError: String? = null,
    val deviceId: String = "",
)

@Serializable
@Entity(tableName = "journal_entries", indices = [Index("voucherId"), Index("date")])
data class JournalEntryEntity(
    @PrimaryKey val id: String,
    val entryNo: String,
    val voucherId: String? = null,
    val voucherType: String = "",
    val voucherNo: String? = null,
    val date: Long,
    val description: String,
    val currency: String = "YER",
    val rateMicros: Long = 1_000_000L,
    val originalAmountMinor: Long = 0L,
    val baseTotalMinor: Long = 0L,
    val status: String = "POSTED",
    val reversesEntryId: String? = null,
    val reversedByEntryId: String? = null,
    val budgetLineId: String? = null,
    val createdBy: String = "",
    val createdByName: String = "",
    val approvedBy: String? = null,
    val approvedByName: String? = null,
    val createdAt: Long = 0L,
    val postedAt: Long = 0L,
    val selfApproved: Boolean = false,
    val deviceId: String = "",
    val manual: Boolean = false,
)

@Serializable
@Entity(tableName = "journal_lines", indices = [Index("entryId"), Index("accountId")])
data class JournalLineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val entryId: String,
    val accountId: String,
    val accountCode: String,
    val accountName: String,
    val debitMinor: Long = 0L,
    val creditMinor: Long = 0L,
    val memo: String = "",
    val budgetLineId: String? = null,
    val partyId: String? = null,
    val currency: String = "",
    val originalMinor: Long = 0L,
)

@Serializable
@Entity(tableName = "cash_balances")
data class CashBalanceEntity(
    @PrimaryKey val currency: String,
    val balanceMinor: Long,
    val openingMinor: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
@Entity(tableName = "debts", indices = [Index("partyId"), Index("status")])
data class DebtEntity(
    @PrimaryKey val id: String,
    val officialNo: String? = null,
    val partyId: String,
    val partyName: String,
    val direction: String, // RECEIVABLE / PAYABLE
    val description: String,
    val currency: String,
    val amountMinor: Long,
    val rateMicros: Long,
    val paidMinor: Long = 0L,
    val date: Long,
    val dueDate: Long,
    val counterAccountId: String? = null,
    val budgetLineId: String? = null,
    val status: String = K.LOCAL_DRAFT,
    val entryId: String? = null,
    val createdBy: String,
    val createdByName: String,
    val createdAt: Long,
    val syncedAt: Long? = null,
    val approvedBy: String? = null,
    val approvedByName: String? = null,
    val approvedAt: Long? = null,
    val selfApproved: Boolean = false,
    val rejectedReason: String? = null,
    val syncError: String? = null,
    val deviceId: String = "",
)

@Serializable
@Entity(tableName = "custodies", indices = [Index("status")])
data class CustodyEntity(
    @PrimaryKey val id: String,
    val officialNo: String? = null,
    val beneficiaryName: String,
    val purpose: String,
    val currency: String,
    val amountMinor: Long,
    val rateMicros: Long,
    val dueDate: Long,
    val status: String = K.LOCAL_DRAFT,
    val requestedBy: String,
    val requestedByName: String,
    val createdAt: Long,
    val syncedAt: Long? = null,
    val approvedBy: String? = null,
    val approvedByName: String? = null,
    val approvedAt: Long? = null,
    val selfApproved: Boolean = false,
    val disbursedAt: Long? = null,
    val disbursementVoucherId: String? = null,
    val settledAt: Long? = null,
    val settlementVoucherId: String? = null,
    val spentMinor: Long = 0L,
    val returnedMinor: Long = 0L,
    val settlementJson: String? = null,
    val attachmentUris: String = "",
    val rejectedReason: String? = null,
    val syncError: String? = null,
    val deviceId: String = "",
)

@Serializable
@Entity(tableName = "cash_counts", indices = [Index("status")])
data class CashCountEntity(
    @PrimaryKey val id: String,
    val officialNo: String? = null,
    val countDate: Long,
    val linesJson: String,
    val notes: String = "",
    val status: String = K.LOCAL_DRAFT,
    val voucherIds: String = "",
    val createdBy: String,
    val createdByName: String,
    val createdAt: Long,
    val syncedAt: Long? = null,
    val approvedBy: String? = null,
    val approvedByName: String? = null,
    val approvedAt: Long? = null,
    val selfApproved: Boolean = false,
    val rejectedReason: String? = null,
    val syncError: String? = null,
    val deviceId: String = "",
)

@Serializable
@Entity(tableName = "daily_closes")
data class DailyCloseEntity(
    @PrimaryKey val dateKey: String,
    val closedAt: Long,
    val closedBy: String,
    val closedByName: String,
    val countId: String,
    val officialNo: String,
)

@Serializable
@Entity(tableName = "audit_logs", indices = [Index("timestamp"), Index("action")])
data class AuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long,
    val userId: String,
    val userName: String,
    val roleName: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val action: String,
    val module: String,
    val details: String,
    val entityRef: String = "",
    val severity: String = "INFO",
)

@Serializable
@Entity(tableName = "sequences")
data class SequenceEntity(
    @PrimaryKey @ColumnInfo(name = "seq_key") val key: String,
    val lastNumber: Int,
)

@Serializable
@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey @ColumnInfo(name = "setting_key") val key: String,
    val value: String,
)
