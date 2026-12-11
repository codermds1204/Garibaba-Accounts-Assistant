package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class EntryType(val label: String) {
    INCOME("Income"),
    EXPENSE("Expense");

    companion object {
        fun fromRaw(raw: String?): EntryType =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: INCOME
    }
}

enum class EntrySource(
    val displayName: String,
    val shortName: String,
    val entryType: EntryType
) {
    ONLINE_SALES("Online Sales", "Online", EntryType.INCOME),
    COURIER_COD("Courier COD", "COD", EntryType.INCOME),
    IN_SHOP_SALES("In-Shop Sales", "In-Shop", EntryType.INCOME),
    VENDOR_PAYMENTS("Vendor Payments", "Vendors", EntryType.EXPENSE),
    META_ADS("Meta Ads", "Meta Ads", EntryType.EXPENSE),
    DELIVERY_INTEGRATION("Delivery Integration", "Delivery", EntryType.EXPENSE),
    INSTALLATION_CHARGES("Installation Charges", "Install", EntryType.EXPENSE),
    PARTNER_WITHDRAWALS("Partner Withdrawals", "Withdrawals", EntryType.EXPENSE);

    companion object {
        val incomeSources: List<EntrySource> = entries.filter { it.entryType == EntryType.INCOME }
        val expenseSources: List<EntrySource> = entries.filter { it.entryType == EntryType.EXPENSE }

        fun forType(type: EntryType): List<EntrySource> =
            if (type == EntryType.INCOME) incomeSources else expenseSources

        fun fromRaw(raw: String?, fallbackType: EntryType = EntryType.INCOME): EntrySource {
            val normalized = raw?.trim()?.uppercase(Locale.US)?.replace('-', '_')?.replace(' ', '_')
            val direct = entries.firstOrNull { it.name == normalized }
            if (direct != null) return direct
            return if (fallbackType == EntryType.INCOME) ONLINE_SALES else VENDOR_PAYMENTS
        }
    }
}

enum class EntryOrigin(val label: String) {
    SCREENSHOT("AI Scan"),
    MANUAL("Manual");

    companion object {
        fun fromRaw(raw: String?): EntryOrigin =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: MANUAL
    }
}

enum class DocumentType(val label: String, val shortLabel: String) {
    RECEIPT_SCREENSHOT("Transaction Screenshot", "Screenshot"),
    PAYOUT_STATEMENT("Payout Statement", "Payout"),
    MANUAL_RECORD("Manual Entry", "Manual");

    companion object {
        fun fromRaw(raw: String?, fallbackOrigin: EntryOrigin = EntryOrigin.MANUAL): DocumentType {
            val normalized = raw?.trim()?.uppercase(Locale.US)?.replace('-', '_')?.replace(' ', '_')
            val direct = entries.firstOrNull { it.name == normalized }
            if (direct != null) return direct
            return if (fallbackOrigin == EntryOrigin.SCREENSHOT) RECEIPT_SCREENSHOT else MANUAL_RECORD
        }
    }
}

enum class DatePeriodFilter(val label: String) {
    ALL("All Time"),
    TODAY("Today"),
    WEEK("7 Days"),
    MONTH("This Month")
}

data class CurrencyOption(
    val code: String,
    val symbol: String,
    val name: String
)

object CurrencyCatalog {
    val options: List<CurrencyOption> = listOf(
        CurrencyOption("USD", "$", "US Dollar"),
        CurrencyOption("BDT", "৳", "Bangladeshi Taka"),
        CurrencyOption("INR", "₹", "Indian Rupee"),
        CurrencyOption("EUR", "€", "Euro"),
        CurrencyOption("GBP", "£", "British Pound"),
        CurrencyOption("AED", "AED ", "UAE Dirham"),
        CurrencyOption("PKR", "Rs ", "Pakistani Rupee"),
        CurrencyOption("CAD", "CA$", "Canadian Dollar"),
        CurrencyOption("AUD", "A$", "Australian Dollar")
    )

    fun symbolFor(code: String): String {
        val clean = code.trim().uppercase(Locale.US)
        return options.firstOrNull { it.code == clean }?.symbol ?: "$clean "
    }

    fun formatAmount(amount: Double, currencyCode: String, showSign: Boolean = false): String {
        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        val absFormatted = formatter.format(kotlin.math.abs(amount))
        val symbol = symbolFor(currencyCode)
        return when {
            amount < 0 -> "-$symbol$absFormatted"
            showSign && amount > 0 -> "+$symbol$absFormatted"
            else -> "$symbol$absFormatted"
        }
    }
}

@Keep
@IgnoreExtraProperties
data class UserBusinessProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val businessName: String = "Garibaba Finance",
    val defaultCurrency: String = "USD",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LedgerEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val entryDate: String = "",
    val type: String = EntryType.INCOME.name,
    val source: String = EntrySource.ONLINE_SALES.name,
    val amount: Double = 0.0,
    val currencyCode: String = "USD",
    val merchantOrNote: String = "",
    val origin: String = EntryOrigin.MANUAL.name,
    val documentType: String = DocumentType.MANUAL_RECORD.name,
    val referenceLabel: String = "",
    val lastEditedByName: String = "",
    val lastEditedByEmail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedType: EntryType
        get() = EntryType.fromRaw(type)

    val parsedSource: EntrySource
        get() = EntrySource.fromRaw(source, parsedType)

    val parsedOrigin: EntryOrigin
        get() = EntryOrigin.fromRaw(origin)

    val parsedDocumentType: DocumentType
        get() = DocumentType.fromRaw(documentType, parsedOrigin)
}

@Keep
@IgnoreExtraProperties
data class DaySession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sessionDate: String = "",
    val status: String = DaySessionStatus.OPEN.name,
    val openingBalance: Double = 0.0,
    val closingIncome: Double = 0.0,
    val closingExpense: Double = 0.0,
    val expectedClosingBalance: Double = 0.0,
    val actualClosingBalance: Double = 0.0,
    val variance: Double = 0.0,
    val currencyCode: String = "USD",
    val openingNote: String = "",
    val closingNote: String = "",
    val startedByName: String = "",
    val closedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: DaySessionStatus
        get() = DaySessionStatus.fromRaw(status)
}

enum class DaySessionStatus(val label: String) {
    OPEN("Open"),
    CLOSED("Closed");

    companion object {
        fun fromRaw(raw: String?): DaySessionStatus =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: OPEN
    }
}

object PartnerConfig {
    val PARTNER_EMAILS: List<String> = listOf(
        "mohammadsakib1204@gmail.com",
        "hamimhamimhassanb5@gmail.com"
    )

    fun isPartnerEmail(email: String?): Boolean {
        val normalized = email?.trim()?.lowercase(Locale.US).orEmpty()
        return normalized.isNotEmpty() && PARTNER_EMAILS.any { it.equals(normalized, ignoreCase = true) }
    }

    fun roleForEmail(email: String?): TeamRole =
        if (isPartnerEmail(email)) TeamRole.PARTNER else TeamRole.EMPLOYEE
}

enum class TeamRole(val label: String) {
    PARTNER("Partner"),
    EMPLOYEE("Employee");

    companion object {
        fun fromRaw(raw: String?): TeamRole =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: EMPLOYEE
    }
}

enum class AttendanceStatus(val label: String) {
    CLOCKED_IN("Clocked In"),
    CLOCKED_OUT("Clocked Out");

    companion object {
        fun fromRaw(raw: String?): AttendanceStatus =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: CLOCKED_IN
    }
}

@Keep
@IgnoreExtraProperties
data class AttendanceRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val workDate: String = "",
    val memberName: String = "",
    val memberEmail: String = "",
    val role: String = TeamRole.EMPLOYEE.name,
    val status: String = AttendanceStatus.CLOCKED_IN.name,
    val workspaceNote: String = "",
    val durationMinutes: Long = 0L,
    val clockInAt: Timestamp? = null,
    val clockOutAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedRole: TeamRole
        get() = TeamRole.fromRaw(role)

    val parsedStatus: AttendanceStatus
        get() = AttendanceStatus.fromRaw(status)
}

enum class AuditAction(val label: String) {
    DAY_STARTED("Day Started"),
    DAY_CLOSED("Day Closed"),
    CLOCK_IN("Clock In"),
    CLOCK_OUT("Clock Out"),
    ENTRY_ADDED("Entry Added"),
    SCREENSHOT_SCANNED("Screenshot / Payout Scan"),
    ENTRY_UPDATED("Entry Edited"),
    ENTRY_DELETED("Entry Deleted"),
    DATA_EXPORTED("Report Exported"),
    SETTINGS_UPDATED("Settings Updated");

    companion object {
        fun fromRaw(raw: String?): AuditAction =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ENTRY_ADDED
    }
}

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val action: String = AuditAction.ENTRY_ADDED.name,
    val summary: String = "",
    val amountDelta: Double = 0.0,
    val currencyCode: String = "USD",
    val relatedDate: String = "",
    val actorName: String = "",
    val actorEmail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedAction: AuditAction
        get() = AuditAction.fromRaw(action)
}

data class ExtractedEntryDraft(
    val draftId: String = UUID.randomUUID().toString(),
    val entryDate: String,
    val dateDetected: Boolean = true,
    val type: EntryType,
    val source: EntrySource,
    val amountText: String,
    val currencyCode: String,
    val merchantOrNote: String,
    val documentType: DocumentType = DocumentType.RECEIPT_SCREENSHOT,
    val referenceLabel: String = "",
    val confidence: String = "HIGH"
)

data class ExtractionBatchResult(
    val entries: List<ExtractedEntryDraft>,
    val summaryNote: String
)

object LedgerDateUtils {
    private val isoFormat: SimpleDateFormat
        get() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private val displayFormat: SimpleDateFormat
        get() = SimpleDateFormat("EEE, MMM d, yyyy", Locale.US)

    private val shortChartFormat: SimpleDateFormat
        get() = SimpleDateFormat("MMM d", Locale.US)

    private val timeDisplayFormat: SimpleDateFormat
        get() = SimpleDateFormat("MMM d · h:mm a", Locale.US)

    private val clockOnlyFormat: SimpleDateFormat
        get() = SimpleDateFormat("h:mm a", Locale.US)

    private val liveClockFormat: SimpleDateFormat
        get() = SimpleDateFormat("hh:mm:ss a", Locale.US)

    private val isoRegex = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")

    fun todayIso(): String = isoFormat.format(Date())

    fun isValidIsoDate(value: String): Boolean {
        if (!isoRegex.matches(value)) return false
        return try {
            val fmt = isoFormat.apply { isLenient = false }
            fmt.parse(value) != null
        } catch (_: Exception) {
            false
        }
    }

    fun formatReadableDate(iso: String): String {
        val today = todayIso()
        if (iso == today) return "Today · ${formatShortDate(iso)}"
        return try {
            val parsed = isoFormat.parse(iso)
            if (parsed != null) displayFormat.format(parsed) else iso
        } catch (_: Exception) {
            iso
        }
    }

    fun formatShortDate(iso: String): String {
        return try {
            val parsed = isoFormat.parse(iso)
            if (parsed != null) shortChartFormat.format(parsed) else iso
        } catch (_: Exception) {
            iso
        }
    }

    fun formatTimestamp(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: Date()
        return try {
            timeDisplayFormat.format(date)
        } catch (_: Exception) {
            todayIso()
        }
    }

    fun formatClockTime(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return "--:--"
        return try {
            clockOnlyFormat.format(date)
        } catch (_: Exception) {
            "--:--"
        }
    }

    fun formatLiveClock(millis: Long): String {
        return try {
            liveClockFormat.format(Date(millis))
        } catch (_: Exception) {
            "--:--:--"
        }
    }

    fun formatDurationMinutes(minutes: Long): String {
        val safe = minutes.coerceAtLeast(0L)
        val hours = safe / 60L
        val mins = safe % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%dh %02dm", hours, mins)
        } else {
            String.format(Locale.US, "%dm", mins)
        }
    }

    fun formatElapsedSeconds(elapsedMillis: Long): String {
        val totalSecs = (elapsedMillis / 1000L).coerceAtLeast(0L)
        val hours = totalSecs / 3600L
        val mins = (totalSecs % 3600L) / 60L
        val secs = totalSecs % 60L
        return String.format(Locale.US, "%02dh %02dm %02ds", hours, mins, secs)
    }

    fun timeUntilMidnightLabel(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val remainingMinutes = ((cal.timeInMillis - nowMillis) / 60_000L).coerceAtLeast(1L)
        val hours = remainingMinutes / 60L
        val mins = remainingMinutes % 60L
        return if (hours > 0L) "${hours}h ${mins}m left" else "${mins}m left"
    }

    fun isNearMidnight(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return cal.get(Calendar.HOUR_OF_DAY) >= 21
    }

    fun matchesPeriod(isoDate: String, period: DatePeriodFilter): Boolean {
        if (period == DatePeriodFilter.ALL) return true
        val today = todayIso()
        return when (period) {
            DatePeriodFilter.ALL -> true
            DatePeriodFilter.TODAY -> isoDate == today
            DatePeriodFilter.WEEK -> {
                val cal = Calendar.getInstance()
                cal.add(Calendar.DAY_OF_YEAR, -6)
                val weekStart = isoFormat.format(cal.time)
                isoDate >= weekStart && isoDate <= today
            }
            DatePeriodFilter.MONTH -> {
                val monthPrefix = today.take(7) // YYYY-MM
                isoDate.startsWith(monthPrefix)
            }
        }
    }
}
