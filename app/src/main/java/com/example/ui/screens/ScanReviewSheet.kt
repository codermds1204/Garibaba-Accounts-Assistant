package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.CurrencyCatalog
import com.example.data.DocumentType
import com.example.data.EntrySource
import com.example.data.EntryType
import com.example.data.ExtractedEntryDraft
import com.example.ui.ScanUiState
import com.example.ui.theme.LedgerNumericStyles
import com.example.ui.theme.LedgerTheme

@Composable
fun ScanReviewOverlay(
    scanState: ScanUiState,
    defaultCurrency: String,
    onUpdateDraft: (String, (ExtractedEntryDraft) -> ExtractedEntryDraft) -> Unit,
    onRemoveDraft: (String) -> Unit,
    onAddBlankDraft: () -> Unit,
    onConfirmSave: () -> Unit,
    onRetryPick: () -> Unit,
    onDismiss: () -> Unit
) {
    if (scanState is ScanUiState.Idle) return

    BackHandler(onBack = onDismiss)

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when (scanState) {
                            is ScanUiState.Scanning -> "Analyzing Screenshots"
                            is ScanUiState.Review -> "Review Extracted Entries"
                            is ScanUiState.Error -> "Extraction Issue"
                            ScanUiState.Idle -> ""
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_scan_overlay_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close)
                    )
                }
            }

            when (scanState) {
                is ScanUiState.Scanning -> {
                    ScanningProgressContent(imageUris = scanState.imageUris)
                }
                is ScanUiState.Error -> {
                    ScanErrorContent(
                        message = scanState.message,
                        onRetryPick = onRetryPick,
                        onDismiss = onDismiss
                    )
                }
                is ScanUiState.Review -> {
                    ReviewDraftsContent(
                        state = scanState,
                        defaultCurrency = defaultCurrency,
                        onUpdateDraft = onUpdateDraft,
                        onRemoveDraft = onRemoveDraft,
                        onAddBlankDraft = onAddBlankDraft,
                        onConfirmSave = onConfirmSave
                    )
                }
                ScanUiState.Idle -> Unit
            }
        }
    }
}

@Composable
private fun ScanningProgressContent(imageUris: List<Uri>) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        ScreenshotThumbnailStrip(imageUris = imageUris)
        Spacer(modifier = Modifier.height(28.dp))
        CircularProgressIndicator(
            modifier = Modifier.size(48.dp),
            strokeWidth = 4.dp,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "Reading ${imageUris.size} ${if (imageUris.size == 1) "screenshot" else "screenshots"}...",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Extracting dates, e-commerce sources, and amounts into your daily balance ledger.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ScanErrorContent(
    message: String,
    onRetryPick: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.errorContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Could not extract data",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Text("Cancel")
            }
            Button(
                onClick = onRetryPick,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DocumentScanner,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Pick Again")
            }
        }
    }
}

@Composable
private fun ReviewDraftsContent(
    state: ScanUiState.Review,
    defaultCurrency: String,
    onUpdateDraft: (String, (ExtractedEntryDraft) -> ExtractedEntryDraft) -> Unit,
    onRemoveDraft: (String) -> Unit,
    onAddBlankDraft: () -> Unit,
    onConfirmSave: () -> Unit
) {
    val extended = LedgerTheme.colors
    val previewIncome = state.drafts
        .filter { it.type == EntryType.INCOME }
        .sumOf { it.amountText.replace(",", "").toDoubleOrNull() ?: 0.0 }
    val previewExpense = state.drafts
        .filter { it.type == EntryType.EXPENSE }
        .sumOf { it.amountText.replace(",", "").toDoubleOrNull() ?: 0.0 }
    val previewNet = previewIncome - previewExpense
    val displayCurrency = state.drafts.firstOrNull()?.currencyCode?.ifBlank { defaultCurrency } ?: defaultCurrency

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (state.imageUris.isNotEmpty()) {
                item(key = "thumbs") {
                    ScreenshotThumbnailStrip(imageUris = state.imageUris)
                }
            }

            item(key = "ai_summary") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = state.summaryNote,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            if (!state.validationError.isNullOrBlank()) {
                item(key = "val_error") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.validationError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            itemsIndexed(state.drafts, key = { _, item -> item.draftId }) { index, draft ->
                ExtractedDraftEditorCard(
                    index = index,
                    draft = draft,
                    onUpdate = { transform -> onUpdateDraft(draft.draftId, transform) },
                    onRemove = { onRemoveDraft(draft.draftId) }
                )
            }

            item(key = "add_row_btn") {
                OutlinedButton(
                    onClick = onAddBlankDraft,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Another Line Item")
                }
            }
        }

        // Bottom Sticky Batch Summary & Confirm Action
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, extended.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Batch Net Impact (${state.drafts.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = CurrencyCatalog.formatAmount(
                            previewNet,
                            displayCurrency,
                            showSign = previewNet > 0
                        ),
                        style = LedgerNumericStyles.summaryMetric,
                        color = if (previewNet >= 0) extended.income else extended.expense
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onConfirmSave,
                    enabled = !state.isSaving && state.drafts.isNotEmpty(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("confirm_save_scan_button")
                ) {
                    if (state.isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Saving to Cloud Ledger...")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Save ${state.drafts.size} ${if (state.drafts.size == 1) "Entry" else "Entries"} to Ledger",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenshotThumbnailStrip(imageUris: List<Uri>) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(imageUris, key = { it.toString() }) { uri ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, LedgerTheme.colors.cardBorder),
                modifier = Modifier.size(width = 96.dp, height = 112.dp)
            ) {
                AsyncImage(
                    model = uri,
                    contentDescription = "Selected screenshot preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun ExtractedDraftEditorCard(
    index: Int,
    draft: ExtractedEntryDraft,
    onUpdate: ((ExtractedEntryDraft) -> ExtractedEntryDraft) -> Unit,
    onRemove: () -> Unit
) {
    val extended = LedgerTheme.colors
    val sourcesForType = EntrySource.forType(draft.type)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extended.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Entry #${index + 1}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = extended.aiBadgeBg
                    ) {
                        Text(
                            text = "${draft.confidence} CONF",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.aiBadgeFg,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_entry),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            // Type Toggle
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EntryType.entries.forEach { t ->
                    val selected = draft.type == t
                    val selBg = if (t == EntryType.INCOME) extended.incomeContainer else extended.expenseContainer
                    val selFg = if (t == EntryType.INCOME) extended.income else extended.expense
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUpdate {
                                val nextSource = if (it.source.entryType == t) it.source else EntrySource.forType(t).first()
                                it.copy(type = t, source = nextSource)
                            }
                        },
                        label = { Text(t.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = selBg,
                            selectedLabelColor = selFg
                        ),
                        shape = RoundedCornerShape(10.dp)
                    )
                }
            }

            // Source Chips for Selected Type
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sourcesForType.forEach { src ->
                    FilterChip(
                        selected = draft.source == src,
                        onClick = { onUpdate { it.copy(source = src) } },
                        label = { Text(src.displayName) },
                        shape = RoundedCornerShape(50)
                    )
                }
            }

            // Amount + Date Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = draft.amountText,
                    onValueChange = { txt -> onUpdate { it.copy(amountText = txt) } },
                    label = { Text("Amount (${draft.currencyCode})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = draft.entryDate,
                    onValueChange = { txt -> onUpdate { it.copy(entryDate = txt) } },
                    label = { Text("Date (YYYY-MM-DD)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            // Document Type Toggle (Transaction Screenshot vs Payout Statement)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(DocumentType.RECEIPT_SCREENSHOT, DocumentType.PAYOUT_STATEMENT).forEach { docType ->
                    val isSelected = draft.documentType == docType
                    FilterChip(
                        selected = isSelected,
                        onClick = { onUpdate { it.copy(documentType = docType) } },
                        label = { Text(docType.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(10.dp)
                    )
                }
            }

            // Statement / Payout Batch Reference ID
            OutlinedTextField(
                value = draft.referenceLabel,
                onValueChange = { txt -> onUpdate { it.copy(referenceLabel = txt.take(120)) } },
                label = { Text("Statement / Receipt Ref # (optional)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Merchant / Reference Note
            OutlinedTextField(
                value = draft.merchantOrNote,
                onValueChange = { txt -> onUpdate { it.copy(merchantOrNote = txt.take(300)) } },
                label = { Text("Merchant / Courier / Note") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
