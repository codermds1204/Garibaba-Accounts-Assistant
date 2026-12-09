package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CurrencyCatalog
import com.example.data.DatePeriodFilter
import com.example.data.DocumentType
import com.example.data.EntrySource
import com.example.data.EntryType
import com.example.data.LedgerDateUtils
import com.example.data.LedgerEntry
import com.example.data.UserBusinessProfile
import com.example.ui.LedgerDataState
import com.example.ui.components.EmptyLedgerCard
import com.example.ui.components.LedgerEntryRowCard
import com.example.ui.components.PeriodFilterStrip
import com.example.ui.theme.LedgerNumericStyles
import com.example.ui.theme.LedgerTheme

@Composable
fun LedgerListScreen(
    dataState: LedgerDataState,
    profile: UserBusinessProfile,
    selectedPeriod: DatePeriodFilter,
    searchQuery: String,
    typeFilter: EntryType?,
    sourceFilter: EntrySource?,
    documentTypeFilter: DocumentType?,
    onSelectPeriod: (DatePeriodFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectType: (EntryType?) -> Unit,
    onSelectSource: (EntrySource?) -> Unit,
    onSelectDocumentType: (DocumentType?) -> Unit,
    onEntryClick: (LedgerEntry) -> Unit,
    onScanClick: () -> Unit,
    onManualAddClick: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)

    val allEntries = (dataState as? LedgerDataState.Success)?.entries.orEmpty()
    val filteredEntries = remember(allEntries, selectedPeriod, searchQuery, typeFilter, sourceFilter, documentTypeFilter) {
        val q = searchQuery.trim().lowercase()
        allEntries.filter { entry ->
            val periodOk = LedgerDateUtils.matchesPeriod(entry.entryDate, selectedPeriod)
            val typeOk = typeFilter == null || entry.parsedType == typeFilter
            val sourceOk = sourceFilter == null || entry.parsedSource == sourceFilter
            val docTypeOk = documentTypeFilter == null || entry.parsedDocumentType == documentTypeFilter
            val queryOk = q.isEmpty() ||
                entry.merchantOrNote.lowercase().contains(q) ||
                entry.referenceLabel.lowercase().contains(q) ||
                entry.parsedSource.displayName.lowercase().contains(q) ||
                entry.entryDate.contains(q)
            periodOk && typeOk && sourceOk && docTypeOk && queryOk
        }
    }

    val groupedByDate = remember(filteredEntries) {
        filteredEntries.groupBy { it.entryDate }
            .toList()
            .sortedByDescending { it.first }
    }

    val filteredIncome = remember(filteredEntries) {
        filteredEntries.filter { it.parsedType == EntryType.INCOME }.sumOf { it.amount }
    }
    val filteredExpense = remember(filteredEntries) {
        filteredEntries.filter { it.parsedType == EntryType.EXPENSE }.sumOf { it.amount }
    }
    val filteredNet = filteredIncome - filteredExpense
    val extended = LedgerTheme.colors

    val availableSources = remember(typeFilter) {
        when (typeFilter) {
            EntryType.INCOME -> EntrySource.incomeSources
            EntryType.EXPENSE -> EntrySource.expenseSources
            null -> EntrySource.entries
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "ledger_title") {
            Column {
                Text(
                    text = "Transaction Ledger",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${filteredEntries.size} matching entries",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Search input
        item(key = "search_bar") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search merchant, courier, ad, or YYYY-MM-DD...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search"
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = extended.cardBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ledger_search_input")
            )
        }

        // Period Filter
        item(key = "ledger_period") {
            PeriodFilterStrip(
                selected = selectedPeriod,
                onSelect = onSelectPeriod
            )
        }

        // Type Filter (All / Income / Expense)
        item(key = "type_filters") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = typeFilter == null,
                    onClick = { onSelectType(null) },
                    label = { Text("All Types") },
                    shape = RoundedCornerShape(12.dp)
                )
                FilterChip(
                    selected = typeFilter == EntryType.INCOME,
                    onClick = { onSelectType(EntryType.INCOME) },
                    label = { Text("Income") },
                    shape = RoundedCornerShape(12.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = extended.incomeContainer,
                        selectedLabelColor = extended.income
                    )
                )
                FilterChip(
                    selected = typeFilter == EntryType.EXPENSE,
                    onClick = { onSelectType(EntryType.EXPENSE) },
                    label = { Text("Expenses") },
                    shape = RoundedCornerShape(12.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = extended.expenseContainer,
                        selectedLabelColor = extended.expense
                    )
                )
            }
        }

        // Document Type Filter (All / Screenshots / Payout Statements / Manual)
        item(key = "doc_type_filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = documentTypeFilter == null,
                    onClick = { onSelectDocumentType(null) },
                    label = { Text("All Docs") },
                    shape = RoundedCornerShape(50)
                )
                DocumentType.entries.forEach { docType ->
                    FilterChip(
                        selected = documentTypeFilter == docType,
                        onClick = {
                            onSelectDocumentType(if (documentTypeFilter == docType) null else docType)
                        },
                        label = { Text(docType.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("doctype_filter_${docType.name.lowercase()}")
                    )
                }
            }
        }

        // Channel Source Filter Strip
        item(key = "source_filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = sourceFilter == null,
                    onClick = { onSelectSource(null) },
                    label = { Text("All Sources") },
                    shape = RoundedCornerShape(50)
                )
                availableSources.forEach { source ->
                    FilterChip(
                        selected = sourceFilter == source,
                        onClick = {
                            onSelectSource(if (sourceFilter == source) null else source)
                        },
                        label = { Text(source.displayName) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("source_filter_${source.name.lowercase()}")
                    )
                }
            }
        }

        // Live Filtered Summary Ribbon
        item(key = "filtered_summary") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extended.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SummaryMiniColumn(
                        label = "INCOME",
                        value = CurrencyCatalog.formatAmount(filteredIncome, profile.defaultCurrency),
                        color = extended.income,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMiniColumn(
                        label = "EXPENSES",
                        value = CurrencyCatalog.formatAmount(filteredExpense, profile.defaultCurrency),
                        color = extended.expense,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMiniColumn(
                        label = "NET",
                        value = CurrencyCatalog.formatAmount(
                            filteredNet,
                            profile.defaultCurrency,
                            showSign = filteredNet > 0
                        ),
                        color = if (filteredNet >= 0) extended.income else extended.expense,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Grouped Entries or Empty State
        if (groupedByDate.isEmpty()) {
            item(key = "ledger_empty") {
                EmptyLedgerCard(
                    onScanClick = onScanClick,
                    onManualAddClick = onManualAddClick
                )
            }
        } else {
            groupedByDate.forEach { (dateIso, dayEntries) ->
                val dayNet = dayEntries.sumOf {
                    if (it.parsedType == EntryType.INCOME) it.amount else -it.amount
                }
                item(key = "date_hdr_$dateIso") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = LedgerDateUtils.formatReadableDate(dateIso),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Day Net ${CurrencyCatalog.formatAmount(dayNet, profile.defaultCurrency, showSign = dayNet > 0)}",
                            style = LedgerNumericStyles.captionMono,
                            color = if (dayNet >= 0) extended.income else extended.expense
                        )
                    }
                }
                items(dayEntries, key = { it.id }) { entry ->
                    LedgerEntryRowCard(
                        entry = entry,
                        onClick = { onEntryClick(entry) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryMiniColumn(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = LedgerNumericStyles.rowAmount,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
