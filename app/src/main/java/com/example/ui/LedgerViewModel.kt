package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ScreenshotExtractor
import com.example.data.AuditLog
import com.example.data.DatePeriodFilter
import com.example.data.DaySession
import com.example.data.DocumentType
import com.example.data.EntryOrigin
import com.example.data.EntrySource
import com.example.data.EntryType
import com.example.data.ExtractedEntryDraft
import com.example.data.LedgerDateUtils
import com.example.data.LedgerEntry
import com.example.data.LedgerRepository
import com.example.data.UserBusinessProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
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

class LedgerViewModel(
    private val repository: LedgerRepository,
    private val extractor: ScreenshotExtractor,
    private val currentUserId: String
) : ViewModel() {

    val entriesState: StateFlow<LedgerDataState> = repository.observeEntries(currentUserId)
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

    val profileState: StateFlow<UserBusinessProfile> = repository.observeProfile(currentUserId)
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

    val daySessionsState: StateFlow<List<DaySession>> = repository.observeDaySessions(currentUserId)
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

    val auditLogsState: StateFlow<List<AuditLog>> = repository.observeAuditLogs(currentUserId)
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
}
