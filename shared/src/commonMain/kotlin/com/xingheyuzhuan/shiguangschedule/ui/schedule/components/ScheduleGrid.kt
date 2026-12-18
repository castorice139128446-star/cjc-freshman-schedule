package com.xingheyuzhuan.shiguangschedule.ui.schedule.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.ScheduleModeProto
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringArrayResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.week_days_short_names
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Suppress("COMPOSE_APPLIER_CALL_MISMATCH")
@Composable
fun ScheduleGrid(
    state: ScheduleGridState,
    viewState: ScheduleGridViewState,
    actions: ScheduleGridActions,
    style: ScheduleGridStyleComposed,
    modifier: Modifier = Modifier
) {
    Box(modifier.fillMaxSize()) {
        val density = LocalDensity.current

        LaunchedEffect(viewState.mergedCourses) {
            state.resetAllStates()
            actions.onHoldStateChanged(false)
        }

        val pageTextColor = style.pageTextColor ?: MaterialTheme.colorScheme.onSurface
        val pageSubTextColor = pageTextColor.copy(alpha = 0.7f)
        val weekDays = stringArrayResource(Res.array.week_days_short_names).toList()
        val reorderedWeekDays = rearrangeDays(weekDays, viewState.firstDayOfWeek)
        val displayDays = if (viewState.showWeekends) reorderedWeekDays else reorderedWeekDays.take(5)

        val displayDaysCount = displayDays.size
        val is24HourMode = style.scheduleMode == ScheduleModeProto.TIME_24H_MODE
        // 行数 = 大节数：节次模式回到 5 行（每行一个大节），24 小时模式仍是 24 格
        val maxGridSections = if (is24HourMode) 24 else viewState.timeSlots.size

        // 让课表纵向撑满屏幕（仅 24 小时模式）：
        // 按实测可视高度反推单行高度，使 行数 × 行高 ≈ 可视高度。
        // 5 行时下限保持 56dp（一屏刚好看全），上限 220dp。
        // 节次模式已改走「全局统一时间刻度 + 逐行高度」路径（见下方 rowLayout），不再均分行高。
        val minRowHeightDp = 56f
        val maxRowHeightDp = 220f
        val style = remember(style, state.viewportHeightPx, maxGridSections, is24HourMode) {
            if (!is24HourMode) {
                // 节次模式：行高由各大节的时间窗口决定，这里不做均分
                style
            } else {
                val availableDp = with(density) { state.viewportHeightPx.toDp().value }
                if (availableDp > 0f && maxGridSections > 0) {
                    val adaptiveRowHeightDp = (availableDp / maxGridSections)
                        .coerceIn(minRowHeightDp, maxRowHeightDp)
                    // 只有明显偏离时才覆盖，避免 1dp 级别抖动导致重复重组
                    if (kotlin.math.abs(adaptiveRowHeightDp - style.sectionHeight.value) > 1f) {
                        style.copy(sectionHeight = adaptiveRowHeightDp.dp)
                    } else {
                        style
                    }
                } else {
                    style
                }
            }
        }

        // ---- 节次模式：全局统一时间刻度（每 1 分钟对应固定像素高）----
        // 每行 = 一个大节，行高按该大节的「时间窗口时长」分配：
        // 100 分钟的课在任何大节里块长都相同；
        // 窗口更长的大节（如第 1 大节含 9:30~10:00）行高自动变高（往上扩张），且不会压缩课块。
        val rowWindowMinutes: List<Int> = if (is24HourMode || maxGridSections <= 0) {
            emptyList()
        } else {
            // 每行取任意一个课块携带的窗口起止（mergeCourses 已写入 rowWindowStart/EndMinutes）
            val durations = (0 until maxGridSections).map { row ->
                val block = viewState.mergedCourses.firstOrNull {
                    kotlin.math.floor(it.startSection).toInt()
                        .coerceIn(0, (maxGridSections - 1).coerceAtLeast(0)) == row
                }
                val startMinutes = block?.rowWindowStartMinutes
                val endMinutes = block?.rowWindowEndMinutes
                if (startMinutes != null && endMinutes != null && endMinutes > startMinutes) {
                    endMinutes - startMinutes
                } else {
                    null
                }
            }
            val known = durations.filterNotNull()
            // 该行没有课 / 窗口取不到时的默认值：已知行时长的中位数；全都取不到就用 100 分钟
            val fallbackMinutes = if (known.isEmpty()) 100 else known.sorted()[known.size / 2]
            durations.map { (it ?: fallbackMinutes).coerceAtLeast(1) }
        }

        // 逐行高度（像素）：rowHeights[i] = 第 i 行行高；rowTops[i] = 第 i 行顶部 y；totalHeightPx = 整个网格高
        val rowLayout = if (rowWindowMinutes.isEmpty()) {
            RowHeightLayout(emptyList(), emptyList(), 0f)
        } else {
            val totalWindowMinutes = rowWindowMinutes.sum().let { if (it > 0) it else maxGridSections * 100 }
            // 可视高度：优先用实测视口高度；为 0 时退化为 行数 × 56dp 的像素值
            val viewportPx = if (state.viewportHeightPx > 0f) {
                state.viewportHeightPx
            } else {
                with(density) { (maxGridSections * 56).dp.toPx() }
            }
            // 按可视高度均分出来的「每 1 分钟像素」，仅作为兜底/起点
            val fitPxPerMinute = viewportPx / totalWindowMinutes
            // 每 1 分钟最少 1.125dp：100 分钟的课约 113dp 高，够放时间 + 课名 + 地点。
            // （上一版是 1.875dp，用户反馈太长，按要求缩到 3/5。）
            val minPxPerMinute = with(density) { 1.125.dp.toPx() }
            val pxPerMinute = (fitPxPerMinute).coerceAtLeast(minPxPerMinute)
            // 上下限仅用于防极端情况（56dp ~ 400dp），不做均分
            val minRowHeightPx = with(density) { 56.dp.toPx() }
            val maxRowHeightPx = with(density) { 400.dp.toPx() }
            val rowHeights = rowWindowMinutes.map { (it * pxPerMinute).coerceIn(minRowHeightPx, maxRowHeightPx) }
            val rowTops = ArrayList<Float>(rowHeights.size)
            var cursor = 0f
            rowHeights.forEach { height ->
                rowTops.add(cursor)
                cursor += height
            }
            RowHeightLayout(rowHeights, rowTops, cursor)
        }

        // 节次模式总高度 = 逐行高度之和；24 小时模式保持 行数 × 单行高
        val totalGridHeight = if (is24HourMode) {
            style.sectionHeight * maxGridSections
        } else {
            with(density) { rowLayout.totalHeightPx.toDp() }
        }

        // 滚动内容底部额外留出的余量（只给节次模式，24 小时模式保持「撑满一屏不滚动」不变）。
        //
        // 为什么需要：节次模式的刻度是按实测视口高度反推的
        // （fitPxPerMinute = viewportHeightPx / 总窗口分钟数），于是「内容高度 ≈ 视口高度」，
        // 滚动范围 maxValue ≈ 0 —— 第 5 大节被底部手势条压住后，怎么划都露不出来。
        // 这里在「pxPerMinute / rowLayout 都算完之后」才叠加余量，所以不会反过来把刻度压小、
        // 也不会吃掉 rowLayout.totalHeightPx（横线、课块定位仍依赖它）。
        // 余量 = 底部系统 inset + 32dp：即使某些设备把手势导航的 inset 上报成 0，仍有 32dp 兜底。
        val gridBottomSlack = if (is24HourMode) {
            0.dp
        } else {
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp
        }
        val gridLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
        val strokeWidthPx = 1f

        val singleSchedulables = remember(viewState.mergedCourses, viewState.firstDayOfWeek, viewState.showWeekends) {
            calculateSingleSchedulables(viewState.mergedCourses, viewState.firstDayOfWeek, viewState.showWeekends)
        }

        // 判断某一列（显示索引）当天是否为节假日。
        // 只有「整周的课表页」才启用；多周模式（一列=一周）按第一列日期算，
        // 避免把一列课程全部误判成节假日。
        val holidayColumnFlags = remember(viewState.fullDates, viewState.holidayDates) {
            viewState.fullDates.map { viewState.holidayDates.contains(it) }
        }
        fun isHolidayColumn(displayIndex: Int): Boolean =
            holidayColumnFlags.getOrElse(displayIndex) { false }
        // 24 小时模式的均匀刻度；节次模式的换算统一使用下方真实逐行几何。
        val sectionHeightPx = if (is24HourMode) {
            with(density) { style.sectionHeight.toPx() }
        } else if (maxGridSections > 0 && rowLayout.totalHeightPx > 0f) {
            rowLayout.totalHeightPx / maxGridSections
        } else {
            with(density) { style.sectionHeight.toPx() }
        }

        val sectionGeometry = remember(rowLayout, sectionHeightPx, is24HourMode, maxGridSections) {
            SectionGridGeometry(if (is24HourMode) List(maxGridSections) { sectionHeightPx } else rowLayout.rowHeights)
        }
        fun sectionToPx(section: Float): Float = sectionGeometry.toPx(section)
        fun blockHeightPx(startSection: Float, endSection: Float): Float =
            (sectionToPx(endSection) - sectionToPx(startSection)).coerceAtLeast(0f)
        fun pxToRowIndex(y: Float): Int = sectionGeometry.rowAt(y)

        val currentTimeSection = remember(
            viewState.todayIndex,
            viewState.currentMinutes,
            viewState.timeSlots,
            viewState.mergedCourses,
            displayDaysCount,
            is24HourMode
        ) {
            val mins = viewState.currentMinutes
            if (is24HourMode || mins == null || viewState.todayIndex !in 0 until displayDaysCount) {
                null
            } else {
                val windows = buildRowTimeWindows(viewState.timeSlots, viewState.mergedCourses)
                calculateCurrentTimeSection(mins, windows)
            }
        }
        val currentTimeLineColor = MaterialTheme.colorScheme.primary
        val currentTimeDotBorderColor = MaterialTheme.colorScheme.surfaceContainerLowest

        fun logicalRange(item: ISingleSchedulable): SectionRange {
            val course = item.courseWrapper.course
            val start = ((course.startSection ?: (kotlin.math.floor(item.startSection).toInt() + 1)) - 1)
                .coerceIn(0, (maxGridSections - 1).coerceAtLeast(0))
            val end = (course.endSection ?: (start + 1)).coerceIn(start + 1, maxGridSections)
            return SectionRange(start, end)
        }

        var activeDragHour by remember { mutableStateOf<Int?>(null) }
        var activeDragMinuteStr by remember { mutableStateOf<String?>(null) }

        if (is24HourMode && state.expandedItem != null) {
            val currentTargetSection = when {
                state.isTopHandleDragging -> {
                    val minGap = 0.25f
                    val deltaSection = state.topHandleDragOffsetY / sectionHeightPx
                    var proposedStart = state.expandedItem!!.startSection + deltaSection
                    proposedStart = (proposedStart / 0.25f).roundToInt() * 0.25f
                    proposedStart.coerceIn(0f, state.expandedItem!!.endSection - minGap)
                }
                state.isBottomHandleDragging -> {
                    val minGap = 0.25f
                    val deltaSection = state.bottomHandleDragOffsetY / sectionHeightPx
                    var proposedEnd = state.expandedItem!!.endSection + deltaSection
                    proposedEnd = (proposedEnd / 0.25f).roundToInt() * 0.25f
                    proposedEnd.coerceIn(state.expandedItem!!.startSection + minGap, maxGridSections.toFloat())
                }
                state.activeMoveIntent != null -> {
                    val duration = state.activeMoveIntent!!.duration
                    var targetStart = state.activeMoveIntent!!.initialStartSection + (state.bodyDragOffsetY / sectionHeightPx)
                    targetStart = (targetStart / 0.25f).roundToInt() * 0.25f
                    targetStart.coerceIn(0f, maxGridSections - duration)
                }
                else -> null
            }

            if (currentTargetSection != null) {
                val hour = kotlin.math.floor(currentTargetSection).toInt().coerceIn(0, maxGridSections - 1)
                val minuteFraction = currentTargetSection - kotlin.math.floor(currentTargetSection)
                val minute = (minuteFraction * 60).roundToInt() % 60

                activeDragHour = hour
                activeDragMinuteStr = minute.toString().padStart(2, '0')
            } else {
                activeDragHour = null
                activeDragMinuteStr = null
            }
        } else {
            activeDragHour = null
            activeDragMinuteStr = null
        }

        // 自动边缘滚动监测线程
        LaunchedEffect(state.isEditingActive) {
            if (state.isEditingActive) {
                while (true) {
                    val item = state.expandedItem ?: break
                    val threshold = with(density) { 40.dp.toPx() }
                    val scrollSpeed = with(density) { 8.dp.toPx() }

                    var relativeTop: Float? = null
                    var relativeBottom: Float? = null

                    if (state.activeMoveIntent != null) {
                        // 基准 y 用逐行高度换算（24 小时模式下与原来的 单格高 × section 一致）
                        val currentTopInGrid = sectionToPx(item.startSection) + state.bodyDragOffsetY
                        val currentBottomInGrid = sectionToPx(item.endSection) + state.bodyDragOffsetY
                        relativeTop = currentTopInGrid - state.gridScrollState.value
                        relativeBottom = currentBottomInGrid - state.gridScrollState.value
                    } else if (state.isTopHandleDragging) {
                        val currentTopInGrid = sectionToPx(item.startSection) + state.topHandleDragOffsetY
                        relativeTop = currentTopInGrid - state.gridScrollState.value
                    } else if (state.isBottomHandleDragging) {
                        val currentBottomInGrid = sectionToPx(item.endSection) + state.bottomHandleDragOffsetY
                        relativeBottom = currentBottomInGrid - state.gridScrollState.value
                    }

                    var scrollAmount = 0f
                    if (relativeTop != null && relativeTop < threshold) {
                        if (state.gridScrollState.value > 0) {
                            scrollAmount = -scrollSpeed
                            if (state.gridScrollState.value + scrollAmount < 0) scrollAmount = -state.gridScrollState.value.toFloat()
                        }
                    } else if (relativeBottom != null && state.viewportHeightPx > 0f && relativeBottom > state.viewportHeightPx - threshold) {
                        val maxScroll = state.gridScrollState.maxValue
                        if (state.gridScrollState.value < maxScroll) {
                            scrollAmount = scrollSpeed
                            if (state.gridScrollState.value + scrollAmount > maxScroll) scrollAmount = (maxScroll - state.gridScrollState.value).toFloat()
                        }
                    }

                    if (scrollAmount != 0f) {
                        state.gridScrollState.scrollBy(scrollAmount)
                        if (state.activeMoveIntent != null) {
                            state.bodyDragOffsetY += scrollAmount
                        } else if (state.isTopHandleDragging) {
                            state.topHandleDragOffsetY += scrollAmount
                        } else if (state.isBottomHandleDragging) {
                            state.bottomHandleDragOffsetY += scrollAmount
                        }
                    }
                    delay(16.milliseconds)
                }
            }
        }

        Column(Modifier.fillMaxSize()) {
            DayHeader(style, displayDays, viewState.dates, viewState.currentYear, viewState.currentWeek, viewState.todayIndex, gridLineColor, pageTextColor, pageSubTextColor, strokeWidthPx)

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { state.viewportHeightPx = it.height.toFloat() }
                    .verticalScroll(state = state.gridScrollState, enabled = state.expandedItem == null)
                    // 底部留白必须写在 verticalScroll 之后（= 落在「滚动内容」内部）：
                    // TimeColumn 与 Layout 的高度仍然是同一个 totalGridHeight（两者不会错位），
                    // 只是滚动内容整体比可视区多出「底部 inset + 32dp」，
                    // 于是 maxValue ≥ 这段余量，第 5 大节能滚到完全露出、不再被手势条压住。
                    // 写在 verticalScroll 之前则只会把可视区压小、滚动范围依旧为 0，问题依旧。
                    .padding(bottom = gridBottomSlack)
            ) {
                TimeColumn(
                    style = style, timeSlots = viewState.timeSlots, maxGridSections = maxGridSections,
                    is24HourMode = is24HourMode, onTimeSlotClicked = { actions.onTimeSlotClicked() },
                    modifier = Modifier.height(totalGridHeight), lineColor = gridLineColor,
                    currentSectionIndex = viewState.currentSectionIndex, textColor = pageTextColor,
                    subTextColor = pageSubTextColor, strokeWidthPx = strokeWidthPx,
                    activeDragHour = activeDragHour,
                    activeDragMinuteStr = activeDragMinuteStr,
                    // 节次模式按逐行高度排；24 小时模式传 null，保持原来的等高行为
                    rowHeights = if (is24HourMode) {
                        null
                    } else {
                        rowLayout.rowHeights.map { heightPx -> with(density) { heightPx.toDp() } }
                    }
                )

                Layout(
                    content = {
                        singleSchedulables.forEach { item ->
                            val isExpanded = state.expandedItem != null && state.expandedItem?.parentBlock === item.parentBlock

                            Box(
                                modifier = Modifier
                                    .padding(style.courseBlockOuterPadding)
                                    .zIndex(if (isExpanded) 2f else 0f)
                                    .then(
                                        if (!isExpanded) {
                                            Modifier.pointerInput(item) {
                                                detectTapGestures(
                                                    onTap = { actions.onCourseBlockClicked(item.parentBlock) },
                                                    onLongPress = {
                                                        state.expandedItem = item
                                                        actions.onHoldStateChanged(true)
                                                    }
                                                )
                                            }
                                        } else {
                                            Modifier.pointerInput(item) {
                                                detectTapGestures(onTap = { state.expandedItem = null; actions.onHoldStateChanged(false) })
                                            }
                                        }
                                    )
                            ) {
                                CourseBlock(
                                    courseWrapper = item.courseWrapper,
                                    isVisualDemoted = item.parentBlock.isVisualDemoted,
                                    // 按「这一列对应的真实日期」判断节假日：
                                    // 缓存里的课是原始数据，不带节假日标记，必须在渲染时按日期算
                                    isHoliday = isHolidayColumn(item.columnIndex),
                                    style = style,
                                    timeSlots = viewState.timeSlots,
                                    isFloating = isExpanded,
                                    modifier = if (isExpanded) {
                                        if (!item.parentBlock.isVisualDemoted) {
                                            Modifier.pointerInput(item, state.gridWidthPx, rowLayout, sectionHeightPx, is24HourMode) {
                                                detectDragGestures(
                                                    onDragStart = {
                                                        state.activeMoveIntent = CourseMoveIntent(item.parentBlock, item.parentBlock.day, item.startSection, item.endSection - item.startSection)
                                                        state.bodyDragOffsetX = 0f; state.bodyDragOffsetY = 0f
                                                    },
                                                    onDragEnd = {
                                                        val intent = state.activeMoveIntent
                                                        if (intent != null && state.gridWidthPx > 0f) {
                                                            val cellWidth = state.gridWidthPx / displayDaysCount

                                                            val initialX = item.columnIndex * cellWidth + (item.subColumnIndex * (cellWidth / item.subColumnCount))

                                                            val currentAbsoluteX = initialX + state.bodyDragOffsetX
                                                            val blockWidth = cellWidth / item.subColumnCount

                                                            val strictThresholdPx = with(density) { (-6.18).dp.toPx() }

                                                            val touchLeftEdge = currentAbsoluteX <= strictThresholdPx
                                                            val touchRightEdge = (currentAbsoluteX + blockWidth) >= (state.gridWidthPx - strictThresholdPx)

                                                            if (touchLeftEdge || touchRightEdge) {
                                                                actions.onInitiateFloatingMode(intent.parentBlock)
                                                                state.resetAllStates()
                                                                actions.onHoldStateChanged(false)
                                                            } else {
                                                                val deltaCols = (state.bodyDragOffsetX / cellWidth).roundToInt()
                                                                val targetDisplayIdx = (item.columnIndex + deltaCols).coerceIn(0, displayDaysCount - 1)
                                                                val targetDay = mapDisplayIndexToDay(targetDisplayIdx, viewState.firstDayOfWeek)
                                                                val targetStart: Float
                                                                val targetEnd: Float
                                                                if (is24HourMode) {
                                                                    val proposed = intent.initialStartSection + state.bodyDragOffsetY / sectionHeightPx
                                                                    targetStart = ((proposed / 0.25f).roundToInt() * 0.25f)
                                                                        .coerceIn(0f, maxGridSections - intent.duration)
                                                                    targetEnd = targetStart + intent.duration
                                                                    state.bodyDragOffsetY = sectionToPx(targetStart) - sectionToPx(intent.initialStartSection)
                                                                } else {
                                                                    val original = logicalRange(item)
                                                                    val target = sectionGeometry.movedRange(original, intent.initialStartSection, state.bodyDragOffsetY)
                                                                    targetStart = target.start.toFloat()
                                                                    targetEnd = target.endExclusive.toFloat()
                                                                    val visualStart = targetStart + intent.initialStartSection - original.start
                                                                    state.bodyDragOffsetY = sectionToPx(visualStart) - sectionToPx(intent.initialStartSection)
                                                                }

                                                                val targetX = targetDisplayIdx * cellWidth
                                                                state.bodyDragOffsetX = targetX - initialX

                                                                actions.onCourseMovedWithinGrid(intent.parentBlock, targetDay, targetStart, targetEnd)
                                                            }
                                                        }
                                                    },
                                                    onDragCancel = {
                                                        state.resetAllStates()
                                                        actions.onHoldStateChanged(false)
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        state.bodyDragOffsetX += dragAmount.x
                                                        state.bodyDragOffsetY += dragAmount.y
                                                    }
                                                )
                                            }
                                        } else {
                                            Modifier
                                        }
                                    } else Modifier
                                )

                                if (isExpanded && state.activeMoveIntent == null && !item.parentBlock.isVisualDemoted) {
                                    CourseEditHandles(
                                        onDragStart = { isTop ->
                                            if (isTop) {
                                                state.isTopHandleDragging = true
                                                state.isBottomHandleDragging = false
                                                state.topHandleDragOffsetY = 0f
                                            } else {
                                                state.isTopHandleDragging = false
                                                state.isBottomHandleDragging = true
                                                state.bottomHandleDragOffsetY = 0f
                                            }
                                        },
                                        onDragging = { deltaY ->
                                            if (!is24HourMode) {
                                                val original = logicalRange(item)
                                                if (state.isTopHandleDragging) {
                                                    val startPx = sectionToPx(item.startSection)
                                                    val latestStart = original.endExclusive - 1f + item.startSection - original.start
                                                    val maxOffset = (sectionToPx(latestStart) - startPx).coerceAtLeast(0f)
                                                    state.topHandleDragOffsetY = (state.topHandleDragOffsetY + deltaY)
                                                        .coerceIn(-startPx, maxOffset)
                                                } else if (state.isBottomHandleDragging) {
                                                    val endPx = sectionToPx(item.endSection)
                                                    val earliestEnd = original.start + 1f + item.endSection - original.endExclusive
                                                    val minOffset = (sectionToPx(earliestEnd) - endPx).coerceAtMost(0f)
                                                    state.bottomHandleDragOffsetY = (state.bottomHandleDragOffsetY + deltaY)
                                                        .coerceIn(minOffset, sectionGeometry.totalHeight - endPx)
                                                }
                                            } else if (state.isTopHandleDragging) {
                                                val minGap = 0.25f
                                                val maxAllowedDragY = ((item.endSection - item.startSection) - minGap) * sectionHeightPx

                                                val tentativeOffsetY = state.topHandleDragOffsetY + deltaY
                                                val proposedStart = item.startSection + (tentativeOffsetY / sectionHeightPx)
                                                state.topHandleDragOffsetY = if (proposedStart > item.endSection - minGap) {
                                                    maxAllowedDragY
                                                } else {
                                                    tentativeOffsetY
                                                }
                                            } else if (state.isBottomHandleDragging) {
                                                val minGap = 0.25f
                                                val maxAllowedDragUpY = -(((item.endSection - item.startSection) - minGap) * sectionHeightPx)

                                                val tentativeOffsetY = state.bottomHandleDragOffsetY + deltaY
                                                val proposedEnd = item.endSection + (tentativeOffsetY / sectionHeightPx)
                                                state.bottomHandleDragOffsetY = if (proposedEnd < item.startSection + minGap) {
                                                    maxAllowedDragUpY
                                                } else {
                                                    tentativeOffsetY
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            val currentItem = state.expandedItem
                                            if (currentItem != null) {
                                                if (!is24HourMode) {
                                                    val original = logicalRange(currentItem)
                                                    val top = state.isTopHandleDragging
                                                    val offset = if (top) state.topHandleDragOffsetY else state.bottomHandleDragOffsetY
                                                    val target = sectionGeometry.resizedRange(original, currentItem.startSection, currentItem.endSection, offset, top)
                                                    if (top) {
                                                        val visualStart = target.start + currentItem.startSection - original.start
                                                        state.topHandleDragOffsetY = sectionToPx(visualStart) - sectionToPx(currentItem.startSection)
                                                    } else {
                                                        val visualEnd = target.endExclusive + currentItem.endSection - original.endExclusive
                                                        state.bottomHandleDragOffsetY = sectionToPx(visualEnd) - sectionToPx(currentItem.endSection)
                                                    }
                                                    if (target != original) {
                                                        actions.onCourseTimeAdjusted(currentItem.parentBlock, target.start.toFloat(), target.endExclusive.toFloat())
                                                    }
                                                } else {
                                                    val minGap = 0.25f
                                                    var finalStart = currentItem.startSection
                                                    var finalEnd = currentItem.endSection

                                                    if (state.isTopHandleDragging) {
                                                        val deltaSection = state.topHandleDragOffsetY / sectionHeightPx
                                                        val proposedStart = ((currentItem.startSection + deltaSection) / 0.25f).roundToInt() * 0.25f
                                                        finalStart = proposedStart.coerceIn(0f, finalEnd - minGap)
                                                        state.topHandleDragOffsetY = (finalStart - currentItem.startSection) * sectionHeightPx
                                                    } else if (state.isBottomHandleDragging) {
                                                        val deltaSection = state.bottomHandleDragOffsetY / sectionHeightPx
                                                        val proposedEnd = ((currentItem.endSection + deltaSection) / 0.25f).roundToInt() * 0.25f
                                                        finalEnd = proposedEnd.coerceIn(finalStart + minGap, maxGridSections.toFloat())
                                                        state.bottomHandleDragOffsetY = (finalEnd - currentItem.endSection) * sectionHeightPx
                                                    }
                                                    if (finalStart != currentItem.startSection || finalEnd != currentItem.endSection) {
                                                        actions.onCourseTimeAdjusted(currentItem.parentBlock, finalStart, finalEnd)
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .height(totalGridHeight).weight(1f)
                        .onSizeChanged { state.gridWidthPx = it.width.toFloat() }
                        .drawBehind {
                            if (style.hideGridLines) return@drawBehind
                            val cellWidth = size.width / displayDaysCount
                            for (i in 1..displayDaysCount) {
                                val x = i * cellWidth
                                drawLine(gridLineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = strokeWidthPx)
                            }
                            if (is24HourMode) {
                                for (i in 1..maxGridSections) {
                                    val y = i * sectionHeightPx
                                    drawLine(gridLineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = strokeWidthPx)
                                }
                            } else {
                                // 节次模式：横线画在每行边界（即 rowTops），最后一行底部由容器边界表示
                                for (i in 1 until maxGridSections) {
                                    val y = rowLayout.rowTops[i]
                                    drawLine(gridLineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = strokeWidthPx)
                                }
                            }
                        }
                        .drawWithContent {
                            drawContent()
                            if (currentTimeSection != null && viewState.todayIndex in 0 until displayDaysCount) {
                                val cellWidth = size.width / displayDaysCount
                                val y = sectionToPx(currentTimeSection).coerceIn(2.dp.toPx(), size.height - 2.dp.toPx())
                                val startX = viewState.todayIndex * cellWidth
                                val endX = startX + cellWidth
                                val dotRadius = 3.5.dp.toPx()
                                val lineWidth = 1.8.dp.toPx()
                                drawLine(
                                    color = currentTimeLineColor,
                                    start = Offset(startX + dotRadius, y),
                                    end = Offset(endX - 1.dp.toPx(), y),
                                    strokeWidth = lineWidth,
                                    cap = StrokeCap.Round
                                )
                                drawCircle(
                                    color = currentTimeDotBorderColor,
                                    radius = dotRadius + 1.2.dp.toPx(),
                                    center = Offset(startX + dotRadius, y)
                                )
                                drawCircle(
                                    color = currentTimeLineColor,
                                    radius = dotRadius,
                                    center = Offset(startX + dotRadius, y)
                                )
                            }
                        }
                        .pointerInput(displayDaysCount, sectionHeightPx, viewState.firstDayOfWeek, maxGridSections, is24HourMode, state.expandedItem, rowLayout) {
                            detectTapGestures { offset ->
                                if (state.expandedItem != null) {
                                    state.expandedItem = null
                                    actions.onHoldStateChanged(false)
                                    return@detectTapGestures
                                }
                                val dayIdx = (offset.x / (size.width / displayDaysCount)).toInt().coerceIn(0, displayDaysCount - 1)
                                // 节次模式逐行高度不等高，按 rowTops 反查行号（24 小时模式仍为 原算法）
                                val secIdx = pxToRowIndex(offset.y)
                                // 节次模式：格索引 0 基 → 大节号 1 基，回退成原来的算法
                                actions.onGridCellClicked(mapDisplayIndexToDay(dayIdx, viewState.firstDayOfWeek), if (is24HourMode) secIdx else (secIdx + 1))
                            }
                        }
                ) { measurables, constraints ->
                    val cellWidth = constraints.maxWidth / displayDaysCount
                    val minGapPx = if (is24HourMode) 0f else with(density) { 30.dp.toPx() }

                    val placeables = measurables.mapIndexed { index, measurable ->
                        val item = singleSchedulables[index]
                        val isExpanded = state.expandedItem != null && state.expandedItem?.parentBlock === item.parentBlock

                        // 节次模式：高度 = (行内结束比例 - 行内开始比例) × 该行行高 = 课程时长 × pxPerMinute
                        val originalHeightPx = blockHeightPx(item.startSection, item.endSection).toInt()

                        var calculatedHeightPx = originalHeightPx
                        if (isExpanded) {
                            if (state.isTopHandleDragging || state.topHandleDragOffsetY != 0f) {
                                calculatedHeightPx = (originalHeightPx - state.topHandleDragOffsetY.roundToInt()).coerceAtLeast(minGapPx.toInt())
                            } else if (state.isBottomHandleDragging || state.bottomHandleDragOffsetY != 0f) {
                                calculatedHeightPx = (originalHeightPx + state.bottomHandleDragOffsetY.roundToInt()).coerceAtLeast(minGapPx.toInt())
                            }
                        }

                        measurable.measure(
                            Constraints.fixed(
                                (cellWidth / if (isExpanded) 1 else item.subColumnCount),
                                calculatedHeightPx
                            )
                        )
                    }

                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeables.forEachIndexed { index, placeable ->
                            val item = singleSchedulables[index]
                            val isExpanded = state.expandedItem != null && state.expandedItem?.parentBlock === item.parentBlock
                            val isMoving = state.activeMoveIntent != null && state.activeMoveIntent?.parentBlock === item.parentBlock

                            val originalX = item.columnIndex * cellWidth + (if (isExpanded) 0 else item.subColumnIndex * (cellWidth / item.subColumnCount))
                            // 基准 y：行顶部 + 行内比例 × 该行行高（24 小时模式下等于 单格高 × section）
                            val originalY = sectionToPx(item.startSection).toInt()

                            var xPosition = originalX
                            var yPosition = originalY

                            if (isMoving) {
                                val intent = state.activeMoveIntent
                                if (intent != null) {
                                    val intentOriginalX = item.columnIndex * cellWidth
                                    val intentOriginalY = sectionToPx(intent.initialStartSection).toInt()
                                    xPosition = (intentOriginalX + state.bodyDragOffsetX).toInt()
                                    yPosition = (intentOriginalY + state.bodyDragOffsetY).toInt()
                                }
                            } else if (isExpanded) {
                                if (state.isTopHandleDragging || state.topHandleDragOffsetY != 0f) {
                                    val originalHeightPx = blockHeightPx(item.startSection, item.endSection).toInt()
                                    yPosition = if (originalHeightPx - state.topHandleDragOffsetY >= minGapPx) {
                                        (originalY + state.topHandleDragOffsetY).toInt()
                                    } else {
                                        (originalY + (originalHeightPx - minGapPx)).toInt()
                                    }
                                }
                            }

                            placeable.placeRelative(xPosition, yPosition)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 节次模式的「逐行高度」布局结果（单位：像素）：
 * [rowHeights] = 每行行高（= 该行大节窗口时长 × pxPerMinute）；
 * [rowTops] = 每行顶部 y（rowTops[0] = 0）；
 * [totalHeightPx] = 整个网格高度 = 最后一行顶部 + 最后一行行高
 */
private data class RowHeightLayout(
    val rowHeights: List<Float>,
    val rowTops: List<Float>,
    val totalHeightPx: Float
)
