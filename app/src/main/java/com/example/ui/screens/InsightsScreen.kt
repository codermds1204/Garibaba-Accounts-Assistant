package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CurrencyCatalog
import com.example.data.DatePeriodFilter
import com.example.data.EntrySource
import com.example.data.EntryType
import com.example.data.LedgerDateUtils
import com.example.data.LedgerEntry
import com.example.data.UserBusinessProfile
import com.example.ui.LedgerDataState
import com.example.ui.components.EmptyLedgerCard
import com.example.ui.components.PeriodFilterStrip
import com.example.ui.components.sourceIcon
import com.example.ui.theme.LedgerNumericStyles
import com.example.ui.theme.LedgerTheme
import kotlin.math.max

private data class DailyChartPoint(
    val dateIso: String,
    val label: String,
    val income: Double,
    val expense: Double
)

@Composable
fun InsightsScreen(
    dataState: LedgerDataState,
    profile: UserBusinessProfile,
    selectedPeriod: DatePeriodFilter,
    onSelectPeriod: (DatePeriodFilter) -> Unit,
    onScanClick: () -> Unit,
    onManualAddClick: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)

    val allEntries = (dataState as? LedgerDataState.Success)?.entries.orEmpty()
    val filteredEntries = remember(allEntries, selectedPeriod) {
        allEntries.filter { LedgerDateUtils.matchesPeriod(it.entryDate, selectedPeriod) }
    }
    val totalIncome = remember(filteredEntries) {
        filteredEntries.filter { it.parsedType == EntryType.INCOME }.sumOf { it.amount }
    }
    val totalExpense = remember(filteredEntries) {
        filteredEntries.filter { it.parsedType == EntryType.EXPENSE }.sumOf { it.amount }
    }
    val netBalance = totalIncome - totalExpense
    val marginPct = if (totalIncome > 0.0) (netBalance / totalIncome * 100.0) else 0.0
    val expenseRatioPct = if (totalIncome > 0.0) (totalExpense / totalIncome * 100.0) else 0.0

    val chartPoints = remember(filteredEntries) {
        filteredEntries.groupBy { it.entryDate }
            .toList()
            .sortedBy { it.first }
            .takeLast(7)
            .map { (date, list) ->
                DailyChartPoint(
                    dateIso = date,
                    label = LedgerDateUtils.formatShortDate(date),
                    income = list.filter { it.parsedType == EntryType.INCOME }.sumOf { it.amount },
                    expense = list.filter { it.parsedType == EntryType.EXPENSE }.sumOf { it.amount }
                )
            }
    }

    val incomeBreakdown = remember(filteredEntries) {
        EntrySource.incomeSources.map { src ->
            val items = filteredEntries.filter { it.parsedSource == src }
            Triple(src, items.sumOf { it.amount }, items.size)
        }.sortedByDescending { it.second }
    }

    val expenseBreakdown = remember(filteredEntries) {
        EntrySource.expenseSources.map { src ->
            val items = filteredEntries.filter { it.parsedSource == src }
            Triple(src, items.sumOf { it.amount }, items.size)
        }.sortedByDescending { it.second }
    }

    val extended = LedgerTheme.colors

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "insights_title") {
            Column {
                Text(
                    text = "Balance Insights",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Cashflow breakdown across all 8 e-commerce channels",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item(key = "insights_period") {
            PeriodFilterStrip(
                selected = selectedPeriod,
                onSelect = onSelectPeriod
            )
        }

        if (filteredEntries.isEmpty()) {
            item(key = "insights_empty") {
                EmptyLedgerCard(
                    onScanClick = onScanClick,
                    onManualAddClick = onManualAddClick
                )
            }
        } else {
            // Key Ratios Row
            item(key = "kpi_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RatioCard(
                        title = "Net Margin",
                        value = "${String.format("%.1f", marginPct)}%",
                        valueColor = if (marginPct >= 0) extended.income else extended.expense,
                        modifier = Modifier.weight(1f)
                    )
                    RatioCard(
                        title = "Expense Ratio",
                        value = "${String.format("%.1f", expenseRatioPct)}%",
                        valueColor = extended.expense,
                        modifier = Modifier.weight(1f)
                    )
                    RatioCard(
                        title = "Entries",
                        value = "${filteredEntries.size}",
                        valueColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(0.8f)
                    )
                }
            }

            // Custom Canvas Daily Cashflow Chart
            item(key = "cashflow_chart") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, extended.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Daily Income vs. Expense",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LegendDot(label = "In", color = extended.income)
                                LegendDot(label = "Out", color = extended.expense)
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        DailyCashflowBarChart(
                            points = chartPoints,
                            incomeColor = extended.income,
                            expenseColor = extended.expense,
                            gridColor = extended.cardBorder
                        )
                    }
                }
            }

            // Income Sources Breakdown
            item(key = "income_breakdown") {
                SourceBreakdownCard(
                    title = "Income Channels",
                    total = totalIncome,
                    currencyCode = profile.defaultCurrency,
                    items = incomeBreakdown,
                    barColor = extended.income,
                    iconBg = extended.incomeContainer
                )
            }

            // Expense Sources Breakdown
            item(key = "expense_breakdown") {
                SourceBreakdownCard(
                    title = "Expense Channels",
                    total = totalExpense,
                    currencyCode = profile.defaultCurrency,
                    items = expenseBreakdown,
                    barColor = extended.expense,
                    iconBg = extended.expenseContainer
                )
            }
        }
    }
}

@Composable
private fun RatioCard(
    title: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, LedgerTheme.colors.cardBorder),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = LedgerNumericStyles.summaryMetric,
                color = valueColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DailyCashflowBarChart(
    points: List<DailyChartPoint>,
    incomeColor: Color,
    expenseColor: Color,
    gridColor: Color
) {
    val maxVal = remember(points) {
        max(1.0, points.maxOfOrNull { max(it.income, it.expense) } ?: 1.0)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
        ) {
            val chartHeight = size.height
            val chartWidth = size.width

            // Horizontal subtle guide lines
            for (i in 0..3) {
                val y = chartHeight * (i / 3f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(chartWidth, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            if (points.isEmpty()) return@Canvas
            val groupWidth = chartWidth / points.size
            val barWidth = (groupWidth * 0.28f).coerceIn(6.dp.toPx(), 20.dp.toPx())
            val gap = 4.dp.toPx()
            val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())

            points.forEachIndexed { idx, pt ->
                val centerX = groupWidth * idx + groupWidth / 2f
                val incHeight = ((pt.income / maxVal).toFloat() * (chartHeight - 8.dp.toPx()))
                    .coerceAtLeast(if (pt.income > 0) 4.dp.toPx() else 0f)
                val expHeight = ((pt.expense / maxVal).toFloat() * (chartHeight - 8.dp.toPx()))
                    .coerceAtLeast(if (pt.expense > 0) 4.dp.toPx() else 0f)

                if (incHeight > 0f) {
                    drawRoundRect(
                        color = incomeColor,
                        topLeft = Offset(centerX - barWidth - gap / 2f, chartHeight - incHeight),
                        size = Size(barWidth, incHeight),
                        cornerRadius = corner
                    )
                }
                if (expHeight > 0f) {
                    drawRoundRect(
                        color = expenseColor,
                        topLeft = Offset(centerX + gap / 2f, chartHeight - expHeight),
                        size = Size(barWidth, expHeight),
                        cornerRadius = corner
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            points.forEach { pt ->
                Text(
                    text = pt.label,
                    style = LedgerNumericStyles.captionMono,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SourceBreakdownCard(
    title: String,
    total: Double,
    currencyCode: String,
    items: List<Triple<EntrySource, Double, Int>>,
    barColor: Color,
    iconBg: Color
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, LedgerTheme.colors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = CurrencyCatalog.formatAmount(total, currencyCode),
                    style = LedgerNumericStyles.rowAmount,
                    color = barColor
                )
            }

            items.forEach { (source, sum, count) ->
                val targetFraction = if (total > 0.0) (sum / total).toFloat().coerceIn(0f, 1f) else 0f
                val animatedFraction by animateFloatAsState(
                    targetValue = targetFraction,
                    animationSpec = spring(stiffness = 280f),
                    label = "bar_${source.name}"
                )
                val pct = (targetFraction * 100f).toInt()

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(iconBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = sourceIcon(source),
                                contentDescription = source.displayName,
                                tint = barColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = source.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$count ${if (count == 1) "entry" else "entries"} · $pct%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = CurrencyCatalog.formatAmount(sum, currencyCode),
                            style = LedgerNumericStyles.rowAmount,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        if (animatedFraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedFraction)
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(barColor)
                            )
                        }
                    }
                }
            }
        }
    }
}
