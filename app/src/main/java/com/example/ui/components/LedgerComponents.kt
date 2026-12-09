package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.RequestQuote
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.CurrencyCatalog
import com.example.data.DatePeriodFilter
import com.example.data.DocumentType
import com.example.data.EntryOrigin
import com.example.data.EntrySource
import com.example.data.EntryType
import com.example.data.LedgerEntry
import com.example.ui.theme.LedgerNumericStyles
import com.example.ui.theme.LedgerTheme

fun sourceIcon(source: EntrySource): ImageVector = when (source) {
    EntrySource.ONLINE_SALES -> Icons.Rounded.ShoppingCart
    EntrySource.COURIER_COD -> Icons.Rounded.LocalShipping
    EntrySource.IN_SHOP_SALES -> Icons.Rounded.Storefront
    EntrySource.VENDOR_PAYMENTS -> Icons.Rounded.Inventory2
    EntrySource.META_ADS -> Icons.Rounded.Campaign
    EntrySource.DELIVERY_INTEGRATION -> Icons.Rounded.Hub
    EntrySource.INSTALLATION_CHARGES -> Icons.Rounded.Build
    EntrySource.PARTNER_WITHDRAWALS -> Icons.Rounded.AccountBalanceWallet
}

@Composable
fun PeriodFilterStrip(
    selected: DatePeriodFilter,
    onSelect: (DatePeriodFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DatePeriodFilter.entries.forEach { period ->
            val isSelected = period == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(period) },
                label = {
                    Text(
                        text = period.label,
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                shape = RoundedCornerShape(50),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isSelected,
                    borderColor = LedgerTheme.colors.cardBorder
                ),
                modifier = Modifier.testTag("period_chip_${period.name.lowercase()}")
            )
        }
    }
}

@Composable
fun HeroBalanceVaultCard(
    totalIncome: Double,
    totalExpense: Double,
    currencyCode: String,
    periodLabel: String,
    entryCount: Int,
    onScanClick: () -> Unit,
    onScanPayoutClick: () -> Unit,
    onManualAddClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val netBalance = totalIncome - totalExpense
    val extended = LedgerTheme.colors
    val marginPercent = if (totalIncome > 0.0) ((netBalance / totalIncome) * 100.0).toInt() else 0

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(extended.vaultStart, extended.vaultEnd)
                )
            )
            .drawBehind {
                val strokeColor = Color.White.copy(alpha = 0.06f)
                val step = 42.dp.toPx()
                var x = -size.height
                while (x < size.width + size.height) {
                    drawLine(
                        color = strokeColor,
                        start = Offset(x, 0f),
                        end = Offset(x + size.height * 0.65f, size.height),
                        strokeWidth = 1.dp.toPx()
                    )
                    x += step
                }
                drawCircle(
                    color = extended.vaultAccent.copy(alpha = 0.12f),
                    radius = size.minDimension * 0.55f,
                    center = Offset(size.width * 0.92f, size.height * 0.14f)
                )
            }
            .padding(22.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top label row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NET BALANCE · ${periodLabel.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.vaultSubtext
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = if (totalIncome > 0.0) "$marginPercent% margin" else "$entryCount entries",
                        style = LedgerNumericStyles.captionMono,
                        color = extended.vaultAccent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Primary Hero Balance Figure
            Text(
                text = CurrencyCatalog.formatAmount(
                    amount = netBalance,
                    currencyCode = currencyCode,
                    showSign = netBalance > 0
                ),
                style = LedgerNumericStyles.heroBalance,
                color = extended.vaultText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("hero_net_balance_text")
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Income vs Expense Split Tiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                VaultMetricTile(
                    label = "Total Income",
                    amountText = CurrencyCatalog.formatAmount(totalIncome, currencyCode),
                    icon = Icons.Rounded.ArrowUpward,
                    iconBg = extended.income.copy(alpha = 0.2f),
                    iconTint = extended.income,
                    modifier = Modifier.weight(1f)
                )
                VaultMetricTile(
                    label = "Total Expenses",
                    amountText = CurrencyCatalog.formatAmount(totalExpense, currencyCode),
                    icon = Icons.Rounded.ArrowDownward,
                    iconBg = extended.expense.copy(alpha = 0.2f),
                    iconTint = extended.expense,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Action Buttons inside Hero Vault
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onScanClick,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = extended.vaultAccent,
                            contentColor = extended.onVaultAccent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("scan_screenshots_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DocumentScanner,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Receipt",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = onScanPayoutClick,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, extended.vaultAccent.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = extended.vaultAccent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("scan_payout_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RequestQuote,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Payout",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                }

                OutlinedButton(
                    onClick = onManualAddClick,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = extended.vaultText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("manual_entry_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_manual_entry),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultMetricTile(
    label: String,
    amountText: String,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.09f),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(iconBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTheme.colors.vaultSubtext,
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = amountText,
                style = LedgerNumericStyles.summaryMetric,
                color = LedgerTheme.colors.vaultText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun LedgerEntryRowCard(
    entry: LedgerEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isIncome = entry.parsedType == EntryType.INCOME
    val extended = LedgerTheme.colors
    val accent = if (isIncome) extended.income else extended.expense
    val container = if (isIncome) extended.incomeContainer else extended.expenseContainer

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extended.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("ledger_entry_card_${entry.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(container),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = sourceIcon(entry.parsedSource),
                    contentDescription = entry.parsedSource.displayName,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = entry.parsedSource.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    val docType = entry.parsedDocumentType
                    if (docType == DocumentType.PAYOUT_STATEMENT || entry.parsedOrigin == EntryOrigin.SCREENSHOT) {
                        Spacer(modifier = Modifier.width(6.dp))
                        val isPayout = docType == DocumentType.PAYOUT_STATEMENT
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isPayout) MaterialTheme.colorScheme.primaryContainer else extended.aiBadgeBg
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isPayout) Icons.Rounded.RequestQuote else Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (isPayout) MaterialTheme.colorScheme.primary else extended.aiBadgeFg,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = if (isPayout) "PAYOUT" else "SCAN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isPayout) MaterialTheme.colorScheme.primary else extended.aiBadgeFg
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                val subtitle = buildString {
                    append(entry.entryDate)
                    if (entry.referenceLabel.isNotBlank()) {
                        append(" · #")
                        append(entry.referenceLabel)
                    }
                    if (entry.merchantOrNote.isNotBlank()) {
                        append(" · ")
                        append(entry.merchantOrNote)
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (entry.lastEditedByName.isNotBlank()) {
                    Text(
                        text = "By ${entry.lastEditedByName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            val signedAmount = if (isIncome) entry.amount else -entry.amount
            Text(
                text = CurrencyCatalog.formatAmount(
                    amount = signedAmount,
                    currencyCode = entry.currencyCode,
                    showSign = true
                ),
                style = LedgerNumericStyles.rowAmount,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
fun EmptyLedgerCard(
    onScanClick: () -> Unit,
    onManualAddClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LedgerTheme.colors.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(R.drawable.img_garibaba_onboarding)
                    .crossfade(true)
                    .build(),
                contentDescription = stringResource(R.string.cd_hero_illustration),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
            )
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.empty_ledger_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.empty_ledger_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onScanClick,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("empty_state_scan_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DocumentScanner,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Scan Screenshot")
                    }
                    OutlinedButton(
                        onClick = onManualAddClick,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Entry")
                    }
                }
            }
        }
    }
}
