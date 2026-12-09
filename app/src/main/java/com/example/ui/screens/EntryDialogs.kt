package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CurrencyCatalog
import com.example.data.DocumentType
import com.example.data.EntryOrigin
import com.example.data.EntrySource
import com.example.data.EntryType
import com.example.data.LedgerDateUtils
import com.example.data.LedgerEntry
import com.example.data.UserBusinessProfile
import com.example.ui.theme.LedgerTheme
import java.util.Locale

@Composable
fun EntryEditorDialog(
    existingEntry: LedgerEntry?,
    defaultCurrency: String,
    onDismiss: () -> Unit,
    onSave: (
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
        onDone: (Boolean, String?) -> Unit
    ) -> Unit,
    onDelete: ((LedgerEntry) -> Unit)? = null,
    onDownloadReceipt: ((LedgerEntry) -> Unit)? = null
) {
    val isEditing = existingEntry != null
    var selectedType by remember(existingEntry) {
        mutableStateOf(existingEntry?.parsedType ?: EntryType.INCOME)
    }
    var selectedSource by remember(existingEntry) {
        mutableStateOf(existingEntry?.parsedSource ?: EntrySource.ONLINE_SALES)
    }
    var selectedDocType by remember(existingEntry) {
        mutableStateOf(existingEntry?.parsedDocumentType ?: DocumentType.MANUAL_RECORD)
    }
    var amountText by remember(existingEntry) {
        mutableStateOf(
            if (existingEntry != null) {
                if (existingEntry.amount == existingEntry.amount.toLong().toDouble()) {
                    existingEntry.amount.toLong().toString()
                } else {
                    String.format(Locale.US, "%.2f", existingEntry.amount)
                }
            } else {
                ""
            }
        )
    }
    var dateText by remember(existingEntry) {
        mutableStateOf(existingEntry?.entryDate ?: LedgerDateUtils.todayIso())
    }
    var referenceText by remember(existingEntry) {
        mutableStateOf(existingEntry?.referenceLabel.orEmpty())
    }
    var noteText by remember(existingEntry) {
        mutableStateOf(existingEntry?.merchantOrNote.orEmpty())
    }
    var currencyCode by remember(existingEntry, defaultCurrency) {
        mutableStateOf(existingEntry?.currencyCode?.ifBlank { defaultCurrency } ?: defaultCurrency)
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val extended = LedgerTheme.colors
    val sourcesForType = EntrySource.forType(selectedType)

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = if (isEditing) "Edit Ledger Entry" else "Add Manual Entry",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Type Toggle
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EntryType.entries.forEach { t ->
                        val selBg = if (t == EntryType.INCOME) extended.incomeContainer else extended.expenseContainer
                        val selFg = if (t == EntryType.INCOME) extended.income else extended.expense
                        FilterChip(
                            selected = selectedType == t,
                            onClick = {
                                selectedType = t
                                if (selectedSource.entryType != t) {
                                    selectedSource = EntrySource.forType(t).first()
                                }
                            },
                            label = { Text(t.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = selBg,
                                selectedLabelColor = selFg
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("editor_type_${t.name.lowercase()}")
                        )
                    }
                }

                // Source Selection
                Text(
                    text = "Source Category",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sourcesForType.forEach { src ->
                        FilterChip(
                            selected = selectedSource == src,
                            onClick = { selectedSource = src },
                            label = { Text(src.displayName) },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.testTag("editor_source_${src.name.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it
                        errorMessage = null
                    },
                    label = { Text("Amount ($currencyCode)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_amount_input")
                )

                OutlinedTextField(
                    value = dateText,
                    onValueChange = {
                        dateText = it
                        errorMessage = null
                    },
                    label = { Text("Date (YYYY-MM-DD)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_date_input")
                )

                // Document Type Selection
                Text(
                    text = "Document Tracking Type",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DocumentType.entries.forEach { docType ->
                        FilterChip(
                            selected = selectedDocType == docType,
                            onClick = { selectedDocType = docType },
                            label = { Text(docType.shortLabel) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.testTag("editor_doctype_${docType.name.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = referenceText,
                    onValueChange = { referenceText = it.take(120) },
                    label = { Text("Statement / Payout / Receipt # (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_reference_input")
                )

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it.take(300) },
                    label = { Text("Merchant / Courier / Note (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_note_input")
                )

                if (isEditing && existingEntry != null && existingEntry.lastEditedByName.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Column {
                                Text(
                                    text = "Last edited by ${existingEntry.lastEditedByName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (existingEntry.lastEditedByEmail.isNotBlank()) {
                                    Text(
                                        text = existingEntry.lastEditedByEmail,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (isEditing && existingEntry != null) {
                    HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                    if (onDownloadReceipt != null) {
                        OutlinedButton(
                            onClick = {
                                onDownloadReceipt(existingEntry)
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("download_receipt_image_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Download Receipt Image (PNG)")
                        }
                    }
                    if (onDelete != null) {
                        TextButton(
                            onClick = {
                                onDelete(existingEntry)
                                onDismiss()
                            },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.testTag("delete_entry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Delete Entry")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedAmount = amountText.replace(",", "").trim().toDoubleOrNull()
                    if (parsedAmount == null || parsedAmount <= 0.0 || parsedAmount > 1_000_000_000.0) {
                        errorMessage = "Please enter a valid positive amount."
                        return@Button
                    }
                    if (!LedgerDateUtils.isValidIsoDate(dateText.trim())) {
                        errorMessage = "Date must be in YYYY-MM-DD format."
                        return@Button
                    }
                    isSaving = true
                    onSave(
                        existingEntry,
                        dateText.trim(),
                        selectedType,
                        selectedSource,
                        parsedAmount,
                        currencyCode,
                        noteText.trim(),
                        existingEntry?.parsedOrigin ?: EntryOrigin.MANUAL,
                        selectedDocType,
                        referenceText.trim()
                    ) { success, err ->
                        isSaving = false
                        if (success) onDismiss() else errorMessage = err
                    }
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("save_entry_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(if (isEditing) "Update" else "Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun StoreSettingsDialog(
    profile: UserBusinessProfile,
    userEmail: String?,
    onDismiss: () -> Unit,
    onSaveProfile: (String, String, (Boolean, String?) -> Unit) -> Unit,
    onSignOutClick: () -> Unit
) {
    var storeName by remember(profile) { mutableStateOf(profile.businessName) }
    var selectedCurrency by remember(profile) { mutableStateOf(profile.defaultCurrency) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "Store & Account",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!userEmail.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "SIGNED IN WITH GOOGLE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = userEmail,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = storeName,
                    onValueChange = {
                        storeName = it.take(80)
                        errorMessage = null
                    },
                    label = { Text("Store / Business Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("store_name_input")
                )

                Text(
                    text = "Default Currency",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CurrencyCatalog.options.forEach { option ->
                        FilterChip(
                            selected = selectedCurrency == option.code,
                            onClick = { selectedCurrency = option.code },
                            label = { Text("${option.symbol.trim()} ${option.code}") },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.testTag("currency_chip_${option.code.lowercase()}")
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                HorizontalDivider()

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onSignOutClick()
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_sign_out))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = storeName.trim()
                    if (trimmed.isEmpty()) {
                        errorMessage = "Enter a store name."
                        return@Button
                    }
                    isSaving = true
                    onSaveProfile(trimmed, selectedCurrency) { ok, err ->
                        isSaving = false
                        if (ok) onDismiss() else errorMessage = err
                    }
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("save_settings_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Close")
            }
        }
    )
}
