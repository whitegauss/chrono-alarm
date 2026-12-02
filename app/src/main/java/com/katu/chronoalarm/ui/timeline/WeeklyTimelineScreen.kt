package com.katu.chronoalarm.ui.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.ui.res.painterResource
import com.katu.chronoalarm.R
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.katu.chronoalarm.data.AlarmEntity
import com.katu.chronoalarm.data.AlarmRepository
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

private val HOUR_HEIGHT_DP = 64.dp
private val TIME_AXIS_WIDTH_DP = 46.dp
private val DAY_LABELS_JP = listOf("月", "火", "水", "木", "金", "土", "日")

private enum class CalendarViewMode(val label: String) {
    DAY("日"),
    WEEK("週"),
    MONTH("月")
}

private sealed interface EditorTarget {
    data class Create(val date: LocalDate, val hour: Int, val minute: Int) : EditorTarget
    data class Edit(val alarm: AlarmEntity) : EditorTarget
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeeklyTimelineScreen(
    repository: AlarmRepository,
    modifier: Modifier = Modifier
) {
    val today = remember { LocalDate.now() }
    var viewMode by remember { mutableStateOf(CalendarViewMode.WEEK) }
    var selectedDate by remember { mutableStateOf(today) }

    // Compute visible date range for the current view mode
    val visibleRange: Pair<LocalDate, LocalDate> = remember(viewMode, selectedDate) {
        when (viewMode) {
            CalendarViewMode.DAY -> selectedDate to selectedDate
            CalendarViewMode.WEEK -> {
                val start = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                start to start.plusDays(6)
            }
            CalendarViewMode.MONTH -> {
                val ym = YearMonth.from(selectedDate)
                val firstOfMonth = ym.atDay(1)
                val gridStart = firstOfMonth.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val lastOfMonth = ym.atEndOfMonth()
                val gridEnd = lastOfMonth.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                gridStart to gridEnd
            }
        }
    }

    val alarms by remember(visibleRange) {
        repository.observeAlarmsInRange(visibleRange.first, visibleRange.second)
    }.collectAsState(initial = emptyList())

    var editorTarget by remember { mutableStateOf<EditorTarget?>(null) }
    val scope = rememberCoroutineScope()

    val headerTitle = remember(viewMode, selectedDate) {
        when (viewMode) {
            CalendarViewMode.DAY -> selectedDate.format(DateTimeFormatter.ofPattern("yyyy年M月d日 (E)"))
            CalendarViewMode.WEEK -> selectedDate.format(DateTimeFormatter.ofPattern("yyyy年M月"))
            CalendarViewMode.MONTH -> selectedDate.format(DateTimeFormatter.ofPattern("yyyy年M月"))
        }
    }

    Scaffold(
        modifier = modifier,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editorTarget = EditorTarget.Create(selectedDate, 7, 0) },
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Default.Add, contentDescription = "アラーム追加")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top bar: title + today + prev/next
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = headerTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { selectedDate = today }) {
                        Text("今日")
                    }
                    IconButton(
                        onClick = {
                            selectedDate = when (viewMode) {
                                CalendarViewMode.DAY -> selectedDate.minusDays(1)
                                CalendarViewMode.WEEK -> selectedDate.minusWeeks(1)
                                CalendarViewMode.MONTH -> selectedDate.minusMonths(1)
                            }
                        }
                    ) {
                        Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = "前へ")
                    }
                    IconButton(
                        onClick = {
                            selectedDate = when (viewMode) {
                                CalendarViewMode.DAY -> selectedDate.plusDays(1)
                                CalendarViewMode.WEEK -> selectedDate.plusWeeks(1)
                                CalendarViewMode.MONTH -> selectedDate.plusMonths(1)
                            }
                        }
                    ) {
                        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = "次へ")
                    }
                }
            }

            // Day / Week / Month switcher
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    CalendarViewMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = CalendarViewMode.entries.size
                            ),
                            onClick = { viewMode = mode },
                            selected = viewMode == mode
                        ) {
                            Text(mode.label, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            when (viewMode) {
                CalendarViewMode.DAY -> {
                    TimelineGridView(
                        days = listOf(selectedDate),
                        today = today,
                        alarms = alarms,
                        showDayHeader = false,
                        onDayHeaderClick = {},
                        onEmptySlotTap = { date, h, m ->
                            editorTarget = EditorTarget.Create(date, h, m)
                        },
                        onAlarmTap = { alarm -> editorTarget = EditorTarget.Edit(alarm) },
                        onAlarmDragged = { alarm, newHour, newMinute ->
                            scope.launch {
                                repository.updateAlarm(
                                    id = alarm.id,
                                    hour = newHour,
                                    minute = newMinute
                                )
                            }
                        }
                    )
                }

                CalendarViewMode.WEEK -> {
                    val weekStart = visibleRange.first
                    val weekDays = remember(weekStart) { (0..6).map { weekStart.plusDays(it.toLong()) } }
                    TimelineGridView(
                        days = weekDays,
                        today = today,
                        alarms = alarms,
                        showDayHeader = true,
                        onDayHeaderClick = { clickedDate ->
                            selectedDate = clickedDate
                            viewMode = CalendarViewMode.DAY
                        },
                        onEmptySlotTap = { date, h, m ->
                            editorTarget = EditorTarget.Create(date, h, m)
                        },
                        onAlarmTap = { alarm -> editorTarget = EditorTarget.Edit(alarm) },
                        onAlarmDragged = { alarm, newHour, newMinute ->
                            scope.launch {
                                repository.updateAlarm(
                                    id = alarm.id,
                                    hour = newHour,
                                    minute = newMinute
                                )
                            }
                        }
                    )
                }

                CalendarViewMode.MONTH -> {
                    MonthCalendarView(
                        selectedDate = selectedDate,
                        today = today,
                        gridStart = visibleRange.first,
                        gridEnd = visibleRange.second,
                        alarms = alarms,
                        onSelectDate = { selectedDate = it },
                        onOpenDayView = { date ->
                            selectedDate = date
                            viewMode = CalendarViewMode.DAY
                        },
                        onAddAlarmForDate = { date ->
                            editorTarget = EditorTarget.Create(date, 7, 0)
                        },
                        onEditAlarm = { alarm ->
                            editorTarget = EditorTarget.Edit(alarm)
                        },
                        onToggleAlarm = { alarm, enabled ->
                            scope.launch {
                                repository.updateAlarm(id = alarm.id, enabled = enabled)
                            }
                        }
                    )
                }
            }
        }
    }

    // Bottom sheet for create / edit alarm
    editorTarget?.let { target ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { editorTarget = null },
            sheetState = sheetState
        ) {
            AlarmEditorSheetContent(
                target = target,
                onDismiss = { editorTarget = null },
                onSave = { date, hour, minute, label, enabled, snooze ->
                    scope.launch {
                        when (target) {
                            is EditorTarget.Create -> repository.createAlarm(
                                date = date,
                                hour = hour,
                                minute = minute,
                                label = label,
                                enabled = enabled,
                                snoozeMinutes = snooze,
                                source = AlarmEntity.SOURCE_USER
                            )
                            is EditorTarget.Edit -> repository.updateAlarm(
                                id = target.alarm.id,
                                date = date,
                                hour = hour,
                                minute = minute,
                                label = label,
                                enabled = enabled,
                                snoozeMinutes = snooze
                            )
                        }
                        editorTarget = null
                    }
                },
                onDelete = { id ->
                    scope.launch {
                        repository.deleteAlarm(id)
                        editorTarget = null
                    }
                }
            )
        }
    }
}

@Composable
private fun TimelineGridView(
    days: List<LocalDate>,
    today: LocalDate,
    alarms: List<AlarmEntity>,
    showDayHeader: Boolean,
    onDayHeaderClick: (LocalDate) -> Unit,
    onEmptySlotTap: (LocalDate, Int, Int) -> Unit,
    onAlarmTap: (AlarmEntity) -> Unit,
    onAlarmDragged: (AlarmEntity, Int, Int) -> Unit
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current

    // Initial scroll to 05:00 so morning wake-up hours are immediately visible
    LaunchedEffect(Unit) {
        val targetPx = with(density) { (HOUR_HEIGHT_DP * 5).roundToPx() }
        scrollState.scrollTo(targetPx)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (showDayHeader) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
            ) {
                Spacer(modifier = Modifier.width(TIME_AXIS_WIDTH_DP))
                days.forEachIndexed { idx, date ->
                    val isToday = date == today
                    val countForDay = alarms.count { it.localDate == date && it.enabled }
                    val dayColor = when (idx) {
                        5 -> Color(0xFF3B82F6)
                        6 -> Color(0xFFEF4444)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onDayHeaderClick(date) }
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = DAY_LABELS_JP[idx % 7],
                            fontSize = 11.sp,
                            color = dayColor,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isToday) MaterialTheme.colorScheme.primary
                                    else Color.Transparent
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = date.dayOfMonth.toString(),
                                fontSize = 13.sp,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                color = if (isToday) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (countForDay > 0) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondary)
                            )
                        } else {
                            Spacer(modifier = Modifier.height(7.dp))
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        val hourHeightPx = with(density) { HOUR_HEIGHT_DP.toPx() }
        val totalGridHeight = HOUR_HEIGHT_DP * 24
        val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        val nowLineColor = Color(0xFFEF4444)
        val isSingleDay = days.size == 1

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(totalGridHeight)
            ) {
                // Left time axis
                Column(modifier = Modifier.width(TIME_AXIS_WIDTH_DP)) {
                    for (h in 0..23) {
                        Box(
                            modifier = Modifier
                                .height(HOUR_HEIGHT_DP)
                                .fillMaxWidth()
                                .padding(end = 6.dp),
                            contentAlignment = Alignment.TopEnd
                        ) {
                            Text(
                                text = String.format("%02d:00", h),
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Day columns
                days.forEach { date ->
                    val dayAlarms = alarms.filter { it.localDate == date }
                    val isToday = date == today

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(
                                if (isToday && !isSingleDay) MaterialTheme.colorScheme.primary.copy(alpha = 0.04f)
                                else Color.Transparent
                            )
                            .pointerInput(date) {
                                detectTapGestures { offset ->
                                    val totalMinutes = ((offset.y / hourHeightPx) * 60f)
                                        .roundToInt()
                                        .coerceIn(0, 23 * 60 + 45)
                                    val snapped = (totalMinutes / 30) * 30
                                    onEmptySlotTap(date, snapped / 60, snapped % 60)
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawLine(
                                color = gridLineColor,
                                start = Offset(0f, 0f),
                                end = Offset(0f, size.height),
                                strokeWidth = 1f
                            )
                            for (h in 0..23) {
                                val y = h * hourHeightPx
                                drawLine(
                                    color = gridLineColor,
                                    start = Offset(0f, y),
                                    end = Offset(size.width, y),
                                    strokeWidth = 1f
                                )
                            }
                            if (isToday) {
                                val now = LocalTime.now()
                                val nowY = (now.hour + now.minute / 60f) * hourHeightPx
                                drawLine(
                                    color = nowLineColor,
                                    start = Offset(0f, nowY),
                                    end = Offset(size.width, nowY),
                                    strokeWidth = 3f
                                )
                            }
                        }

                        dayAlarms.forEach { alarm ->
                            DraggableAlarmPill(
                                alarm = alarm,
                                hourHeightPx = hourHeightPx,
                                wideMode = isSingleDay,
                                onTap = { onAlarmTap(alarm) },
                                onTimeDragged = { newH, newM -> onAlarmDragged(alarm, newH, newM) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthCalendarView(
    selectedDate: LocalDate,
    today: LocalDate,
    gridStart: LocalDate,
    gridEnd: LocalDate,
    alarms: List<AlarmEntity>,
    onSelectDate: (LocalDate) -> Unit,
    onOpenDayView: (LocalDate) -> Unit,
    onAddAlarmForDate: (LocalDate) -> Unit,
    onEditAlarm: (AlarmEntity) -> Unit,
    onToggleAlarm: (AlarmEntity, Boolean) -> Unit
) {
    val currentMonth = YearMonth.from(selectedDate)
    val allDates = remember(gridStart, gridEnd) {
        buildList {
            var cursor = gridStart
            while (!cursor.isAfter(gridEnd)) {
                add(cursor)
                cursor = cursor.plusDays(1)
            }
        }
    }
    val weeks = remember(allDates) { allDates.chunked(7) }
    val selectedDayAlarms = remember(alarms, selectedDate) {
        alarms.filter { it.localDate == selectedDate }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Weekday header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            DAY_LABELS_JP.forEachIndexed { idx, label ->
                val color = when (idx) {
                    5 -> Color(0xFF3B82F6)
                    6 -> Color(0xFFEF4444)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = color
                )
            }
        }

        HorizontalDivider()

        // Month grid
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            weeks.forEach { week ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    week.forEach { date ->
                        val isInMonth = YearMonth.from(date) == currentMonth
                        val isSelected = date == selectedDate
                        val isToday = date == today
                        val dayAlarms = alarms.filter { it.localDate == date }

                        val cellBg = when {
                            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            isToday -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
                            else -> Color.Transparent
                        }
                        val borderColor = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(cellBg)
                                .border(
                                    width = if (isSelected) 1.5.dp else 0.5.dp,
                                    color = borderColor,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { onSelectDate(date) }
                                .padding(3.dp)
                                .alpha(if (isInMonth) 1f else 0.4f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = date.dayOfMonth.toString(),
                                fontSize = 12.sp,
                                fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            dayAlarms.take(2).forEach { alarm ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 1.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            when {
                                                !alarm.enabled -> MaterialTheme.colorScheme.surfaceVariant
                                                alarm.isAiCreated -> MaterialTheme.colorScheme.secondaryContainer
                                                else -> MaterialTheme.colorScheme.primary
                                            }
                                        )
                                        .padding(horizontal = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = alarm.formattedTime,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = when {
                                            !alarm.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                                            alarm.isAiCreated -> MaterialTheme.colorScheme.onSecondaryContainer
                                            else -> MaterialTheme.colorScheme.onPrimary
                                        },
                                        maxLines = 1
                                    )
                                }
                            }
                            if (dayAlarms.size > 2) {
                                Text(
                                    text = "+${dayAlarms.size - 2}",
                                    fontSize = 8.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(top = 4.dp))

        // Selected day details panel
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = selectedDate.format(DateTimeFormatter.ofPattern("M月d日 (E)")) +
                    " (${selectedDayAlarms.size}件)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onOpenDayView(selectedDate) }) {
                    Text("タイムラインで開く")
                }
                TextButton(onClick = { onAddAlarmForDate(selectedDate) }) {
                    Text("+ 追加")
                }
            }
        }

        if (selectedDayAlarms.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "この日のアラームはありません",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(selectedDayAlarms, key = { it.id }) { alarm ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onEditAlarm(alarm) },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = alarm.formattedTime,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (alarm.isAiCreated) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            painter = painterResource(R.drawable.ic_sparkle),
                                            contentDescription = "AI設定",
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                if (alarm.label.isNotBlank()) {
                                    Text(
                                        text = alarm.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = alarm.enabled,
                                onCheckedChange = { onToggleAlarm(alarm, it) }
                            )
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(72.dp)) }
            }
        }
    }
}

@Composable
private fun DraggableAlarmPill(
    alarm: AlarmEntity,
    hourHeightPx: Float,
    wideMode: Boolean,
    onTap: () -> Unit,
    onTimeDragged: (hour: Int, minute: Int) -> Unit
) {
    val baseMinutes = alarm.hour * 60 + alarm.minute
    var dragDeltaPx by remember(alarm.id, alarm.hour, alarm.minute) { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    val previewMinutes = (baseMinutes + ((dragDeltaPx / hourHeightPx) * 60f).roundToInt())
        .coerceIn(0, 23 * 60 + 55)
    val snappedMinutes = if (isDragging) ((previewMinutes + 7) / 15) * 15 else baseMinutes
    val clampedSnapped = snappedMinutes.coerceIn(0, 23 * 60 + 45)
    val displayHour = clampedSnapped / 60
    val displayMinute = clampedSnapped % 60
    val yPx = ((clampedSnapped / 60f) * hourHeightPx).roundToInt()

    val containerColor = when {
        !alarm.enabled -> MaterialTheme.colorScheme.surfaceVariant
        alarm.isAiCreated -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = when {
        !alarm.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        alarm.isAiCreated -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Box(
        modifier = Modifier
            .offset { IntOffset(0, yPx) }
            .fillMaxWidth()
            .padding(horizontal = if (wideMode) 8.dp else 2.dp)
            .alpha(if (alarm.enabled) 1f else 0.55f)
            .clip(RoundedCornerShape(if (wideMode) 10.dp else 6.dp))
            .background(containerColor)
            .border(
                width = if (isDragging) 1.5.dp else 0.5.dp,
                color = contentColor.copy(alpha = if (isDragging) 0.9f else 0.35f),
                shape = RoundedCornerShape(if (wideMode) 10.dp else 6.dp)
            )
            .clickable { onTap() }
            .pointerInput(alarm.id, alarm.hour, alarm.minute) {
                detectVerticalDragGestures(
                    onDragStart = { isDragging = true },
                    onVerticalDrag = { _, dragAmount -> dragDeltaPx += dragAmount },
                    onDragCancel = {
                        isDragging = false
                        dragDeltaPx = 0f
                    },
                    onDragEnd = {
                        isDragging = false
                        val finalMin = (((baseMinutes + ((dragDeltaPx / hourHeightPx) * 60f).roundToInt()) + 7) / 15) * 15
                        val clamped = finalMin.coerceIn(0, 23 * 60 + 45)
                        dragDeltaPx = 0f
                        if (clamped != baseMinutes) {
                            onTimeDragged(clamped / 60, clamped % 60)
                        }
                    }
                )
            }
            .padding(horizontal = if (wideMode) 12.dp else 3.dp, vertical = if (wideMode) 8.dp else 3.dp)
    ) {
        if (wideMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = String.format("%02d:%02d", displayHour, displayMinute),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                    if (alarm.label.isNotBlank()) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = alarm.label,
                            fontSize = 14.sp,
                            color = contentColor.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (alarm.isAiCreated) {
                    Icon(
                        painter = painterResource(R.drawable.ic_sparkle),
                        contentDescription = "AI設定",
                        tint = contentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = String.format("%02d:%02d", displayHour, displayMinute),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = contentColor,
                        maxLines = 1
                    )
                    if (alarm.isAiCreated) {
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            painter = painterResource(R.drawable.ic_sparkle),
                            contentDescription = "AI設定",
                            tint = contentColor,
                            modifier = Modifier.size(9.dp)
                        )
                    }
                }
                if (alarm.label.isNotBlank()) {
                    Text(
                        text = alarm.label,
                        fontSize = 9.sp,
                        color = contentColor.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AlarmEditorSheetContent(
    target: EditorTarget,
    onDismiss: () -> Unit,
    onSave: (LocalDate, Int, Int, String, Boolean, Int) -> Unit,
    onDelete: (Long) -> Unit
) {
    val initialDate = when (target) {
        is EditorTarget.Create -> target.date
        is EditorTarget.Edit -> target.alarm.localDate
    }
    val initialHour = when (target) {
        is EditorTarget.Create -> target.hour
        is EditorTarget.Edit -> target.alarm.hour
    }
    val initialMinute = when (target) {
        is EditorTarget.Create -> target.minute
        is EditorTarget.Edit -> target.alarm.minute
    }

    var date by remember { mutableStateOf(initialDate) }
    var hour by remember { mutableIntStateOf(initialHour) }
    var minute by remember { mutableIntStateOf(initialMinute) }
    var label by remember {
        mutableStateOf(if (target is EditorTarget.Edit) target.alarm.label else "")
    }
    var enabled by remember {
        mutableStateOf(if (target is EditorTarget.Edit) target.alarm.enabled else true)
    }
    var snoozeMinutes by remember {
        mutableIntStateOf(if (target is EditorTarget.Edit) target.alarm.snoozeMinutes else 5)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = if (target is EditorTarget.Create) "アラームを追加" else "アラームを編集",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        // Date selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = { date = date.minusDays(1) }) {
                Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = "前日")
            }
            Text(
                text = date.format(DateTimeFormatter.ofPattern("yyyy/MM/dd (E)")),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            IconButton(onClick = { date = date.plusDays(1) }) {
                Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = "翌日")
            }
        }

        // Time selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            TimeStepper(
                value = hour,
                onMinus = { hour = (hour + 23) % 24 },
                onPlus = { hour = (hour + 1) % 24 },
                label = "時"
            )
            Text(
                text = ":",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            TimeStepper(
                value = minute,
                onMinus = { minute = (minute + 59) % 60 },
                onPlus = { minute = (minute + 1) % 60 },
                label = "分"
            )
        }

        // Quick minute presets
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            listOf(0, 15, 30, 45).forEach { m ->
                OutlinedButton(onClick = { minute = m }) {
                    Text(String.format(":%02d", m))
                }
            }
        }

        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            label = { Text("ラベル（例: 早番、出社、在宅）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("アラーム有効", style = MaterialTheme.typography.bodyLarge)
            Switch(checked = enabled, onCheckedChange = { enabled = it })
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("スヌーズ: ${snoozeMinutes}分", style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { snoozeMinutes = (snoozeMinutes - 1).coerceAtLeast(1) }) {
                    Text("-")
                }
                OutlinedButton(onClick = { snoozeMinutes = (snoozeMinutes + 1).coerceAtMost(60) }) {
                    Text("+")
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (target is EditorTarget.Edit) {
                OutlinedButton(
                    onClick = { onDelete(target.alarm.id) },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF4444))
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("削除")
                }
            }
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                Text("キャンセル")
            }
            Button(
                onClick = { onSave(date, hour, minute, label, enabled, snoozeMinutes) },
                modifier = Modifier.weight(1f)
            ) {
                Text("保存")
            }
        }
    }
}

@Composable
private fun TimeStepper(
    value: Int,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    label: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onPlus) { Text("+") }
        Text(
            text = String.format("%02d", value),
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 4.dp)
        )
        OutlinedButton(onClick = onMinus) { Text("-") }
    }
}
