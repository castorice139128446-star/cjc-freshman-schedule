package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.xingheyuzhuan.shiguangschedule.data.db.main.Course
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTable
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseWeek
import com.xingheyuzhuan.shiguangschedule.data.db.main.MainAppDatabase
import com.xingheyuzhuan.shiguangschedule.data.db.main.MainAppDatabaseConstructor
import java.nio.file.Files
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.FileSystem
import okio.Path.Companion.toOkioPath

internal class TestDataStore<T>(initial: T) : DataStore<T> {
    override val data = MutableStateFlow(initial)
    private val mutex = Mutex()

    override suspend fun updateData(transform: suspend (T) -> T): T = mutex.withLock {
        transform(data.value).also { data.value = it }
    }
}

internal class ScheduleTestDatabase(initialPrefs: Preferences = emptyPreferences()) : AutoCloseable {
    private val directory = Files.createTempDirectory("schedule-test")
    val db = Room.inMemoryDatabaseBuilder { MainAppDatabaseConstructor.initialize() }
        .setDriver(BundledSQLiteDriver())
        .build()
    val prefs = TestDataStore(initialPrefs)
    val appSettings = AppSettingsRepository(prefs, db.courseTableDao(), db.courseTableConfigDao())
    val timeSchedule = TimeScheduleRepository(
        db, db.timeTableDao(), db.timeSlotDao(), db.courseTimeBindingDao(), db.timeTableComboDao()
    )
    val courseTables by lazy {
        CourseTableRepository(db.courseTableDao(), db.courseDao(), db.courseWeekDao(), timeSchedule, appSettings, db)
    }
    val recoveryStore = CourseRecoveryStore(FileSystem.SYSTEM, directory.toOkioPath())

    fun conversion(style: StyleSettingsRepository) = CourseConversionRepository(
        db.courseDao(), db.courseWeekDao(), db.timeSlotDao(), appSettings, style, timeSchedule,
        db, db.courseTableDao(), recoveryStore
    )

    fun backup(style: StyleSettingsRepository) = BackupRepository(
        1, "test", db.courseTableDao(), courseTables, conversion(style), appSettings, style, db, recoveryStore
    )

    fun migrator() = StaggeredTimeMigrator(
        db, db.courseTableDao(), db.courseDao(), db.timeSlotDao(), db.timeTableDao(), appSettings, prefs
    )

    suspend fun addTable(id: String) = db.courseTableDao().insert(CourseTable(id, id, 1L))

    suspend fun addCourse(course: Course, vararg weeks: Int) {
        db.courseDao().insertAll(listOf(course))
        db.courseWeekDao().insertAll(weeks.map { CourseWeek(course.id, it) })
    }

    suspend fun execSql(sql: String) = db.useWriterConnection { connection -> connection.usePrepared(sql) { it.step() } }

    override fun close() {
        db.close()
        FileSystem.SYSTEM.deleteRecursively(directory.toOkioPath())
    }
}

internal fun testCourse(
    id: String, table: String, day: Int = 1, start: Int = 1, end: Int = start
) = Course(
    id = id, courseTableId = table, name = id, teacher = "", position = "南4304", day = day,
    startSection = start, endSection = end, isCustomTime = false,
    customStartTime = null, customEndTime = null, colorInt = 0
)
