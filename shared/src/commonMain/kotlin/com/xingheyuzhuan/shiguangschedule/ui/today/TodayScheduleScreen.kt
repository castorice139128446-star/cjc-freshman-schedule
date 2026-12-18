package com.xingheyuzhuan.shiguangschedule.ui.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.Destination
import com.xingheyuzhuan.shiguangschedule.data.model.ScheduleGridStyle
import com.xingheyuzhuan.shiguangschedule.ui.theme.LocalIsDarkTheme
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.viewmodel.koinViewModel
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.calendar_today_24px
import shiguangschedule.shared.generated.resources.date_format_year_month_day
import shiguangschedule.shared.generated.resources.label_remark
import shiguangschedule.shared.generated.resources.location_on_24px
import shiguangschedule.shared.generated.resources.person_24px
import shiguangschedule.shared.generated.resources.status_semester_ended
import shiguangschedule.shared.generated.resources.title_current_week
import shiguangschedule.shared.generated.resources.title_semester_not_set
import shiguangschedule.shared.generated.resources.title_vacation_until_start
import shiguangschedule.shared.generated.resources.week_days_full_names

private const val DEFAULT_TIME_ZERO = "00:00"
private const val EMPTY_TIME_PLACEHOLDER = "--:--"
private const val DEFAULT_DAYS_ZERO = "0"
private const val DEFAULT_OVERDUE_DAYS = 1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScheduleScreen(
    onNavigate: (Destination) -> Unit,
    onBack: () -> Unit,
    viewModel: TodayScheduleViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val gridStyle by viewModel.gridStyle.collectAsState()
    val isDark = LocalIsDarkTheme.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = 今日, 1 = 明日

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TodayTomorrowSegmentedToggle(
                        selectedTab = selectedTab,
                        onSelectTab = { selectedTab = it }
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (val state = uiState) {
                is TodayUiState.Loading -> Unit
                is TodayUiState.Success -> {
                    val now by viewModel.now.collectAsState()
                    val todaySnapshot = remember(state) {
                        DayScheduleSnapshot(
                            date = state.today,
                            courses = state.courses,
                            weekIndex = state.weekIndex,
                            status = state.status,
                            isHoliday = state.isHoliday,
                            emptyReason = state.emptyReason,
                            startDate = state.startDate,
                            totalWeeks = state.totalWeeks,
                            firstDayOfWeek = state.firstDayOfWeek
                        )
                    }
                    val activeSnapshot = if (selectedTab == 1 && state.tomorrow != null) {
                        state.tomorrow
                    } else {
                        todaySnapshot
                    }
                    val isViewingToday = selectedTab == 0 || state.tomorrow == null
                    TodayContent(
                        snapshot = activeSnapshot,
                        tomorrowPreview = if (isViewingToday) state.tomorrow else null,
                        isViewingToday = isViewingToday,
                        gridStyle = gridStyle,
                        isDark = isDark,
                        currentTime = now.time,
                        onOpenSettings = { onNavigate(Destination.Settings) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TodayTomorrowSegmentedToggle(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit
) {
    val labels = listOf("今日", "明日")
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            labels.forEachIndexed { index, label ->
                val selected = selectedTab == index
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onSelectTab(index) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) MaterialTheme.colorScheme.surfaceContainerLowest else Color.Transparent,
                    shadowElevation = if (selected) 1.dp else 0.dp
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TodayContent(
    snapshot: DayScheduleSnapshot,
    tomorrowPreview: DayScheduleSnapshot?,
    isViewingToday: Boolean,
    gridStyle: ScheduleGridStyle,
    isDark: Boolean,
    currentTime: LocalTime,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val allTodayFinished = remember(snapshot.courses, currentTime, isViewingToday) {
        isViewingToday && snapshot.courses.isNotEmpty() && snapshot.courses.all { model ->
            val end = runCatching { LocalTime.parse(model.endTime ?: DEFAULT_TIME_ZERO) }.getOrNull()
            end != null && end <= currentTime
        }
    }

    val shouldShowTomorrowPreview = isViewingToday &&
        tomorrowPreview != null &&
        tomorrowPreview.courses.isNotEmpty() &&
        (snapshot.courses.isEmpty() || allTodayFinished) &&
        snapshot.emptyReason != TodayEmptyReason.NoSemesterConfig

    val targetScrollIndex = remember(snapshot.courses, currentTime, isViewingToday) {
        if (!isViewingToday || snapshot.courses.isEmpty()) {
            0
        } else {
            val firstActiveIndex = snapshot.courses.indexOfFirst { model ->
                try {
                    LocalTime.parse(model.endTime ?: DEFAULT_TIME_ZERO) > currentTime
                } catch (_: Exception) {
                    true
                }
            }
            if (firstActiveIndex == -1) {
                (snapshot.courses.size - 1).coerceAtLeast(0)
            } else {
                firstActiveIndex
            }
        }
    }

    val scrollState = rememberLazyListState(
        initialFirstVisibleItemIndex = targetScrollIndex
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        val weekDays = stringArrayResource(Res.array.week_days_full_names)

        val year = snapshot.date.year.toString()
        val month = snapshot.date.month.number.toString()
        val day = snapshot.date.day.toString()

        val formattedDate = stringResource(Res.string.date_format_year_month_day, year, month, day)

        val dateStr = remember(snapshot.date, weekDays, formattedDate) {
            val weekDayName = weekDays.getOrNull(snapshot.date.dayOfWeek.isoDayNumber - 1).orEmpty()
            "$formattedDate · $weekDayName"
        }

        val subTitle = when {
            snapshot.status == TodayStatus.NoSemesterConfig -> stringResource(Res.string.title_semester_not_set)

            snapshot.status == TodayStatus.Vacation -> {
                val days = if (snapshot.startDate != null) {
                    snapshot.date.daysUntil(snapshot.startDate).coerceAtLeast(0).toString()
                } else DEFAULT_DAYS_ZERO
                stringResource(Res.string.title_vacation_until_start, days)
            }

            snapshot.status == TodayStatus.SemesterEnded -> {
                val overdueDays = if (snapshot.startDate != null) {
                    val targetDayOfWeek = DayOfWeek(snapshot.firstDayOfWeek)
                    val daysShift = (snapshot.startDate.dayOfWeek.ordinal - targetDayOfWeek.ordinal + 7) % 7
                    val firstWeekStart = LocalDate.fromEpochDays(snapshot.startDate.toEpochDays() - daysShift)

                    val semesterEndDate = LocalDate.fromEpochDays(
                        firstWeekStart.toEpochDays() + (snapshot.totalWeeks * 7) - 1
                    )
                    semesterEndDate.daysUntil(snapshot.date).coerceAtLeast(DEFAULT_OVERDUE_DAYS)
                } else {
                    DEFAULT_OVERDUE_DAYS
                }
                stringResource(Res.string.status_semester_ended, overdueDays)
            }

            snapshot.isHoliday -> "${stringResource(Res.string.title_current_week, snapshot.weekIndex.toString())} · 节假日"

            else -> stringResource(Res.string.title_current_week, snapshot.weekIndex.toString())
        }

        val countBadge = when {
            snapshot.isHoliday -> "放假"
            snapshot.courses.isEmpty() -> "无课"
            else -> "${snapshot.courses.size} 节课"
        }

        // 顶部日期概览卡片
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
            shadowElevation = 1.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = vectorResource(Res.drawable.calendar_today_24px),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(999.dp))
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = countBadge,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        if (snapshot.courses.isEmpty() && !shouldShowTomorrowPreview) {
            EmptyStateView(
                reason = snapshot.emptyReason ?: TodayEmptyReason.NoCourses,
                isViewingToday = isViewingToday,
                onOpenSettings = onOpenSettings
            )
        } else {
            LazyColumn(
                state = scrollState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(
                    bottom = 96.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (snapshot.courses.isEmpty()) {
                    item(key = "today_compact_empty") {
                        CompactEmptyBanner(
                            reason = snapshot.emptyReason ?: TodayEmptyReason.NoCourses,
                            isViewingToday = isViewingToday
                        )
                    }
                } else {
                    items(
                        items = snapshot.courses,
                        key = { "${snapshot.date}_${it.course.id}_${it.startTime}" }
                    ) { model ->
                        CourseTimelineItem(
                            model = model,
                            gridStyle = gridStyle,
                            isDark = isDark,
                            currentTime = currentTime,
                            showLiveStatus = isViewingToday
                        )
                    }
                }

                if (shouldShowTomorrowPreview) {
                    val preview = tomorrowPreview
                    item(key = "tomorrow_preview_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "明日预告",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${preview.courses.size} 节课",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(
                        items = preview.courses,
                        key = { "preview_${preview.date}_${it.course.id}_${it.startTime}" }
                    ) { model ->
                        CourseTimelineItem(
                            model = model,
                            gridStyle = gridStyle,
                            isDark = isDark,
                            currentTime = currentTime,
                            showLiveStatus = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CourseTimelineItem(
    model: CourseDisplayModel,
    gridStyle: ScheduleGridStyle,
    isDark: Boolean,
    currentTime: LocalTime,
    showLiveStatus: Boolean = true
) {
    val startParsed = remember(model.startTime) { runCatching { LocalTime.parse(model.startTime ?: DEFAULT_TIME_ZERO) }.getOrNull() }
    val endParsed = remember(model.endTime) { runCatching { LocalTime.parse(model.endTime ?: DEFAULT_TIME_ZERO) }.getOrNull() }

    val isFinished = remember(endParsed, currentTime, showLiveStatus) {
        showLiveStatus && endParsed != null && endParsed <= currentTime
    }
    val isOngoing = remember(startParsed, endParsed, currentTime, showLiveStatus) {
        showLiveStatus && startParsed != null && endParsed != null && currentTime >= startParsed && currentTime < endParsed
    }

    val colorPair = gridStyle.courseColorMaps.getOrElse(model.course.colorInt) {
        ScheduleGridStyle.DEFAULT_COLOR_MAPS[0]
    }
    val tintColor = if (isDark) colorPair.dark else colorPair.light
    val stripeColor = rememberTodayStripeColor(tintColor, isDark)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer(alpha = if (isFinished) 0.56f else 1f),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier.width(56.dp).padding(top = 6.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = model.startTime ?: EMPTY_TIME_PLACEHOLDER,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.5.sp,
                    textDecoration = if (isFinished) TextDecoration.LineThrough else null
                ),
                fontWeight = FontWeight.Bold,
                color = if (isOngoing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = model.endTime ?: EMPTY_TIME_PLACEHOLDER,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp)),
                shape = RoundedCornerShape(18.dp),
                color = if (isDark) tintColor.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(
                    width = if (isOngoing) 1.5.dp else 1.dp,
                    color = if (isOngoing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
                ),
                shadowElevation = if (isFinished) 0.dp else 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            drawRect(
                                color = stripeColor,
                                topLeft = Offset.Zero,
                                size = Size(4.dp.toPx(), size.height)
                            )
                        }
                        .padding(start = 16.dp, end = 14.dp, top = 13.dp, bottom = 13.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = model.course.name,
                            style = MaterialTheme.typography.titleMedium.copy(
                                textDecoration = if (isFinished) TextDecoration.LineThrough else null
                            ),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (isOngoing) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "上课中",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        } else if (isFinished) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "已结束",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }

                    if (model.course.position.isNotBlank() || model.course.teacher.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (model.course.position.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = vectorResource(Res.drawable.location_on_24px),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = model.course.position,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (model.course.teacher.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = vectorResource(Res.drawable.person_24px),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = model.course.teacher,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            model.course.remark?.takeIf { it.isNotBlank() }?.let { remark ->
                Surface(
                    modifier = Modifier.padding(top = 6.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = stringResource(Res.string.label_remark),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = remark,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }
    }
}

private fun rememberTodayStripeColor(base: Color, isDark: Boolean): Color {
    return if (isDark) {
        Color(
            red = (base.red + (1f - base.red) * 0.5f).coerceIn(0f, 1f),
            green = (base.green + (1f - base.green) * 0.5f).coerceIn(0f, 1f),
            blue = (base.blue + (1f - base.blue) * 0.5f).coerceIn(0f, 1f),
            alpha = 1f
        )
    } else {
        val avg = (base.red + base.green + base.blue) / 3f
        fun boost(c: Float) = ((avg + (c - avg) * 2.5f) * 0.72f).coerceIn(0.16f, 0.88f)
        Color(boost(base.red), boost(base.green), boost(base.blue), 1f)
    }
}

@Composable
private fun CompactEmptyBanner(
    reason: TodayEmptyReason,
    isViewingToday: Boolean
) {
    val title = when (reason) {
        TodayEmptyReason.Holiday -> if (isViewingToday) "今日放假" else "明日放假"
        TodayEmptyReason.Vacation -> "假期中"
        TodayEmptyReason.SemesterEnded -> "本学期已结束"
        TodayEmptyReason.NoSemesterConfig -> "未设置开学日期"
        TodayEmptyReason.NoCourses -> if (isViewingToday) "今日没课" else "明日没课"
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = vectorResource(Res.drawable.calendar_today_24px),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun EmptyStateView(
    reason: TodayEmptyReason,
    isViewingToday: Boolean,
    onOpenSettings: () -> Unit
) {
    val title = when (reason) {
        TodayEmptyReason.NoSemesterConfig -> "未设置开学日期"
        TodayEmptyReason.Vacation -> "假期中"
        TodayEmptyReason.SemesterEnded -> "本学期已结束"
        TodayEmptyReason.Holiday -> if (isViewingToday) "今日放假" else "明日放假"
        TodayEmptyReason.NoCourses -> if (isViewingToday) "今日没课" else "明日没课"
    }
    val actionLabel = when (reason) {
        TodayEmptyReason.NoSemesterConfig -> "去设置"
        TodayEmptyReason.SemesterEnded -> "去设置"
        else -> null
    }

    Box(modifier = Modifier.fillMaxSize().padding(bottom = 80.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = vectorResource(Res.drawable.calendar_today_24px),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (actionLabel != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(text = actionLabel, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
