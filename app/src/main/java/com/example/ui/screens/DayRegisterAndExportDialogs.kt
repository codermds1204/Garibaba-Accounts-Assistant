package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.CurrencyCatalog
import com.example.data.DaySession
import com.example.data.LedgerDateUtils
import com.example.data.PartnerConfig
import com.example.ui.theme.LedgerNumericStyles
import com.example.ui.theme.LedgerTheme
import java.util.Locale
import kotlin.math.abs

@Composable
fun StartDayDialog(
    suggestedOpeningBalance: Double,
    currencyCode: String,
    isEditingOpenSession: Boolean,
    existingNote: String,
    onDismiss: () -> Unit,
    onConfirm: (openingBalance: Double, openingNote: String, onDone: (Boolean, String?) -> Unit) -> Unit
) {
    var openingText by remember(suggestedOpeningBalance) {
        mutableStateOf(
            if (suggestedOpeningBalance == 0.0) {
                "0"
            } else if (suggestedOpeningBalance == suggestedOpeningBalance.toLong().toDouble()) {
                suggestedOpeningBalance.toLong().toString()
            } else {
                String.format(Locale.US, "%.2f", suggestedOpeningBalance)
            }
        )
    }
    var noteText by remember(existingNote) { mutableStateOf(existingNote) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val todayLabel = remember { LedgerDateUtils.formatReadableDate(LedgerDateUtils.todayIso()) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        shape = RoundedCornerShape(24.dp),
        icon = {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (isEditingOpenSession) "Update Opening Float" else "Start Day Register",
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
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = todayLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Enter your opening cash / bank float to track today's live drawer balance and end-of-day variance.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = openingText,
                    onValueChange = {
                        openingText = it
                        errorMessage = null
                    },
                    label = { Text("Opening Balance ($currencyCode)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("start_day_opening_input")
                )

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it.take(300) },
                    label = { Text("Opening Note (optional)") },
                    placeholder = { Text("e.g. Cash drawer + bKash float") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("start_day_note_input")
                )

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = openingText.replace(",", "").trim().toDoubleOrNull()
                    if (parsed == null || parsed < 0.0 || parsed > 1_000_000_000.0) {
                        errorMessage = "Enter a valid non-negative opening balance."
                        return@Button
                    }
                    isSaving = true
                    onConfirm(parsed, noteText.trim()) { ok, err ->
                        isSaving = false
                        if (ok) onDismiss() else errorMessage = err
                    }
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("confirm_start_day_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(if (isEditingOpenSession) "Update Float" else "Start Day")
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
fun CloseDayDialog(
    session: DaySession,
    todayIncome: Double,
    todayExpense: Double,
    onDismiss: () -> Unit,
    onConfirm: (actualClosingBalance: Double, closingNote: String, onDone: (Boolean, String?) -> Unit) -> Unit
) {
    val currency = session.currencyCode.ifBlank { "USD" }
    val expectedClosing = session.openingBalance + todayIncome - todayExpense

    var actualText by remember(session.sessionDate, expectedClosing) {
        mutableStateOf(String.format(Locale.US, "%.2f", expectedClosing))
    }
    var closingNote by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val parsedActual = actualText.replace(",", "").trim().toDoubleOrNull()
    val liveVariance = (parsedActual ?: expectedClosing) - expectedClosing
    val isBalanced = abs(liveVariance) < 0.01
    val extended = LedgerTheme.colors

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        shape = RoundedCornerShape(24.dp),
        icon = {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Close & Reconcile Day",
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
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, extended.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReconciliationLine(
                            label = "Opening Float",
                            value = CurrencyCatalog.formatAmount(session.openingBalance, currency),
                            valueColor = MaterialTheme.colorScheme.onSurface
                        )
                        ReconciliationLine(
                            label = "Today's Income",
                            value = CurrencyCatalog.formatAmount(todayIncome, currency, showSign = todayIncome > 0),
                            valueColor = extended.income
                        )
                        ReconciliationLine(
                            label = "Today's Expenses",
                            value = CurrencyCatalog.formatAmount(-todayExpense, currency),
                            valueColor = extended.expense
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        ReconciliationLine(
                            label = "Expected Close",
                            value = CurrencyCatalog.formatAmount(expectedClosing, currency),
                            valueColor = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                OutlinedTextField(
                    value = actualText,
                    onValueChange = {
                        actualText = it
                        errorMessage = null
                    },
                    label = { Text("Actual Counted Balance ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("close_day_actual_input")
                )

                // Live Variance Pill
                val varianceBg = if (isBalanced) extended.incomeContainer else extended.expenseContainer
                val varianceFg = if (isBalanced) extended.income else extended.expense
                val varianceLabel = when {
                    isBalanced -> "Balanced · Exact Match"
                    liveVariance > 0 -> "Over by ${CurrencyCatalog.formatAmount(liveVariance, currency, showSign = true)}"
                    else -> "Short by ${CurrencyCatalog.formatAmount(liveVariance, currency)}"
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = varianceBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "VARIANCE",
                            style = MaterialTheme.typography.labelSmall,
                            color = varianceFg
                        )
                        Text(
                            text = varianceLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = varianceFg
                        )
                    }
                }

                OutlinedTextField(
                    value = closingNote,
                    onValueChange = { closingNote = it.take(300) },
                    label = { Text("Closing Note (optional)") },
                    placeholder = { Text("e.g. Verified cash box & COD settlement") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("close_day_note_input")
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mail,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Closing locks today's register and opens Gmail to send the daily report (PNG + CSV + Attendance) to both partners: ${PartnerConfig.PARTNER_EMAILS.joinToString(" & ")}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val actual = actualText.replace(",", "").trim().toDoubleOrNull()
                    if (actual == null || actual < -1_000_000_000.0 || actual > 1_000_000_000.0) {
                        errorMessage = "Enter a valid counted balance."
                        return@Button
                    }
                    isSaving = true
                    onConfirm(actual, closingNote.trim()) { ok, err ->
                        isSaving = false
                        if (ok) onDismiss() else errorMessage = err
                    }
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("confirm_close_day_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Close & Email Partners")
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
private fun ReconciliationLine(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = LedgerNumericStyles.rowAmount,
            color = valueColor
        )
    }
}

@Composable
fun ExportOptionsDialog(
    periodLabel: String,
    entryCount: Int,
    onEmailPartners: () -> Unit,
    onDownloadReportImage: () -> Unit,
    onExportCsv: () -> Unit,
    onOpenGoogleSheets: () -> Unit,
    onShareReportImage: () -> Unit,
    onCopySummary: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "Download & Export Report",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "$periodLabel · $entryCount ${if (entryCount == 1) "entry" else "entries"} ready to download or share.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                ExportOptionRow(
                    icon = Icons.Rounded.Mail,
                    title = "Email Partners (Gmail)",
                    subtitle = "Send PNG report + CSV + Attendance to both partners",
                    tag = "export_email_partners_option",
                    onClick = {
                        onDismiss()
                        onEmailPartners()
                    }
                )

                ExportOptionRow(
                    icon = Icons.Rounded.Image,
                    title = "Download Report Image (PNG)",
                    subtitle = "Save high-res Garibaba daily balance card to device",
                    tag = "export_report_image_option",
                    onClick = {
                        onDismiss()
                        onDownloadReportImage()
                    }
                )

                ExportOptionRow(
                    icon = Icons.Rounded.TableChart,
                    title = "Download for Google Sheets",
                    subtitle = "Save spreadsheet (.csv) with payouts, refs & editor log",
                    tag = "export_csv_option",
                    onClick = {
                        onDismiss()
                        onExportCsv()
                    }
                )

                ExportOptionRow(
                    icon = Icons.Rounded.Description,
                    title = "Open in Google Sheets / Drive",
                    subtitle = "Send spreadsheet directly to Google Sheets or apps",
                    tag = "export_google_sheets_option",
                    onClick = {
                        onDismiss()
                        onOpenGoogleSheets()
                    }
                )

                ExportOptionRow(
                    icon = Icons.Rounded.Share,
                    title = "Share Report Image",
                    subtitle = "Send branded PNG summary via WhatsApp or email",
                    tag = "export_share_image_option",
                    onClick = {
                        onDismiss()
                        onShareReportImage()
                    }
                )

                ExportOptionRow(
                    icon = Icons.Rounded.ContentCopy,
                    title = "Copy Text Summary",
                    subtitle = "Copy net balance, register status & channel totals",
                    tag = "export_copy_option",
                    onClick = {
                        onDismiss()
                        onCopySummary()
                    }
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun ExportOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    val extended = LedgerTheme.colors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, extended.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
