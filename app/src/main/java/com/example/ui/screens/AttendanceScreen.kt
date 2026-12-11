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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AttendanceRecord
import com.example.data.AttendanceStatus
import com.example.data.LedgerDateUtils
import com.example.data.PartnerConfig
import com.example.data.TeamRole
import com.example.ui.theme.LedgerNumericStyles
import com.example.ui.theme.LedgerTheme
import kotlinx.coroutines.delay

private enum class ShiftFilter(val title: String) {
    TODAY("Today"),
    ACTIVE("Active Now"),
    ALL("All Shifts")
}

private val LOCATION_CHIPS = listOf("Main Office", "Shop Counter", "Warehouse", "Dispatch", "Remote")

@Composable
fun AttendanceScreen(
    attendanceRecords: List<AttendanceRecord>,
    currentUserId: String,
    currentUserName: String,
    currentUserEmail: String?,
    onClockIn: (workspaceNote: String, onComplete: (Boolean, String?) -> Unit) -> Unit,
    onClockOut: (record: AttendanceRecord, closingNote: String, onComplete: (Boolean, String?) -> Unit) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)

    var clockMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val isPartner = remember(currentUserEmail) { PartnerConfig.isPartnerEmail(currentUserEmail) }
    val userRole = remember(currentUserEmail) { PartnerConfig.roleForEmail(currentUserEmail) }
    val todayIso = remember { LedgerDateUtils.todayIso() }
    val dateLabel = remember { LedgerDateUtils.formatReadableDate(todayIso) }

    val myActiveShift = remember(attendanceRecords, currentUserId) {
        attendanceRecords.firstOrNull {
            it.userId == currentUserId && it.parsedStatus == AttendanceStatus.CLOCKED_IN
        }
    }
    val activeNow = remember(attendanceRecords) {
        attendanceRecords.filter { it.parsedStatus == AttendanceStatus.CLOCKED_IN }
    }
    val todayShifts = remember(attendanceRecords, todayIso) {
        attendanceRecords.filter { it.workDate == todayIso }
    }

    var arrivalNote by remember { mutableStateOf("Main Office") }
    var departureNote by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var activeFilter by remember { mutableStateOf(ShiftFilter.TODAY) }

    val visibleRecords = remember(attendanceRecords, todayShifts, activeNow, activeFilter) {
        when (activeFilter) {
            ShiftFilter.TODAY -> todayShifts
            ShiftFilter.ACTIVE -> activeNow
            ShiftFilter.ALL -> attendanceRecords
        }
    }

    val extended = LedgerTheme.colors

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "clock_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Workspace Clock",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "$dateLabel · Partner & Staff Shifts",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isPartner) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (isPartner) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else extended.cardBorder
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (isPartner) Icons.Rounded.VerifiedUser else Icons.Rounded.Badge,
                            contentDescription = userRole.label,
                            tint = if (isPartner) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = userRole.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isPartner) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item(key = "clock_hero") {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (myActiveShift != null) extended.income.copy(alpha = 0.55f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("attendance_hero_card")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(extended.vaultStart, extended.vaultEnd)))
                        .padding(20.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = currentUserName.ifBlank { "Team Member" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = LedgerDateUtils.formatLiveClock(clockMillis),
                                    style = LedgerNumericStyles.heroBalance,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (myActiveShift != null) extended.incomeContainer else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (myActiveShift != null) extended.income else MaterialTheme.colorScheme.onSurfaceVariant)
                                    )
                                    Text(
                                        text = if (myActiveShift != null) "ON SHIFT" else "OFF SHIFT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (myActiveShift != null) extended.income else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (myActiveShift == null) {
                            Text(
                                text = "Choose workspace location when you arrive to begin your shift:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(LOCATION_CHIPS) { loc ->
                                    FilterChip(
                                        selected = arrivalNote.equals(loc, ignoreCase = true),
                                        onClick = { arrivalNote = loc },
                                        label = { Text(loc) },
                                        shape = RoundedCornerShape(50),
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = arrivalNote,
                                onValueChange = { arrivalNote = it.take(200) },
                                label = { Text("Workspace / Shift Note") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Place,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("clock_in_note_input")
                            )
                            Button(
                                onClick = {
                                    errMsg = null
                                    busy = true
                                    onClockIn(arrivalNote) { ok, err ->
                                        busy = false
                                        if (!ok) errMsg = err
                                    }
                                },
                                enabled = !busy,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("clock_in_button")
                            ) {
                                if (busy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Login,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${stringResource(R.string.action_clock_in)} — Start Shift",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        } else {
                            val startMs = myActiveShift.clockInAt?.toDate()?.time ?: clockMillis
                            val elapsed = LedgerDateUtils.formatElapsedSeconds((clockMillis - startMs).coerceAtLeast(0L))

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, extended.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "ELAPSED SHIFT",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = elapsed,
                                            style = LedgerNumericStyles.rowAmount,
                                            color = extended.income
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "STARTED AT",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${LedgerDateUtils.formatClockTime(myActiveShift.clockInAt)} · ${myActiveShift.workspaceNote.ifBlank { "Workspace" }}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = departureNote,
                                onValueChange = { departureNote = it.take(120) },
                                label = { Text("Clock-Out Note (optional)") },
                                placeholder = { Text("e.g. Dispatched evening parcels") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("clock_out_note_input")
                            )

                            Button(
                                onClick = {
                                    errMsg = null
                                    busy = true
                                    onClockOut(myActiveShift, departureNote) { ok, err ->
                                        busy = false
                                        if (ok) departureNote = "" else errMsg = err
                                    }
                                },
                                enabled = !busy,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = extended.expense,
                                    contentColor = MaterialTheme.colorScheme.background
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("clock_out_button")
                            ) {
                                if (busy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = MaterialTheme.colorScheme.background,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Logout,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${stringResource(R.string.action_clock_out)} — End Shift",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        if (!errMsg.isNullOrBlank()) {
                            Text(
                                text = errMsg!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        item(key = "team_counts") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShiftSummaryTile(
                    icon = Icons.Rounded.People,
                    label = "On Shift Now",
                    value = "${activeNow.size}",
                    accent = extended.income,
                    modifier = Modifier.weight(1f)
                )
                ShiftSummaryTile(
                    icon = Icons.Rounded.CheckCircle,
                    label = "Today's Shifts",
                    value = "${todayShifts.size}",
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "shift_filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ShiftFilter.entries, key = { it.name }) { filter ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { activeFilter = filter },
                        label = { Text(filter.title) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("attendance_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        if (visibleRecords.isEmpty()) {
            item(key = "shift_empty") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, extended.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccessTime,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No Attendance Shifts Yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Partners and staff clock in here upon reaching the workspace and clock out at shift end.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(visibleRecords, key = { it.id.ifBlank { "${it.userId}_${it.workDate}_${it.clockInAt?.seconds}" } }) { rec ->
                ShiftRecordCard(
                    record = rec,
                    nowMillis = clockMillis,
                    showPartnerClockOut = isPartner &&
                        rec.parsedStatus == AttendanceStatus.CLOCKED_IN &&
                        rec.userId != currentUserId,
                    onPartnerClockOut = { onClockOut(rec, "Partner closed shift") { _, _ -> } }
                )
            }
        }
    }
}

@Composable
private fun ShiftSummaryTile(
    icon: ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, LedgerTheme.colors.cardBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = LedgerNumericStyles.rowAmount,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun ShiftRecordCard(
    record: AttendanceRecord,
    nowMillis: Long,
    showPartnerClockOut: Boolean,
    onPartnerClockOut: () -> Unit
) {
    val extended = LedgerTheme.colors
    val active = record.parsedStatus == AttendanceStatus.CLOCKED_IN
    val partnerRow = record.parsedRole == TeamRole.PARTNER
    val durationLabel = if (active) {
        val startMs = record.clockInAt?.toDate()?.time ?: nowMillis
        val mins = ((nowMillis - startMs) / 60_000L).coerceAtLeast(0L)
        "Active · ${LedgerDateUtils.formatDurationMinutes(mins)}"
    } else {
        LedgerDateUtils.formatDurationMinutes(record.durationMinutes)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (active) extended.income.copy(alpha = 0.45f) else extended.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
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
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (active) extended.income else MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = record.memberName.ifBlank { "Team Member" },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (partnerRow) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = record.parsedRole.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (partnerRow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "${LedgerDateUtils.formatShortDate(record.workDate)} · ${record.workspaceNote.ifBlank { "Workspace" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = durationLabel,
                    style = LedgerNumericStyles.compactFigure,
                    color = if (active) extended.income else MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = buildString {
                        append("In: ${LedgerDateUtils.formatClockTime(record.clockInAt)}")
                        if (!active) append("  ·  Out: ${LedgerDateUtils.formatClockTime(record.clockOutAt)}")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (showPartnerClockOut) {
                    OutlinedButton(
                        onClick = onPartnerClockOut,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, extended.expense.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("partner_clock_out_${record.id}")
                    ) {
                        Text(
                            text = "Clock Out Staff",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.expense
                        )
                    }
                }
            }
        }
    }
}
