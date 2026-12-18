package com.xingheyuzhuan.shiguangschedule.ui.schedule

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.xingheyuzhuan.shiguangschedule.Destination
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTable
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.ScheduleModeProto
import com.xingheyuzhuan.shiguangschedule.navigation.AddEditCourseChannel
import com.xingheyuzhuan.shiguangschedule.navigation.PresetCourseData
import com.xingheyuzhuan.shiguangschedule.tool.buildScheduleImageFileName
import com.xingheyuzhuan.shiguangschedule.tool.saveImageToCache
import com.xingheyuzhuan.shiguangschedule.ui.components.CourseTablePickerDialog
import com.xingheyuzhuan.shiguangschedule.ui.components.ShareDialog
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.CourseDetailBottomSheet
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.FloatingCourseBar
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.ScheduleGrid
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.ScheduleGridActions
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.ScheduleGridStyleComposed
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.ScheduleGridViewState
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.WeekSelectorBottomSheet
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.rememberScheduleGridState
import com.xingheyuzhuan.shiguangschedule.ui.components.NextClassBar
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.viewmodel.koinViewModel
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.action_select_table
import shiguangschedule.shared.generated.resources.arrow_drop_down_24px
import shiguangschedule.shared.generated.resources.format_week_display
import shiguangschedule.shared.generated.resources.image_24px
import shiguangschedule.shared.generated.resources.snackbar_add_course_within_semester
import shiguangschedule.shared.generated.resources.swap_horiz_24px
import shiguangschedule.shared.generated.resources.title_current_week
import shiguangschedule.shared.generated.resources.title_semester_not_set
import shiguangschedule.shared.generated.resources.title_vacation
import shiguangschedule.shared.generated.resources.title_vacation_until_start
import kotlin.time.Clock

private const val INFINITE_PAGER_CENTER = Int.MAX_VALUE / 2

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun WeeklyScheduleScreen(
    onNavigate: (Destination) -> Unit,
    /** 压栈式跳转：返回键能退回本页（用于倒计时条跳今日课表） */
    onNavigatePushed: (Destination) -> Unit = onNavigate,
    onBack: () -> Unit,
    onNavHideFractionChanged: (Float) -> Unit = {},
    viewModel: WeeklyScheduleViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val nextClass by viewModel.nextClass.collectAsStateWithLifecycle()

    val today = remember {
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    }

    val coroutineScope = rememberCoroutineScope()
    val snackbarMsg = stringResource(Res.string.snackbar_add_course_within_semester)

    val pagerState = rememberPagerState(
        initialPage = INFINITE_PAGER_CENTER,
        pageCount = { Int.MAX_VALUE }
    )

    fun getPreviousOrSameDay(date: LocalDate, targetDayOfWeek: DayOfWeek): LocalDate {
        var current = date
        while (current.dayOfWeek != targetDayOfWeek) {
            current = current.plus(-1, DateTimeUnit.DAY)
        }
        return current
    }

    // 当前课表页的起始日期（按 firstDayOfWeek 对齐，不一定是周一）。
    // 节假日判断/取消都依赖它，必须与界面上真实显示的日期一致。
    var currentPageStartDate by remember { mutableStateOf<LocalDate?>(null) }

    val naturalWeek = uiState.currentWeekNumber
    val totalWeeks = uiState.totalWeeks
    val isFloating = uiState.floatingCourse != null
    val snapDistance = remember(naturalWeek, totalWeeks, isFloating) {
        if (isFloating && naturalWeek != null) {
            val minPage = INFINITE_PAGER_CENTER + 1 - naturalWeek
            val maxPage = INFINITE_PAGER_CENTER + totalWeeks - naturalWeek
            object : PagerSnapDistance {
                override fun calculateTargetPage(
                    startPage: Int, suggestedTargetPage: Int, velocity: Float, pageSize: Int, pageSpacing: Int
                ): Int = suggestedTargetPage.coerceIn(startPage - 1, startPage + 1).coerceIn(minPage, maxPage)
            }
        } else PagerSnapDistance.atMost(1)
    }

    // 低速松手时 Pager 可能直接吸附到最近的页，也要限制最终落页。
    LaunchedEffect(isFloating, naturalWeek, totalWeeks) {
        if (!isFloating || naturalWeek == null) return@LaunchedEffect
        val availablePages = (INFINITE_PAGER_CENTER + 1 - naturalWeek)..
            (INFINITE_PAGER_CENTER + totalWeeks - naturalWeek)
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page !in availablePages) pagerState.scrollToPage(page.coerceIn(availablePages))
        }
    }

    LaunchedEffect(uiState.firstDayOfWeek, naturalWeek, totalWeeks, isFloating) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { pageIndex ->
                val pageOffset = pageIndex - INFINITE_PAGER_CENTER
                if (isFloating && naturalWeek != null && naturalWeek + pageOffset !in 1..totalWeeks) return@collect
                val offsetWeeks = pageOffset.toLong()
                val firstDay = DayOfWeek(uiState.firstDayOfWeek)
                val thisMonday = getPreviousOrSameDay(today, firstDay)
                val targetMonday = thisMonday.plus(offsetWeeks * 7, DateTimeUnit.DAY)
                currentPageStartDate = targetMonday
                viewModel.updatePagerDate(targetMonday)
            }
    }

    var showWeekSelector by remember { mutableStateOf(false) }
    var showTableSwitcher by remember { mutableStateOf(false) }
    var isGridHolding by remember { mutableStateOf(false) }
    var selectedBlockForDetail by remember { mutableStateOf<MergedCourseBlock?>(null) }

    val composedStyle by remember(uiState.style) {
        derivedStateOf { with(ScheduleGridStyleComposed) { uiState.style.toComposedStyle() } }
    }

    val floatingCourse = uiState.floatingCourse

    val floatingDuration by remember(floatingCourse, composedStyle.scheduleMode) {
        derivedStateOf {
            if (floatingCourse != null) {
                val start = floatingCourse.course.startSection?.toFloat() ?: 1f
                val end = floatingCourse.course.endSection?.toFloat() ?: 1f

                if (composedStyle.scheduleMode == ScheduleModeProto.TIME_24H_MODE) {
                    (end - start).coerceAtLeast(1.0f)
                } else {
                    (end - start + 1f).coerceAtLeast(1.0f)
                }
            } else {
                1.0f
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val gridScrollState = rememberScrollState()

    val customTextColor = composedStyle.pageTextColor ?: MaterialTheme.colorScheme.onSurface
    val customSubTextColor = customTextColor.copy(alpha = 0.7f)

    val displayTitle = when {
        !uiState.isSemesterSet || uiState.semesterStartDate == null -> {
            stringResource(Res.string.title_semester_not_set)
        }
        uiState.daysUntilStart > 0 -> {
            stringResource(Res.string.title_vacation_until_start, uiState.daysUntilStart.toString())
        }
        uiState.weekIndexInPager != null && uiState.weekIndexInPager!! in 1..uiState.totalWeeks -> {
            stringResource(Res.string.title_current_week, uiState.weekIndexInPager.toString())
        }
        else -> {
            stringResource(Res.string.title_vacation)
        }
    }

    val collapseFraction = scrollBehavior.state.collapsedFraction
    val navHideFraction = if (floatingCourse != null) 1f else collapseFraction

    LaunchedEffect(navHideFraction) {
        onNavHideFractionChanged(navHideFraction)
    }

    val systemNavigationBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dynamicBottomOffset = systemNavigationBarInset + (88.dp * (1f - navHideFraction))

    // 用于「课表导出为图片」：
    // 当前可见页会把自己的捕获函数注册进来（必须按页区分，见下方 ScheduleGrid 处的说明）
    val exportScope = rememberCoroutineScope()
    var pageCapture by remember { mutableStateOf<suspend () -> ImageBitmap?>({ null }) }
    var exportSharePath by remember { mutableStateOf<String?>(null) }

    // 导出当前课表为 PNG，并弹出分享
    val onExportImage: () -> Unit = {
        exportScope.launch {
            try {
                val capture = pageCapture
                val bitmap = capture.invoke()
                if (bitmap == null) {
                    snackbarHostState.showSnackbar("课表还没准备好，请稍后再试")
                    return@launch
                }
                val fileName = buildScheduleImageFileName(
                    weekLabel = uiState.weekIndexInPager?.let { "第${it}周" }
                )
                val path = saveImageToCache(bitmap, fileName)
                if (path != null) {
                    exportSharePath = path
                } else {
                    snackbarHostState.showSnackbar("图片保存失败，请重试")
                }
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("导出失败：${e.message ?: "未知错误"}")
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (composedStyle.backgroundImagePath.isNotEmpty()) {
            AsyncImage(
                model = composedStyle.backgroundImagePath,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                CenterAlignedTopAppBar(
                    navigationIcon = {
                        if (uiState.isSemesterSet &&
                            uiState.currentWeekNumber != null &&
                            pagerState.currentPage != INFINITE_PAGER_CENTER
                        ) {
                            Surface(
                                onClick = {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(INFINITE_PAGER_CENTER)
                                    }
                                },
                                modifier = Modifier.padding(start = 12.dp),
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shadowElevation = 0.dp,
                                tonalElevation = 0.dp
                            ) {
                                Text(
                                    text = "回本周",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    },
                    title = {
                        Surface(
                            onClick = {
                                if (!uiState.isSemesterSet || uiState.semesterStartDate == null) {
                                    onNavigate(Destination.Settings)
                                } else {
                                    showWeekSelector = true
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (composedStyle.backgroundImagePath.isNotEmpty()) {
                                MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLowest
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
                            shadowElevation = 0.dp,
                            tonalElevation = 0.dp
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 16.dp, end = 10.dp, top = 6.dp, bottom = 6.dp)
                            ) {
                                Text(
                                    text = displayTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = customTextColor
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = vectorResource(Res.drawable.arrow_drop_down_24px),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = customSubTextColor
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = onExportImage) {
                            Icon(
                                imageVector = vectorResource(Res.drawable.image_24px),
                                contentDescription = "导出为图片",
                                tint = customTextColor
                            )
                        }
                        IconButton(onClick = { showTableSwitcher = true }) {
                            Icon(
                                imageVector = vectorResource(Res.drawable.swap_horiz_24px),
                                contentDescription = stringResource(Res.string.action_select_table),
                                tint = customTextColor
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                    scrollBehavior = scrollBehavior
                )
            },
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = dynamicBottomOffset)
                )
            }
        ) { scaffoldInnerPadding ->

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = scaffoldInnerPadding.calculateStartPadding(LayoutDirection.Ltr),
                        top = scaffoldInnerPadding.calculateTopPadding(),
                        end = scaffoldInnerPadding.calculateEndPadding(LayoutDirection.Ltr)
                    )
            ) {
                // 顶部「下一节课」提示条（只占一行，不遮挡课表）
                NextClassBar(
                    state = nextClass.state,
                    nowMinutes = nextClass.nowMinutes,
                    // 用压栈式跳转，否则进了今日课表就退不回课表页
                    onClick = { onNavigatePushed(Destination.TodaySchedule) }
                )

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1,
                    flingBehavior = PagerDefaults.flingBehavior(pagerState, pagerSnapDistance = snapDistance),
                    userScrollEnabled = !isGridHolding
                ) { pageIndex ->

                val pageMondayDate = remember(pageIndex, uiState.firstDayOfWeek) {
                    val offsetWeeks = (pageIndex - INFINITE_PAGER_CENTER).toLong()
                    val firstDay = DayOfWeek(uiState.firstDayOfWeek)
                    getPreviousOrSameDay(today, firstDay).plus(offsetWeeks * 7, DateTimeUnit.DAY)
                }

                val pageYearString = remember(pageMondayDate) {
                    pageMondayDate.year.toString()
                }

                val pageDateStrings = remember(pageMondayDate) {
                    (0..6).map { i ->
                        val d = pageMondayDate.plus(i.toLong(), DateTimeUnit.DAY)
                        val month = d.month.number.toString().padStart(2, '0')
                        val day = d.day.toString().padStart(2, '0')
                        "$month-$day"
                    }
                }

                val pageTodayIndex = remember(pageMondayDate) {
                    val weekDates = (0..6).map { pageMondayDate.plus(it.toLong(), DateTimeUnit.DAY) }
                    weekDates.indexOf(today)
                }

                // 这一页每天的完整日期（yyyy-MM-dd，按列显示顺序），用于判断节假日
                val pageFullDates = remember(pageMondayDate) {
                    (0..6).map { i -> pageMondayDate.plus(i.toLong(), DateTimeUnit.DAY).toString() }
                }

                val pageCourses = uiState.courseCache[pageMondayDate.toString()] ?: emptyList()
                val gridState = rememberScheduleGridState(gridScrollState = gridScrollState)

                val weekIndex = naturalWeek?.let { it + (pageIndex - INFINITE_PAGER_CENTER) }
                val weekStr = if (weekIndex != null && weekIndex in 1..totalWeeks) {
                    stringResource(Res.string.format_week_display, weekIndex)
                } else {
                    null
                }

                val gridViewState = remember(
                    pageDateStrings,
                    pageYearString,
                    uiState,
                    pageCourses,
                    pageTodayIndex,
                    weekStr,
                    nextClass.nowMinutes
                ) {
                    ScheduleGridViewState(
                        dates = pageDateStrings,
                        currentYear = pageYearString,
                        currentWeek = weekStr,
                        timeSlots = uiState.timeSlots,
                        mergedCourses = pageCourses,
                        showWeekends = uiState.showWeekends,
                        todayIndex = pageTodayIndex,
                        firstDayOfWeek = uiState.firstDayOfWeek,
                        currentSectionIndex = if (pageTodayIndex >= 0) uiState.currentSectionIndex else -1,
                        fullDates = pageFullDates,
                        holidayDates = uiState.skippedDates,
                        currentMinutes = if (pageTodayIndex >= 0) nextClass.nowMinutes else null
                    )
                }

                val gridActions = remember(uiState, floatingDuration, snackbarMsg, pageIndex, weekIndex) {
                    object : ScheduleGridActions {
                        override fun onCourseBlockClicked(block: MergedCourseBlock) {
                            selectedBlockForDetail = block
                        }

                        override fun onGridCellClicked(day: Int, section: Int) {
                            if (floatingCourse != null) {
                                if (pageIndex != pagerState.settledPage || pageMondayDate != uiState.pagerMondayDate) return
                                val targetWeek = weekIndex?.takeIf { it in 1..totalWeeks } ?: return
                                val startSec = section.toFloat()
                                val endSec = if (composedStyle.scheduleMode == ScheduleModeProto.TIME_24H_MODE) {
                                    startSec + floatingDuration
                                } else {
                                    startSec + floatingDuration - 1f
                                }

                                coroutineScope.launch {
                                    viewModel.updateCourseTimeByFloatingGesture(
                                        targetWeek = targetWeek,
                                        targetDay = day,
                                        startSection = startSec,
                                        endSection = endSec
                                    )
                                }
                            } else {
                                val currentWeek = uiState.weekIndexInPager ?: 0
                                val isCurrentPageValid = currentWeek in 1..uiState.totalWeeks

                                if (isCurrentPageValid) {
                                    coroutineScope.launch {
                                        val currentWeekSet = setOf(currentWeek)
                                        val presetData = if (composedStyle.scheduleMode == ScheduleModeProto.TIME_24H_MODE) {
                                            val startHour = section.coerceIn(0, 23)
                                            val endHour = (startHour + 1) % 24

                                            val startTimeStr = "${startHour.toString().padStart(2, '0')}:00"
                                            val endTimeStr = "${endHour.toString().padStart(2, '0')}:00"

                                            PresetCourseData(
                                                day = day,
                                                isCustomTime = true,
                                                customStartTime = startTimeStr,
                                                customEndTime = endTimeStr,
                                                presetWeeks = currentWeekSet
                                            )
                                        } else {
                                            PresetCourseData(
                                                day = day,
                                                startSection = section,
                                                endSection = section,
                                                isCustomTime = false,
                                                presetWeeks = currentWeekSet
                                            )
                                        }

                                        AddEditCourseChannel.sendEvent(presetData)
                                        onNavigate(Destination.AddEditCourse())
                                    }
                                } else {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(snackbarMsg)
                                    }
                                }
                            }
                        }

                        override fun onTimeSlotClicked() {
                            onNavigate(Destination.TimeScheduleManagement)
                        }

                        override fun onHoldStateChanged(isHolding: Boolean) {
                            isGridHolding = isHolding
                        }

                        override fun onCourseMovedWithinGrid(
                            block: MergedCourseBlock,
                            newDay: Int,
                            newStartSection: Float,
                            newEndSection: Float
                        ) {
                            val currentWeek = uiState.weekIndexInPager ?: 0
                            if (currentWeek in 1..uiState.totalWeeks) {
                                block.courses.firstOrNull()?.course?.id?.let { courseId ->
                                    coroutineScope.launch {
                                        viewModel.updateCourseTimeByGesture(
                                            courseId = courseId,
                                            targetDay = newDay,
                                            startSection = newStartSection,
                                            endSection = newEndSection
                                        )
                                    }
                                }
                            } else {
                                coroutineScope.launch { snackbarHostState.showSnackbar(snackbarMsg) }
                            }
                        }

                        override fun onCourseTimeAdjusted(
                            block: MergedCourseBlock,
                            newStart: Float,
                            newEnd: Float
                        ) {
                            val currentWeek = uiState.weekIndexInPager ?: 0
                            if (currentWeek in 1..uiState.totalWeeks) {
                                block.courses.firstOrNull()?.course?.id?.let { courseId ->
                                    coroutineScope.launch {
                                        viewModel.updateCourseTimeByGesture(
                                            courseId = courseId,
                                            targetDay = block.day,
                                            startSection = newStart,
                                            endSection = newEnd
                                        )
                                    }
                                }
                            } else {
                                coroutineScope.launch { snackbarHostState.showSnackbar(snackbarMsg) }
                            }
                        }

                        override fun onInitiateFloatingMode(block: MergedCourseBlock) {
                            val targetCourseWrapper = block.courses.firstOrNull()
                            val currentWeek = weekIndex?.takeIf { it in 1..totalWeeks }
                            if (targetCourseWrapper != null && currentWeek != null) {
                                viewModel.enterFloatingMode(
                                    course = targetCourseWrapper,
                                    sourceWeek = currentWeek
                                )
                            }
                        }
                    }
                }

                // 录制当前页课表，用于「导出为图片」。
                // 注意：必须「每页一个 GraphicsLayer」——HorizontalPager 会同时渲染相邻页，
                // 共用一个 Layer 会导致两页互相覆盖，滑动时课表会整片消失。
                val pageGraphicsLayer = rememberGraphicsLayer()
                // 当前页把捕获函数注册进去；切页时由新页面覆盖
                LaunchedEffect(pageGraphicsLayer, pagerState.currentPage, pageIndex) {
                    if (pagerState.currentPage == pageIndex) {
                        pageCapture = { pageGraphicsLayer.toImageBitmap() }
                    }
                }
                Box(
                    modifier = Modifier.fillMaxSize().drawWithContent {
                        pageGraphicsLayer.record { this@drawWithContent.drawContent() }
                        drawLayer(pageGraphicsLayer)
                    }
                ) {
                    ScheduleGrid(
                        state = gridState,
                        viewState = gridViewState,
                        actions = gridActions,
                        style = composedStyle,
                        modifier = Modifier.padding(bottom = systemNavigationBarInset)
                    )
                }
                }
            }
        }

        FloatingCourseBar(
            floatingCourse = floatingCourse,
            onCancelClick = { viewModel.exitFloatingMode() },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp + systemNavigationBarInset)
        )
    }

    // 周次选择弹窗
    if (showWeekSelector) {
        WeekSelectorBottomSheet(
            totalWeeks = uiState.totalWeeks,
            currentWeek = uiState.currentWeekNumber ?: 1,
            selectedWeek = uiState.weekIndexInPager ?: (uiState.currentWeekNumber ?: 1),
            onWeekSelected = { week ->
                if (week in 1..totalWeeks && naturalWeek != null) {
                    val targetPage = INFINITE_PAGER_CENTER + (week - naturalWeek)
                    coroutineScope.launch { pagerState.animateScrollToPage(targetPage) }
                }
                showWeekSelector = false
            },
            onDismissRequest = { showWeekSelector = false }
        )
    }

    // 课表切换弹窗
    if (showTableSwitcher) {
        CourseTablePickerDialog(
            title = stringResource(Res.string.action_select_table),
            onDismissRequest = { showTableSwitcher = false },
            onTableSelected = { table: CourseTable ->
                viewModel.switchCourseTable(table.id)
                showTableSwitcher = false
            }
        )
    }

    // 课程详情弹窗
    if (selectedBlockForDetail != null) {
        val selectedBlock = selectedBlockForDetail!!
        // 缓存的 block 不带节假日标记（标记在渲染层按列日期算），
        // 所以这里按「点击的课程 + 当前页起始日」重新算一次，
        // 否则详情里的「取消节假日」按钮永远不显示。
        val selectedDate: String? = currentPageStartDate?.let { start ->
            val firstDay = uiState.firstDayOfWeek
            val offset = ((selectedBlock.day - firstDay) + 7) % 7
            start.plus(offset.toLong(), DateTimeUnit.DAY).toString()
        }
        val selectedIsHoliday = selectedDate != null && uiState.skippedDates.contains(selectedDate)

        val detailWeek = uiState.weekIndexInPager?.takeIf { it in 1..uiState.totalWeeks }
        CourseDetailBottomSheet(
            block = selectedBlock,
            onDismissRequest = { selectedBlockForDetail = null },
            onEditClick = { courseId ->
                selectedBlockForDetail = null
                onNavigate(Destination.AddEditCourse(courseId = courseId))
            },
            onUpdateRemark = { courseId, remark ->
                viewModel.updateCourseRemark(courseId, remark)
            },
            onSingleTweakClick = if (detailWeek != null) {
                { courseWrapper ->
                    selectedBlockForDetail = null
                    viewModel.enterFloatingMode(course = courseWrapper, sourceWeek = detailWeek)
                }
            } else null,
            currentWeek = detailWeek,
            onCancelHoliday = if (selectedIsHoliday) {
                {
                    // 取消的是「这一整天」，该日期下所有课一起恢复
                    viewModel.cancelHolidayFor(selectedBlock, currentPageStartDate!!)
                    selectedBlockForDetail = null
                }
            } else null,
            onMarkHoliday = if (!selectedIsHoliday) {
                {
                    viewModel.markHolidayFor(selectedBlock, currentPageStartDate!!)
                    selectedBlockForDetail = null
                }
            } else null
        )
    }

    // 课表导出为图片后：提示保存成功并可分享
    exportSharePath?.let { path ->
        ShareDialog(
            filePath = path,
            mimeType = "image/png",
            onDismiss = { exportSharePath = null }
        )
    }
}