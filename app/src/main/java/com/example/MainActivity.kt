package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.ScreenshotExtractor
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.DaySessionStatus
import com.example.data.DocumentType
import com.example.data.EntryType
import com.example.data.LedgerDateUtils
import com.example.data.LedgerEntry
import com.example.data.LedgerRepository
import com.example.firebase.configureAppCheck
import com.example.ui.LedgerDataState
import com.example.ui.LedgerViewModel
import com.example.ui.ScanUiState
import com.example.ui.screens.AuditTrailScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CloseDayDialog
import com.example.ui.screens.EntryEditorDialog
import com.example.ui.screens.ExportOptionsDialog
import com.example.ui.screens.InsightsScreen
import com.example.ui.screens.LedgerListScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.ScanReviewOverlay
import com.example.ui.screens.StartDayDialog
import com.example.ui.screens.StoreSettingsDialog
import com.example.ui.theme.LedgerSnapTheme
import com.example.util.LedgerExporter
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class LedgerTab(
    val titleRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    OVERVIEW(R.string.nav_overview, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    LEDGER(R.string.nav_ledger, Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong),
    INSIGHTS(R.string.nav_insights, Icons.Rounded.PieChart, Icons.Outlined.PieChart),
    AUDIT(R.string.nav_audit, Icons.Rounded.History, Icons.Outlined.History)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        setContent {
            LedgerSnapTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    LedgerSnapRoot()
                }
            }
        }
    }
}

@Composable
private fun LedgerSnapRoot() {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = { /* authStateFlow automatically transitions UI */ })
    } else {
        key(user.uid) {
            AuthenticatedLedgerShell(user = user)
        }
    }
}

@Composable
private fun AuthenticatedLedgerShell(user: FirebaseUser) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: LedgerViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                LedgerViewModel(
                    repository = LedgerRepository(db),
                    extractor = ScreenshotExtractor(),
                    currentUserId = user.uid
                )
            }
        }
    )

    val dataState by viewModel.entriesState.collectAsStateWithLifecycle()
    val profile by viewModel.profileState.collectAsStateWithLifecycle()
    val daySessions by viewModel.daySessionsState.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogsState.collectAsStateWithLifecycle()
    val selectedPeriod by viewModel.selectedPeriod.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val typeFilter by viewModel.typeFilter.collectAsStateWithLifecycle()
    val sourceFilter by viewModel.sourceFilter.collectAsStateWithLifecycle()
    val documentTypeFilter by viewModel.documentTypeFilter.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()

    val allEntries = (dataState as? LedgerDataState.Success)?.entries.orEmpty()
    val todayIso = remember { LedgerDateUtils.todayIso() }
    val todaySession = remember(daySessions, todayIso) {
        daySessions.firstOrNull { it.sessionDate == todayIso }
    }
    val lastClosedSession = remember(daySessions) {
        daySessions.firstOrNull { it.parsedStatus == DaySessionStatus.CLOSED }
    }
    val todayEntries = remember(allEntries, todayIso) {
        allEntries.filter { it.entryDate == todayIso }
    }
    val todayIncome = remember(todayEntries) {
        todayEntries.filter { it.parsedType == EntryType.INCOME }.sumOf { it.amount }
    }
    val todayExpense = remember(todayEntries) {
        todayEntries.filter { it.parsedType == EntryType.EXPENSE }.sumOf { it.amount }
    }
    val periodFilteredEntries = remember(allEntries, selectedPeriod) {
        allEntries.filter { LedgerDateUtils.matchesPeriod(it.entryDate, selectedPeriod) }
    }

    var activeTab by rememberSaveable { mutableStateOf(LedgerTab.OVERVIEW) }
    var showManualDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<LedgerEntry?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showStartDayDialog by remember { mutableStateOf(false) }
    var showCloseDayDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var pendingCsvSnapshot by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var pendingPngJob by remember { mutableStateOf<(() -> Pair<android.graphics.Bitmap, String>)?>(null) }
    var pendingScanDocType by remember { mutableStateOf(DocumentType.RECEIPT_SCREENSHOT) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Zero-permission Android Photo Picker (supports up to 5 screenshots or payout statements)
    val screenshotPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.scanScreenshots(context, uris, pendingScanDocType)
        }
    }

    // Zero-permission Storage Access Framework CSV Exporter (Google Sheets compatible)
    val csvCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val snapshot = pendingCsvSnapshot
        pendingCsvSnapshot = null
        if (uri != null && snapshot != null) {
            val (csvContent, count) = snapshot
            scope.launch {
                val writeResult = withContext(Dispatchers.IO) {
                    LedgerExporter.writeCsvToUri(context, uri, csvContent)
                }
                writeResult.fold(
                    onSuccess = {
                        viewModel.logExport("Downloaded Google Sheet CSV (${selectedPeriod.label})", count)
                        viewModel.showMessage("Google Sheets CSV saved ($count ${if (count == 1) "entry" else "entries"}).")
                    },
                    onFailure = { err ->
                        viewModel.showMessage(err.localizedMessage ?: "Failed to save CSV file.")
                    }
                )
            }
        }
    }

    // Zero-permission Storage Access Framework PNG Exporter (Daily Report & Sales Receipts)
    val pngCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val job = pendingPngJob
        pendingPngJob = null
        if (uri != null && job != null) {
            scope.launch {
                val writeResult = withContext(Dispatchers.IO) {
                    val (bitmap, label) = job()
                    LedgerExporter.writeBitmapPngToUri(context, uri, bitmap).map { label }
                }
                writeResult.fold(
                    onSuccess = { exportLabel ->
                        viewModel.logExport(exportLabel, periodFilteredEntries.size.coerceAtLeast(1))
                        viewModel.showMessage("$exportLabel saved to device.")
                    },
                    onFailure = { err ->
                        viewModel.showMessage(err.localizedMessage ?: "Failed to save PNG image.")
                    }
                )
            }
        }
    }

    val launchReceiptPicker: () -> Unit = {
        pendingScanDocType = DocumentType.RECEIPT_SCREENSHOT
        screenshotPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val launchPayoutPicker: () -> Unit = {
        pendingScanDocType = DocumentType.PAYOUT_STATEMENT
        screenshotPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            LedgerTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { activeTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.titleRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.titleRes)) },
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                },
                floatingActionButton = {
                    if (!useNavRail && scanState is ScanUiState.Idle) {
                        ExtendedFloatingActionButton(
                            onClick = launchReceiptPicker,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.DocumentScanner,
                                    contentDescription = stringResource(R.string.cd_scan_screenshots)
                                )
                            },
                            text = { Text("Scan") },
                            modifier = Modifier.testTag("fab_scan_screenshot")
                        )
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            header = {
                                FloatingActionButton(
                                    onClick = launchReceiptPicker,
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.testTag("rail_scan_fab")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DocumentScanner,
                                        contentDescription = stringResource(R.string.cd_scan_screenshots)
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            Spacer(modifier = Modifier.weight(1f))
                            LedgerTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { activeTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.titleRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.titleRes)) },
                                    modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        val contentModifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)

                        when (activeTab) {
                            LedgerTab.OVERVIEW -> OverviewScreen(
                                dataState = dataState,
                                profile = profile,
                                todaySession = todaySession,
                                todayIncome = todayIncome,
                                todayExpense = todayExpense,
                                selectedPeriod = selectedPeriod,
                                onSelectPeriod = viewModel::setPeriod,
                                onStartDayClick = { showStartDayDialog = true },
                                onCloseDayClick = { showCloseDayDialog = true },
                                onOpenExport = { showExportDialog = true },
                                onScanClick = launchReceiptPicker,
                                onScanPayoutClick = launchPayoutPicker,
                                onManualAddClick = { showManualDialog = true },
                                onEntryClick = { entry -> editingEntry = entry },
                                onChannelClick = { source ->
                                    viewModel.setSourceFilter(source)
                                    activeTab = LedgerTab.LEDGER
                                },
                                onViewAllClick = { activeTab = LedgerTab.LEDGER },
                                onOpenSettings = { showSettingsDialog = true },
                                modifier = contentModifier
                            )
                            LedgerTab.LEDGER -> LedgerListScreen(
                                dataState = dataState,
                                profile = profile,
                                selectedPeriod = selectedPeriod,
                                searchQuery = searchQuery,
                                typeFilter = typeFilter,
                                sourceFilter = sourceFilter,
                                documentTypeFilter = documentTypeFilter,
                                onSelectPeriod = viewModel::setPeriod,
                                onSearchChange = viewModel::setSearchQuery,
                                onSelectType = viewModel::setTypeFilter,
                                onSelectSource = viewModel::setSourceFilter,
                                onSelectDocumentType = viewModel::setDocumentTypeFilter,
                                onEntryClick = { entry -> editingEntry = entry },
                                onScanClick = launchReceiptPicker,
                                onManualAddClick = { showManualDialog = true },
                                onNavigateBack = { activeTab = LedgerTab.OVERVIEW },
                                modifier = contentModifier
                            )
                            LedgerTab.INSIGHTS -> InsightsScreen(
                                dataState = dataState,
                                profile = profile,
                                selectedPeriod = selectedPeriod,
                                onSelectPeriod = viewModel::setPeriod,
                                onScanClick = launchReceiptPicker,
                                onManualAddClick = { showManualDialog = true },
                                onNavigateBack = { activeTab = LedgerTab.OVERVIEW },
                                modifier = contentModifier
                            )
                            LedgerTab.AUDIT -> AuditTrailScreen(
                                daySessions = daySessions,
                                auditLogs = auditLogs,
                                onOpenExport = { showExportDialog = true },
                                onNavigateBack = { activeTab = LedgerTab.OVERVIEW },
                                modifier = contentModifier
                            )
                        }
                    }
                }
            }
        }

        // Fullscreen AI Screenshot & Payout Statement Scan Review Overlay
        ScanReviewOverlay(
            scanState = scanState,
            defaultCurrency = profile.defaultCurrency,
            onUpdateDraft = viewModel::updateDraft,
            onRemoveDraft = viewModel::removeDraft,
            onAddBlankDraft = viewModel::addBlankDraft,
            onConfirmSave = viewModel::confirmAndSaveDrafts,
            onRetryPick = launchReceiptPicker,
            onDismiss = viewModel::dismissScan
        )

        // Manual Entry Dialog
        if (showManualDialog) {
            EntryEditorDialog(
                existingEntry = null,
                defaultCurrency = profile.defaultCurrency,
                onDismiss = { showManualDialog = false },
                onSave = viewModel::saveEntry
            )
        }

        // Edit Existing Entry & Receipt Download Dialog
        editingEntry?.let { entry ->
            EntryEditorDialog(
                existingEntry = entry,
                defaultCurrency = profile.defaultCurrency,
                onDismiss = { editingEntry = null },
                onSave = viewModel::saveEntry,
                onDelete = { target -> viewModel.deleteEntry(target) },
                onDownloadReceipt = { target ->
                    editingEntry = null
                    pendingPngJob = {
                        val bmp = LedgerExporter.renderEntryReceiptBitmap(
                            businessName = profile.businessName,
                            entry = target
                        )
                        bmp to "Downloaded Receipt Image (${target.parsedSource.shortName})"
                    }
                    pngCreateLauncher.launch(LedgerExporter.suggestedReceiptImageFilename(target))
                }
            )
        }

        // Start Day / Edit Opening Float Dialog
        if (showStartDayDialog) {
            val isEditingOpen = todaySession?.parsedStatus == DaySessionStatus.OPEN
            val suggestedOpening = when {
                isEditingOpen -> todaySession?.openingBalance ?: 0.0
                lastClosedSession != null -> lastClosedSession.actualClosingBalance.coerceAtLeast(0.0)
                else -> 0.0
            }
            StartDayDialog(
                suggestedOpeningBalance = suggestedOpening,
                currencyCode = profile.defaultCurrency,
                isEditingOpenSession = isEditingOpen,
                existingNote = if (isEditingOpen) todaySession?.openingNote.orEmpty() else "",
                onDismiss = { showStartDayDialog = false },
                onConfirm = viewModel::startDay
            )
        }

        // Close & Reconcile Day Dialog
        if (showCloseDayDialog && todaySession != null && todaySession.parsedStatus == DaySessionStatus.OPEN) {
            CloseDayDialog(
                session = todaySession,
                todayIncome = todayIncome,
                todayExpense = todayExpense,
                onDismiss = { showCloseDayDialog = false },
                onConfirm = { actualClose, note, onDone ->
                    viewModel.closeDay(
                        session = todaySession,
                        todayIncome = todayIncome,
                        todayExpense = todayExpense,
                        actualClosingBalance = actualClose,
                        closingNote = note,
                        onComplete = onDone
                    )
                }
            )
        }

        // Export Options Dialog (Report Image PNG / Google Sheets CSV / Share / Clipboard)
        if (showExportDialog) {
            ExportOptionsDialog(
                periodLabel = selectedPeriod.label,
                entryCount = periodFilteredEntries.size,
                onDownloadReportImage = {
                    val snapshotEntries = periodFilteredEntries.toList()
                    val snapshotSession = todaySession
                    val snapshotPeriod = selectedPeriod.label
                    val snapshotProfile = profile
                    pendingPngJob = {
                        val bmp = LedgerExporter.renderDailyReportBitmap(
                            businessName = snapshotProfile.businessName,
                            periodLabel = snapshotPeriod,
                            currencyCode = snapshotProfile.defaultCurrency,
                            entries = snapshotEntries,
                            todaySession = snapshotSession
                        )
                        bmp to "Downloaded Daily Report Image ($snapshotPeriod)"
                    }
                    pngCreateLauncher.launch(LedgerExporter.suggestedReportImageFilename(selectedPeriod.label))
                },
                onExportCsv = {
                    val csv = LedgerExporter.buildCsv(periodFilteredEntries)
                    pendingCsvSnapshot = csv to periodFilteredEntries.size
                    csvCreateLauncher.launch(LedgerExporter.suggestedCsvFilename(selectedPeriod.label))
                },
                onOpenGoogleSheets = {
                    val csv = LedgerExporter.buildCsv(periodFilteredEntries)
                    val filename = LedgerExporter.suggestedCsvFilename(selectedPeriod.label)
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            LedgerExporter.shareCsvForGoogleSheets(context, filename, csv)
                        }
                        res.fold(
                            onSuccess = {
                                viewModel.logExport("Opened Google Sheet CSV (${selectedPeriod.label})", periodFilteredEntries.size)
                            },
                            onFailure = { err ->
                                viewModel.showMessage(err.localizedMessage ?: "Could not share spreadsheet.")
                            }
                        )
                    }
                },
                onShareReportImage = {
                    val snapshotEntries = periodFilteredEntries.toList()
                    val snapshotSession = todaySession
                    val snapshotPeriod = selectedPeriod.label
                    val snapshotProfile = profile
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            val bmp = LedgerExporter.renderDailyReportBitmap(
                                businessName = snapshotProfile.businessName,
                                periodLabel = snapshotPeriod,
                                currencyCode = snapshotProfile.defaultCurrency,
                                entries = snapshotEntries,
                                todaySession = snapshotSession
                            )
                            LedgerExporter.shareBitmapPng(
                                context = context,
                                filename = LedgerExporter.suggestedReportImageFilename(snapshotPeriod),
                                bitmap = bmp,
                                chooserTitle = "Share Garibaba Daily Report"
                            )
                        }
                        res.fold(
                            onSuccess = {
                                viewModel.logExport("Shared Daily Report Image ($snapshotPeriod)", snapshotEntries.size)
                            },
                            onFailure = { err ->
                                viewModel.showMessage(err.localizedMessage ?: "Could not share report image.")
                            }
                        )
                    }
                },
                onCopySummary = {
                    val summary = LedgerExporter.buildTextSummary(
                        businessName = profile.businessName,
                        periodLabel = selectedPeriod.label,
                        currencyCode = profile.defaultCurrency,
                        entries = periodFilteredEntries,
                        todaySession = todaySession
                    )
                    LedgerExporter.copyToClipboard(
                        context = context,
                        label = "Garibaba Finance Report",
                        text = summary
                    )
                    viewModel.logExport("Copied Summary (${selectedPeriod.label})", periodFilteredEntries.size)
                    viewModel.showMessage("Report copied to clipboard.")
                },
                onDismiss = { showExportDialog = false }
            )
        }

        // Store Settings & Account Sign-Out Dialog
        if (showSettingsDialog) {
            StoreSettingsDialog(
                profile = profile,
                userEmail = user.email,
                onDismiss = { showSettingsDialog = false },
                onSaveProfile = viewModel::saveBusinessProfile,
                onSignOutClick = {
                    signOut(
                        credentialManager = credentialManager,
                        scope = scope
                    )
                }
            )
        }
    }
}
