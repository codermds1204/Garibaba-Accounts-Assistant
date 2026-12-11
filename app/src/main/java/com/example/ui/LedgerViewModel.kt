package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AppContextSnapshot
import com.example.ai.AssistantActionCommand
import com.example.ai.AssistantActionType
import com.example.ai.AssistantHistoryEntry
import com.example.ai.GaribabaAssistant
import com.example.ai.ScreenshotExtractor
import com.example.data.AttendanceRecord
import com.example.data.AttendanceStatus
import com.example.data.AuditLog
import com.example.data.CurrencyCatalog
import com.example.data.DatePeriodFilter
import com.example.data.DaySession
import com.example.data.DaySessionStatus
import com.example.data.DocumentType
import com.example.data.EntryOrigin
import com.example.data.EntrySource
import com.example.data.EntryType
import com.example.data.ExtractedEntryDraft
import com.example.data.LedgerDateUtils
import com.example.data.LedgerEntry
import com.example.data.LedgerRepository
import com.example.data.PartnerConfig
import com.example.data.UserBusinessProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "LedgerViewModel"
private const val STOP_TIMEOUT_MS = 5_000L

sealed interface LedgerDataState {
    data object Loading : LedgerDataState
    data class Success(val entries: List<LedgerEntry>) : LedgerDataState
    data class Error(val message: String) : LedgerDataState
}

sealed interface ScanUiState {
    data object Idle : ScanUiState
    data class Scanning(val imageUris: List<Uri>) : ScanUiState
    data class Review(
        val imageUris: List<Uri>,
        val drafts: List<ExtractedEntryDraft>,
        val summaryNote: String,
        val isSaving: Boolean = false,
        val validationError: String? = null
    ) : ScanUiState
    data class Error(val message: String, val imageUris: List<Uri> = emptyList()) : ScanUiState
}

data class ExecutedActionBadge(
    val label: String,
    val success: Boolean
)

data class ChatMessageUi(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val attachedBitmap: Bitmap? = null,
    val attachmentLabel: String? = null,
    val actionBadges: List<ExecutedActionBadge> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis()
)

data class PendingAssistantAttachment(
    val bitmap: Bitmap,
    val label: String
)

class LedgerViewModel(
    private val repository: LedgerRepository,
    private val extractor: ScreenshotExtractor,
    private val assistant: GaribabaAssistant,
    private val currentUserId: String,
    private val currentUserName: String,
    private val currentUserEmail: String
) : ViewModel() {

    val entriesState: StateFlow<LedgerDataState> = repository.observeEntries()
        .map<List<LedgerEntry>, LedgerDataState> { LedgerDataState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing ledger entries", rootError)
            emit(LedgerDataState.Error(rootError.localizedMessage ?: "Failed to load ledger entries."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = LedgerDataState.Loading
        )

    val profileState: StateFlow<UserBusinessProfile> = repository.observeProfile()
        .map { it ?: UserBusinessProfile(userId = currentUserId) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing business profile", firestoreError ?: error)
            emit(UserBusinessProfile(userId = currentUserId))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UserBusinessProfile(userId = currentUserId)
        )

    val daySessionsState: StateFlow<List<DaySession>> = repository.observeDaySessions()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing day sessions", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList()
        )

    val auditLogsState: StateFlow<List<AuditLog>> = repository.observeAuditLogs()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing audit logs", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList()
        )

    val attendanceState: StateFlow<List<AttendanceRecord>> = repository.observeAttendance()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing attendance records", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList()
        )

    private val _selectedPeriod = MutableStateFlow(DatePeriodFilter.ALL)
    val selectedPeriod: StateFlow<DatePeriodFilter> = _selectedPeriod.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _typeFilter = MutableStateFlow<EntryType?>(null)
    val typeFilter: StateFlow<EntryType?> = _typeFilter.asStateFlow()

    private val _sourceFilter = MutableStateFlow<EntrySource?>(null)
    val sourceFilter: StateFlow<EntrySource?> = _sourceFilter.asStateFlow()

    private val _documentTypeFilter = MutableStateFlow<DocumentType?>(null)
    val documentTypeFilter: StateFlow<DocumentType?> = _documentTypeFilter.asStateFlow()

    private val _scanState = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val scanState: StateFlow<ScanUiState> = _scanState.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private val _assistantMessages = MutableStateFlow<List<ChatMessageUi>>(emptyList())
    val assistantMessages: StateFlow<List<ChatMessageUi>> = _assistantMessages.asStateFlow()

    private val _isAssistantThinking = MutableStateFlow(false)
    val isAssistantThinking: StateFlow<Boolean> = _isAssistantThinking.asStateFlow()

    private val _voiceRepliesEnabled = MutableStateFlow(true)
    val voiceRepliesEnabled: StateFlow<Boolean> = _voiceRepliesEnabled.asStateFlow()

    private val _pendingAttachment = MutableStateFlow<PendingAssistantAttachment?>(null)
    val pendingAttachment: StateFlow<PendingAssistantAttachment?> = _pendingAttachment.asStateFlow()

    private val _latestSpokenReply = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val latestSpokenReply: SharedFlow<String> = _latestSpokenReply.asSharedFlow()

    fun setPeriod(period: DatePeriodFilter) {
        _selectedPeriod.value = period
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setTypeFilter(type: EntryType?) {
        _typeFilter.value = type
        val currentSource = _sourceFilter.value
        if (type != null && currentSource != null && currentSource.entryType != type) {
            _sourceFilter.value = null
        }
    }

    fun setSourceFilter(source: EntrySource?) {
        _sourceFilter.value = source
        if (source != null) {
            _typeFilter.value = source.entryType
        }
    }

    fun setDocumentTypeFilter(docType: DocumentType?) {
        _documentTypeFilter.value = docType
    }

    fun scanScreenshots(
        context: Context,
        imageUris: List<Uri>,
        preferredDocType: DocumentType = DocumentType.RECEIPT_SCREENSHOT
    ) {
        if (imageUris.isEmpty()) return
        val appContext = context.applicationContext
        val currency = profileState.value.defaultCurrency.ifBlank { "USD" }

        viewModelScope.launch {
            _scanState.value = ScanUiState.Scanning(imageUris)
            try {
                val batch = extractor.extractFromUris(
                    context = appContext,
                    imageUris = imageUris,
                    defaultCurrency = currency,
                    preferredDocType = preferredDocType
                )
                if (batch.entries.isEmpty()) {
                    _scanState.value = ScanUiState.Review(
                        imageUris = imageUris,
                        drafts = listOf(
                            ExtractedEntryDraft(
                                entryDate = LedgerDateUtils.todayIso(),
                                dateDetected = false,
                                type = EntryType.INCOME,
                                source = if (preferredDocType == DocumentType.PAYOUT_STATEMENT) {
                                    EntrySource.COURIER_COD
                                } else {
                                    EntrySource.ONLINE_SALES
                                },
                                amountText = "",
                                currencyCode = currency,
                                merchantOrNote = "",
                                documentType = preferredDocType,
                                referenceLabel = "",
                                confidence = "LOW"
                            )
                        ),
                        summaryNote = batch.summaryNote
                    )
                } else {
                    _scanState.value = ScanUiState.Review(
                        imageUris = imageUris,
                        drafts = batch.entries,
                        summaryNote = batch.summaryNote
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Screenshot extraction timed out", e)
                _scanState.value = ScanUiState.Error(
                    message = "Screenshot analysis timed out. Please try a clearer image or fewer screenshots.",
                    imageUris = imageUris
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Screenshot extraction failed", e)
                _scanState.value = ScanUiState.Error(
                    message = e.localizedMessage ?: "Failed to analyze screenshot.",
                    imageUris = imageUris
                )
            }
        }
    }

    fun updateDraft(draftId: String, updater: (ExtractedEntryDraft) -> ExtractedEntryDraft) {
        val current = _scanState.value as? ScanUiState.Review ?: return
        _scanState.value = current.copy(
            drafts = current.drafts.map { if (it.draftId == draftId) updater(it) else it },
            validationError = null
        )
    }

    fun removeDraft(draftId: String) {
        val current = _scanState.value as? ScanUiState.Review ?: return
        _scanState.value = current.copy(
            drafts = current.drafts.filterNot { it.draftId == draftId },
            validationError = null
        )
    }

    fun addBlankDraft() {
        val current = _scanState.value as? ScanUiState.Review ?: return
        val currency = profileState.value.defaultCurrency.ifBlank { "USD" }
        _scanState.value = current.copy(
            drafts = current.drafts + ExtractedEntryDraft(
                entryDate = LedgerDateUtils.todayIso(),
                dateDetected = false,
                type = EntryType.INCOME,
                source = EntrySource.ONLINE_SALES,
                amountText = "",
                currencyCode = currency,
                merchantOrNote = "",
                confidence = "HIGH"
            ),
            validationError = null
        )
    }

    fun confirmAndSaveDrafts() {
        val current = _scanState.value as? ScanUiState.Review ?: return
        if (current.isSaving) return
        if (current.drafts.isEmpty()) {
            _scanState.value = current.copy(validationError = "Add at least one entry before saving.")
            return
        }

        for ((index, draft) in current.drafts.withIndex()) {
            if (!LedgerDateUtils.isValidIsoDate(draft.entryDate.trim())) {
                _scanState.value = current.copy(
                    validationError = "Item #${index + 1}: Use YYYY-MM-DD date format."
                )
                return
            }
            val parsed = draft.amountText.replace(",", "").trim().toDoubleOrNull()
            if (parsed == null || parsed <= 0.0 || parsed > 1_000_000_000.0) {
                _scanState.value = current.copy(
                    validationError = "Item #${index + 1}: Enter a valid positive amount."
                )
                return
            }
        }

        viewModelScope.launch {
            _scanState.value = current.copy(isSaving = true, validationError = null)
            val result = repository.addEntriesBatch(current.drafts)
            result.fold(
                onSuccess = { savedCount ->
                    _scanState.value = ScanUiState.Idle
                    val label = if (savedCount == 1) "1 entry" else "$savedCount entries"
                    _snackbarMessages.tryEmit("Saved $label to your ledger.")
                },
                onFailure = { error ->
                    _scanState.value = current.copy(
                        isSaving = false,
                        validationError = error.localizedMessage ?: "Could not save entries."
                    )
                }
            )
        }
    }

    fun dismissScan() {
        _scanState.value = ScanUiState.Idle
    }

    fun saveEntry(
        existingEntry: LedgerEntry?,
        entryDate: String,
        type: EntryType,
        source: EntrySource,
        amount: Double,
        currencyCode: String,
        merchantOrNote: String,
        origin: EntryOrigin,
        documentType: DocumentType,
        referenceLabel: String,
        onComplete: (Boolean, String?) -> Unit
    ) {
        viewModelScope.launch {
            val existingId = existingEntry?.id
            val result = if (existingId.isNullOrBlank()) {
                repository.addEntry(
                    entryDate = entryDate,
                    type = type,
                    source = source,
                    amount = amount,
                    currencyCode = currencyCode,
                    merchantOrNote = merchantOrNote,
                    origin = origin,
                    documentType = documentType,
                    referenceLabel = referenceLabel
                )
            } else {
                repository.updateEntry(
                    entryId = existingId,
                    entryDate = entryDate,
                    type = type,
                    source = source,
                    amount = amount,
                    currencyCode = currencyCode,
                    merchantOrNote = merchantOrNote,
                    origin = origin,
                    documentType = documentType,
                    referenceLabel = referenceLabel,
                    previousEntry = existingEntry
                )
            }
            result.fold(
                onSuccess = {
                    _snackbarMessages.tryEmit(
                        if (existingId.isNullOrBlank()) "Entry added to ledger." else "Entry updated & logged to audit trail."
                    )
                    onComplete(true, null)
                },
                onFailure = { error ->
                    onComplete(false, error.localizedMessage ?: "Failed to save entry.")
                }
            )
        }
    }

    fun deleteEntry(entry: LedgerEntry, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.deleteEntry(entry)
            result.fold(
                onSuccess = {
                    _snackbarMessages.tryEmit("Entry deleted.")
                    onComplete()
                },
                onFailure = { error ->
                    _snackbarMessages.tryEmit(error.localizedMessage ?: "Failed to delete entry.")
                }
            )
        }
    }

    fun startDay(
        openingBalance: Double,
        openingNote: String,
        onComplete: (Boolean, String?) -> Unit
    ) {
        val today = LedgerDateUtils.todayIso()
        val currency = profileState.value.defaultCurrency.ifBlank { "USD" }
        viewModelScope.launch {
            val result = repository.startDay(
                sessionDate = today,
                openingBalance = openingBalance,
                currencyCode = currency,
                openingNote = openingNote
            )
            result.fold(
                onSuccess = {
                    _snackbarMessages.tryEmit("Day started for $today.")
                    onComplete(true, null)
                },
                onFailure = { error ->
                    onComplete(false, error.localizedMessage ?: "Could not start day.")
                }
            )
        }
    }

    fun closeDay(
        session: DaySession,
        todayIncome: Double,
        todayExpense: Double,
        actualClosingBalance: Double,
        closingNote: String,
        onComplete: (Boolean, String?) -> Unit
    ) {
        viewModelScope.launch {
            val result = repository.closeDay(
                sessionDate = session.sessionDate,
                openingBalance = session.openingBalance,
                closingIncome = todayIncome,
                closingExpense = todayExpense,
                actualClosingBalance = actualClosingBalance,
                currencyCode = session.currencyCode.ifBlank { profileState.value.defaultCurrency },
                closingNote = closingNote
            )
            result.fold(
                onSuccess = {
                    _snackbarMessages.tryEmit("Day ${session.sessionDate} closed and locked.")
                    onComplete(true, null)
                },
                onFailure = { error ->
                    onComplete(false, error.localizedMessage ?: "Could not close day.")
                }
            )
        }
    }

    fun logExport(label: String, entryCount: Int) {
        val currency = profileState.value.defaultCurrency.ifBlank { "USD" }
        viewModelScope.launch {
            repository.logExportEvent(
                exportLabel = label,
                entryCount = entryCount,
                currencyCode = currency
            )
        }
    }

    fun showMessage(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    fun saveBusinessProfile(
        businessName: String,
        defaultCurrency: String,
        onComplete: (Boolean, String?) -> Unit
    ) {
        viewModelScope.launch {
            val result = repository.saveProfile(businessName, defaultCurrency)
            result.fold(
                onSuccess = {
                    _snackbarMessages.tryEmit("Store preferences saved.")
                    onComplete(true, null)
                },
                onFailure = { error ->
                    onComplete(false, error.localizedMessage ?: "Failed to save preferences.")
                }
            )
        }
    }

    fun clockIn(
        workspaceNote: String,
        onComplete: (Boolean, String?) -> Unit
    ) {
        val currency = profileState.value.defaultCurrency.ifBlank { "USD" }
        viewModelScope.launch {
            val result = repository.clockIn(workspaceNote = workspaceNote, currencyCode = currency)
            result.fold(
                onSuccess = {
                    _snackbarMessages.tryEmit("Clocked in at ${workspaceNote.ifBlank { "Main Workspace" }}.")
                    onComplete(true, null)
                },
                onFailure = { error ->
                    onComplete(false, error.localizedMessage ?: "Could not clock in.")
                }
            )
        }
    }

    fun clockOut(
        record: AttendanceRecord,
        closingNote: String,
        onComplete: (Boolean, String?) -> Unit
    ) {
        val currency = profileState.value.defaultCurrency.ifBlank { "USD" }
        viewModelScope.launch {
            val result = repository.clockOut(
                record = record,
                closingNote = closingNote,
                currencyCode = currency
            )
            result.fold(
                onSuccess = {
                    val label = if (record.userId == currentUserId) {
                        "Clocked out successfully."
                    } else {
                        "Clocked out ${record.memberName}."
                    }
                    _snackbarMessages.tryEmit(label)
                    onComplete(true, null)
                },
                onFailure = { error ->
                    onComplete(false, error.localizedMessage ?: "Could not clock out.")
                }
            )
        }
    }

    fun toggleVoiceReplies() {
        _voiceRepliesEnabled.value = !_voiceRepliesEnabled.value
    }

    fun attachScreenBitmap(bitmap: Bitmap, label: String = "App Screen") {
        _pendingAttachment.value = PendingAssistantAttachment(bitmap = bitmap, label = label)
    }

    fun attachImageUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val bmp = assistant.decodeUriToScaledBitmap(appContext, uri)
            if (bmp != null) {
                _pendingAttachment.value = PendingAssistantAttachment(bitmap = bmp, label = "Attached Screenshot")
            } else {
                _snackbarMessages.tryEmit("Could not read selected screenshot.")
            }
        }
    }

    fun clearPendingAttachment() {
        _pendingAttachment.value = null
    }

    fun clearAssistantChat() {
        _assistantMessages.value = emptyList()
        _pendingAttachment.value = null
    }

    fun sendAssistantMessage(
        prompt: String,
        onNavigateTab: (String) -> Unit,
        onEmailPartnersReport: (DaySession?) -> Unit
    ) {
        val cleanPrompt = prompt.trim()
        val attachment = _pendingAttachment.value
        if (cleanPrompt.isEmpty() && attachment == null) return
        if (_isAssistantThinking.value) return

        _pendingAttachment.value = null
        val userDisplay = cleanPrompt.ifEmpty { "Analyze this shared screen." }
        val priorHistory = _assistantMessages.value.map {
            AssistantHistoryEntry(isUser = it.isUser, text = it.text)
        }
        _assistantMessages.value = _assistantMessages.value + ChatMessageUi(
            isUser = true,
            text = userDisplay,
            attachedBitmap = attachment?.bitmap,
            attachmentLabel = attachment?.label
        )

        viewModelScope.launch {
            _isAssistantThinking.value = true
            try {
                val entries = (entriesState.value as? LedgerDataState.Success)?.entries.orEmpty()
                val today = LedgerDateUtils.todayIso()
                val todaySession = daySessionsState.value.firstOrNull { it.sessionDate == today }
                val attendance = attendanceState.value
                val myShift = attendance.firstOrNull {
                    it.userId == currentUserId && it.parsedStatus == AttendanceStatus.CLOCKED_IN
                }
                val isPartner = PartnerConfig.isPartnerEmail(currentUserEmail)

                val contextSnapshot = AppContextSnapshot(
                    userName = currentUserName.ifBlank { "Team Member" },
                    userEmail = currentUserEmail,
                    isPartner = isPartner,
                    profile = profileState.value,
                    selectedPeriod = selectedPeriod.value,
                    entries = entries,
                    todaySession = todaySession,
                    attendance = attendance,
                    currentUserActiveShift = myShift
                )

                val turn = assistant.sendTurn(
                    userPrompt = userDisplay,
                    history = priorHistory,
                    appContext = contextSnapshot,
                    attachedBitmap = attachment?.bitmap
                )

                val badges = mutableListOf<ExecutedActionBadge>()
                for (cmd in turn.actions) {
                    badges.add(
                        executeAssistantCommand(
                            cmd = cmd,
                            entries = entries,
                            todaySession = todaySession,
                            myShift = myShift,
                            isPartner = isPartner,
                            onNavigateTab = onNavigateTab,
                            onEmailPartnersReport = onEmailPartnersReport
                        )
                    )
                }

                _assistantMessages.value = _assistantMessages.value + ChatMessageUi(
                    isUser = false,
                    text = turn.replyText,
                    actionBadges = badges
                )
                if (_voiceRepliesEnabled.value) {
                    _latestSpokenReply.tryEmit(turn.replyText)
                }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Assistant request timed out", e)
                _assistantMessages.value = _assistantMessages.value + ChatMessageUi(
                    isUser = false,
                    text = "That request took too long to reach Gemini. Please try again in a moment."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Assistant request failed", e)
                _assistantMessages.value = _assistantMessages.value + ChatMessageUi(
                    isUser = false,
                    text = e.localizedMessage ?: "Could not reach Gemini right now. Please try again."
                )
            } finally {
                _isAssistantThinking.value = false
            }
        }
    }

    private suspend fun executeAssistantCommand(
        cmd: AssistantActionCommand,
        entries: List<LedgerEntry>,
        todaySession: DaySession?,
        myShift: AttendanceRecord?,
        isPartner: Boolean,
        onNavigateTab: (String) -> Unit,
        onEmailPartnersReport: (DaySession?) -> Unit
    ): ExecutedActionBadge {
        val defaultCurrency = profileState.value.defaultCurrency.ifBlank { "USD" }
        val todayIso = LedgerDateUtils.todayIso()

        return when (cmd.actionType) {
            AssistantActionType.ADD_ENTRY -> {
                val type = EntryType.fromRaw(cmd.entryType)
                val parsedSource = EntrySource.fromRaw(cmd.source)
                val source = if (parsedSource.entryType == type) parsedSource else EntrySource.forType(type).first()
                val date = if (LedgerDateUtils.isValidIsoDate(cmd.entryDate)) cmd.entryDate else todayIso
                val currency = cmd.currencyCode.ifBlank { defaultCurrency }.uppercase(Locale.US)
                val docType = if (cmd.documentType.isNotBlank()) DocumentType.fromRaw(cmd.documentType) else DocumentType.MANUAL_RECORD
                if (cmd.amount <= 0.0) {
                    return ExecutedActionBadge("Skipped entry: amount must be positive", false)
                }
                val res = repository.addEntry(
                    entryDate = date,
                    type = type,
                    source = source,
                    amount = cmd.amount,
                    currencyCode = currency,
                    merchantOrNote = cmd.note,
                    origin = EntryOrigin.MANUAL,
                    documentType = docType,
                    referenceLabel = cmd.referenceLabel
                )
                val amtLabel = CurrencyCatalog.formatAmount(cmd.amount, currency)
                res.fold(
                    onSuccess = { ExecutedActionBadge("Added ${source.shortName} ($amtLabel)", true) },
                    onFailure = { ExecutedActionBadge(it.localizedMessage ?: "Failed to add entry", false) }
                )
            }

            AssistantActionType.UPDATE_ENTRY -> {
                val existing = entries.firstOrNull { it.id == cmd.entryId }
                    ?: return ExecutedActionBadge("Entry not found for update", false)
                val nextType = if (cmd.entryType.isNotBlank()) EntryType.fromRaw(cmd.entryType) else existing.parsedType
                val rawSrc = if (cmd.source.isNotBlank()) EntrySource.fromRaw(cmd.source) else existing.parsedSource
                val nextSource = if (rawSrc.entryType == nextType) rawSrc else EntrySource.forType(nextType).first()
                val nextDate = if (LedgerDateUtils.isValidIsoDate(cmd.entryDate)) cmd.entryDate else existing.entryDate
                val nextAmount = if (cmd.amount > 0.0) cmd.amount else existing.amount
                val nextCurrency = cmd.currencyCode.ifBlank { existing.currencyCode.ifBlank { defaultCurrency } }
                val nextNote = cmd.note.ifBlank { existing.merchantOrNote }
                val nextRef = cmd.referenceLabel.ifBlank { existing.referenceLabel }
                val nextDoc = if (cmd.documentType.isNotBlank()) DocumentType.fromRaw(cmd.documentType) else existing.parsedDocumentType

                val res = repository.updateEntry(
                    entryId = existing.id,
                    entryDate = nextDate,
                    type = nextType,
                    source = nextSource,
                    amount = nextAmount,
                    currencyCode = nextCurrency,
                    merchantOrNote = nextNote,
                    origin = existing.parsedOrigin,
                    documentType = nextDoc,
                    referenceLabel = nextRef,
                    previousEntry = existing
                )
                res.fold(
                    onSuccess = { ExecutedActionBadge("Updated ${nextSource.shortName} entry", true) },
                    onFailure = { ExecutedActionBadge(it.localizedMessage ?: "Update failed", false) }
                )
            }

            AssistantActionType.DELETE_ENTRY -> {
                val existing = entries.firstOrNull { it.id == cmd.entryId }
                    ?: return ExecutedActionBadge("Entry not found to delete", false)
                val res = repository.deleteEntry(existing)
                res.fold(
                    onSuccess = { ExecutedActionBadge("Deleted ${existing.parsedSource.shortName} entry", true) },
                    onFailure = { ExecutedActionBadge(it.localizedMessage ?: "Delete failed", false) }
                )
            }

            AssistantActionType.START_DAY -> {
                val opening = cmd.amount.coerceAtLeast(0.0)
                val res = repository.startDay(
                    sessionDate = todayIso,
                    openingBalance = opening,
                    currencyCode = defaultCurrency,
                    openingNote = cmd.note
                )
                res.fold(
                    onSuccess = {
                        ExecutedActionBadge(
                            "Started day (${CurrencyCatalog.formatAmount(opening, defaultCurrency)})",
                            true
                        )
                    },
                    onFailure = { ExecutedActionBadge(it.localizedMessage ?: "Could not start day", false) }
                )
            }

            AssistantActionType.CLOSE_DAY -> {
                if (!isPartner) {
                    return ExecutedActionBadge("Partner access required to close the day", false)
                }
                val openSession = todaySession?.takeIf { it.parsedStatus == DaySessionStatus.OPEN }
                    ?: return ExecutedActionBadge("No open register for today to close", false)
                val todayEntries = entries.filter { it.entryDate == todayIso }
                val tIncome = todayEntries.filter { it.parsedType == EntryType.INCOME }.sumOf { it.amount }
                val tExpense = todayEntries.filter { it.parsedType == EntryType.EXPENSE }.sumOf { it.amount }
                val expected = openSession.openingBalance + tIncome - tExpense
                val actual = if (cmd.amount != 0.0) cmd.amount else expected
                val sessionCurrency = openSession.currencyCode.ifBlank { defaultCurrency }
                val res = repository.closeDay(
                    sessionDate = openSession.sessionDate,
                    openingBalance = openSession.openingBalance,
                    closingIncome = tIncome,
                    closingExpense = tExpense,
                    actualClosingBalance = actual,
                    currencyCode = sessionCurrency,
                    closingNote = cmd.note
                )
                res.fold(
                    onSuccess = {
                        val closedSnapshot = openSession.copy(
                            status = DaySessionStatus.CLOSED.name,
                            closingIncome = tIncome,
                            closingExpense = tExpense,
                            expectedClosingBalance = expected,
                            actualClosingBalance = actual,
                            variance = actual - expected,
                            closingNote = cmd.note,
                            closedByName = currentUserName
                        )
                        onEmailPartnersReport(closedSnapshot)
                        ExecutedActionBadge("Day closed & Gmail report opened for partners", true)
                    },
                    onFailure = { ExecutedActionBadge(it.localizedMessage ?: "Could not close day", false) }
                )
            }

            AssistantActionType.CLOCK_IN -> {
                if (myShift != null) {
                    return ExecutedActionBadge("Already clocked in at ${myShift.workspaceNote}", false)
                }
                val location = cmd.note.ifBlank { "Main Office" }
                val res = repository.clockIn(workspaceNote = location, currencyCode = defaultCurrency)
                res.fold(
                    onSuccess = { ExecutedActionBadge("Clocked in at $location", true) },
                    onFailure = { ExecutedActionBadge(it.localizedMessage ?: "Clock in failed", false) }
                )
            }

            AssistantActionType.CLOCK_OUT -> {
                if (myShift == null) {
                    return ExecutedActionBadge("You do not have an active shift to clock out", false)
                }
                val res = repository.clockOut(
                    record = myShift,
                    closingNote = cmd.note,
                    currencyCode = defaultCurrency
                )
                res.fold(
                    onSuccess = { ExecutedActionBadge("Clocked out of shift", true) },
                    onFailure = { ExecutedActionBadge(it.localizedMessage ?: "Clock out failed", false) }
                )
            }

            AssistantActionType.UPDATE_STORE_SETTINGS -> {
                val nextName = cmd.businessName.ifBlank { profileState.value.businessName }
                val nextCurrency = cmd.defaultCurrency.ifBlank { defaultCurrency }.uppercase(Locale.US)
                val res = repository.saveProfile(businessName = nextName, defaultCurrency = nextCurrency)
                res.fold(
                    onSuccess = { ExecutedActionBadge("Updated store: $nextName ($nextCurrency)", true) },
                    onFailure = { ExecutedActionBadge(it.localizedMessage ?: "Settings update failed", false) }
                )
            }

            AssistantActionType.SET_PERIOD_FILTER -> {
                val filter = DatePeriodFilter.entries.firstOrNull {
                    it.name.equals(cmd.periodFilter, ignoreCase = true)
                } ?: return ExecutedActionBadge("Unknown period filter", false)
                setPeriod(filter)
                ExecutedActionBadge("Switched period to ${filter.label}", true)
            }

            AssistantActionType.NAVIGATE_TAB -> {
                val target = cmd.targetTab.uppercase(Locale.US)
                onNavigateTab(target)
                ExecutedActionBadge("Opened $target screen", true)
            }

            AssistantActionType.EMAIL_PARTNERS_REPORT -> {
                onEmailPartnersReport(todaySession)
                ExecutedActionBadge("Opened Gmail report for both partners", true)
            }
        }
    }
}
