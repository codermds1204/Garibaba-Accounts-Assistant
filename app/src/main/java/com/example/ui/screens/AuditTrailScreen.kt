package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AuditAction
import com.example.data.AuditLog
import com.example.data.CurrencyCatalog
import com.example.data.DaySession
import com.example.data.DaySessionStatus
import com.example.data.LedgerDateUtils
import com.example.ui.theme.LedgerNumericStyles
import com.example.ui.theme.LedgerTheme
import kotlin.math.abs

private enum class AuditFilter(val label: String) {
    ALL("All Events"),
    REGISTER("Day Register"),
    ATTENDANCE("Team Clock"),
    ENTRIES("Entries & Scans"),
    EXPORTS("Exports")
}

@Composable
fun AuditTrailScreen(
    daySessions: List<DaySession>,
    auditLogs: List<AuditLog>,
    onOpenExport: () -> Unit,
    onOpenInsights: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)

    var selectedFilter by remember { mutableStateOf(AuditFilter.ALL) }

    val filteredLogs = remember(auditLogs, selectedFilter) {
        when (selectedFilter) {
            AuditFilter.ALL -> auditLogs
            AuditFilter.REGISTER -> auditLogs.filter {
                it.parsedAction == AuditAction.DAY_STARTED || it.parsedAction == AuditAction.DAY_CLOSED
            }
            AuditFilter.ATTENDANCE -> auditLogs.filter {
                it.parsedAction == AuditAction.CLOCK_IN || it.parsedAction == AuditAction.CLOCK_OUT
            }
            AuditFilter.ENTRIES -> auditLogs.filter {
                it.parsedAction == AuditAction.ENTRY_ADDED ||
                    it.parsedAction == AuditAction.SCREENSHOT_SCANNED ||
                    it.parsedAction == AuditAction.ENTRY_UPDATED ||
                    it.parsedAction == AuditAction.ENTRY_DELETED
            }
            AuditFilter.EXPORTS -> auditLogs.filter {
                it.parsedAction == AuditAction.DATA_EXPORTED
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "audit_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Audit Trail",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Immutable log of register shifts, scans & edits",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, LedgerTheme.colors.cardBorder)
                    ) {
                        IconButton(
                            onClick = onOpenInsights,
                            modifier = Modifier.testTag("audit_insights_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PieChart,
                                contentDescription = stringResource(R.string.nav_insights),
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
                            onClick = onOpenExport,
                            modifier = Modifier.testTag("audit_export_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileDownload,
                                contentDescription = stringResource(R.string.cd_export),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // Day Register History Strip
        if (daySessions.isNotEmpty()) {
            item(key = "day_sessions_title") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Daily Register History",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${daySessions.size} ${if (daySessions.size == 1) "day" else "days"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            item(key = "day_sessions_row") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(daySessions.take(14), key = { it.sessionDate.ifBlank { it.id } }) { session ->
                        DaySessionHistoryCard(session = session)
                    }
                }
            }
        }

        // Filter Chips
        item(key = "audit_filters") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(AuditFilter.entries, key = { it.name }) { filter ->
                    val isSelected = selectedFilter == filter
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("audit_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        // Immutable Ledger Activity Feed
        if (filteredLogs.isEmpty()) {
            item(key = "audit_empty") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, LedgerTheme.colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No Audit Events Yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Start a day, scan screenshots, edit entries, or export a report to build your verifiable accounting trail.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            item(key = "audit_count_banner") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Showing ${filteredLogs.size} append-only records",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(filteredLogs, key = { it.id.ifBlank { "${it.action}_${it.summary}_${it.relatedDate}" } }) { log ->
                AuditLogRowCard(log = log)
            }
        }
    }
}

@Composable
private fun DaySessionHistoryCard(session: DaySession) {
    val extended = LedgerTheme.colors
    val isClosed = session.parsedStatus == DaySessionStatus.CLOSED
    val statusBg = if (isClosed) extended.incomeContainer else MaterialTheme.colorScheme.primaryContainer
    val statusFg = if (isClosed) extended.income else MaterialTheme.colorScheme.primary
    val isBalanced = abs(session.variance) < 0.01

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extended.cardBorder),
        modifier = Modifier
            .width(216.dp)
            .testTag("day_session_card_${session.sessionDate}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = LedgerDateUtils.formatShortDate(session.sessionDate),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(statusBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = session.parsedStatus.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusFg
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Open",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = CurrencyCatalog.formatAmount(session.openingBalance, session.currencyCode),
                    style = LedgerNumericStyles.compactFigure,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (isClosed) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Actual Close",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = CurrencyCatalog.formatAmount(session.actualClosingBalance, session.currencyCode),
                        style = LedgerNumericStyles.compactFigure,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Variance",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (isBalanced) {
                            "Balanced"
                        } else {
                            CurrencyCatalog.formatAmount(session.variance, session.currencyCode, showSign = session.variance > 0)
                        },
                        style = LedgerNumericStyles.compactFigure,
                        color = if (isBalanced) extended.income else extended.expense
                    )
                }
                if (session.closedByName.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Closed by ${session.closedByName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (session.startedByName.isNotBlank()) {
                        "Opened by ${session.startedByName}"
                    } else {
                        "Register currently active"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AuditLogRowCard(log: AuditLog) {
    val extended = LedgerTheme.colors
    val action = log.parsedAction
    val (icon, tint, container) = auditStyle(action)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extended.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(container),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = action.label,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = tint
                    )
                    Text(
                        text = "· ${LedgerDateUtils.formatTimestamp(log.createdAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = log.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val actorText = buildString {
                    val name = log.actorName.ifBlank { "Store Owner" }
                    append("By ")
                    append(name)
                    if (log.actorEmail.isNotBlank()) {
                        append(" · ")
                        append(log.actorEmail)
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = actorText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (abs(log.amountDelta) >= 0.005) {
                Spacer(modifier = Modifier.width(8.dp))
                val deltaColor = if (log.amountDelta >= 0) extended.income else extended.expense
                Text(
                    text = CurrencyCatalog.formatAmount(
                        amount = log.amountDelta,
                        currencyCode = log.currencyCode,
                        showSign = log.amountDelta > 0
                    ),
                    style = LedgerNumericStyles.compactFigure,
                    color = deltaColor
                )
            }
        }
    }
}

@Composable
private fun auditStyle(action: AuditAction): Triple<ImageVector, Color, Color> {
    val extended = LedgerTheme.colors
    val scheme = MaterialTheme.colorScheme
    return when (action) {
        AuditAction.DAY_STARTED -> Triple(Icons.Rounded.PlayArrow, scheme.primary, scheme.primaryContainer)
        AuditAction.DAY_CLOSED -> Triple(Icons.Rounded.Lock, extended.income, extended.incomeContainer)
        AuditAction.SCREENSHOT_SCANNED -> Triple(Icons.Rounded.AutoAwesome, extended.aiBadgeFg, extended.aiBadgeBg)
        AuditAction.ENTRY_ADDED -> Triple(Icons.Rounded.AddCircleOutline, extended.income, extended.incomeContainer)
        AuditAction.ENTRY_UPDATED -> Triple(Icons.Rounded.Edit, scheme.tertiary, scheme.tertiaryContainer)
        AuditAction.ENTRY_DELETED -> Triple(Icons.Rounded.DeleteOutline, extended.expense, extended.expenseContainer)
        AuditAction.DATA_EXPORTED -> Triple(Icons.Rounded.Download, scheme.secondary, scheme.secondaryContainer)
        AuditAction.SETTINGS_UPDATED -> Triple(Icons.Rounded.Tune, scheme.onSurfaceVariant, scheme.surfaceVariant)
        AuditAction.CLOCK_IN -> Triple(Icons.Rounded.Login, extended.income, extended.incomeContainer)
        AuditAction.CLOCK_OUT -> Triple(Icons.Rounded.Logout, scheme.primary, scheme.primaryContainer)
    }
}
