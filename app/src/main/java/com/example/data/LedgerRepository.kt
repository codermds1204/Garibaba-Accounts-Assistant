package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

class LedgerRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun currentActor(): Pair<String, String> {
        val user = auth.currentUser
        val email = user?.email?.trim().orEmpty().take(120)
        val rawName = user?.displayName?.trim().orEmpty()
        val resolvedName = when {
            rawName.isNotEmpty() -> rawName
            email.contains("@") -> email.substringBefore("@")
            else -> "Store Owner"
        }.take(80)
        return resolvedName to email
    }

    companion object {
        private const val COLLECTION_SETTINGS = "settings"
        private const val DOC_STORE_PROFILE = "store_profile"
        private const val COLLECTION_ENTRIES = "entries"
        private const val COLLECTION_DAY_SESSIONS = "daySessions"
        private const val COLLECTION_ATTENDANCE = "attendance"
        private const val COLLECTION_AUDIT_LOGS = "auditLogs"
    }

    fun observeProfile(): Flow<UserBusinessProfile?> = flow {
        val uid = requireUserId()
        val path = "$COLLECTION_SETTINGS/$DOC_STORE_PROFILE"
        emitAll(
            db.collection(COLLECTION_SETTINGS).document(DOC_STORE_PROFILE)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserBusinessProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.GET, path)
                }
        )
    }

    fun observeEntries(): Flow<List<LedgerEntry>> = flow {
        val uid = requireUserId()
        val path = COLLECTION_ENTRIES
        emitAll(
            db.collection(COLLECTION_ENTRIES)
                .orderBy("entryDate", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        LedgerEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<LedgerEntry> { it.entryDate }
                            .thenByDescending { it.createdAt?.seconds ?: 0L }
                    )
                }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.LIST, path)
                }
        )
    }

    fun observeDaySessions(): Flow<List<DaySession>> = flow {
        val uid = requireUserId()
        val path = COLLECTION_DAY_SESSIONS
        emitAll(
            db.collection(COLLECTION_DAY_SESSIONS)
                .orderBy("sessionDate", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DaySession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.LIST, path)
                }
        )
    }

    fun observeAuditLogs(): Flow<List<AuditLog>> = flow {
        val uid = requireUserId()
        val path = COLLECTION_AUDIT_LOGS
        emitAll(
            db.collection(COLLECTION_AUDIT_LOGS)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(150)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AuditLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.LIST, path)
                }
        )
    }

    fun observeAttendance(): Flow<List<AttendanceRecord>> = flow {
        val uid = requireUserId()
        val path = COLLECTION_ATTENDANCE
        emitAll(
            db.collection(COLLECTION_ATTENDANCE)
                .orderBy("clockInAt", Query.Direction.DESCENDING)
                .limit(120)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AttendanceRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleStreamError(error, uid, OperationType.LIST, path)
                }
        )
    }

    suspend fun clockIn(
        workspaceNote: String,
        currencyCode: String
    ): Result<Unit> {
        var docPath = COLLECTION_ATTENDANCE
        return try {
            val uid = requireUserId()
            val (actorName, actorEmail) = currentActor()
            val role = PartnerConfig.roleForEmail(actorEmail)
            val today = LedgerDateUtils.todayIso()
            val cleanNote = workspaceNote.trim().ifEmpty { "Main Workspace" }.take(200)
            val cleanCurrency = currencyCode.trim().uppercase(Locale.US).ifEmpty { "USD" }.take(8)

            val docRef = db.collection(COLLECTION_ATTENDANCE).document()
            docPath = docRef.path

            val batch = db.batch()
            batch.set(
                docRef,
                mapOf(
                    "userId" to uid,
                    "workDate" to today,
                    "memberName" to actorName,
                    "memberEmail" to actorEmail,
                    "role" to role.name,
                    "status" to AttendanceStatus.CLOCKED_IN.name,
                    "workspaceNote" to cleanNote,
                    "durationMinutes" to 0L,
                    "clockInAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            queueAuditLog(
                batch = batch,
                uid = uid,
                action = AuditAction.CLOCK_IN,
                summary = "$actorName (${role.label}) clocked in at $cleanNote",
                amountDelta = 0.0,
                currencyCode = cleanCurrency,
                relatedDate = today,
                actorName = actorName,
                actorEmail = actorEmail
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clockOut(
        record: AttendanceRecord,
        closingNote: String,
        currencyCode: String
    ): Result<Unit> {
        var docPath = "$COLLECTION_ATTENDANCE/${record.id}"
        return try {
            val uid = requireUserId()
            val (actorName, actorEmail) = currentActor()
            require(record.id.isNotBlank()) { "Shift ID must not be blank." }
            if (record.userId != uid && !PartnerConfig.isPartnerEmail(actorEmail)) {
                return Result.failure(
                    IllegalStateException("Only the team member or a partner can clock out this shift.")
                )
            }
            val cleanCurrency = currencyCode.trim().uppercase(Locale.US).ifEmpty { "USD" }.take(8)
            val startMillis = record.clockInAt?.toDate()?.time ?: System.currentTimeMillis()
            val elapsedMinutes = ((System.currentTimeMillis() - startMillis) / 60_000L).coerceIn(0L, 1440L)
            val mergedNote = when {
                closingNote.isBlank() -> record.workspaceNote
                record.workspaceNote.isBlank() -> closingNote.trim()
                else -> "${record.workspaceNote} · ${closingNote.trim()}"
            }.take(200)

            val docRef = db.collection(COLLECTION_ATTENDANCE).document(record.id)
            docPath = docRef.path

            val batch = db.batch()
            batch.update(
                docRef,
                mapOf(
                    "status" to AttendanceStatus.CLOCKED_OUT.name,
                    "clockOutAt" to FieldValue.serverTimestamp(),
                    "durationMinutes" to elapsedMinutes,
                    "workspaceNote" to mergedNote,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val durationText = LedgerDateUtils.formatDurationMinutes(elapsedMinutes)
            val targetName = record.memberName.ifBlank { actorName }
            val bySuffix = if (record.userId != uid) " (recorded by $actorName)" else ""
            queueAuditLog(
                batch = batch,
                uid = uid,
                action = AuditAction.CLOCK_OUT,
                summary = "$targetName clocked out after $durationText$bySuffix",
                amountDelta = 0.0,
                currencyCode = cleanCurrency,
                relatedDate = if (LedgerDateUtils.isValidIsoDate(record.workDate)) record.workDate else LedgerDateUtils.todayIso(),
                actorName = actorName,
                actorEmail = actorEmail
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    private fun handleStreamError(
        error: Throwable,
        uid: String,
        operationType: OperationType,
        path: String
    ): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    suspend fun startDay(
        sessionDate: String,
        openingBalance: Double,
        currencyCode: String,
        openingNote: String
    ): Result<Unit> {
        var docPath = "$COLLECTION_DAY_SESSIONS/$sessionDate"
        return try {
            val uid = requireUserId()
            val (actorName, actorEmail) = currentActor()
            val cleanDate = sessionDate.trim()
            require(LedgerDateUtils.isValidIsoDate(cleanDate)) { "Session date must be YYYY-MM-DD." }
            require(openingBalance >= 0.0 && openingBalance <= 1_000_000_000.0) {
                "Opening balance must be 0 or greater."
            }
            val cleanCurrency = currencyCode.trim().uppercase(Locale.US).ifEmpty { "USD" }.take(8)
            val cleanNote = openingNote.trim().take(300)

            val docRef = db.collection(COLLECTION_DAY_SESSIONS).document(cleanDate)
            docPath = docRef.path

            val existing = docRef.get().await()
            if (existing.exists()) {
                val status = existing.getString("status")
                if (status == DaySessionStatus.CLOSED.name) {
                    return Result.failure(IllegalStateException("Day $cleanDate is already closed and locked."))
                }
                val batch = db.batch()
                batch.update(
                    docRef,
                    mapOf(
                        "openingBalance" to openingBalance,
                        "openingNote" to cleanNote,
                        "currencyCode" to cleanCurrency,
                        "startedByName" to actorName,
                        "closedByName" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                queueAuditLog(
                    batch = batch,
                    uid = uid,
                    action = AuditAction.DAY_STARTED,
                    summary = "Updated opening float for $cleanDate to ${CurrencyCatalog.formatAmount(openingBalance, cleanCurrency)}",
                    amountDelta = openingBalance,
                    currencyCode = cleanCurrency,
                    relatedDate = cleanDate,
                    actorName = actorName,
                    actorEmail = actorEmail
                )
                batch.commit().await()
            } else {
                val batch = db.batch()
                batch.set(
                    docRef,
                    mapOf(
                        "userId" to uid,
                        "sessionDate" to cleanDate,
                        "status" to DaySessionStatus.OPEN.name,
                        "openingBalance" to openingBalance,
                        "closingIncome" to 0.0,
                        "closingExpense" to 0.0,
                        "expectedClosingBalance" to openingBalance,
                        "actualClosingBalance" to 0.0,
                        "variance" to 0.0,
                        "currencyCode" to cleanCurrency,
                        "openingNote" to cleanNote,
                        "closingNote" to "",
                        "startedByName" to actorName,
                        "closedByName" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                queueAuditLog(
                    batch = batch,
                    uid = uid,
                    action = AuditAction.DAY_STARTED,
                    summary = "Started day $cleanDate with opening float ${CurrencyCatalog.formatAmount(openingBalance, cleanCurrency)}",
                    amountDelta = openingBalance,
                    currencyCode = cleanCurrency,
                    relatedDate = cleanDate,
                    actorName = actorName,
                    actorEmail = actorEmail
                )
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun closeDay(
        sessionDate: String,
        openingBalance: Double,
        closingIncome: Double,
        closingExpense: Double,
        actualClosingBalance: Double,
        currencyCode: String,
        closingNote: String
    ): Result<Unit> {
        var docPath = "$COLLECTION_DAY_SESSIONS/$sessionDate"
        return try {
            val uid = requireUserId()
            val (actorName, actorEmail) = currentActor()
            if (!PartnerConfig.isPartnerEmail(actorEmail)) {
                return Result.failure(
                    IllegalStateException(
                        "Only authorized partners (${PartnerConfig.PARTNER_EMAILS.joinToString(" or ")}) can close the day."
                    )
                )
            }
            val cleanDate = sessionDate.trim()
            require(LedgerDateUtils.isValidIsoDate(cleanDate)) { "Session date must be YYYY-MM-DD." }
            val cleanCurrency = currencyCode.trim().uppercase(Locale.US).ifEmpty { "USD" }.take(8)
            val cleanNote = closingNote.trim().take(300)
            val expected = openingBalance + closingIncome - closingExpense
            val variance = actualClosingBalance - expected

            val docRef = db.collection(COLLECTION_DAY_SESSIONS).document(cleanDate)
            docPath = docRef.path

            val existing = docRef.get().await()
            val existingStarter = existing.getString("startedByName")?.ifBlank { actorName } ?: actorName

            val batch = db.batch()
            batch.update(
                docRef,
                mapOf(
                    "status" to DaySessionStatus.CLOSED.name,
                    "closingIncome" to closingIncome.coerceAtLeast(0.0),
                    "closingExpense" to closingExpense.coerceAtLeast(0.0),
                    "expectedClosingBalance" to expected,
                    "actualClosingBalance" to actualClosingBalance,
                    "variance" to variance,
                    "closingNote" to cleanNote,
                    "startedByName" to existingStarter,
                    "closedByName" to actorName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val varianceLabel = CurrencyCatalog.formatAmount(variance, cleanCurrency, showSign = variance > 0)
            val actualLabel = CurrencyCatalog.formatAmount(actualClosingBalance, cleanCurrency)
            queueAuditLog(
                batch = batch,
                uid = uid,
                action = AuditAction.DAY_CLOSED,
                summary = "Closed day $cleanDate · Actual $actualLabel (Variance $varianceLabel)",
                amountDelta = closingIncome - closingExpense,
                currencyCode = cleanCurrency,
                relatedDate = cleanDate,
                actorName = actorName,
                actorEmail = actorEmail
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun logExportEvent(
        exportLabel: String,
        entryCount: Int,
        currencyCode: String
    ): Result<Unit> {
        var path = COLLECTION_AUDIT_LOGS
        return try {
            val uid = requireUserId()
            val (actorName, actorEmail) = currentActor()
            val cleanCurrency = currencyCode.trim().uppercase(Locale.US).ifEmpty { "USD" }.take(8)
            val docRef = db.collection(COLLECTION_AUDIT_LOGS).document()
            path = docRef.path
            docRef.set(
                buildAuditPayload(
                    uid = uid,
                    action = AuditAction.DATA_EXPORTED,
                    summary = "$exportLabel ($entryCount ${if (entryCount == 1) "entry" else "entries"})",
                    amountDelta = 0.0,
                    currencyCode = cleanCurrency,
                    relatedDate = LedgerDateUtils.todayIso(),
                    actorName = actorName,
                    actorEmail = actorEmail
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveProfile(
        businessName: String,
        defaultCurrency: String
    ): Result<Unit> {
        var docPath = "$COLLECTION_SETTINGS/$DOC_STORE_PROFILE"
        return try {
            val uid = requireUserId()
            val (actorName, actorEmail) = currentActor()
            val cleanName = businessName.trim().take(80)
            val cleanCurrency = defaultCurrency.trim().uppercase(Locale.US).take(8)
            require(cleanName.isNotEmpty()) { "Store name cannot be empty." }
            require(cleanCurrency.isNotEmpty()) { "Currency code cannot be empty." }

            val docRef = db.collection(COLLECTION_SETTINGS).document(DOC_STORE_PROFILE)
            docPath = docRef.path
            val existing = docRef.get().await()
            val batch = db.batch()
            if (existing.exists()) {
                batch.update(
                    docRef,
                    mapOf(
                        "businessName" to cleanName,
                        "defaultCurrency" to cleanCurrency,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    docRef,
                    mapOf(
                        "userId" to uid,
                        "businessName" to cleanName,
                        "defaultCurrency" to cleanCurrency,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            queueAuditLog(
                batch = batch,
                uid = uid,
                action = AuditAction.SETTINGS_UPDATED,
                summary = "Updated store profile: $cleanName ($cleanCurrency)",
                amountDelta = 0.0,
                currencyCode = cleanCurrency,
                relatedDate = LedgerDateUtils.todayIso(),
                actorName = actorName,
                actorEmail = actorEmail
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addEntry(
        entryDate: String,
        type: EntryType,
        source: EntrySource,
        amount: Double,
        currencyCode: String,
        merchantOrNote: String,
        origin: EntryOrigin,
        documentType: DocumentType = if (origin == EntryOrigin.SCREENSHOT) DocumentType.RECEIPT_SCREENSHOT else DocumentType.MANUAL_RECORD,
        referenceLabel: String = ""
    ): Result<Unit> {
        var docPath = COLLECTION_ENTRIES
        return try {
            val uid = requireUserId()
            val (actorName, actorEmail) = currentActor()
            val validated = validateEntryFields(
                entryDate = entryDate,
                type = type,
                source = source,
                amount = amount,
                currencyCode = currencyCode,
                merchantOrNote = merchantOrNote,
                documentType = documentType,
                referenceLabel = referenceLabel
            )
            val docRef = db.collection(COLLECTION_ENTRIES).document()
            docPath = docRef.path

            val batch = db.batch()
            batch.set(docRef, buildCreatePayload(uid, validated, origin, actorName, actorEmail))
            val signed = if (validated.type == EntryType.INCOME) validated.amount else -validated.amount
            val amtText = CurrencyCatalog.formatAmount(signed, validated.currencyCode, showSign = signed > 0)
            val docTag = if (validated.documentType == DocumentType.PAYOUT_STATEMENT) " [Payout Statement]" else ""
            val refTag = if (validated.referenceLabel.isNotBlank()) " #${validated.referenceLabel}" else ""
            queueAuditLog(
                batch = batch,
                uid = uid,
                action = if (origin == EntryOrigin.SCREENSHOT) AuditAction.SCREENSHOT_SCANNED else AuditAction.ENTRY_ADDED,
                summary = "Added ${validated.source.displayName} $amtText$docTag$refTag${if (validated.merchantOrNote.isNotBlank()) " · ${validated.merchantOrNote}" else ""}",
                amountDelta = signed,
                currencyCode = validated.currencyCode,
                relatedDate = validated.entryDate,
                actorName = actorName,
                actorEmail = actorEmail
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addEntriesBatch(drafts: List<ExtractedEntryDraft>): Result<Int> {
        val path = COLLECTION_ENTRIES
        return try {
            val uid = requireUserId()
            val (actorName, actorEmail) = currentActor()
            require(drafts.isNotEmpty()) { "No entries selected to save." }
            val entriesCol = db.collection(COLLECTION_ENTRIES)
            val batch = db.batch()
            var count = 0
            var payoutCount = 0
            var netDelta = 0.0
            var lastDate = LedgerDateUtils.todayIso()
            var lastCurrency = "USD"

            for (draft in drafts) {
                val parsedAmount = draft.amountText.replace(",", "").trim().toDoubleOrNull()
                    ?: throw IllegalArgumentException("Invalid amount '${draft.amountText}'.")
                val alignedSource = if (draft.source.entryType == draft.type) {
                    draft.source
                } else {
                    EntrySource.forType(draft.type).first()
                }
                val validated = validateEntryFields(
                    entryDate = draft.entryDate,
                    type = draft.type,
                    source = alignedSource,
                    amount = parsedAmount,
                    currencyCode = draft.currencyCode,
                    merchantOrNote = draft.merchantOrNote,
                    documentType = draft.documentType,
                    referenceLabel = draft.referenceLabel
                )
                val docRef = entriesCol.document()
                batch.set(
                    docRef,
                    buildCreatePayload(uid, validated, EntryOrigin.SCREENSHOT, actorName, actorEmail)
                )
                if (validated.documentType == DocumentType.PAYOUT_STATEMENT) payoutCount++
                netDelta += if (validated.type == EntryType.INCOME) validated.amount else -validated.amount
                lastDate = validated.entryDate
                lastCurrency = validated.currencyCode
                count++
            }

            val netText = CurrencyCatalog.formatAmount(netDelta, lastCurrency, showSign = netDelta > 0)
            val sourceLabel = when {
                payoutCount == count -> "payout statement"
                payoutCount > 0 -> "screenshots & payout statements"
                else -> "transaction screenshots"
            }
            queueAuditLog(
                batch = batch,
                uid = uid,
                action = AuditAction.SCREENSHOT_SCANNED,
                summary = "Scanned $count ${if (count == 1) "entry" else "entries"} from $sourceLabel (Net $netText)",
                amountDelta = netDelta,
                currencyCode = lastCurrency,
                relatedDate = lastDate,
                actorName = actorName,
                actorEmail = actorEmail
            )
            batch.commit().await()
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateEntry(
        entryId: String,
        entryDate: String,
        type: EntryType,
        source: EntrySource,
        amount: Double,
        currencyCode: String,
        merchantOrNote: String,
        origin: EntryOrigin,
        documentType: DocumentType = if (origin == EntryOrigin.SCREENSHOT) DocumentType.RECEIPT_SCREENSHOT else DocumentType.MANUAL_RECORD,
        referenceLabel: String = "",
        previousEntry: LedgerEntry? = null
    ): Result<Unit> {
        var docPath = "$COLLECTION_ENTRIES/$entryId"
        return try {
            val uid = requireUserId()
            val (actorName, actorEmail) = currentActor()
            require(entryId.isNotBlank()) { "Entry ID must not be blank." }
            val validated = validateEntryFields(
                entryDate = entryDate,
                type = type,
                source = source,
                amount = amount,
                currencyCode = currencyCode,
                merchantOrNote = merchantOrNote,
                documentType = documentType,
                referenceLabel = referenceLabel
            )
            val docRef = db.collection(COLLECTION_ENTRIES).document(entryId)
            docPath = docRef.path

            val batch = db.batch()
            batch.update(
                docRef,
                mapOf(
                    "entryDate" to validated.entryDate,
                    "type" to validated.type.name,
                    "source" to validated.source.name,
                    "amount" to validated.amount,
                    "currencyCode" to validated.currencyCode,
                    "merchantOrNote" to validated.merchantOrNote,
                    "origin" to origin.name,
                    "documentType" to validated.documentType.name,
                    "referenceLabel" to validated.referenceLabel,
                    "lastEditedByName" to actorName,
                    "lastEditedByEmail" to actorEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val newSigned = if (validated.type == EntryType.INCOME) validated.amount else -validated.amount
            val oldSigned = previousEntry?.let {
                if (it.parsedType == EntryType.INCOME) it.amount else -it.amount
            }
            val netDelta = if (oldSigned != null) newSigned - oldSigned else newSigned

            val summaryText = buildEditAuditSummary(previousEntry, validated)
            queueAuditLog(
                batch = batch,
                uid = uid,
                action = AuditAction.ENTRY_UPDATED,
                summary = summaryText,
                amountDelta = netDelta,
                currencyCode = validated.currencyCode,
                relatedDate = validated.entryDate,
                actorName = actorName,
                actorEmail = actorEmail
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    private fun buildEditAuditSummary(previous: LedgerEntry?, next: ValidatedFields): String {
        val nextAmt = CurrencyCatalog.formatAmount(next.amount, next.currencyCode)
        if (previous == null) {
            return "Edited ${next.source.displayName} to $nextAmt"
        }
        val changes = mutableListOf<String>()
        if (previous.amount != next.amount || previous.parsedType != next.type) {
            val prevAmt = CurrencyCatalog.formatAmount(previous.amount, previous.currencyCode)
            changes.add("amount $prevAmt → $nextAmt")
        }
        if (previous.parsedSource != next.source) {
            changes.add("source ${previous.parsedSource.shortName} → ${next.source.shortName}")
        }
        if (previous.entryDate != next.entryDate) {
            changes.add("date ${previous.entryDate} → ${next.entryDate}")
        }
        if (previous.parsedDocumentType != next.documentType) {
            changes.add("type ${previous.parsedDocumentType.shortLabel} → ${next.documentType.shortLabel}")
        }
        if (previous.referenceLabel != next.referenceLabel && next.referenceLabel.isNotBlank()) {
            changes.add("ref #${next.referenceLabel}")
        }
        if (previous.merchantOrNote != next.merchantOrNote && changes.isEmpty()) {
            changes.add("updated note")
        }
        return if (changes.isEmpty()) {
            "Edited ${next.source.displayName} ($nextAmt)"
        } else {
            "Edited ${next.source.displayName}: ${changes.joinToString(", ")}"
        }
    }

    suspend fun deleteEntry(entry: LedgerEntry): Result<Unit> {
        var docPath = "$COLLECTION_ENTRIES/${entry.id}"
        return try {
            val uid = requireUserId()
            val (actorName, actorEmail) = currentActor()
            require(entry.id.isNotBlank()) { "Entry ID must not be blank." }
            val docRef = db.collection(COLLECTION_ENTRIES).document(entry.id)
            docPath = docRef.path

            val batch = db.batch()
            batch.delete(docRef)
            val reversal = if (entry.parsedType == EntryType.INCOME) -entry.amount else entry.amount
            val amtText = CurrencyCatalog.formatAmount(entry.amount, entry.currencyCode)
            queueAuditLog(
                batch = batch,
                uid = uid,
                action = AuditAction.ENTRY_DELETED,
                summary = "Deleted ${entry.parsedSource.displayName} ($amtText)",
                amountDelta = reversal,
                currencyCode = entry.currencyCode.ifBlank { "USD" },
                relatedDate = if (LedgerDateUtils.isValidIsoDate(entry.entryDate)) entry.entryDate else LedgerDateUtils.todayIso(),
                actorName = actorName,
                actorEmail = actorEmail
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun queueAuditLog(
        batch: WriteBatch,
        uid: String,
        action: AuditAction,
        summary: String,
        amountDelta: Double,
        currencyCode: String,
        relatedDate: String,
        actorName: String,
        actorEmail: String
    ) {
        val logRef = db.collection(COLLECTION_AUDIT_LOGS).document()
        batch.set(
            logRef,
            buildAuditPayload(
                uid = uid,
                action = action,
                summary = summary,
                amountDelta = amountDelta,
                currencyCode = currencyCode,
                relatedDate = relatedDate,
                actorName = actorName,
                actorEmail = actorEmail
            )
        )
    }

    private fun buildAuditPayload(
        uid: String,
        action: AuditAction,
        summary: String,
        amountDelta: Double,
        currencyCode: String,
        relatedDate: String,
        actorName: String,
        actorEmail: String
    ): Map<String, Any> {
        val safeDate = if (LedgerDateUtils.isValidIsoDate(relatedDate)) relatedDate else LedgerDateUtils.todayIso()
        val safeSummary = summary.trim().ifEmpty { action.label }.take(300)
        val safeCurrency = currencyCode.trim().uppercase(Locale.US).ifEmpty { "USD" }.take(8)
        val safeActorName = actorName.trim().ifEmpty { "Store Owner" }.take(80)
        val safeActorEmail = actorEmail.trim().take(120)
        return mapOf(
            "userId" to uid,
            "action" to action.name,
            "summary" to safeSummary,
            "amountDelta" to amountDelta.coerceIn(-1_000_000_000.0, 1_000_000_000.0),
            "currencyCode" to safeCurrency,
            "relatedDate" to safeDate,
            "actorName" to safeActorName,
            "actorEmail" to safeActorEmail,
            "createdAt" to FieldValue.serverTimestamp()
        )
    }

    private data class ValidatedFields(
        val entryDate: String,
        val type: EntryType,
        val source: EntrySource,
        val amount: Double,
        val currencyCode: String,
        val merchantOrNote: String,
        val documentType: DocumentType,
        val referenceLabel: String
    )

    private fun validateEntryFields(
        entryDate: String,
        type: EntryType,
        source: EntrySource,
        amount: Double,
        currencyCode: String,
        merchantOrNote: String,
        documentType: DocumentType,
        referenceLabel: String
    ): ValidatedFields {
        val cleanDate = entryDate.trim()
        require(LedgerDateUtils.isValidIsoDate(cleanDate)) {
            "Date must use YYYY-MM-DD format."
        }
        require(source.entryType == type) {
            "Category ${source.displayName} does not match ${type.label}."
        }
        require(amount > 0.0 && amount <= 1_000_000_000.0) {
            "Amount must be greater than 0."
        }
        val cleanCurrency = currencyCode.trim().uppercase(Locale.US).ifEmpty { "USD" }.take(8)
        val cleanNote = merchantOrNote.trim().take(300)
        val cleanRef = referenceLabel.trim().take(120)
        return ValidatedFields(
            entryDate = cleanDate,
            type = type,
            source = source,
            amount = amount,
            currencyCode = cleanCurrency,
            merchantOrNote = cleanNote,
            documentType = documentType,
            referenceLabel = cleanRef
        )
    }

    private fun buildCreatePayload(
        uid: String,
        validated: ValidatedFields,
        origin: EntryOrigin,
        actorName: String,
        actorEmail: String
    ): Map<String, Any> = mapOf(
        "userId" to uid,
        "entryDate" to validated.entryDate,
        "type" to validated.type.name,
        "source" to validated.source.name,
        "amount" to validated.amount,
        "currencyCode" to validated.currencyCode,
        "merchantOrNote" to validated.merchantOrNote,
        "origin" to origin.name,
        "documentType" to validated.documentType.name,
        "referenceLabel" to validated.referenceLabel,
        "lastEditedByName" to actorName.trim().ifEmpty { "Store Owner" }.take(80),
        "lastEditedByEmail" to actorEmail.trim().take(120),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}
