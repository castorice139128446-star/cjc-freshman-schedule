package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.room3.withWriteTransaction
import com.xingheyuzhuan.shiguangschedule.data.db.main.Course
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseDao
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableConfig
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableDao
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTimeBinding.TargetType
import com.xingheyuzhuan.shiguangschedule.data.db.main.MainAppDatabase
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlotDao
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeTable
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeTableDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.format
import kotlinx.datetime.format.char
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single
import kotlin.time.Clock

/**
 * 昌吉学院「错峰作息」+「开学日期」历史数据迁移器。
 *
 * 迁移 2 —— 开学日期的背景（详见 [runSemesterStartMigrationIfNeeded]）：
 * 老版本在导入时用「课表最早周次 = 当前周」反推开学日期，算出来的日期是错的
 * （例如实际应为 9/1 却存成了 9/15）；适配器虽然已经修好，但只对「重新导入」生效，
 * 所以这里在启动时把已存在课表的开学日期直接改成本学期应有的默认值。
 *
 * 两个迁移各自有独立的版本标记，互不影响，任何一个出问题都不影响另一个和 App 启动。
 *
 * 迁移 1 —— 错峰作息：
 *
 * 背景：老版本（v9.29 及以前）导入的课表里，课程只有节次（`startSection`/`endSection`），
 * `isCustomTime == false`，课表作息也是旧时间；而新版本的课表渲染依赖每门课的**真实错峰时间**。
 * 以前只有「重新导入」才会写入，用户每次升级都要重新导入一次。
 *
 * 所以这里在 App 启动时自动跑一次迁移：
 * 1. 按「楼宇」给每门课补上真实上下课时间（写入 `isCustomTime` / `customStartTime` / `customEndTime`）；
 * 2. 按该课表里 A/B 两组课程数的**多数派**，重写该课表的 5 条 `TimeSlot`（大节作息）；
 * 3. **绝不改动 `position`** —— 导入的是什么，显示就还是什么。
 *
 * 规则与适配器 `shared/assets/offline_repo/schools/resources/CJC/cjc_qz_01.js`
 * 里的 `CJC_TIME_GROUPS` / `cjcGroupOfPosition` / `applyStaggeredTimes` 保持一致，
 * 这样「迁移的结果」与「重新导入的结果」不会有差异。
 *
 * 迁移只做一次：完成后往 AppSettings DataStore 写一个版本标记，之后启动直接跳过。
 */
@Suppress("unused")
@Single(createdAtStart = true)
class StaggeredTimeMigrator(
    private val database: MainAppDatabase,
    private val courseTableDao: CourseTableDao,
    private val courseDao: CourseDao,
    private val timeSlotDao: TimeSlotDao,
    private val timeTableDao: TimeTableDao,
    /** 复用既有写入路径 [AppSettingsRepository.insertOrUpdateCourseConfig]，不自己写 SQL */
    private val appSettingsRepository: AppSettingsRepository,
    @Named("AppSettings") private val dataStore: DataStore<Preferences>
) {

    companion object {
        /** 当前迁移版本；以后规则再变时 +1，老用户会再迁移一遍（已自定义时间的课仍不会被覆盖） */
        const val STAGGERED_TIME_MIGRATION_VERSION = 1

        /**
         * 开学日期迁移版本；以后默认开学日规则再变时 +1，老用户会再迁移一遍。
         *
         * 与错峰迁移的 [STAGGERED_TIME_MIGRATION_VERSION] 各自独立，
         * 两个「已迁移」标记 Key 也是分开的（见 [KEY_SEMESTER_START_MIGRATION_VERSION]）。
         */
        const val SEMESTER_START_MIGRATION_VERSION = 2

        /**
         * 迁移完成标记。
         *
         * 直接放在 AppSettings 的 DataStore 里，用私有 Key 而不是往 `AppSettingsModel` 加字段：
         * 这样 `fromPreferences` / `insertOrUpdateAppSettings` 的往返逻辑一个字都不用动，
         * 出问题的面积最小（加字段要同时改模型、读、写三处，漏一处就会静默丢设置）。
         */
        private val KEY_MIGRATION_VERSION = intPreferencesKey("staggered_time_migration_version")

        /**
         * 「开学日期」迁移完成标记。
         *
         * 刻意与错峰的 [KEY_MIGRATION_VERSION] 用**两个不同的 Key**：
         * 这样任意一个迁移被跳过（版本号相同、或另一个先写完了标记）都不会影响另一个，
         * 将来单独给某一个迁移 +1 也不会把另一个迁移重新触发一遍。
         */
        private val KEY_SEMESTER_START_MIGRATION_VERSION =
            intPreferencesKey("semester_start_migration_version")

        /**
         * 开学日期格式化器：与 `CourseTableConfig.semesterStartDate` 约定的
         * `"yyyy-MM-dd"` 格式保持一致（月份不补零会与既有解析逻辑对不上）。
         */
        private val SEMESTER_START_DATE_FORMATTER = LocalDate.Format {
            year()
            char('-')
            monthNumber()
            char('-')
            day()
        }

        /** A 组（1/3/4 号楼、体育馆）：5 个大节的起止时间 */
        private val GROUP_A_SLOTS = listOf(
            "09:30" to "11:10",
            "11:30" to "13:10",
            "15:30" to "17:10",
            "17:30" to "19:10",
            "20:30" to "22:10"
        )

        /** B 组（2/5/6/7 号楼、图书馆、综合楼、物理楼）：5 个大节的起止时间 */
        private val GROUP_B_SLOTS = listOf(
            "10:00" to "11:40",
            "12:00" to "13:40",
            "16:00" to "17:40",
            "18:00" to "19:40",
            "20:30" to "22:10"
        )

        private val LEGACY_SLOTS = listOf(
            "10:00" to "11:40",
            "12:10" to "13:50",
            "16:00" to "17:40",
            "18:00" to "19:30",
            "20:30" to "22:00"
        )

        private val GROUP_A_BUILDINGS = setOf(1, 3, 4)
        private val GROUP_B_BUILDINGS = setOf(2, 5, 6, 7)

        /** 体育馆 / 操场 / 体育场 属于 A 组 */
        private val SPORTS_POSITION_REGEX = Regex("体育馆|操场|体育场")

        /** 图书馆 / 综合楼 / 物理楼（园丁校区）属于 B 组 */
        private val CAMPUS_B_POSITION_REGEX = Regex("图书馆|综合楼|物理楼")

        /** 方向字（东南西北中）后面紧跟的第一个数字才是楼号：南7410 → 7 */
        private val LEADING_DIRECTION_BUILDING_REGEX = Regex("^[东南西北中]\\s*(\\d)")

        /** 没有方向字时，取开头的第一个数字：7410 → 7 */
        private val LEADING_BUILDING_REGEX = Regex("^(\\d)")

        /** 课程名含「体育」的课，一律按体育馆那一组（A 组）算时间 */
        private val PE_COURSE_NAME_REGEX = Regex("体育")

        /**
         * 由上课地点判断属于哪一组错峰作息。
         * 与适配器 `cjcGroupOfPosition` 一致：识别不出楼宇就按 B 组兜底。
         */
        fun groupOfPosition(position: String): String {
            if (SPORTS_POSITION_REGEX.containsMatchIn(position)) return "A"
            if (CAMPUS_B_POSITION_REGEX.containsMatchIn(position)) return "B"

            val match = LEADING_DIRECTION_BUILDING_REGEX.find(position)
                ?: LEADING_BUILDING_REGEX.find(position)
            val building = match?.groupValues?.getOrNull(1)?.toIntOrNull()

            if (building != null) {
                if (building in GROUP_A_BUILDINGS) return "A"
                if (building in GROUP_B_BUILDINGS) return "B"
            }
            return "B"
        }

        /** 某门课属于哪一组：课程名含「体育」的优先按 A 组算 */
        fun groupOfCourse(course: Course): String {
            return if (PE_COURSE_NAME_REGEX.containsMatchIn(course.name)) {
                "A"
            } else {
                groupOfPosition(course.position)
            }
        }

        /** 取某一组里第 n 个大节的起止时间，越界返回 null */
        fun slotOf(group: String, number: Int): Pair<String, String>? {
            val slots = if (group == "A") GROUP_A_SLOTS else GROUP_B_SLOTS
            return slots.getOrNull(number - 1)
        }

        /** 生成某一组的 5 条节次时间 */
        private fun timeSlotsOf(group: String, tableId: String): List<TimeSlot> {
            val slots = if (group == "A") GROUP_A_SLOTS else GROUP_B_SLOTS
            return slots.mapIndexed { index, (start, end) ->
                TimeSlot(
                    timeTableId = tableId,
                    number = index + 1,
                    startTime = start,
                    endTime = end
                )
            }
        }
    }

    // 两项迁移独立执行，启动界面无需等待。
    internal val startupMigration = CoroutineScope(Dispatchers.IO).launch {
        launch { runMigrationIfNeeded() }
        launch { runSemesterStartMigrationIfNeeded() }
    }

    /**
     * 读取持久化标记，未迁移过才执行。
     * @return true 表示本次真的执行了迁移
     */
    suspend fun runMigrationIfNeeded(): Boolean {
        return try {
            val doneVersion = dataStore.data.first()[KEY_MIGRATION_VERSION] ?: 0
            if (doneVersion >= STAGGERED_TIME_MIGRATION_VERSION) return false

            var migratedTables = 0
            var migratedCourses = 0
            var failedTables = 0

            // 逐张课表迁移：单张课表失败不影响其他课表
            courseTableDao.getAllCourseTables().first().forEach { table ->
                try {
                    val (tableMigrated, coursesDelta) = migrateTable(table.id)
                    if (tableMigrated) migratedTables += 1
                    migratedCourses += coursesDelta
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failedTables += 1
                    println("错峰时间迁移：课表 ${table.id} 迁移失败：${e.message}")
                }
            }

            // 失败时保留旧标记，让下次启动重试。
            if (failedTables == 0) {
                dataStore.edit { prefs ->
                    prefs[KEY_MIGRATION_VERSION] = STAGGERED_TIME_MIGRATION_VERSION
                }
            }
            println("错峰时间迁移：处理 $migratedTables 张课表、$migratedCourses 门课程，$failedTables 张失败")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 兜底：迁移彻底失败也不影响 App 启动，且不写标记，下次启动重试
            println("错峰时间迁移失败：${e.message}")
            false
        }
    }

    /**
     * 「开学日期」迁移：把每一张课表的 `semesterStartDate` 直接改写成「当前学期应有的默认开学日」。
     *
     * 背景：老版本的导入适配器用「课表最早周次 = 当前周」反推开学日期，算出来的日期是错的
     * （实际应为 9/1，却存成了 9/15，用户看到的当前周也跟着错）。适配器虽然已经修好，
     * 但只对「重新导入」的人生效；所以这里对**已经存在的课表**做一次性修正。
     *
     * 默认开学日规则（按运行当天所在月份判断）：
     * - 2~7 月  → 下学期 → 当年 2 月 20 日
     * - 8~12 月 → 上学期 → 当年 9 月 1 日
     * - 1 月    → 上学期（跨年）→ 去年 9 月 1 日
     *
     * 幂等性：只跑一次，完成后写 [KEY_SEMESTER_START_MIGRATION_VERSION]；重启直接跳过。
     *
     * ⚠️ 这是**有损**迁移：用户手动改过的开学日期同样会被覆盖成上面的默认日期
     * （老板明确要求「覆盖安装后所有人的开学日期都直接变成 9 月 1 日 / 2 月 20 日，
     * 不用重新导入」），所以覆盖用户自定义值是**预期行为**，不是 bug。
     * 如果将来要保护用户自定义值，必须同时换掉标记版本号，否则老用户不会重新触发。
     *
     * 边界：
     * - 该课表还没有配置行时，复用 AppSettingsRepository 的默认模板新建一条配置
     *   （`COURSE_CONFIG_TEMPLATE`：显示周末、20 周、周一为首日），只改开学日期；
     * - 单张课表失败只打印日志并跳过，不影响其它课表，也不影响这两个迁移和 App 启动。
     *
     * @return true 表示本次真的执行了迁移
     */
    suspend fun runSemesterStartMigrationIfNeeded(): Boolean {
        return try {
            val doneVersion = dataStore.data.first()[KEY_SEMESTER_START_MIGRATION_VERSION] ?: 0
            if (doneVersion >= SEMESTER_START_MIGRATION_VERSION) return false

            val displayDate = defaultSemesterStartDate()
            var migratedTables = 0
            var failedTables = 0

            // 逐张课表迁移：单张课表失败不影响其他课表
            courseTableDao.getAllCourseTables().first().forEach { table ->
                try {
                    database.withWriteTransaction {
                        val current = appSettingsRepository.getCourseConfigOnce(table.id)
                        val date = displayDate.format(SEMESTER_START_DATE_FORMATTER)
                        if (current?.semesterStartDate != date) {
                            appSettingsRepository.insertOrUpdateCourseConfig(
                                (current ?: CourseTableConfig(courseTableId = table.id))
                                    .copy(semesterStartDate = date)
                            )
                        }
                    }
                    migratedTables += 1
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failedTables += 1
                    println("开学日期迁移：课表 ${table.id} 迁移失败：${e.message}")
                }
            }

            if (failedTables == 0) {
                dataStore.edit { prefs ->
                    prefs[KEY_SEMESTER_START_MIGRATION_VERSION] = SEMESTER_START_MIGRATION_VERSION
                }
            }
            println(semesterStartMigrationSummary(migratedTables, failedTables, displayDate))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 兜底：迁移彻底失败也不影响 App 启动，且不写标记，下次启动重试
            println("开学日期迁移失败：${e.message}")
            false
        }
    }

    /**
     * 按「今天」推出当前学期应有的默认开学日。
     * 日期计算只用 kotlinx.datetime，不引入 java.time（iOS 端要能编译）。
     */
    private fun defaultSemesterStartDate(): LocalDate {
    // 【临时】老板指定：开学日期一律按 2026-09-01 算。
    // 教务页面不提供「当前周」，其「学年学期」下拉又列着多个学期（含未来学期），
    // 自动判断容易把学期认错（实测曾算出 2028-02-20），所以先写死。
    return LocalDate(2026, Month.SEPTEMBER, 1)
}

    /** 迁移报表：成功/失败张数与实际写入的开学日期 */
    private fun semesterStartMigrationSummary(
        migratedTables: Int,
        failedTables: Int,
        displayDate: LocalDate
    ): String {
        val dateText = displayDate.format(SEMESTER_START_DATE_FORMATTER)
        val failedSuffix = if (failedTables > 0) "（$failedTables 张失败）" else ""
        return "开学日期迁移：$migratedTables 张课表 → $dateText$failedSuffix"
    }

    /**
     * 迁移一张课表下需要处理的所有课程，并按多数派重写该课表的节次时间。
     *
     * 幂等性：已有自定义时间的课程会被跳过（不覆盖用户数据），
     * 所以同一张课表重复跑不会产生任何变化。
     *
     * @return Pair(是否真的改写过课程, 成功改写的课程数)
     */
    private suspend fun migrateTable(tableId: String): Pair<Boolean, Int> = database.withWriteTransaction {
        val binding = database.courseTimeBindingDao().getBindingByCourseTableId(tableId)
        if (binding != null && (binding.targetType != TargetType.SINGLE || binding.targetId != tableId)) {
            return@withWriteTransaction false to 0
        }

        val existingTable = timeTableDao.getTimeTableById(tableId)
        if (!existingTable?.name.isNullOrBlank()) return@withWriteTransaction false to 0

        val slots = timeSlotDao.getTimeSlotsOnceByTimeTableId(tableId)
        val courses = courseDao.getCoursesByTableIdOnce(tableId)
        val sectionCourses = courses.filterNot {
            it.isCustomTime && !it.customStartTime.isNullOrBlank() && !it.customEndTime.isNullOrBlank()
        }
        if (sectionCourses.isEmpty() || sectionCourses.any {
            val start = it.startSection ?: 1
            start !in 1..LEGACY_SLOTS.size || (it.endSection ?: start) !in start..LEGACY_SLOTS.size
        }) return@withWriteTransaction false to 0

        // 没有作息时，至少需要课程地点能识别出旧导入使用的楼宇格式。
        val matchesLegacy = if (slots.isEmpty()) {
            sectionCourses.any { LEADING_DIRECTION_BUILDING_REGEX.containsMatchIn(it.position) }
        } else {
            slots.map { it.number } == (1..LEGACY_SLOTS.size).toList() &&
                slots.map { it.startTime to it.endTime } == LEGACY_SLOTS
        }
        if (!matchesLegacy) return@withWriteTransaction false to 0

        val coursesByGroup = sectionCourses.groupBy(::groupOfCourse)
        coursesByGroup.forEach { (group, groupCourses) ->
            groupCourses.forEach { course ->
                val start = course.startSection ?: 1
                courseDao.update(
                    course.copy(
                        isCustomTime = true,
                        customStartTime = checkNotNull(slotOf(group, start)).first,
                        customEndTime = checkNotNull(slotOf(group, course.endSection ?: start)).second
                    )
                )
            }
        }

        val mainGroup = if (coursesByGroup["A"].orEmpty().size > coursesByGroup["B"].orEmpty().size) "A" else "B"
        if (existingTable == null) {
            timeTableDao.insertOrUpdate(
                TimeTable(
                    id = tableId,
                    name = null,
                    createdAt = Clock.System.now().toEpochMilliseconds(),
                    defaultClassDuration = 45,
                    defaultBreakDuration = 10
                )
            )
        }
        val aliasByNumber = slots.associate { it.number to it.alias }
        timeSlotDao.insertAll(timeSlotsOf(mainGroup, tableId).map { it.copy(alias = aliasByNumber[it.number]) })

        true to sectionCourses.size
    }
}
