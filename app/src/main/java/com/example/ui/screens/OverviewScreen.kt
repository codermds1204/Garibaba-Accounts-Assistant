package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CurrencyCatalog
import com.example.data.DatePeriodFilter
import com.example.data.DaySession
import com.example.data.DaySessionStatus
import com.example.data.EntrySource
import com.example.data.EntryType
import com.example.data.LedgerDateUtils
import com.example.data.LedgerEntry
import com.example.data.PartnerConfig
import com.example.data.UserBusinessProfile
import kotlinx.coroutines.delay
import com.example.ui.LedgerDataState
import com.example.ui.components.EmptyLedgerCard
import com.example.ui.components.HeroBalanceVaultCard
import com.example.ui.components.LedgerEntryRowCard
import com.example.ui.components.PeriodFilterStrip
import com.example.ui.components.sourceIcon
import com.example.ui.theme.LedgerNumericStyles
import com.example.ui.theme.LedgerTheme
import kotlin.math.abs

@Composable
fun OverviewScreen(
    dataState: LedgerDataState,
    profile: UserBusinessProfile,
    todaySession: DaySession?,
    todayIncome: Double,
    todayExpense: Double,
    isPartner: Boolean,
    selectedPeriod: DatePeriodFilter,
    onSelectPeriod: (DatePeriodFilter) -> Unit,
    onStartDayClick: () -> Unit,
    onCloseDayClick: () -> Unit,
    onEmailPartnersClick: () -> Unit,
    onShareScreenToAi: () -> Unit,
    onOpenInsights: () -> Unit,
    onOpenExport: () -> Unit,
    onScanClick: () -> Unit,
    onScanPayoutClick: () -> Unit,
    onManualAddClick: () -> Unit,
    onEntryClick: (LedgerEntry) -> Unit,
    onChannelClick: (EntrySource) -> Unit,
    onViewAllClick: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val entries = (dataState as? LedgerDataState.Success)?.entries.orEmpty()
    val filteredEntries = remember(entries, selectedPeriod) {
        entries.filter { LedgerDateUtils.matchesPeriod(it.entryDate, selectedPeriod) }
    }
    val totalIncome = remember(filteredEntries) {
        filteredEntries.filter { it.parsedType == EntryType.INCOME }.sumOf { it.amount }
    }
    val totalExpense = remember(filteredEntries) {
        filteredEntries.filter { it.parsedType == EntryType.EXPENSE }.sumOf { it.amount }
    }
    val totalsBySource = remember(filteredEntries) {
        EntrySource.entries.associateWith { src ->
            filteredEntries.filter { it.parsedSource == src }.sumOf { it.amount }
        }
    }
    val recentEntries = remember(filteredEntries) { filteredEntries.take(6) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Store Top Header
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.businessName.ifBlank { "Garibaba Finance" },
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Daily E-Commerce Accounting",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, LedgerTheme.colors.cardBorder)
                    ) {
                        IconButton(
                            onClick = onShareScreenToAi,
                            modifier = Modifier.testTag("overview_share_screen_ai")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ScreenShare,
                                contentDescription = stringResource(R.string.cd_share_screen_ai),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, LedgerTheme.colors.cardBorder)
                    ) {
                        IconButton(
                            onClick = onOpenInsights,
                            modifier = Modifier.testTag("overview_insights_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PieChart,
                                contentDescription = stringResource(R.string.nav_insights),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, LedgerTheme.colors.cardBorder)
                    ) {
                        IconButton(
                            onClick = onOpenExport,
                            modifier = Modifier.testTag("export_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileDownload,
                                contentDescription = stringResource(R.string.cd_export),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, LedgerTheme.colors.cardBorder)
                    ) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Period Filter Chips
        item(key = "period_strip") {
            PeriodFilterStrip(
                selected = selectedPeriod,
                onSelect = onSelectPeriod
            )
        }

        // Hero Net Balance Vault
        item(key = "hero_vault") {
            HeroBalanceVaultCard(
                totalIncome = totalIncome,
                totalExpense = totalExpense,
                currencyCode = profile.defaultCurrency,
                periodLabel = selectedPeriod.label,
                entryCount = filteredEntries.size,
                onScanClick = onScanClick,
                onScanPayoutClick = onScanPayoutClick,
                onManualAddClick = onManualAddClick
            )
        }

        // Daily Cash Register (Start Day / Partner Close Day before 12 AM)
        item(key = "daily_register") {
            DailyCashRegisterCard(
                todaySession = todaySession,
                todayIncome = todayIncome,
                todayExpense = todayExpense,
                currencyCode = profile.defaultCurrency,
                isPartner = isPartner,
                onStartDayClick = onStartDayClick,
                onCloseDayClick = onCloseDayClick,
                onEmailPartnersClick = onEmailPartnersClick,
                onExportClick = onOpenExport
            )
        }

        // Loading or Error State Banner
        when (dataState) {
            is LedgerDataState.Loading -> {
                item(key = "loading_state") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
            is LedgerDataState.Error -> {
                item(key = "error_state") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = dataState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
            is LedgerDataState.Success -> {
                // Channel Pulse Strip (Income & Expense Channels)
                item(key = "channels_header") {
                    Text(
                        text = "Channels at a Glance",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                item(key = "channels_row") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(EntrySource.entries, key = { it.name }) { source ->
                            ChannelPulseCard(
                                source = source,
                                amount = totalsBySource[source] ?: 0.0,
                                currencyCode = profile.defaultCurrency,
                                onClick = { onChannelClick(source) }
                            )
                        }
                    }
                }

                // Recent Activity or Empty State
                if (filteredEntries.isEmpty()) {
                    item(key = "empty_state") {
                        EmptyLedgerCard(
                            onScanClick = onScanClick,
                            onManualAddClick = onManualAddClick
                        )
                    }
                } else {
                    item(key = "recent_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recent Activity",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            TextButton(
                                onClick = onViewAllClick,
                                modifier = Modifier.testTag("view_all_ledger_button")
                            ) {
                                Text("View All (${filteredEntries.size})")
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    items(recentEntries, key = { it.id }) { entry ->
                        LedgerEntryRowCard(
                            entry = entry,
                            onClick = { onEntryClick(entry) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelPulseCard(
    source: EntrySource,
    amount: Double,
    currencyCode: String,
    onClick: () -> Unit
) {
    val isIncome = source.entryType == EntryType.INCOME
    val extended = LedgerTheme.colors
    val tint = if (isIncome) extended.income else extended.expense
    val container = if (isIncome) extended.incomeContainer else extended.expenseContainer

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extended.cardBorder),
        modifier = Modifier
            .width(148.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("channel_card_${source.name.lowercase()}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(container),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = sourceIcon(source),
                        contentDescription = source.displayName,
                        tint = tint,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = if (isIncome) "IN" else "OUT",
                    style = MaterialTheme.typography.labelSmall,
                    color = tint
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = source.shortName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = CurrencyCatalog.formatAmount(amount, currencyCode),
                style = LedgerNumericStyles.rowAmount,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DailyCashRegisterCard(
    todaySession: DaySession?,
    todayIncome: Double,
    todayExpense: Double,
    currencyCode: String,
    isPartner: Boolean,
    onStartDayClick: () -> Unit,
    onCloseDayClick: () -> Unit,
    onEmailPartnersClick: () -> Unit,
    onExportClick: () -> Unit
) {
    val extended = LedgerTheme.colors
    val todayLabel = remember { LedgerDateUtils.formatShortDate(LedgerDateUtils.todayIso()) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(30_000L)
        }
    }
    val midnightCountdown = remember(nowMs) { LedgerDateUtils.timeUntilMidnightLabel(nowMs) }
    val urgentMidnight = remember(nowMs) { LedgerDateUtils.isNearMidnight(nowMs) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extended.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("daily_register_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            when {
                todaySession == null -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "DAILY REGISTER · $todayLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Shift Not Started",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Set your opening cash float before closing the day.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Button(
                            onClick = onStartDayClick,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("start_day_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_start_day))
                        }
                    }
                }

                todaySession.parsedStatus == DaySessionStatus.OPEN -> {
                    val liveDrawer = todaySession.openingBalance + todayIncome - todayExpense
                    val sessionCurrency = todaySession.currencyCode.ifBlank { currencyCode }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "DAY OPEN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = if (todaySession.startedByName.isNotBlank()) {
                                    "$todayLabel · ${todaySession.startedByName}"
                                } else {
                                    todayLabel
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = onStartDayClick,
                            modifier = Modifier.testTag("edit_opening_float_button")
                        ) {
                            Text("Edit Float")
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RegisterMetricTile(
                            label = "Opening Float",
                            value = CurrencyCatalog.formatAmount(todaySession.openingBalance, sessionCurrency),
                            valueColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        RegisterMetricTile(
                            label = "Expected Drawer",
                            value = CurrencyCatalog.formatAmount(liveDrawer, sessionCurrency),
                            valueColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Pre-12:00 AM Partner Close Reminder Strip
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (urgentMidnight) extended.expenseContainer else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccessTime,
                                contentDescription = null,
                                tint = if (urgentMidnight) extended.expense else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Partner close required before 12:00 AM · $midnightCountdown",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (urgentMidnight) extended.expense else MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (isPartner) {
                        Button(
                            onClick = onCloseDayClick,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("close_day_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.action_close_day))
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("partner_close_restricted_notice")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Only partners (${PartnerConfig.PARTNER_EMAILS.joinToString(" or ")}) can close the day and send the Gmail report.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                else -> {
                    val sessionCurrency = todaySession.currencyCode.ifBlank { currencyCode }
                    val isBalanced = abs(todaySession.variance) < 0.01

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(extended.incomeContainer)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "DAY CLOSED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.income
                                )
                            }
                            Text(
                                text = if (todaySession.closedByName.isNotBlank()) {
                                    "Closed by ${todaySession.closedByName}"
                                } else {
                                    "Reconciled · $todayLabel"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onEmailPartnersClick,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("closed_day_email_partners_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mail,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Email Partners", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onExportClick,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, extended.cardBorder),
                            modifier = Modifier
                                .height(44.dp)
                                .testTag("closed_day_export_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileDownload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_export))
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RegisterMetricTile(
                            label = "Opening",
                            value = CurrencyCatalog.formatAmount(todaySession.openingBalance, sessionCurrency),
                            valueColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        RegisterMetricTile(
                            label = "Actual Close",
                            value = CurrencyCatalog.formatAmount(todaySession.actualClosingBalance, sessionCurrency),
                            valueColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        RegisterMetricTile(
                            label = "Variance",
                            value = if (isBalanced) {
                                "Exact"
                            } else {
                                CurrencyCatalog.formatAmount(
                                    todaySession.variance,
                                    sessionCurrency,
                                    showSign = todaySession.variance > 0
                                )
                            },
                            valueColor = if (isBalanced) extended.income else extended.expense,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RegisterMetricTile(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = LedgerNumericStyles.compactFigure,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
