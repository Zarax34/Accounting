package com.agon.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File

@Database(
    entities = [
        UserEntity::class,
        RoleEntity::class,
        DeviceEntity::class,
        AccountEntity::class,
        BudgetLineEntity::class,
        PartyEntity::class,
        VoucherEntity::class,
        JournalEntryEntity::class,
        JournalLineEntity::class,
        CashBalanceEntity::class,
        DebtEntity::class,
        CustodyEntity::class,
        CashCountEntity::class,
        DailyCloseEntity::class,
        AuditEntity::class,
        SequenceEntity::class,
        SettingEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        @Volatile
        var encrypted: Boolean = false
            private set

        fun get(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: build(context.applicationContext).also { INSTANCE = it }
        }

        private fun build(context: Context): AppDatabase {
            var factory: SupportOpenHelperFactory? = null
            var dbName = "fund_plain.db"
            try {
                System.loadLibrary("sqlcipher")
                val passphrase = KeystoreHelper.dbPassphrase(context)
                factory = SupportOpenHelperFactory(passphrase)
                dbName = "fund_enc.db"
                encrypted = true
            } catch (t: Throwable) {
                factory = null
                dbName = "fund_plain.db"
                encrypted = false
            }
            val builder = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .fallbackToDestructiveMigration()
            if (factory != null) builder.openHelperFactory(factory)
            return builder.build()
        }

        /** Used when the keystore key was lost: the encrypted database cannot be opened anymore. */
        fun wipeFiles(context: Context) {
            try {
                listOf("fund_enc.db", "fund_enc.db-wal", "fund_enc.db-shm", "fund_plain.db", "fund_plain.db-wal", "fund_plain.db-shm").forEach { n ->
                    File(context.getDatabasePath(n).absolutePath).delete()
                }
            } catch (_: Throwable) {
            }
        }
    }
}
