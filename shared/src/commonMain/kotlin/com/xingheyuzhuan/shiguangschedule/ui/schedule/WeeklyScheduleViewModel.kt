package com.xingheyuzhuan.shiguangschedule.ui.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableConfig
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseWithWeeks
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.data.model.AppSettingsModel
import com.xingheyuzhuan.shiguangschedule.data.model.ScheduleGridStyle
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseTableRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseConversionRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.StyleSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.TimeScheduleRepository
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.ScheduleGridStyleComposed.Companion.toComposedStyle
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.ScheduleModeProto
import com.xingheyuzhuan.shiguangschedule.tool.NextClassCalculator
import com.xingheyuzhuan.shiguangschedule.tool.NextClassCandidate
import com.xingheyuzhuan.shiguangschedule.tool.NextClassState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.koin.core.annotation.KoinViewModel
import kotlin.math.abs
import kotlin.time.Clock

// 节次模式：单个大节「时间窗口」的最小时长（分钟）。
// 某个大节只有一门课（或起止异常）时用它兜底，避免除零
private const val MIN_SECTION_WINDOW_MINUTES = 45

/**
 * 课表展示块：封装单次或冲突课程
 * startSection/endSection：逻辑偏移量（0 基，0.0 = 网格最顶端 = 第 1 大节顶部 / 24 小时模式下的 00:00）。
 * 节次模式下 = 行号 + 行内按真实时间比例（例如 0.77 = 第 1 大节窗口内 77% 的位置）
 */
data class MergedCourseBlock(
    val day: Int,
    val startSection: Float,
    val endSection: Float,
    val courses: List<CourseWithWeeks>,
    val needsProportionalRendering: Boolean = false,
    val isVisualDemoted: Boolean = false,
    /** 该课所在日期是节假日（来自设置里的节假日信息） */
    val isHoliday: Boolean = false,
    val nonActiveRanges: List<Pair<Float, Float>> = emptyList(),
    val clusterCourses: List<CourseWithWeeks> = emptyList(),
    /** 该课所在大节的窗口起止（当天第几分钟），用于左列显示该大节的真实时间范围 */
    val rowWindowStartMinutes: Int? = null,
    val rowWindowEndMinutes: Int? = null
)

data class WeeklyScheduleUiState(
    val style: ScheduleGridStyle = ScheduleGridStyle(),
    val showWeekends: Boolean = true,
    val totalWeeks: Int = 20,
    val timeSlots: List<TimeSlot> = emptyList(),
    val courseCache: Map<String, List<MergedCourseBlock>> = emptyMap(),
    val currentMergedCourses: List<MergedCourseBlock> = emptyList(),
    val isSemesterSet: Boolean = false,
    val semesterStartDate: LocalDate? = null,
    val firstDayOfWeek: Int = DayOfWeek.MONDAY.isoDayNumber,
    val weekIndexInPager: Int? = null,
    val currentWeekNumber: Int? = null,
    val pagerMondayDate: LocalDate = getTodayLocalDate().startOfWeek(DayOfWeek.MONDAY),
    val currentSectionIndex: Int = -1,
    val daysUntilStart: Long = 0,
    /** 设置里记录的节假日日期集合（yyyy-MM-dd），供课表按日期渲染淡化效果 */
    val skippedDates: Set<String> = emptySet(),
    val floatingCourse: CourseWithWeeks? = null,
    val floatingSourceWeek: Int? = null
)

/**
 * 规范化课程坐标的中间对象
 */
private data class NormalizedCourse(
    val raw: CourseWithWeeks,
    val start: Float,
    val end: Float
)

/**
 * 节次模式排版用的中间对象：
 * [row] = 课程所属大节的行号（0 基，即「大节号 - 1」）；
 * [minutes] = 该课的真实起止分钟（当天第几分钟），时间不可用时为 null
 */
private data class CourseTiming(
    val row: Int,
    val minutes: Pair<Int, Int>?
)

/** "HH:MM" → 当天第几分钟；格式不对返回 null */
internal fun parseMinuteOfDay(time: String?): Int? {
    if (time.isNullOrBlank()) return null
    val parsed = runCatching { LocalTime.parse(time.trim()) }.getOrNull() ?: return null
    return parsed.hour * 60 + parsed.minute
}

/** 错峰课程的节次决定行，实际时间只决定行内位置。仅在节次丢失或改时后重新匹配。 */
internal fun resolveCustomSections(
    slots: List<TimeSlot>,
    startSection: Int?,
    endSection: Int?,
    customStart: String?,
    customEnd: String?,
    timeChanged: Boolean = false
): IntRange {
    fun valid(number: Int?) = number != null && number in 1..slots.size && slots.any { it.number == number }
    val start = startSection?.takeIf { valid(it) || (slots.isEmpty() && it > 0) }
    val end = endSection?.takeIf { valid(it) || (slots.isEmpty() && it > 0) }
    if (!timeChanged && start != null && end != null && end >= start) return start..end

    val from = parseMinuteOfDay(customStart)
    val to = parseMinuteOfDay(customEnd)
    val candidates = slots.filter { it.number in 1..slots.size }
    val first = from?.let { minute ->
        candidates.mapNotNull { slot ->
            parseMinuteOfDay(slot.startTime)?.let { abs(it - minute) to slot.number }
        }.minByOrNull { it.first }?.second
    } ?: start ?: 1
    val last = to?.let { minute ->
        candidates.filter { it.number >= first }.mapNotNull { slot ->
            parseMinuteOfDay(slot.endTime)?.let { abs(it - minute) to slot.number }
        }.minByOrNull { it.first }?.second
    } ?: end?.takeIf { it >= first } ?: first
    return first..last
}

/**
 * 课程的真实起止分钟：优先自定义时间（错峰作息会给每门课写入 "HH:MM"），
 * 否则按 startSection/endSection 查作息时间槽；拿不到或起止异常时返回 null
 */
private fun realMinutesOf(
    customStart: String?,
    customEnd: String?,
    slotStart: String?,
    slotEnd: String?
): Pair<Int, Int>? {
    val start: Int?
    val end: Int?
    if (customStart != null && customEnd != null) {
        start = parseMinuteOfDay(customStart)
        end = parseMinuteOfDay(customEnd)
    } else {
        start = parseMinuteOfDay(slotStart)
        end = parseMinuteOfDay(slotEnd)
    }
    return if (start != null && end != null && end > start) start to end else null
}

/**
 * 辅助函数：获取当前系统时区的当前日期
 */
private fun getTodayLocalDate(): LocalDate {
    return Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
}

/**
 * 辅助函数：获取当前系统时区的当前时间
 */
private fun getCurrentLocalTime(): LocalTime {
    return Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).time
}

/**
 * 辅助扩展：计算当前日期所在周的起始日期（周一/周日等）
 */
private fun LocalDate.startOfWeek(firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY): LocalDate {
    val dayOfWeek = this.dayOfWeek.isoDayNumber
    val targetIso = firstDayOfWeek.isoDayNumber
    val diff = (dayOfWeek - targetIso + 7) % 7
    return this.minus(diff, DateTimeUnit.DAY)
}

/**
 * 辅助函数：格式化 LocalTime 为 HH:mm 格式
 */
private fun LocalTime.formatToHHmm(): String {
    val hourStr = hour.toString().padStart(2, '0')
    val minuteStr = minute.toString().padStart(2, '0')
    return "$hourStr:$minuteStr"
}

@OptIn(ExperimentalCoroutinesApi::class)
@KoinViewModel
class WeeklyScheduleViewModel(
    private val appSettingsRepository: AppSettingsRepository,
    private val courseTableRepository: CourseTableRepository,
    private val timeScheduleRepository: TimeScheduleRepository,
    private val styleSettingsRepository: StyleSettingsRepository,
    private val courseConversionRepository: CourseConversionRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(WeeklyScheduleUiState())
    val uiState: StateFlow<WeeklyScheduleUiState> = _uiState.asStateFlow()

    private val _pagerMondayDate = MutableStateFlow(
        getTodayLocalDate().startOfWeek(DayOfWeek.MONDAY)
    )

    private val appSettingsFlow = appSettingsRepository.getAppSettings()
    private val styleFlow = styleSettingsRepository.styleFlow

    private val courseTableConfigFlow = appSettingsFlow.flatMapLatest { settings ->
        val tableId = settings.currentCourseTableId
        if (tableId.isNotEmpty()) {
            appSettingsRepository.getCourseTableConfigFlow(tableId)
        } else {
            flowOf(null)
        }
    }

    private val clock = flow {
        while (true) {
            emit(Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()))
            delay(10_000)
        }
    }.shareIn(viewModelScope, SharingStarted.WhileSubscribed(), replay = 1)

    internal val nextClass = clock.map { it.date }.distinctUntilChanged().flatMapLatest { today ->
        appSettingsFlow.flatMapLatest { settings ->
            val configFlow = if (settings.currentCourseTableId.isEmpty()) flowOf(null)
                else appSettingsRepository.getCourseTableConfigFlow(settings.currentCourseTableId)
            configFlow.flatMapLatest { config ->
                combine(
                    clock.filter { it.date == today },
                    observeNextClassDays(today, config, settings.skippedDates, appSettingsRepository,
                        courseTableRepository, timeScheduleRepository)
                ) { now, (todaySchedule, tomorrowSchedule) ->
                    val nowMinutes = now.hour * 60 + now.minute
                    NextClassBarState(nextClassState(todaySchedule, tomorrowSchedule, nowMinutes), nowMinutes)
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), NextClassBarState())

    private val timeSlotsFlow = combine(
        appSettingsFlow,
        _pagerMondayDate
    ) { settings, pagerDate ->
        val tableId = settings.currentCourseTableId
        val today = getTodayLocalDate()
        val isCurrentWeek = today.daysUntil(pagerDate) in -6..0
        val targetDateForSidebar = if (isCurrentWeek) today else pagerDate
        tableId to targetDateForSidebar
    }.flatMapLatest { (tableId, targetDate) ->
        if (tableId.isNotEmpty()) {
            timeScheduleRepository.observeEffectiveTimeSlots(tableId, targetDate)
        } else {
            flowOf(emptyList())
        }
    }

    private val currentCoursesFlow = combine(
        _pagerMondayDate,
        appSettingsFlow,
        courseTableConfigFlow,
        styleFlow
    ) { date, settings, config, style ->
        val tableId = settings.currentCourseTableId
        val mode = style.toComposedStyle().scheduleMode

        if (config != null && tableId.isNotEmpty()) {
            val today = getTodayLocalDate()
            val keys = listOf(date.minus(1, DateTimeUnit.WEEK), date, date.plus(1, DateTimeUnit.WEEK))

            combine(keys.map { day ->
                val pageWeekNum = appSettingsRepository.getWeekIndexAtDate(
                    targetDate = day,
                    startDateStr = config.semesterStartDate,
                    firstDayOfWeekInt = config.firstDayOfWeek
                )

                val isWithinSemester = pageWeekNum != null && pageWeekNum in 1..config.semesterTotalWeeks

                val coursesFlow = if (settings.showNonCurrentWeekCourses && isWithinSemester) {
                    courseTableRepository.getCoursesWithWeeksByTableId(tableId).map { allCourses ->
                        allCourses.filter { cw ->
                            cw.weeks.any { it.weekNumber >= pageWeekNum }
                        }
                    }
                } else {
                    courseTableRepository.getCoursesWithWeeksByDate(tableId, day, config)
                }

                val isCurrentWeekWindow = day == today.startOfWeek(DayOfWeek(config.firstDayOfWeek))
                val targetDateForSlots = if (isCurrentWeekWindow) today else day
                val daySlotsFlow = timeScheduleRepository.observeEffectiveTimeSlots(tableId, targetDateForSlots)

                combine(coursesFlow, daySlotsFlow) { courses, daySlots ->
                    day.toString() to CourseLayout.mergeCourses(courses, daySlots, pageWeekNum ?: -1, mode)
                }
            }) { results -> results.toMap() }
        } else {
            flowOf(emptyMap())
        }
    }.flatMapLatest { it }

    init {
        viewModelScope.launch {
            val configAndTimeFlow = combine(
                appSettingsFlow,
                courseTableConfigFlow,
                styleFlow,
                _pagerMondayDate
            ) { settings, config, style, mondayDate ->
                ScheduleConfigPackage(settings, config, style, mondayDate)
            }

            combine(configAndTimeFlow, currentCoursesFlow, timeSlotsFlow) { configPkg, cache, timeSlots ->
                val config = configPkg.config
                val startDate = config?.semesterStartDate?.let { LocalDate.parse(it) }
                val firstDayOfWeekInt = config?.firstDayOfWeek ?: DayOfWeek.MONDAY.isoDayNumber
                val totalWeeks = config?.semesterTotalWeeks ?: 20
                val today = getTodayLocalDate()

                val currentWeekNum = appSettingsRepository.getWeekIndexAtDate(
                    targetDate = today,
                    startDateStr = config?.semesterStartDate,
                    firstDayOfWeekInt = firstDayOfWeekInt
                )

                val weekIndex = appSettingsRepository.getWeekIndexAtDate(
                    targetDate = configPkg.mondayDate,
                    startDateStr = config?.semesterStartDate,
                    firstDayOfWeekInt = firstDayOfWeekInt
                )

                val currentSectionIndex = calculateCurrentSectionIndex(timeSlots)

                val daysUntil = if (startDate != null && today < startDate) {
                    today.daysUntil(startDate).toLong()
                } else 0L

                val previousState = _uiState.value

                // 节假日判断：设置里维护的节假日日期集合。
                //
                // 注意：这一周的「起始日」由 firstDayOfWeek 决定，不一定是周一。
                // 所以按 firstDay 对齐计算——否则把每周第一天设成周日时，
                // 日期会整体偏移一天，导致节假日永远匹配不上。
                val skipped = configPkg.settings.skippedDates

                /** 某一列（dayOfWeek）在「指定的那一周」里对应的日期 */
                fun dateInWeek(weekStart: LocalDate, dayOfWeek: Int): LocalDate {
                    val offset = ((dayOfWeek - firstDayOfWeekInt) + 7) % 7
                    return weekStart.plus(offset.toLong(), DateTimeUnit.DAY)
                }

                /** 查看中的那一周里，某列是否为节假日（用于课表淡化显示） */
                fun isHolidayDay(dayOfWeek: Int): Boolean =
                    skipped.contains(dateInWeek(configPkg.mondayDate, dayOfWeek).toString())

                val currentWeekRaw = cache[configPkg.mondayDate.toString()] ?: emptyList()
                val currentWeekMerged = currentWeekRaw.map { block ->
                    if (isHolidayDay(block.day)) block.copy(isHoliday = true) else block
                }

                WeeklyScheduleUiState(
                    style = configPkg.style,
                    showWeekends = config?.showWeekends ?: false,
                    totalWeeks = totalWeeks,
                    courseCache = cache,
                    currentMergedCourses = currentWeekMerged,
                    timeSlots = timeSlots,
                    isSemesterSet = startDate != null,
                    semesterStartDate = startDate,
                    firstDayOfWeek = firstDayOfWeekInt,
                    weekIndexInPager = weekIndex,
                    currentWeekNumber = currentWeekNum,
                    pagerMondayDate = configPkg.mondayDate,
                    currentSectionIndex = currentSectionIndex,
                    daysUntilStart = daysUntil,
                    skippedDates = skipped,
                    floatingCourse = previousState.floatingCourse,
                    floatingSourceWeek = previousState.floatingSourceWeek
                )
            }.collect { _uiState.value = it }
        }
    }

    private fun calculateCurrentSectionIndex(timeSlots: List<TimeSlot>): Int {
        if (timeSlots.isEmpty()) return -1
        val now = getCurrentLocalTime()
        val currentMinutes = now.hour * 60 + now.minute

        timeSlots.forEachIndexed { index, slot ->
            val startParts = slot.startTime.split(":")
            val endParts = slot.endTime.split(":")

            if (startParts.size == 2 && endParts.size == 2) {
                val startMinutes = startParts[0].toInt() * 60 + startParts[1].toInt()
                val endMinutes = endParts[0].toInt() * 60 + endParts[1].toInt()

                if (currentMinutes in startMinutes until endMinutes) {
                    return index + 1
                }
            }
        }
        return -1
    }

    fun updatePagerDate(newDate: LocalDate) = _pagerMondayDate.update { newDate }

    /**
     * 取消某个课程块所在日期的「节假日」标记。
     *
     * @param weekStartDate 该课表页的起始日期（由界面传入，因为它按 firstDayOfWeek 计算，
     *                      不一定是周一；用 ViewModel 里的固定周一会导致日期偏移）
     */
    fun cancelHolidayFor(block: MergedCourseBlock, weekStartDate: LocalDate) {
        viewModelScope.launch {
            val offset = ((block.day - _uiState.value.firstDayOfWeek) + 7) % 7
            val date = weekStartDate.plus(offset.toLong(), DateTimeUnit.DAY)
            appSettingsRepository.removeSkippedDate(date.toString())
        }
    }

    /** 手动把某个课程块所在日期标记为节假日 */
    fun markHolidayFor(block: MergedCourseBlock, weekStartDate: LocalDate) {
        viewModelScope.launch {
            val offset = ((block.day - _uiState.value.firstDayOfWeek) + 7) % 7
            val date = weekStartDate.plus(offset.toLong(), DateTimeUnit.DAY)
            appSettingsRepository.addSkippedDate(date.toString())
        }
    }

    fun updateCourseRemark(courseId: String, remark: String?) {
        viewModelScope.launch {
            courseTableRepository.updateCourseRemark(courseId, remark)
        }
    }

    fun switchCourseTable(tableId: String) {
        viewModelScope.launch {
            val currentSettings = appSettingsRepository.getAppSettingsOnce()
            val newSettings = currentSettings.copy(currentCourseTableId = tableId)
            appSettingsRepository.insertOrUpdateAppSettings(newSettings)
        }
    }

    /**
     * 反向坐标时间换算器
     * 将 Layout 的浮点偏移量 (0f..maxSection) 完美逆向转换为真实的物理 LocalTime
     */
    private fun gridScaleToTime(
        gridSection: Float,
        timeSlots: List<TimeSlot>,
        mode: ScheduleModeProto
    ): LocalTime {
        return when (mode) {
            ScheduleModeProto.TIME_24H_MODE -> {
                val totalMinutes = (gridSection * 60f).toInt().coerceIn(0, 24 * 60 - 1)
                val hour = totalMinutes / 60
                val minute = totalMinutes % 60
                LocalTime(hour, minute)
            }
            ScheduleModeProto.SECTION_MODE -> {
                if (timeSlots.isEmpty()) return LocalTime(8, 0)
                val sortedSlots = timeSlots.sortedBy { it.number }

                val targetScale = gridSection + 1.0f
                val integerPart = targetScale.toInt()
                val fraction = targetScale - integerPart

                val matchedSlot = sortedSlots.find { it.number == integerPart }
                if (matchedSlot != null) {
                    val sTime = LocalTime.parse(matchedSlot.startTime)
                    val eTime = LocalTime.parse(matchedSlot.endTime)
                    val totalDuration = (eTime.toSecondOfDay() - sTime.toSecondOfDay()) / 60
                    val addedMinutes = (fraction * totalDuration).toInt()
                    val totalSeconds = sTime.toSecondOfDay() + addedMinutes * 60
                    val finalHour = (totalSeconds / 3600) % 24
                    val finalMinute = (totalSeconds % 3600) / 60
                    LocalTime(finalHour, finalMinute)
                } else {
                    if (integerPart < sortedSlots.first().number) {
                        LocalTime.parse(sortedSlots.first().startTime)
                    } else {
                        LocalTime.parse(sortedSlots.last().endTime)
                    }
                }
            }
        }
    }

    /**
     * 进入跨周移动暂存状态
     */
    fun enterFloatingMode(course: CourseWithWeeks, sourceWeek: Int) {
        if (sourceWeek !in 1.._uiState.value.totalWeeks || course.weeks.none { it.weekNumber == sourceWeek }) return
        _uiState.update {
            it.copy(
                floatingCourse = course,
                floatingSourceWeek = sourceWeek
            )
        }
    }

    /**
     * 全清空或取消挂起队列
     */
    fun exitFloatingMode() {
        _uiState.update {
            it.copy(
                floatingCourse = null,
                floatingSourceWeek = null
            )
        }
    }

    /**
     * 配合跨周结算的最终持久化落地更新
     */
    fun updateCourseTimeByFloatingGesture(
        targetWeek: Int,
        targetDay: Int,
        startSection: Float,
        endSection: Float,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                val state = _uiState.value
                val courseWrapper = state.floatingCourse ?: return@launch
                val sourceWeek = state.floatingSourceWeek ?: return@launch
                if (targetWeek !in 1..state.totalWeeks) return@launch
                val mode = state.style.toComposedStyle().scheduleMode
                val slots = state.timeSlots

                val currentSettings = appSettingsRepository.getAppSettingsOnce()
                val tableId = currentSettings.currentCourseTableId
                if (tableId.isBlank()) return@launch

                val originalCourse = courseWrapper.course
                if (originalCourse.courseTableId != tableId) return@launch

                val updatedCourseForTime = if (mode == ScheduleModeProto.TIME_24H_MODE) {
                    val baseStartTime = gridScaleToTime(startSection, slots, mode)
                    val origStart = LocalTime.parse(originalCourse.customStartTime ?: "08:00")
                    val origEnd = LocalTime.parse(originalCourse.customEndTime ?: "09:00")
                    val originalDurationMinutes = ((origEnd.toSecondOfDay() - origStart.toSecondOfDay()) / 60).coerceAtLeast(1)
                    val newStartTime = baseStartTime
                    val startMinutesFromMidnight = newStartTime.hour * 60 + newStartTime.minute
                    val rawEndMinutes = startMinutesFromMidnight + originalDurationMinutes

                    val (finalEndTime, isTruncatedToMidnight) = if (rawEndMinutes >= 1440) {
                        LocalTime(23, 59) to true
                    } else {
                        val endSec = (newStartTime.toSecondOfDay() + originalDurationMinutes * 60) % (24 * 3600)
                        LocalTime(endSec / 3600, (endSec % 3600) / 60) to false
                    }
                    val calcStartSection = newStartTime.hour + 1

                    val finalEndSection = if (isTruncatedToMidnight) {
                        24
                    } else {
                        val calcEndSection = if (finalEndTime.minute > 0) finalEndTime.hour + 1 else finalEndTime.hour
                        if (calcEndSection == 0) 24 else calcEndSection
                    }

                    originalCourse.copy(
                        day = targetDay,
                        isCustomTime = true,
                        customStartTime = newStartTime.formatToHHmm(),
                        customEndTime = finalEndTime.formatToHHmm(),
                        startSection = calcStartSection.coerceIn(1, 24),
                        endSection = finalEndSection.coerceIn(1, 24)
                    )
                } else {
                    val newStartSection = startSection.toInt().coerceIn(1, slots.size)
                    val newEndSection = endSection.toInt().coerceIn(1, slots.size)
                    if (newStartSection > newEndSection) return@launch

                    rescheduleCourseSections(originalCourse, targetDay, newStartSection, newEndSection)
                }

                val isNoPositionChange = originalCourse.day == updatedCourseForTime.day &&
                        originalCourse.startSection == updatedCourseForTime.startSection &&
                        originalCourse.endSection == updatedCourseForTime.endSection &&
                        originalCourse.customStartTime == updatedCourseForTime.customStartTime &&
                        originalCourse.customEndTime == updatedCourseForTime.customEndTime

                if (sourceWeek == targetWeek && isNoPositionChange) {
                    return@launch
                }

                courseConversionRepository.captureRecoveryPoint(tableId, "拖拽前")
                courseTableRepository.moveCourseOccurrence(tableId, sourceWeek, targetWeek, updatedCourseForTime)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                _uiState.update {
                    it.copy(
                        floatingCourse = null,
                        floatingSourceWeek = null
                    )
                }
                onComplete()
            }
        }
    }

    /**
     * 统一持久化调度手势调课方法（拆分并更新单周/多周周次逻辑）
     */
    fun updateCourseTimeByGesture(
        courseId: String,
        targetDay: Int,
        startSection: Float,
        endSection: Float,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                val state = _uiState.value
                val mode = state.style.toComposedStyle().scheduleMode
                val slots = state.timeSlots
                val currentWeek = state.weekIndexInPager?.takeIf { it in 1..state.totalWeeks } ?: return@launch

                val currentSettings = appSettingsRepository.getAppSettingsOnce()
                val tableId = currentSettings.currentCourseTableId
                if (tableId.isBlank()) return@launch

                val allCoursesWithWeeks = courseTableRepository.getCoursesWithWeeksByTableId(tableId).firstOrNull() ?: return@launch
                val targetWrapper = allCoursesWithWeeks.find { it.course.id == courseId } ?: return@launch
                if (targetWrapper.weeks.none { it.weekNumber == currentWeek }) return@launch
                val originalCourse = targetWrapper.course

                val updatedCourseForTime = if (mode == ScheduleModeProto.TIME_24H_MODE) {
                    val newStartTime = gridScaleToTime(startSection, slots, mode)
                    val newEndTime = gridScaleToTime(endSection, slots, mode)

                    originalCourse.copy(
                        day = targetDay,
                        isCustomTime = true,
                        customStartTime = newStartTime.formatToHHmm(),
                        customEndTime = newEndTime.formatToHHmm(),
                        startSection = (startSection.toInt() + 1).coerceIn(1, 24),
                        endSection = (endSection.toInt() + 1).coerceIn(1, 24)
                    )
                } else {
                    val newStartSection = (startSection.toInt() + 1).coerceIn(1, slots.size)
                    val newEndSection = endSection.toInt().coerceIn(1, slots.size)
                    if (newStartSection > newEndSection) return@launch

                    rescheduleCourseSections(originalCourse, targetDay, newStartSection, newEndSection)
                }
                val isNoPositionChange = originalCourse.day == updatedCourseForTime.day &&
                        originalCourse.startSection == updatedCourseForTime.startSection &&
                        originalCourse.endSection == updatedCourseForTime.endSection &&
                        originalCourse.customStartTime == updatedCourseForTime.customStartTime &&
                        originalCourse.customEndTime == updatedCourseForTime.customEndTime

                if (isNoPositionChange) {
                    return@launch
                }

                courseConversionRepository.captureRecoveryPoint(tableId, "拖拽前")
                courseTableRepository.moveCourseOccurrence(tableId, currentWeek, currentWeek, updatedCourseForTime)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                onComplete()
            }
        }
    }

}

/** 周课表和样式预览共用同一套排版规则。 */
internal object CourseLayout {
    /**
     * 核心统一时间换算器：将任意 [LocalTime] 转化为网格上的 Float 纵坐标
     * @return 距离网格最顶部的浮点偏置量。
     *  24 小时模式为 1 基（1.0f = 00:00），行为保持不变。
     *  节次模式的位置已改为「大节窗口 + 行内按真实时间比例」，
     *  在 [mergeCourses] 里直接算出 0 基的「行号 + 比例」，不再走这个换算器。
     */
    private fun timeToGridScale(
        time: LocalTime,
        timeSlots: List<TimeSlot>,
        mode: ScheduleModeProto
    ): Float {
        return when (mode) {
            ScheduleModeProto.TIME_24H_MODE -> {
                val currentMinutes = time.hour * 60 + time.minute
                val hourOffset = currentMinutes.toFloat() / 60f
                1.0f + hourOffset
            }
            // 节次模式不再使用本换算器（保留分支只为 when 穷尽），返回 0 基原值兜底
            ScheduleModeProto.SECTION_MODE -> 0.0f
        }
    }

    fun mergeCourses(
        courses: List<CourseWithWeeks>,
        timeSlots: List<TimeSlot>,
        currentWeek: Int,
        mode: ScheduleModeProto = ScheduleModeProto.SECTION_MODE
    ): List<MergedCourseBlock> {
        if (timeSlots.isEmpty() && mode == ScheduleModeProto.SECTION_MODE) return emptyList()

        val is24HourMode = mode == ScheduleModeProto.TIME_24H_MODE
        // 节次模式：行数回到大节数（5 行），每行内部再按「大节窗口 + 真实时间比例」定位；
        // 24 小时模式保持 24 格不变
        val maxSection = if (is24HourMode) 24f else timeSlots.size.toFloat()
        // 24 小时模式的 gridScale 是 1 基（1.0f = 00:00）；节次模式是 0 基（0.0f = 第 1 行顶部）
        val baseOffset = if (is24HourMode) 1.0f else 0.0f
        val limit = maxSection + baseOffset
        // 节次模式最小高度取 0.35 行，避免很短的课块看不见；24 小时模式保持原值
        val minSafeHeight = if (is24HourMode) 0.0f else 0.35f

        // ---- 节次模式：先算每个大节的「时间窗口」 ----
        // 窗口 = 该大节内所有课（整周）的最早开始 ~ 最晚结束。
        // 例：第 1 大节有 9:30-11:10（南1304）和 10:00-11:40（南6116）→ 窗口 9:30~11:40，
        // 这样有 9:30 的课时窗口自动往上扩，课块不会被切掉。
        // 时间来源优先级：自定义时间 → 否则按 startSection/endSection 查 timeSlots；
        // 每门课只计算一次，保证窗口和课块使用同一个行号。
        val timings = if (is24HourMode) emptyList() else courses.map { cw ->
            val c = cw.course
            val sections = if (c.isCustomTime) {
                resolveCustomSections(timeSlots, c.startSection, c.endSection, c.customStartTime, c.customEndTime)
            } else {
                (c.startSection ?: 1)..(c.endSection ?: c.startSection ?: 1)
            }
            CourseTiming(
                row = (sections.first - 1).coerceIn(timeSlots.indices),
                minutes = realMinutesOf(
                    customStart = if (c.isCustomTime) c.customStartTime else null,
                    customEnd = if (c.isCustomTime) c.customEndTime else null,
                    slotStart = timeSlots.find { it.number == sections.first }?.startTime,
                    slotEnd = timeSlots.find { it.number == sections.last }?.endTime
                )
            )
        }
        val sectionWindows: Map<Int, Pair<Int, Int>> = if (is24HourMode) {
            emptyMap()
        } else {
            val rawWindows = mutableMapOf<Int, Pair<Int, Int>>()
            timings.forEach { timing ->
                val minutes = timing.minutes ?: return@forEach
                val old = rawWindows[timing.row]
                rawWindows[timing.row] = if (old == null) {
                    minutes
                } else {
                    minOf(old.first, minutes.first) to maxOf(old.second, minutes.second)
                }
            }
            // 窗口至少 45 分钟：某大节只有一门课（或起止异常）时防止除零
            rawWindows.mapValues { (_, window) ->
                window.first to maxOf(window.second, window.first + MIN_SECTION_WINDOW_MINUTES)
            }
        }

        val normalizedList = courses.mapIndexedNotNull { index, cw ->
            try {
                val c = cw.course

                if (!is24HourMode) {
                    // ---- 节次模式：位置 = 行号 + 行内按真实时间比例 ----
                    // startFraction = (课开始 - 窗口开始) / 窗口时长，endFraction 同理，
                    // 于是「多长的课就占多长的块」，同时始终夹在本行（大节）之内。
                    val (row, minutes) = timings[index]
                    val window = sectionWindows[row]

                    if (window == null || minutes == null) {
                        // 时间完全不可用（脏数据）时整行铺满，保证课块仍然可见
                        return@mapIndexedNotNull NormalizedCourse(cw, row.toFloat(), row + 1f)
                    }

                    val windowLength = (window.second - window.first).toFloat()
                    val startFraction = ((minutes.first - window.first) / windowLength).coerceIn(0f, 1f)
                    val endFraction = ((minutes.second - window.first) / windowLength).coerceIn(0f, 1f)

                    var finalStart = row + startFraction
                    var finalEnd = row + endFraction
                    // 夹紧到 行号 .. 行号+1，并保证最小高度（不会压到相邻大节）
                    if (finalEnd - finalStart < minSafeHeight) {
                        finalEnd = (finalStart + minSafeHeight).coerceAtMost(row + 1f)
                        finalStart = finalEnd - minSafeHeight
                    }
                    NormalizedCourse(cw, finalStart, finalEnd)
                } else {
                    // ---- 24 小时模式：取真实时间并按小时换算，行为保持不变 ----
                    val customStart = if (c.isCustomTime) c.customStartTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() } else null
                    val customEnd = if (c.isCustomTime) c.customEndTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() } else null

                    var realStart: LocalTime? = null
                    var realEnd: LocalTime? = null
                    if (customStart != null && customEnd != null) {
                        realStart = customStart
                        realEnd = customEnd
                    } else {
                        // 回退：按 startSection/endSection 在时间槽里查真实时间
                        val startSlot = timeSlots.find { it.number == c.startSection }
                        val endSlot = timeSlots.find { it.number == c.endSection }
                        if (startSlot != null && endSlot != null) {
                            realStart = runCatching { LocalTime.parse(startSlot.startTime) }.getOrNull()
                            realEnd = runCatching { LocalTime.parse(endSlot.endTime) }.getOrNull()
                        }
                    }

                    if (realStart == null || realEnd == null) return@mapIndexedNotNull null

                    val s = timeToGridScale(realStart, timeSlots, mode)
                    val e = timeToGridScale(realEnd, timeSlots, mode)

                    var finalStart = s
                    var finalEnd = e
                    if (finalStart >= limit) {
                        finalEnd = limit
                        finalStart = limit - minSafeHeight
                    } else if (finalEnd <= baseOffset) {
                        finalStart = baseOffset
                        finalEnd = baseOffset + minSafeHeight
                    }

                    if (finalEnd - finalStart < minSafeHeight) {
                        if (finalEnd + minSafeHeight <= limit) {
                            finalEnd = finalStart + minSafeHeight
                        } else {
                            finalStart = finalEnd - minSafeHeight
                        }
                    }

                    NormalizedCourse(cw, finalStart.coerceIn(baseOffset, limit - 0.1f), finalEnd.coerceIn(baseOffset + 0.1f, limit))
                }
            } catch (e: Exception) { null }
        }

        val result = mutableListOf<MergedCourseBlock>()

        normalizedList.groupBy { it.raw.course.day }.forEach { (day, dailyCourses) ->
            if (dailyCourses.isEmpty()) return@forEach

            val sorted = dailyCourses.sortedWith(
                compareBy<NormalizedCourse> { it.start }.thenByDescending { it.end - it.start }
            )

            val currentClusters = mutableListOf<MutableList<NormalizedCourse>>()

            for (item in sorted) {
                val targetCluster = currentClusters.find { cluster ->
                    cluster.any { existing ->
                        item.start < existing.end - 0.01f && item.end > existing.start + 0.01f
                    }
                }
                if (targetCluster != null) {
                    targetCluster.add(item)
                } else {
                    currentClusters.add(mutableListOf(item))
                }
            }

            for (cluster in currentClusters) {
                val columnEnds = mutableListOf<Float>()
                val itemToColumnIndex = mutableMapOf<NormalizedCourse, Int>()

                for (item in cluster) {
                    var assignedIndex = -1
                    for (i in columnEnds.indices) {
                        if (columnEnds[i] <= item.start + 0.01f) {
                            assignedIndex = i
                            columnEnds[i] = item.end
                            break
                        }
                    }
                    if (assignedIndex == -1) {
                        columnEnds.add(item.end)
                        assignedIndex = columnEnds.size - 1
                    }
                    itemToColumnIndex[item] = assignedIndex
                }

                val sortedClusterCourses = cluster.sortedWith(
                    compareBy<NormalizedCourse> { it.start }
                        .thenBy { itemToColumnIndex[it] ?: 0 }
                ).map { it.raw }

                val totalSubColumns = columnEnds.size

                for (item in cluster) {
                    val cw = item.raw
                    val isCurrentWeekActive = cw.weeks.any { it.weekNumber == currentWeek }
                    val myColumnIndex = itemToColumnIndex[item] ?: 0

                    // 节次模式：normalized 已是 0 基的「行号 + 行内真实时间比例」（baseOffset = 0f），
                    // 直接就是最终值；24 小时模式仍为 1 基，减 1 后与原有行为一致
                    val blockStart = (item.start - baseOffset).coerceIn(0f, maxSection)
                    val blockEnd = (item.end - baseOffset).coerceIn(0f, maxSection)

                    // 该块所属大节的窗口（行号取 floor(startSection)，与左列标签的查找口径一致）；
                    // 24 小时模式没有大节窗口，保持 null
                    val rowWindow = if (is24HourMode) {
                        null
                    } else {
                        sectionWindows[kotlin.math.floor(blockStart).toInt()]
                    }

                    result.add(
                        MergedCourseBlock(
                            day = day,
                            startSection = blockStart,
                            endSection = blockEnd,
                            courses = listOf(cw),
                            needsProportionalRendering = (mode == ScheduleModeProto.TIME_24H_MODE) || cw.course.isCustomTime,
                            isVisualDemoted = !isCurrentWeekActive,
                            nonActiveRanges = listOf(myColumnIndex.toFloat() to totalSubColumns.toFloat()),
                            clusterCourses = sortedClusterCourses,
                            rowWindowStartMinutes = rowWindow?.first,
                            rowWindowEndMinutes = rowWindow?.second
                        )
                    )
                }
            }
        }
        return result
    }
}

private data class ScheduleConfigPackage(
    val settings: AppSettingsModel,
    val config: CourseTableConfig?,
    val style: ScheduleGridStyle,
    val mondayDate: LocalDate
)

internal data class NextClassBarState(
    val state: NextClassState = NextClassState.Unavailable,
    val nowMinutes: Int = NextClassCalculator.nowMinutes()
)

internal data class NextClassDay(
    val isHoliday: Boolean,
    val isInSemester: Boolean,
    val courses: List<NextClassCandidate> = emptyList()
)

internal fun observeNextClassDays(
    today: LocalDate,
    config: CourseTableConfig?,
    skippedDates: Set<String>,
    appSettingsRepository: AppSettingsRepository,
    courseTableRepository: CourseTableRepository,
    timeScheduleRepository: TimeScheduleRepository
): Flow<Pair<NextClassDay, NextClassDay>> {
    fun observeDay(date: LocalDate): Flow<NextClassDay> {
        val isHoliday = date.toString() in skippedDates
        val week = config?.let {
            appSettingsRepository.getWeekIndexAtDate(date, it.semesterStartDate, it.firstDayOfWeek)
                ?.takeIf { week -> week in 1..it.semesterTotalWeeks }
        }
        if (config == null || week == null || isHoliday) {
            return flowOf(NextClassDay(isHoliday, isInSemester = week != null))
        }
        return combine(
            courseTableRepository.getCoursesForDay(config.courseTableId, week, date.dayOfWeek.isoDayNumber),
            timeScheduleRepository.observeEffectiveTimeSlots(config.courseTableId, date)
        ) { courses, timeSlots ->
            val slots = timeSlots.associateBy { it.number }
            val candidates = courses.mapNotNull { wrapper ->
                if (wrapper.weeks.none { it.weekNumber == week }) return@mapNotNull null
                val course = wrapper.course
                val startSection = course.startSection ?: 0
                val endSection = course.endSection ?: startSection
                val startSlot = slots[startSection]
                val endSlot = slots[endSection] ?: startSlot
                val start = if (course.isCustomTime) course.customStartTime else startSlot?.startTime
                val end = if (course.isCustomTime) course.customEndTime else endSlot?.endTime
                if (start == null || end == null) return@mapNotNull null
                val startMinutes = NextClassCalculator.parseMinutes(start) ?: return@mapNotNull null
                val endMinutes = NextClassCalculator.parseMinutes(end) ?: return@mapNotNull null
                if (endMinutes <= startMinutes) return@mapNotNull null
                NextClassCandidate(course.name, course.position, startSection, endSection, start, end)
            }
            NextClassDay(isHoliday = false, isInSemester = true, courses = candidates)
        }
    }

    return combine(observeDay(today), observeDay(today.plus(1, DateTimeUnit.DAY))) { current, next ->
        current to next
    }
}

internal fun nextClassState(today: NextClassDay, tomorrow: NextClassDay, nowMinutes: Int): NextClassState = when {
    today.isHoliday -> NextClassState.Holiday
    !today.isInSemester && !tomorrow.isInSemester -> NextClassState.Unavailable
    else -> NextClassCalculator.compute(
        today.courses,
        if (tomorrow.isHoliday) emptyList() else tomorrow.courses,
        nowMinutes
    )
}
