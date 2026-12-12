package com.xingheyuzhuan.shiguangschedule.ui.settings.style

import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingheyuzhuan.shiguangschedule.data.db.main.Course
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseWeek
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseWithWeeks
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.data.model.DualColor
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.BorderTypeProto
import com.xingheyuzhuan.shiguangschedule.data.model.ScheduleGridStyle
import com.xingheyuzhuan.shiguangschedule.data.repository.StaggeredTimeMigrator
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.StyleSettingsRepository
import com.xingheyuzhuan.shiguangschedule.ui.schedule.CourseLayout
import com.xingheyuzhuan.shiguangschedule.ui.schedule.WeeklyScheduleUiState
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.ScheduleGridStyleComposed
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.ScheduleGridStyleComposed.Companion.toComposedStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import org.koin.core.annotation.KoinViewModel
import org.koin.core.annotation.Named
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
@KoinViewModel
class StyleSettingsViewModel(
    private val styleRepository: StyleSettingsRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val fileSystem: FileSystem,
    @Named("FilesDir") private val filesDir: Path
) : ViewModel() {

    // 订阅样式设置
    val styleState: StateFlow<ScheduleGridStyleComposed?> = styleRepository.styleFlow
        .map { it.toComposedStyle() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val demoUiState: StateFlow<WeeklyScheduleUiState> = appSettingsRepository.getAppSettings()
        .flatMapLatest { settings ->
            val configFlow = settings.currentCourseTableId.let { tableId ->
                appSettingsRepository.getCourseTableConfigFlow(tableId)
            }

            combine(configFlow, styleRepository.styleFlow) { config, currentStyle ->
                val todayDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

                WeeklyScheduleUiState(
                    style = currentStyle,
                    currentMergedCourses = demoCourses,
                    timeSlots = demoSlots,
                    showWeekends = config?.showWeekends ?: true,
                    totalWeeks = 20,
                    isSemesterSet = true,
                    semesterStartDate = todayDate,
                    firstDayOfWeek = 1,
                    currentWeekNumber = 1
                )
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = WeeklyScheduleUiState(showWeekends = true)
        )

    fun saveCroppedWallpaper(imageBytes: ByteArray) = viewModelScope.launch(Dispatchers.IO) {
        if (imageBytes.isEmpty()) return@launch
        val newFile = filesDir / "wallpaper_${Uuid.random()}.jpg"
        try {
            fileSystem.write(newFile, mustCreate = true) { write(imageBytes) }
            check(fileSystem.metadata(newFile).size == imageBytes.size.toLong())
            // 提交期间即使离开页面，也要先明确新文件是否已被 DataStore 引用。
            withContext(NonCancellable) {
                val oldPath = styleRepository.replaceWallpaper(newFile.toString())
                deleteOldWallpaper(oldPath)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            deleteOldWallpaper(newFile.toString())
        }
    }

    private fun deleteOldWallpaper(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val old = path.toPath()
            if (old.parent == filesDir && old.name.startsWith("wallpaper_")) {
                fileSystem.delete(old)
            }
        } catch (e: Exception) {
            // 清理失败不能回滚已经提交的壁纸。
            e.printStackTrace()
        }
    }

    fun removeWallpaper() = clearWallpaper(resetStyle = false)

    private fun clearWallpaper(resetStyle: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        try {
            deleteOldWallpaper(styleRepository.replaceWallpaper("", resetStyle))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * 恢复默认设置 (但保护/保留壁纸)
     * 调用 Repository 中特殊处理过的重置函数，保留当前的背景图路径。
     */
    fun resetStyleSettings() = viewModelScope.launch {
        styleRepository.resetAllStyleSettingsExceptWallpaper()
    }

    /**
     * 彻底重置所有 (包括壁纸)
     */
    fun resetEverything() = clearWallpaper(resetStyle = true)

    // --- 尺寸与边距 API ---
    fun updateSectionHeight(height: Float) = viewModelScope.launch { styleRepository.setSectionHeight(height) }
    fun updateTimeColumnWidth(width: Float) = viewModelScope.launch { styleRepository.setTimeColumnWidth(width) }

    /** 更新日表头高度 (DayHeader) */
    fun updateDayHeaderHeight(height: Float) = viewModelScope.launch {
        styleRepository.setDayHeaderHeight(height)
    }

    fun updateCornerRadius(radius: Float) = viewModelScope.launch { styleRepository.setCourseBlockCornerRadius(radius) }
    fun updateOuterPadding(padding: Float) = viewModelScope.launch { styleRepository.setCourseBlockOuterPadding(padding) }

    /** 更新课程块内部填充 (InnerPadding) */
    fun updateInnerPadding(padding: Float) = viewModelScope.launch {
        styleRepository.setCourseBlockInnerPadding(padding)
    }

    fun updateAlpha(alpha: Float) = viewModelScope.launch { styleRepository.setCourseBlockAlpha(alpha) }

    // --- UI 渲染开关 API ---

    /** 更新是否隐藏网格线 */
    fun updateHideGridLines(hide: Boolean) = viewModelScope.launch {
        styleRepository.setHideGridLines(hide)
    }

    /** 更新是否隐藏左侧时间列的具体时间 */
    fun updateHideSectionTime(hide: Boolean) = viewModelScope.launch {
        styleRepository.setHideSectionTime(hide)
    }

    /** 更新是否隐藏星期栏下的日期 */
    fun updateHideDateUnderDay(hide: Boolean) = viewModelScope.launch {
        styleRepository.setHideDateUnderDay(hide)
    }

    /** * 更新课程块字体的缩放比例
     * @param scale 缩放倍数，通常范围在 0.5 - 2.0 之间
     */
    fun updateCourseBlockFontScale(scale: Float) = viewModelScope.launch {
        styleRepository.setCourseBlockFontScale(scale)
    }

    /** 更新是否隐藏课程块内的上课地点 */
    fun updateHideLocation(hide: Boolean) = viewModelScope.launch {
        styleRepository.setHideLocation(hide)
    }

    /** 更新是否隐藏课程块内的授课老师 */
    fun updateHideTeacher(hide: Boolean) = viewModelScope.launch {
        styleRepository.setHideTeacher(hide)
    }

    /** 更新是否移除地点前的 "@" 符号 */
    fun updateRemoveLocationAt(remove: Boolean) = viewModelScope.launch {
        styleRepository.setRemoveLocationAt(remove)
    }

    /** 更新文字是否水平居中 */
    fun updateTextAlignCenterHorizontal(center: Boolean) = viewModelScope.launch {
        styleRepository.setTextAlignCenterHorizontal(center)
    }

    /** 更新文字是否垂直居中 */
    fun updateTextAlignCenterVertical(center: Boolean) = viewModelScope.launch {
        styleRepository.setTextAlignCenterVertical(center)
    }

    /** 更新课程块边框类型 (无/实线/虚线) */
    fun updateBorderType(type: BorderTypeProto) = viewModelScope.launch {
        styleRepository.setBorderType(type)
    }

    /** 更新页面网格文字颜色 */
    fun updatePageTextColor(color: Color?) = viewModelScope.launch {
        styleRepository.setPageTextColor(color)
    }

    /** 更新课程块内部文字颜色 */
    fun updateCourseTextColor(color: Color?) = viewModelScope.launch {
        styleRepository.setCourseTextColor(color)
    }

    /**
     * 更新普通课程的主色
     * @param index UI 传递过来的颜色索引
     * @param color 新颜色
     * @param isDark 是否为深色模式下的颜色
     */
    fun updatePrimaryColor(index: Int, color: Color, isDark: Boolean) = viewModelScope.launch {
        styleRepository.updateCourseColorMaps { current ->
            current.mapIndexed { i, pair ->
                when {
                    i != index -> pair
                    isDark -> pair.copy(dark = color)
                    else -> pair.copy(light = color)
                }
            }
        }
    }

    fun applyColorScheme(colors: List<DualColor>) = viewModelScope.launch {
        styleRepository.updateCourseColorMaps { colors }
    }

    fun appendColorSlot() = viewModelScope.launch {
        styleRepository.updateCourseColorMaps { current ->
            if (current.size >= 40) return@updateCourseColorMaps current
            val defaults = ScheduleGridStyle.DEFAULT_COLOR_MAPS
            val next = defaults.firstOrNull { it !in current } ?: defaults[current.size % defaults.size]
            current + next
        }
    }

    fun removeLastColorSlot() = viewModelScope.launch {
        styleRepository.updateCourseColorMaps { current ->
            if (current.size > 1) current.dropLast(1) else current
        }
    }

    // 与昌吉学院导入规则一致，B 组作息作为底表，按楼宇写入错峰时间。
    private val demoSlots = (1..5).map { number ->
        val (start, end) = checkNotNull(StaggeredTimeMigrator.slotOf("B", number))
        TimeSlot("preview", number, start, end)
    }

    private val demoCourses = CourseLayout.mergeCourses(
        listOf(
            demoCourse(1, 1, "高等数学", "南1304", 0),
            demoCourse(1, 3, "大学英语", "南6116", 1),
            demoCourse(2, 2, "线性代数", "南5203", 2),
            demoCourse(2, 4, "大学体育", "体育馆", 3),
            demoCourse(3, 1, "大学物理", "南7201", 4),
            demoCourse(3, 5, "音乐鉴赏", "南2205", 5),
            demoCourse(4, 2, "程序设计", "南3402", 6),
            demoCourse(4, 3, "物理实验", "南4102", 7),
            demoCourse(5, 1, "中国近现代史", "南6203", 8),
            demoCourse(5, 4, "大学语文", "南2201", 9)
        ),
        demoSlots,
        currentWeek = 1
    )

    private fun demoCourse(day: Int, section: Int, name: String, position: String, color: Int): CourseWithWeeks {
        val group = StaggeredTimeMigrator.groupOfPosition(position)
        val (start, end) = checkNotNull(StaggeredTimeMigrator.slotOf(group, section))
        val course = Course(
            id = "preview-$day-$section",
            courseTableId = "preview",
            name = name,
            teacher = "张老师",
            position = position,
            day = day,
            startSection = section,
            endSection = section,
            isCustomTime = true,
            customStartTime = start,
            customEndTime = end,
            colorInt = color
        )
        return CourseWithWeeks(course, listOf(CourseWeek(course.id, 1)))
    }
}
