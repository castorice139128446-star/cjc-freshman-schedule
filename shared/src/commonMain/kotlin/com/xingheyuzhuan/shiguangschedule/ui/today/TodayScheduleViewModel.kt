package com.xingheyuzhuan.shiguangschedule.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingheyuzhuan.shiguangschedule.data.db.main.Course
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableConfig
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseWithWeeks
import com.xingheyuzhuan.shiguangschedule.data.model.AppSettingsModel
import com.xingheyuzhuan.shiguangschedule.data.model.ScheduleGridStyle
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseTableRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.StyleSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.TimeScheduleRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.koin.core.annotation.KoinViewModel
import kotlin.time.Clock

@KoinViewModel
class TodayScheduleViewModel(
    private val appSettingsRepository: AppSettingsRepository,
    private val courseTableRepository: CourseTableRepository,
    private val styleSettingsRepository: StyleSettingsRepository,
    private val timeScheduleRepository: TimeScheduleRepository
) : ViewModel() {

    val gridStyle: StateFlow<ScheduleGridStyle> = styleSettingsRepository.styleFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ScheduleGridStyle())

    private fun localNow(): LocalDateTime = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())

    val now: StateFlow<LocalDateTime> = flow<LocalDateTime> {
        while (true) {
            emit(localNow())
            delay(20_000L)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), localNow())

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<TodayUiState> = combine(
        appSettingsRepository.getAppSettings(),
        now.map { it.date }.distinctUntilChanged()
    ) { settings, date -> settings to date }
        .flatMapLatest { (settings, today) ->
            appSettingsRepository.getCourseTableConfigFlow(settings.currentCourseTableId)
                .distinctUntilChanged()
                .flatMapLatest { config ->
                    observeSchedule(
                        today, settings, config, appSettingsRepository, courseTableRepository, timeScheduleRepository
                    )
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TodayUiState.Loading)

    companion object {
        private const val DEFAULT_SEMESTER_TOTAL_WEEKS = 20
        private const val MAX_TIME_SORT_KEY = "99:99"

        internal fun observeSchedule(
            today: LocalDate,
            settings: AppSettingsModel,
            config: CourseTableConfig?,
            appSettingsRepository: AppSettingsRepository,
            courseTableRepository: CourseTableRepository,
            timeScheduleRepository: TimeScheduleRepository
        ): Flow<TodayUiState.Success> {
            val tableId = settings.currentCourseTableId
            val startDate = config?.semesterStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val totalWeeks = config?.semesterTotalWeeks ?: DEFAULT_SEMESTER_TOTAL_WEEKS
            val firstDayOfWeek = config?.firstDayOfWeek ?: DayOfWeek.MONDAY.isoDayNumber

            fun observeDay(targetDate: LocalDate): Flow<DayScheduleSnapshot> {
                val weekIndex = appSettingsRepository.getWeekIndexAtDate(
                    targetDate, startDate?.toString(), firstDayOfWeek
                )?.takeIf { it in 1..totalWeeks }
                val status = resolveTodayStatus(targetDate, startDate, weekIndex)
                val isHoliday = settings.skippedDates.contains(targetDate.toString())
                val coursesFlow = if (status == TodayStatus.Normal && weekIndex != null && !isHoliday) {
                    courseTableRepository.getCoursesForDay(tableId, weekIndex, targetDate.dayOfWeek.isoDayNumber)
                } else {
                    flowOf(emptyList<CourseWithWeeks>())
                }

                return combine(
                    coursesFlow,
                    timeScheduleRepository.observeEffectiveTimeSlots(tableId, targetDate)
                ) { courses, timeSlots ->
                    val slots = timeSlots.associateBy { it.number }
                    val displayModels = courses.map { (course) ->
                        CourseDisplayModel(
                            course = course,
                            startTime = course.customStartTime ?: slots[course.startSection]?.startTime,
                            endTime = course.customEndTime ?: slots[course.endSection]?.endTime
                        )
                    }.sortedWith(
                        compareBy<CourseDisplayModel> { it.startTime ?: MAX_TIME_SORT_KEY }
                            .thenBy { it.endTime ?: MAX_TIME_SORT_KEY }
                    )
                    DayScheduleSnapshot(
                        date = targetDate,
                        courses = displayModels,
                        weekIndex = weekIndex ?: 0,
                        status = status,
                        isHoliday = isHoliday,
                        emptyReason = resolveEmptyReason(status, isHoliday, displayModels.isNotEmpty()),
                        startDate = startDate,
                        totalWeeks = totalWeeks,
                        firstDayOfWeek = firstDayOfWeek
                    )
                }
            }

            return combine(observeDay(today), observeDay(today.plus(1, DateTimeUnit.DAY))) { day, tomorrow ->
                TodayUiState.Success(
                    courses = day.courses,
                    weekIndex = day.weekIndex,
                    today = day.date,
                    status = day.status,
                    startDate = day.startDate,
                    totalWeeks = day.totalWeeks,
                    firstDayOfWeek = day.firstDayOfWeek,
                    isHoliday = day.isHoliday,
                    emptyReason = day.emptyReason,
                    tomorrow = tomorrow
                )
            }
        }
    }
}

internal fun resolveTodayStatus(date: LocalDate, startDate: LocalDate?, weekIndex: Int?): TodayStatus = when {
    startDate == null -> TodayStatus.NoSemesterConfig
    date < startDate -> TodayStatus.Vacation
    weekIndex == null -> TodayStatus.SemesterEnded
    else -> TodayStatus.Normal
}

internal fun resolveEmptyReason(status: TodayStatus, isHoliday: Boolean, hasCourses: Boolean): TodayEmptyReason? = when {
    hasCourses -> null
    status == TodayStatus.NoSemesterConfig -> TodayEmptyReason.NoSemesterConfig
    status == TodayStatus.Vacation -> TodayEmptyReason.Vacation
    status == TodayStatus.SemesterEnded -> TodayEmptyReason.SemesterEnded
    isHoliday -> TodayEmptyReason.Holiday
    else -> TodayEmptyReason.NoCourses
}

data class CourseDisplayModel(
    val course: Course,
    val startTime: String?,
    val endTime: String?
)

enum class TodayStatus { Normal, NoSemesterConfig, SemesterEnded, Vacation }

enum class TodayEmptyReason {
    NoSemesterConfig,
    Vacation,
    SemesterEnded,
    Holiday,
    NoCourses
}

data class DayScheduleSnapshot(
    val date: LocalDate,
    val courses: List<CourseDisplayModel>,
    val weekIndex: Int,
    val status: TodayStatus,
    val isHoliday: Boolean,
    val emptyReason: TodayEmptyReason?,
    val startDate: LocalDate?,
    val totalWeeks: Int,
    val firstDayOfWeek: Int
)

sealed class TodayUiState {
    data object Loading : TodayUiState()
    data class Success(
        val courses: List<CourseDisplayModel>,
        val weekIndex: Int,
        val today: LocalDate,
        val status: TodayStatus,
        val startDate: LocalDate?,
        val totalWeeks: Int,
        val firstDayOfWeek: Int,
        val isHoliday: Boolean = false,
        val emptyReason: TodayEmptyReason? = null,
        val tomorrow: DayScheduleSnapshot? = null
    ) : TodayUiState()
}