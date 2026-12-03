package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.room3.Transaction
import androidx.room3.withWriteTransaction
import com.xingheyuzhuan.shiguangschedule.data.db.main.MainAppDatabase
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableDao
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTable
import com.xingheyuzhuan.shiguangschedule.data.db.main.Course
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseDao
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableConfig
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTimeBinding
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseWeek
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseWeekDao
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlotDao
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeTable
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseConfigJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseTableExportModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.CourseTableImportModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.ExportCourseJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.ImportCourseJsonModel
import com.xingheyuzhuan.shiguangschedule.data.model.CourseImportExport.TimeSlotJsonModel
import com.xingheyuzhuan.shiguangschedule.tool.CalendarAccountManager
import com.xingheyuzhuan.shiguangschedule.tool.IcsExportTool
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.koin.core.annotation.Single
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * 课表转换仓库，负责处理课程数据的导入、导出以及 ICS 生成等逻辑。
 */
@OptIn(ExperimentalUuidApi::class)
@Single
class CourseConversionRepository(
    private val courseDao: CourseDao,
    private val courseWeekDao: CourseWeekDao,
    private val timeSlotDao: TimeSlotDao,
    private val appSettingsRepository: AppSettingsRepository,
    private val styleSettingsRepository: StyleSettingsRepository,
    private val timeScheduleRepository: TimeScheduleRepository,
    private val database: MainAppDatabase,
    private val courseTableDao: CourseTableDao,
    private val recoveryStore: CourseRecoveryStore
) {
    private val timeRegex = Regex("^(0[0-9]|1[0-9]|2[0-3]):[0-5][0-9]$")

    private fun parseToMinutes(timeStr: String): Int {
        val time = LocalTime.parse(timeStr)
        return time.hour * 60 + time.minute
    }

    private fun validateTimeSlotsOrThrow(timeSlots: List<TimeSlotJsonModel>) {
        if (timeSlots.isEmpty()) return

        val sortedSlots = timeSlots.sortedBy { it.number }
        var lastEndTimeInMinutes = -1

        sortedSlots.forEachIndexed { index, slot ->
            val expectedNumber = index + 1
            if (slot.number != expectedNumber) {
                throw IllegalArgumentException("时间段编号不连续或未从1开始")
            }

            if (!timeRegex.matches(slot.startTime) || !timeRegex.matches(slot.endTime)) {
                throw IllegalArgumentException("时间格式错误")
            }

            val startMinutes = parseToMinutes(slot.startTime)
            val endMinutes = parseToMinutes(slot.endTime)

            if (startMinutes >= endMinutes) {
                throw IllegalArgumentException("开始时间必须早于结束时间")
            }

            if (lastEndTimeInMinutes != -1 && startMinutes < lastEndTimeInMinutes) {
                throw IllegalArgumentException("时间段配置存在重叠")
            }

            lastEndTimeInMinutes = endMinutes
        }
    }

    private fun validateCustomCourseTimeOrThrow(course: ImportCourseJsonModel) {
        if (!course.isCustomTime) return

        val startTime = course.customStartTime
        val endTime = course.customEndTime

        if (startTime.isNullOrBlank() || endTime.isNullOrBlank()) {
            throw IllegalArgumentException("自定义时间不能为空")
        }

        if (!timeRegex.matches(startTime) || !timeRegex.matches(endTime)) {
            throw IllegalArgumentException("自定义时间格式错误")
        }

        val startMinutes = parseToMinutes(startTime)
        val endMinutes = parseToMinutes(endTime)

        if (startMinutes >= endMinutes) {
            throw IllegalArgumentException("自定义开始时间必须早于结束时间")
        }
    }

    /**
     * 读出该课表现有课程「课程名 → 颜色索引」的映射。
     *
     * 用途：重新导入课表时，让同名课程沿用原来的颜色，
     * 避免每次导入配色都变一遍（用户会认不出哪门课是哪门课）。
     *
     * 同名课程若历史上颜色不一致，取出现次数最多的那个，保证结果稳定。
     */
    private suspend fun existingNameToColorMap(tableId: String): MutableMap<String, Int> {
        val result = mutableMapOf<String, Int>()
        val counts = mutableMapOf<String, MutableMap<Int, Int>>()

        courseDao.getCoursesByTableId(tableId).first().forEach { course ->
            val name = course.name.trim()
            if (name.isEmpty()) return@forEach
            val perName = counts.getOrPut(name) { mutableMapOf() }
            perName[course.colorInt] = (perName[course.colorInt] ?: 0) + 1
        }

        counts.forEach { (name, colorCounts) ->
            // 取出现次数最多的颜色；次数相同时取较小索引，保证确定性
            val best = colorCounts.entries
                .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
                .firstOrNull()
            if (best != null) result[name] = best.key
        }

        return result
    }

    /**
     * 给「新出现的课程」挑一个颜色索引。
     *
     * 策略：从 0 开始找第一个还没被占用的索引；都占满了才按顺序复用。
     * 关键是**确定性** —— 同一份课表反复导入，结果完全一样，
     * 不会像原来那样每次随机导致配色乱跳。
     */
    private fun nextFreeColorIndex(
        usedColors: Set<Int>,
        colorSize: Int,
        fallbackOffset: Int
    ): Int {
        if (colorSize <= 0) return 0
        for (i in 0 until colorSize) {
            if (i !in usedColors) return i
        }
        return fallbackOffset % colorSize
    }

    private fun getOrAssignColorByName(
        jsonCourse: ImportCourseJsonModel,
        colorSize: Int,
        nameToColorMap: MutableMap<String, Int>,
        getNextAutoColor: () -> Int
    ): Int {
        val trimmedName = jsonCourse.name.trim()
        val existingColor = nameToColorMap[trimmedName]

        if (existingColor != null) return existingColor

        val importedColor = jsonCourse.color
        val finalColor = if (importedColor != null && importedColor in 0 until colorSize) {
            importedColor
        } else {
            getNextAutoColor()
        }

        nameToColorMap[trimmedName] = finalColor
        return finalColor
    }

    suspend fun importCoursesFromList(
        tableId: String,
        coursesJsonModel: List<ImportCourseJsonModel>
    ) = importCourseTableFromJson(tableId, CourseTableImportModel(coursesJsonModel))

    /**
     * 从一个完整的 JSON 模型导入课表数据。
     * 逻辑说明：
     * 1. 课程数据（courses）：始终清空并重新导入。
     * 2. 时间段数据（timeSlots）：仅在 JSON 包含有效数据时覆盖专属作息（timeTableId = tableId），否则保留本地现状。
     * 3. 配置信息（config）：仅在 JSON 包含有效数据时覆盖，且会保留本地的 showWeekends 设置。
     */
    @Transaction
    suspend fun importCourseTableFromJson(
        tableId: String,
        courseTableJsonModel: CourseTableImportModel,
        createRecoveryPoint: Boolean = true,
        recoveryReason: String = "导入前",
        preserveExistingColors: Boolean = true
    ) = database.withWriteTransaction {
        validateCourseImport(courseTableJsonModel)
        courseTableJsonModel.courses.forEach { validateCustomCourseTimeOrThrow(it) }
        courseTableJsonModel.timeSlots?.let { validateTimeSlotsOrThrow(it) }

        if (createRecoveryPoint) captureRecoveryPoint(tableId, recoveryReason)

        val currentStyle = styleSettingsRepository.styleFlow.first()
        val colorSize = currentStyle.courseColorMaps.size

        // 处理课程数据（始终清空原有课程）
        // 记住「同名课程原来的颜色」，这样重新导入时同一门课颜色不会变。
        val nameToColorMap = if (preserveExistingColors) existingNameToColorMap(tableId) else mutableMapOf()

        courseDao.deleteCoursesByTableId(tableId)

        val courseEntities = ArrayList<Course>(courseTableJsonModel.courses.size)
        val courseWeekEntities = mutableListOf<CourseWeek>()

        var colorOffset = 0

        courseTableJsonModel.courses.forEach { jsonCourse ->
            val courseId = jsonCourse.id ?: Uuid.random().toString()

            val courseIndex = if (!preserveExistingColors && jsonCourse.color != null) jsonCourse.color else getOrAssignColorByName(
                jsonCourse = jsonCourse,
                colorSize = colorSize,
                nameToColorMap = nameToColorMap,
                getNextAutoColor = {
                    val idx = nextFreeColorIndex(nameToColorMap.values.toSet(), colorSize, colorOffset)
                    colorOffset = idx + 1
                    idx
                }
            )

            courseEntities.add(
                Course(
                    id = courseId,
                    courseTableId = tableId,
                    name = jsonCourse.name,
                    teacher = jsonCourse.teacher,
                    position = jsonCourse.position,
                    day = jsonCourse.day,
                    startSection = jsonCourse.startSection,
                    endSection = jsonCourse.endSection,
                    isCustomTime = jsonCourse.isCustomTime,
                    customStartTime = jsonCourse.customStartTime,
                    customEndTime = jsonCourse.customEndTime,
                    colorInt = courseIndex,
                    remark = jsonCourse.remark?.take(300)
                )
            )

            jsonCourse.weeks.forEach { week ->
                courseWeekEntities.add(
                    CourseWeek(courseId = courseId, weekNumber = week)
                )
            }
        }

        // 统一执行课程数据插入
        if (courseEntities.isNotEmpty()) courseDao.insertAll(courseEntities)
        if (courseWeekEntities.isNotEmpty()) courseWeekDao.insertAll(courseWeekEntities)

        // 处理时间段数据与基础作息时长配置交互
        val existingTimeTable = timeScheduleRepository.getTimeTableById(tableId).first()
        val configJson = courseTableJsonModel.config

        val newClassDuration = configJson?.defaultClassDuration ?: existingTimeTable?.defaultClassDuration ?: 45
        val newBreakDuration = configJson?.defaultBreakDuration ?: existingTimeTable?.defaultBreakDuration ?: 10

        val timeTableToSave = TimeTable(
            id = tableId,
            name = null,
            createdAt = existingTimeTable?.createdAt ?: Clock.System.now().toEpochMilliseconds(),
            defaultClassDuration = newClassDuration,
            defaultBreakDuration = newBreakDuration
        )

        val jsonTimeSlots = courseTableJsonModel.timeSlots
        if (!jsonTimeSlots.isNullOrEmpty()) {
            val timeSlotEntities = jsonTimeSlots.map { jsonTimeSlot ->
                TimeSlot(
                    number = jsonTimeSlot.number,
                    startTime = jsonTimeSlot.startTime,
                    endTime = jsonTimeSlot.endTime,
                    timeTableId = tableId,
                    alias = jsonTimeSlot.alias?.take(5)
                )
            }
            timeScheduleRepository.saveExclusiveTimeTable(timeTableToSave, timeSlotEntities)
        } else {
            val currentSlots = timeSlotDao.getTimeSlotsOnceByTimeTableId(tableId)
            timeScheduleRepository.saveExclusiveTimeTable(timeTableToSave, currentSlots)
        }

        // 处理配置数据
        if (configJson != null) {
            val currentConfig = appSettingsRepository.getCourseConfigOnce(tableId)
            val updatedConfig = CourseTableConfig(
                courseTableId = tableId,
                showWeekends = configJson.showWeekends ?: currentConfig?.showWeekends ?: false,
                semesterStartDate = configJson.semesterStartDate,
                semesterTotalWeeks = configJson.semesterTotalWeeks,
                firstDayOfWeek = configJson.firstDayOfWeek
            )
            appSettingsRepository.insertOrUpdateCourseConfig(updatedConfig)
        }

        // 导入时将当前课表的绑定作息重置为基础的（专属作息）
        timeScheduleRepository.bindCourseTableToTimeSchedule(
            courseTableId = tableId,
            targetType = CourseTimeBinding.TargetType.SINGLE,
            targetId = tableId
        )
    }

    /**
     * 导入预设时间段（直接存入专属作息）
     */
    @Transaction
    suspend fun importTimeSlots(
        tableId: String,
        timeSlots: List<TimeSlotJsonModel>
    ) = database.withWriteTransaction {
        validateTimeSlotsOrThrow(timeSlots)

        val timeSlotEntities = timeSlots.map { jsonModel ->
            TimeSlot(
                number = jsonModel.number,
                startTime = jsonModel.startTime,
                endTime = jsonModel.endTime,
                timeTableId = tableId
            )
        }
        timeSlotDao.deleteAllTimeSlotsByTimeTableId(tableId)
        if (timeSlotEntities.isNotEmpty()) {
            timeSlotDao.insertAll(timeSlotEntities)
        }
    }

    /**
     * 从 JSON 模型更新指定课表的配置。
     */
    @Transaction
    suspend fun importCourseConfig(
        tableId: String,
        configJsonModel: CourseConfigJsonModel
    ) {
        val currentConfig = appSettingsRepository.getCourseConfigOnce(tableId)

        val updatedConfig = CourseTableConfig(
            courseTableId = tableId,
            showWeekends = configJsonModel.showWeekends ?: currentConfig?.showWeekends ?: false,
            semesterStartDate = configJsonModel.semesterStartDate,
            semesterTotalWeeks = configJsonModel.semesterTotalWeeks,
            firstDayOfWeek = configJsonModel.firstDayOfWeek
        )

        appSettingsRepository.insertOrUpdateCourseConfig(updatedConfig)
    }

    /**
     * 将指定课表下的所有数据导出为一个完整的 JSON 模型。
     */
    suspend fun exportCourseTableToJson(tableId: String): CourseTableExportModel? {
        val coursesWithWeeks = courseDao.getCoursesWithWeeksByTableId(tableId).first()
        if (coursesWithWeeks.isEmpty() && appSettingsRepository.getCourseConfigOnce(tableId) == null) {
            return null
        }

        val exportCourses = coursesWithWeeks.map { courseWithWeeks ->
            val course = courseWithWeeks.course
            val weeks = courseWithWeeks.weeks.map { it.weekNumber }
            val colorIndex = course.colorInt

            ExportCourseJsonModel(
                id = course.id,
                name = course.name,
                teacher = course.teacher,
                position = course.position,
                day = course.day,
                startSection = course.startSection,
                endSection = course.endSection,
                color = colorIndex,
                weeks = weeks,
                isCustomTime = course.isCustomTime,
                customStartTime = course.customStartTime,
                customEndTime = course.customEndTime,
                remark = course.remark
            )
        }

        // 读取当前专属作息的时间段
        val timeSlots = timeSlotDao.getTimeSlotsByTimeTableId(tableId).first()
        val exportTimeSlots = timeSlots.map { timeSlot ->
            TimeSlotJsonModel(
                number = timeSlot.number,
                startTime = timeSlot.startTime,
                endTime = timeSlot.endTime,
                alias = timeSlot.alias?.take(5)
            )
        }

        val courseConfig = appSettingsRepository.getCourseConfigOnce(tableId)
        val configToExport = courseConfig ?: CourseTableConfig(courseTableId = tableId)

        // 读取当前专属作息（基准时间）的时长配置
        val exclusiveTimeTable = timeScheduleRepository.getTimeTableById(tableId).first()

        val exportConfig = CourseConfigJsonModel(
            semesterStartDate = configToExport.semesterStartDate,
            semesterTotalWeeks = configToExport.semesterTotalWeeks,
            defaultClassDuration = exclusiveTimeTable?.defaultClassDuration ?: 45,
            defaultBreakDuration = exclusiveTimeTable?.defaultBreakDuration ?: 10,
            firstDayOfWeek = configToExport.firstDayOfWeek,
            showWeekends = configToExport.showWeekends
        )

        return CourseTableExportModel(
            courses = exportCourses,
            timeSlots = exportTimeSlots,
            config = exportConfig
        )
    }

    suspend fun captureRecoveryPoint(tableId: String, reason: String): Unit = database.withWriteTransaction {
        val table = courseTableDao.getCourseTableById(tableId) ?: return@withWriteTransaction
        val data = exportCourseTableToJson(tableId) ?: error("无法备份现有课表，操作已停止")
        recoveryStore.save(table, data, reason)
    }

    suspend fun restoreRecoveryPoint(id: String) {
        val point = recoveryStore.load(id)
        val model = CourseTableImportModel(
            point.data.courses.map { ImportCourseJsonModel(it.id, it.name, it.teacher, it.position,
                it.day, it.startSection, it.endSection, it.weeks, it.isCustomTime, it.customStartTime,
                it.customEndTime, it.color, it.remark) }, point.data.timeSlots, point.data.config
        )
        validateCourseImport(model)
        database.withWriteTransaction {
            val existed = courseTableDao.getCourseTableById(point.tableId) != null
            if (!existed) {
                courseTableDao.insert(CourseTable(point.tableId, point.tableName, point.tableCreatedAt))
            }
            importCourseTableFromJson(point.tableId, model, createRecoveryPoint = existed, recoveryReason = "恢复前",
                preserveExistingColors = false)
        }
        val current = appSettingsRepository.getAppSettingsOnce()
        appSettingsRepository.insertOrUpdateAppSettings(current.copy(currentCourseTableId = point.tableId))
    }

    /** 将指定课表下的所有课程数据导出为 ICS 日历文件的内容字符串。 */
    suspend fun exportToIcsString(tableId: String, alarmMinutes: Int?): String? {
        val courses = courseDao.getCoursesWithWeeksByTableId(tableId).first()

        val appSettings = appSettingsRepository.getAppSettingsOnce()
        val courseConfig = appSettingsRepository.getCourseConfigOnce(tableId)
        val semesterStartDate = courseConfig?.semesterStartDate?.let {
            try { LocalDate.parse(it) } catch (_: Exception) { null }
        }

        if (semesterStartDate == null || courseConfig.semesterTotalWeeks <= 0) {
            return null
        }

        return IcsExportTool.generateIcsFileContent(
            courses = courses,
            getTimeSlotsForDate = { date ->
                timeScheduleRepository.getEffectiveTimeSlotsOnce(tableId, date)
            },
            semesterStartDate = semesterStartDate,
            semesterTotalWeeks = courseConfig.semesterTotalWeeks,
            firstDayOfWeekInt = courseConfig.firstDayOfWeek,
            alarmMinutes = alarmMinutes,
            skippedDates = appSettings.skippedDates
        )
    }

    /**
     * 一键同步当前课表到系统日历
     */
    suspend fun syncCurrentTableToSystemCalendar(): Boolean {
        val appSettings = appSettingsRepository.getAppSettingsOnce()
        val currentTableId = appSettings.currentCourseTableId
        if (currentTableId.isEmpty()) return true

        val courses = courseDao.getCoursesWithWeeksByTableId(currentTableId).first()
        val alarmMinutes = appSettings.remindBeforeMinutes
        val courseConfig = appSettingsRepository.getCourseConfigOnce(currentTableId)

        val semesterStartDate = courseConfig?.semesterStartDate?.let {
            try { LocalDate.parse(it) } catch (_: Exception) { null }
        } ?: return true

        if (courseConfig.semesterTotalWeeks <= 0 || courses.isEmpty()) {
            return true
        }

        return CalendarAccountManager.syncCurrentTableToSystemCalendar(
            courses = courses,
            getTimeSlotsForDate = { date ->
                timeScheduleRepository.getEffectiveTimeSlotsOnce(currentTableId, date)
            },
            semesterStartDate = semesterStartDate,
            semesterTotalWeeks = courseConfig.semesterTotalWeeks,
            firstDayOfWeekInt = courseConfig.firstDayOfWeek,
            alarmMinutes = alarmMinutes,
            skippedDates = appSettings.skippedDates
        )
    }
}
