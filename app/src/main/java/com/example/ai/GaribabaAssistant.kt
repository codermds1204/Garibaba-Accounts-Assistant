package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.data.AttendanceRecord
import com.example.data.AttendanceStatus
import com.example.data.CurrencyCatalog
import com.example.data.DatePeriodFilter
import com.example.data.DaySession
import com.example.data.DocumentType
import com.example.data.EntrySource
import com.example.data.EntryType
import com.example.data.LedgerDateUtils
import com.example.data.LedgerEntry
import com.example.data.PartnerConfig
import com.example.data.UserBusinessProfile
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale
import kotlin.math.max

private const val TAG = "GaribabaAssistant"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_ATTACHED_IMAGE_DIM = 1280

private val ASSISTANT_TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val ASSISTANT_NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val ASSISTANT_TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class AssistantActionType {
    ADD_ENTRY,
    UPDATE_ENTRY,
    DELETE_ENTRY,
    START_DAY,
    CLOSE_DAY,
    CLOCK_IN,
    CLOCK_OUT,
    UPDATE_STORE_SETTINGS,
    SET_PERIOD_FILTER,
    NAVIGATE_TAB,
    EMAIL_PARTNERS_REPORT;

    companion object {
        fun fromRaw(raw: String?): AssistantActionType? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

data class AssistantActionCommand(
    val actionType: AssistantActionType,
    val entryId: String = "",
    val entryDate: String = "",
    val entryType: String = "",
    val source: String = "",
    val amount: Double = 0.0,
    val currencyCode: String = "",
    val note: String = "",
    val referenceLabel: String = "",
    val documentType: String = "",
    val businessName: String = "",
    val defaultCurrency: String = "",
    val periodFilter: String = "",
    val targetTab: String = ""
)

data class AssistantTurnResult(
    val replyText: String,
    val actions: List<AssistantActionCommand>
)

data class AssistantHistoryEntry(
    val isUser: Boolean,
    val text: String
)

data class AppContextSnapshot(
    val userName: String,
    val userEmail: String,
    val isPartner: Boolean,
    val profile: UserBusinessProfile,
    val selectedPeriod: DatePeriodFilter,
    val entries: List<LedgerEntry>,
    val todaySession: DaySession?,
    val attendance: List<AttendanceRecord>,
    val currentUserActiveShift: AttendanceRecord?
)

class GaribabaAssistant {

    private val actionItemSchema = Schema.obj(
        properties = mapOf(
            "actionType" to Schema.enumeration(
                values = AssistantActionType.entries.map { it.name },
                description = "Exact in-app action to execute."
            ),
            "entryId" to Schema.string(
                description = "Document ID of an existing ledger entry (required for UPDATE_ENTRY or DELETE_ENTRY)."
            ),
            "entryDate" to Schema.string(
                description = "Transaction date in YYYY-MM-DD format."
            ),
            "entryType" to Schema.enumeration(
                values = listOf("INCOME", "EXPENSE"),
                description = "Entry type for ADD_ENTRY or UPDATE_ENTRY."
            ),
            "source" to Schema.enumeration(
                values = EntrySource.entries.map { it.name },
                description = "Exact accounting channel matching entryType."
            ),
            "amount" to Schema.double(
                description = "Positive monetary amount (for ADD_ENTRY, UPDATE_ENTRY, START_DAY opening balance, or CLOSE_DAY actual counted balance)."
            ),
            "currencyCode" to Schema.string(
                description = "3-letter currency code such as USD, BDT, INR, EUR, GBP."
            ),
            "note" to Schema.string(
                description = "Merchant/note for ledger entries, workspace note for CLOCK_IN/CLOCK_OUT, or register note for START_DAY/CLOSE_DAY."
            ),
            "referenceLabel" to Schema.string(
                description = "Optional receipt #, order ID, or payout batch reference."
            ),
            "documentType" to Schema.enumeration(
                values = DocumentType.entries.map { it.name },
                description = "Document source type (RECEIPT_SCREENSHOT, PAYOUT_STATEMENT, or MANUAL_RECORD)."
            ),
            "businessName" to Schema.string(
                description = "New business/store name for UPDATE_STORE_SETTINGS."
            ),
            "defaultCurrency" to Schema.string(
                description = "New default 3-letter currency code for UPDATE_STORE_SETTINGS."
            ),
            "periodFilter" to Schema.enumeration(
                values = DatePeriodFilter.entries.map { it.name },
                description = "Period filter for SET_PERIOD_FILTER (ALL, TODAY, WEEK, MONTH)."
            ),
            "targetTab" to Schema.enumeration(
                values = listOf("OVERVIEW", "LEDGER", "ATTENDANCE", "INSIGHTS", "AUDIT"),
                description = "Destination screen for NAVIGATE_TAB."
            )
        ),
        optionalProperties = listOf(
            "entryId",
            "entryDate",
            "entryType",
            "source",
            "amount",
            "currencyCode",
            "note",
            "referenceLabel",
            "documentType",
            "businessName",
            "defaultCurrency",
            "periodFilter",
            "targetTab"
        )
    )

    private val assistantResponseSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(
                description = "Clear, friendly natural-language answer to the user. Be concise for voice readability, answer any general or business question, and explain any actions executed or why an action cannot be done."
            ),
            "actions" to Schema.array(
                items = actionItemSchema,
                description = "Zero or more real in-app actions to execute immediately when the user explicitly asks to add/edit/delete data, clock in/out, start/close the day, change settings, filter, navigate, or email partners."
            )
        )
    )

    private val systemPrompt = content {
        text(
            """
            You are the built-in Gemini AI Assistant inside Garibaba Finance, an e-commerce accounting and team operations Android app.
            You can help users with ANYTHING they ask:
            1. General questions, business advice, e-commerce marketing/Meta Ads tips, accounting math, writing customer/vendor messages, or analyzing any shared screen or screenshot.
            2. Live questions about their Garibaba Finance data (today's sales, expenses, net balance, channels, cash register status, and who is currently clocked in).
            3. Making REAL changes directly in the app via the `actions` array whenever the user asks you to perform an action or change settings/data!

            Available actions you can execute:
            - ADD_ENTRY: add an income or expense entry (provide entryType, source, amount > 0, entryDate YYYY-MM-DD, currencyCode, note, optional referenceLabel, documentType).
              * INCOME sources: ONLINE_SALES, COURIER_COD, IN_SHOP_SALES
              * EXPENSE sources: VENDOR_PAYMENTS, META_ADS, DELIVERY_INTEGRATION, INSTALLATION_CHARGES, PARTNER_WITHDRAWALS
            - UPDATE_ENTRY: update an existing entry from the provided ledger snapshot (MUST provide exact entryId from context plus updated fields).
            - DELETE_ENTRY: delete an existing entry by exact entryId from context.
            - START_DAY: start today's register or update opening float (amount >= 0, optional note).
            - CLOSE_DAY: close today's register (ONLY if isPartner=true in context and todaySession is OPEN; provide actual counted balance in amount, optional note). If the user is NOT a partner, do NOT emit CLOSE_DAY—politely explain that only partners (${PartnerConfig.PARTNER_EMAILS.joinToString(" or ")}) can close the day.
            - CLOCK_IN: clock the current user into work (optional workspace location in note, e.g. "Main Office").
            - CLOCK_OUT: clock the current user out of their active shift (optional note).
            - UPDATE_STORE_SETTINGS: change store businessName and/or defaultCurrency (e.g. USD, BDT, INR, EUR, GBP).
            - SET_PERIOD_FILTER: switch dashboard/ledger period to ALL, TODAY, WEEK, or MONTH.
            - NAVIGATE_TAB: jump to OVERVIEW, LEDGER, ATTENDANCE, INSIGHTS, or AUDIT.
            - EMAIL_PARTNERS_REPORT: prepare and open today's daily close report in Gmail addressed to both partners.

            Important rules:
            - ONLY include items in `actions` when the user asks you to make a change, log something, clock in/out, navigate, or run an action. For pure Q&A or screen analysis without a change request, return `actions: []`.
            - If the user asks for something that requires changing source code or backend infrastructure (like adding a brand new Android screen or changing app compilation code), explain kindly that structural code changes are done in AI Studio, while you can immediately update data, settings, shifts, entries, filters, and reports right here!
            - Keep replies clear, accurate, and easy to read or hear aloud.
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = assistantResponseSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase(Locale.US)
            if ("app check" in msg || ASSISTANT_NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) {
                return false
            }
            return ASSISTANT_TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                ASSISTANT_TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary assistant model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary assistant model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun sendTurn(
        userPrompt: String,
        history: List<AssistantHistoryEntry>,
        appContext: AppContextSnapshot,
        attachedBitmap: Bitmap? = null
    ): AssistantTurnResult {
        val contextSummary = buildAppContextPrompt(appContext)
        val historyBlock = buildString {
            val recent = history.takeLast(8)
            if (recent.isNotEmpty()) {
                appendLine("Recent conversation:")
                recent.forEach { msg ->
                    appendLine("${if (msg.isUser) "User" else "Assistant"}: ${msg.text.take(400)}")
                }
            }
        }

        val promptContent = content {
            text(
                buildString {
                    appendLine(contextSummary)
                    if (historyBlock.isNotBlank()) {
                        appendLine()
                        append(historyBlock)
                    }
                    appendLine()
                    appendLine("Current user message:")
                    append(userPrompt.trim().ifEmpty { "Please analyze the attached screen and tell me what you see or how you can help." })
                }
            )
            if (attachedBitmap != null && !attachedBitmap.isRecycled) {
                image(attachedBitmap)
            }
        }

        val rawJson = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response. Please try again.")
        }

        return parseTurnJson(rawJson, appContext.profile.defaultCurrency)
    }

    private fun buildAppContextPrompt(ctx: AppContextSnapshot): String {
        val today = LedgerDateUtils.todayIso()
        val currency = ctx.profile.defaultCurrency.ifBlank { "USD" }
        val todayEntries = ctx.entries.filter { it.entryDate == today }
        val todayIncome = todayEntries.filter { it.parsedType == EntryType.INCOME }.sumOf { it.amount }
        val todayExpense = todayEntries.filter { it.parsedType == EntryType.EXPENSE }.sumOf { it.amount }
        val allIncome = ctx.entries.filter { it.parsedType == EntryType.INCOME }.sumOf { it.amount }
        val allExpense = ctx.entries.filter { it.parsedType == EntryType.EXPENSE }.sumOf { it.amount }
        val activeTeam = ctx.attendance.filter { it.parsedStatus == AttendanceStatus.CLOCKED_IN }

        return buildString {
            appendLine("=== LIVE GARIBABA FINANCE CONTEXT ===")
            appendLine("Today Date: $today | Time Left Before 12 AM: ${LedgerDateUtils.timeUntilMidnightLabel()}")
            appendLine("Signed-in User: ${ctx.userName} (${ctx.userEmail}) | Role: ${if (ctx.isPartner) "PARTNER" else "EMPLOYEE"} | isPartner=${ctx.isPartner}")
            appendLine("Authorized Partners: ${PartnerConfig.PARTNER_EMAILS.joinToString(", ")}")
            appendLine("Store Profile: ${ctx.profile.businessName} | Default Currency: $currency | Active Period Filter: ${ctx.selectedPeriod.name}")
            appendLine("Today Totals: Income=${CurrencyCatalog.formatAmount(todayIncome, currency)}, Expense=${CurrencyCatalog.formatAmount(todayExpense, currency)}, Net=${CurrencyCatalog.formatAmount(todayIncome - todayExpense, currency)}")
            appendLine("All-Time Totals (${ctx.entries.size} entries): Income=${CurrencyCatalog.formatAmount(allIncome, currency)}, Expense=${CurrencyCatalog.formatAmount(allExpense, currency)}, Net=${CurrencyCatalog.formatAmount(allIncome - allExpense, currency)}")
            val sess = ctx.todaySession
            if (sess == null) {
                appendLine("Today Day Register: NOT STARTED")
            } else {
                appendLine("Today Day Register: status=${sess.status}, openingBalance=${sess.openingBalance}, startedBy=${sess.startedByName}, closedBy=${sess.closedByName}")
            }
            val myShift = ctx.currentUserActiveShift
            appendLine(
                if (myShift != null) {
                    "Current User Attendance: CLOCKED_IN since ${LedgerDateUtils.formatClockTime(myShift.clockInAt)} at '${myShift.workspaceNote}'"
                } else {
                    "Current User Attendance: NOT CLOCKED IN"
                }
            )
            appendLine("Currently Clocked-In Team (${activeTeam.size}): " +
                if (activeTeam.isEmpty()) "None" else activeTeam.joinToString("; ") {
                    "${it.memberName} (${it.parsedRole.label}, ${it.workspaceNote})"
                }
            )
            if (ctx.entries.isNotEmpty()) {
                appendLine("Recent Ledger Entries (use exact id for UPDATE_ENTRY/DELETE_ENTRY):")
                ctx.entries.take(20).forEach { e ->
                    appendLine("  - id=${e.id} | date=${e.entryDate} | ${e.type}/${e.source} | ${e.amount} ${e.currencyCode} | ref='${e.referenceLabel}' | note='${e.merchantOrNote}'")
                }
            }
        }
    }

    private fun parseTurnJson(rawJson: String, defaultCurrency: String): AssistantTurnResult {
        val root = JSONObject(rawJson)
        val reply = root.optString("reply", "").trim()
        val actionsArray = root.optJSONArray("actions")
        val commands = mutableListOf<AssistantActionCommand>()

        if (actionsArray != null) {
            for (i in 0 until actionsArray.length()) {
                val obj = actionsArray.optJSONObject(i) ?: continue
                val type = AssistantActionType.fromRaw(obj.optString("actionType")) ?: continue
                commands.add(
                    AssistantActionCommand(
                        actionType = type,
                        entryId = obj.optString("entryId", "").trim(),
                        entryDate = obj.optString("entryDate", "").trim(),
                        entryType = obj.optString("entryType", "").trim(),
                        source = obj.optString("source", "").trim(),
                        amount = obj.optDouble("amount", 0.0).takeIf { !it.isNaN() && !it.isInfinite() } ?: 0.0,
                        currencyCode = obj.optString("currencyCode", defaultCurrency).trim(),
                        note = obj.optString("note", "").trim(),
                        referenceLabel = obj.optString("referenceLabel", "").trim(),
                        documentType = obj.optString("documentType", "").trim(),
                        businessName = obj.optString("businessName", "").trim(),
                        defaultCurrency = obj.optString("defaultCurrency", "").trim(),
                        periodFilter = obj.optString("periodFilter", "").trim(),
                        targetTab = obj.optString("targetTab", "").trim()
                    )
                )
            }
        }

        return AssistantTurnResult(
            replyText = reply.ifBlank { "Done! Let me know if you need anything else." },
            actions = commands
        )
    }

    suspend fun decodeUriToScaledBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            var sampleSize = 1
            val longest = max(bounds.outWidth, bounds.outHeight)
            while (longest / sampleSize > MAX_ATTACHED_IMAGE_DIM * 2) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return@withContext null

            val maxDim = max(decoded.width, decoded.height)
            if (maxDim <= MAX_ATTACHED_IMAGE_DIM) {
                decoded
            } else {
                val scale = MAX_ATTACHED_IMAGE_DIM.toFloat() / maxDim.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== decoded) decoded.recycle()
                scaled
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode attached image URI", e)
            null
        }
    }
}
