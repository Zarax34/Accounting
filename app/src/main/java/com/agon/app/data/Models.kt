package com.agon.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** Modules protected by the permission matrix. */
enum class Module(val label: String) {
    FUND("الصندوق"),
    ENTRIES("القيود"),
    DEBTS("الديون"),
    CUSTODY("العهد"),
    REPORTS("التقارير"),
    USERS("المستخدمون"),
}

/** Actions that can be granted per module. */
enum class Action(val label: String) {
    VIEW("عرض"),
    CREATE("إنشاء"),
    EDIT_DRAFT("تعديل مسودة"),
    APPROVE("اعتماد"),
    REVERSE("عكس القيد"),
    EXPORT("تصدير"),
}

/** The three currencies of the fund. Amounts are always stored as Long minor units (x100). */
enum class Currency(val code: String, val label: String, val symbol: String) {
    YER("YER", "ريال يمني", "ر.ي"),
    SAR("SAR", "ريال سعودي", "ر.س"),
    USD("USD", "دولار أمريكي", "$");

    companion object {
        fun of(code: String?): Currency = entries.firstOrNull { it.code == code } ?: YER
    }
}

typealias Perms = Map<Module, Set<Action>>

@Serializable
data class PermsDto(val perms: Map<String, List<String>> = emptyMap())

@Serializable
data class LimitsDto(val limits: Map<String, Long> = emptyMap())

@Serializable
data class ManualLineDto(
    val accountId: String = "",
    val debitMinor: Long = 0,
    val creditMinor: Long = 0,
    val memo: String = "",
    val budgetLineId: String? = null,
)

@Serializable
data class SettlementLineDto(
    val accountId: String = "",
    val budgetLineId: String? = null,
    val amountMinor: Long = 0,
    val description: String = "",
)

@Serializable
data class CashCountLineDto(
    val currency: String = "YER",
    val systemMinor: Long = 0,
    val countedMinor: Long = 0,
)

/** Domain rules constants. */
object K {
    // Voucher types
    const val RECEIPT = "RECEIPT"
    const val PAYMENT = "PAYMENT"
    const val EXCHANGE = "EXCHANGE"
    const val ADJUSTMENT = "ADJUSTMENT"
    const val MANUAL = "MANUAL"
    const val REVERSAL = "REVERSAL"
    const val SETTLEMENT = "SETTLEMENT"

    // Document statuses
    const val LOCAL_DRAFT = "LOCAL_DRAFT"
    const val PENDING_APPROVAL = "PENDING_APPROVAL"
    const val APPROVED = "APPROVED"
    const val REJECTED = "REJECTED"
    const val REVERSED = "REVERSED"
    const val SYNC_FAILED = "SYNC_FAILED"

    // Debt / custody statuses
    const val OPEN = "OPEN"
    const val PARTIAL = "PARTIAL"
    const val SETTLED = "SETTLED"
    const val DISBURSED = "DISBURSED"

    const val RECEIVABLE = "RECEIVABLE"
    const val PAYABLE = "PAYABLE"

    // Device statuses
    const val DEVICE_APPROVED = "APPROVED"
    const val DEVICE_PENDING = "PENDING"
    const val DEVICE_BLOCKED = "BLOCKED"

    // Well-known accounts
    const val ACC_CASH_YER = "acc-1011"
    const val ACC_CASH_SAR = "acc-1012"
    const val ACC_CASH_USD = "acc-1013"
    const val ACC_CUSTODY = "acc-1021"
    const val ACC_AR = "acc-1022"
    const val ACC_AP = "acc-2010"
    const val ACC_OPENING = "acc-3010"
    const val ACC_REVENUE = "acc-4010"
    const val ACC_EXCESS = "acc-4030"
    const val ACC_FX_GAIN = "acc-4040"
    const val ACC_SHORTAGE = "acc-5020"
    const val ACC_FX_LOSS = "acc-5030"
    const val ACC_MISC_EXPENSE = "acc-5019"

    // Settings keys
    const val SETTING_PREVENT_SELF = "preventSelfApproval"
    const val SETTING_OFFLINE = "offlineMode"
    const val SETTING_LAST_SYNC = "lastSyncAt"
    const val SETTING_RATE_USD = "rate_USD"
    const val SETTING_RATE_SAR = "rate_SAR"
    const val SETTING_LOCK = "lockEnabled"
    const val SETTING_PIN = "pinHash"
    const val SETTING_LAST_BACKUP = "lastBackupDate"
    const val SETTING_SEEDED = "seeded"
}

object AppJson {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun permsToJson(p: Perms): String =
        json.encodeToString(PermsDto(p.mapKeys { it.key.name }.mapValues { e -> e.value.map { it.name } }))

    fun permsFromJson(s: String?): Perms {
        if (s.isNullOrBlank()) return emptyMap()
        return try {
            json.decodeFromString<PermsDto>(s).perms.mapNotNull { (k, v) ->
                val m = Module.entries.firstOrNull { it.name == k } ?: return@mapNotNull null
                m to v.mapNotNull { a -> Action.entries.firstOrNull { it.name == a } }.toSet()
            }.toMap()
        } catch (t: Throwable) {
            emptyMap()
        }
    }

    fun limitsToJson(l: Map<Currency, Long>): String =
        json.encodeToString(LimitsDto(l.mapKeys { it.key.code }))

    fun limitsFromJson(s: String?): Map<Currency, Long> {
        if (s.isNullOrBlank()) return emptyMap()
        return try {
            json.decodeFromString<LimitsDto>(s).limits.mapNotNull { (k, v) ->
                val c = Currency.entries.firstOrNull { it.code == k } ?: return@mapNotNull null
                c to v
            }.toMap()
        } catch (t: Throwable) {
            emptyMap()
        }
    }

    fun manualLinesToJson(l: List<ManualLineDto>): String = json.encodeToString(l)
    fun manualLinesFromJson(s: String?): List<ManualLineDto> =
        if (s.isNullOrBlank()) emptyList() else try { json.decodeFromString<List<ManualLineDto>>(s) } catch (t: Throwable) { emptyList() }

    fun settlementLinesToJson(l: List<SettlementLineDto>): String = json.encodeToString(l)
    fun settlementLinesFromJson(s: String?): List<SettlementLineDto> =
        if (s.isNullOrBlank()) emptyList() else try { json.decodeFromString<List<SettlementLineDto>>(s) } catch (t: Throwable) { emptyList() }

    fun cashCountLinesToJson(l: List<CashCountLineDto>): String = json.encodeToString(l)
    fun cashCountLinesFromJson(s: String?): List<CashCountLineDto> =
        if (s.isNullOrBlank()) emptyList() else try { json.decodeFromString<List<CashCountLineDto>>(s) } catch (t: Throwable) { emptyList() }
}

fun voucherTypeLabel(type: String): String = when (type) {
    K.RECEIPT -> "سند قبض"
    K.PAYMENT -> "سند صرف"
    K.EXCHANGE -> "مصارفة"
    K.ADJUSTMENT -> "تسوية جرد"
    K.MANUAL -> "قيد يدوي"
    K.SETTLEMENT -> "تسوية عهدة"
    K.REVERSAL -> "قيد عكسي"
    "DEBT" -> "استحقاق دين"
    "OPENING" -> "قيد افتتاحي"
    else -> type
}

fun statusLabel(s: String?): String = when (s) {
    K.LOCAL_DRAFT -> "مسودة محلية"
    K.PENDING_APPROVAL -> "بانتظار الاعتماد"
    K.APPROVED -> "معتمد"
    K.REJECTED -> "مرفوض"
    K.REVERSED -> "معكوس"
    K.SYNC_FAILED -> "فشل المزامنة"
    K.OPEN -> "قائمة"
    K.PARTIAL -> "سداد جزئي"
    K.SETTLED -> "مسواة"
    K.DISBURSED -> "مصروفة"
    K.DEVICE_APPROVED -> "مصرّح به"
    K.DEVICE_PENDING -> "بانتظار الموافقة"
    K.DEVICE_BLOCKED -> "موقوف"
    "SYNCED" -> "متزامن"
    "POSTED" -> "مُرحّل"
    null -> ""
    else -> s
}

fun moduleFor(type: String): Module = when (type) {
    K.MANUAL -> Module.ENTRIES
    K.SETTLEMENT -> Module.CUSTODY
    else -> Module.FUND
}

fun prefixFor(type: String): String = when (type) {
    K.RECEIPT -> "قب"
    K.PAYMENT -> "صرف"
    K.EXCHANGE -> "مص"
    K.ADJUSTMENT -> "جرد"
    K.MANUAL -> "قيد"
    K.REVERSAL -> "عكس"
    K.SETTLEMENT -> "تسو"
    else -> "سند"
}

/** YER per 1 unit of [currency], scaled by 1,000,000. YER itself is the base currency. */
fun rateMicrosOf(currency: String, settings: Map<String, String>): Long = when (currency) {
    "YER" -> 1_000_000L
    "SAR" -> settings[K.SETTING_RATE_SAR]?.toLongOrNull() ?: 143_000_000L
    "USD" -> settings[K.SETTING_RATE_USD]?.toLongOrNull() ?: 535_000_000L
    else -> 1_000_000L
}

fun UserEntity.perms(): Perms = AppJson.permsFromJson(permissionsJson)
fun UserEntity.can(module: Module, action: Action): Boolean = perms()[module]?.contains(action) == true
fun UserEntity.limits(): Map<Currency, Long> = AppJson.limitsFromJson(limitsJson)
fun UserEntity.limitFor(currency: String): Long = limits()[Currency.of(currency)] ?: 0L

/** Formatting / parsing helpers. All money values are Long minor units (1/100). */
object Fmt {
    private val nf: NumberFormat = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }

    fun amount(minor: Long): String = synchronized(nf) { nf.format(minor / 100.0) }

    fun money(minor: Long, currency: String): String = "${amount(minor)} ${Currency.of(currency).symbol}"

    fun rate(micros: Long): String = amount(micros / 10_000)

    fun toMicros(rate: Double): Long = (rate * 1_000_000.0).roundToLong()

    fun baseFrom(amountMinor: Long, rateMicros: Long): Long =
        (amountMinor.toDouble() * rateMicros.toDouble() / 1_000_000.0).roundToLong()

    fun date(ms: Long): String = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(ms))

    fun dateTime(ms: Long): String = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(ms))

    fun time(ms: Long): String = SimpleDateFormat("HH:mm", Locale.US).format(Date(ms))

    fun dayKey(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

    fun monthDay(ms: Long): String = SimpleDateFormat("dd/MM", Locale.US).format(Date(ms))

    fun yearOf(ms: Long): Int {
        val c = Calendar.getInstance()
        c.timeInMillis = ms
        return c.get(Calendar.YEAR)
    }

    fun normalizeDigits(s: String): String {
        val sb = StringBuilder()
        for (ch in s) {
            when (ch) {
                in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                '٫' -> sb.append('.')
                '٬' -> sb.append(',')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** Parses a user-entered decimal amount into minor units. Returns null when invalid or negative. */
    fun parseMinor(text: String): Long? {
        val t = normalizeDigits(text).replace(",", "").replace(" ", "").trim()
        if (t.isEmpty()) return null
        val d = t.toDoubleOrNull() ?: return null
        if (d.isNaN() || d < 0 || d > 1_000_000_000_000.0) return null
        return (d * 100.0).roundToLong()
    }

    fun parseRate(text: String): Long? {
        val t = normalizeDigits(text).replace(",", "").trim()
        val d = t.toDoubleOrNull() ?: return null
        if (d <= 0 || d > 100_000) return null
        return toMicros(d)
    }

    fun noon(ms: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = ms
        c.set(Calendar.HOUR_OF_DAY, 12)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    fun todayNoon(): Long = noon(System.currentTimeMillis())

    /** Converts a Material DatePicker UTC-midnight value into a local-noon timestamp. */
    fun datePickerToNoon(utcMillis: Long): Long {
        val u = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        u.timeInMillis = utcMillis
        val l = Calendar.getInstance()
        l.set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH), 12, 0, 0)
        l.set(Calendar.MILLISECOND, 0)
        return l.timeInMillis
    }

    /** Converts a local timestamp into the UTC-midnight value expected by Material DatePicker. */
    fun noonToDatePicker(noonMillis: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = noonMillis
        val u = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        u.clear()
        u.set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
        return u.timeInMillis
    }

    fun startOfDay(ms: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = ms
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    fun endOfDay(ms: Long): Long = startOfDay(ms) + 24L * 3600L * 1000L - 1

    fun addDays(ms: Long, days: Int): Long = ms + days.toLong() * 24L * 3600L * 1000L

    fun absLong(v: Long): Long = abs(v)
}
