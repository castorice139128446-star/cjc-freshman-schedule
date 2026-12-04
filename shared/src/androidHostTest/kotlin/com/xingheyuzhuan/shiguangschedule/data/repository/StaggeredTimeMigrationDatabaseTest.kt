package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.datastore.preferences.core.intPreferencesKey
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTimeBinding.TargetType
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeTable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class StaggeredTimeMigrationDatabaseTest {
    private val timeVersion = intPreferencesKey("staggered_time_migration_version")
    private val semesterVersion = intPreferencesKey("semester_start_migration_version")

    @Test
    fun onlyConfirmedLegacyTimetablesAreMigrated() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            with(fixture) {
                val manualSlots = legacySlots("manual") + TimeSlot("manual", 6, "22:10", "23:00")
                addTableWithSlots("manual", manualSlots)
                addTableWithSlots("legacy", legacySlots("legacy"))
                addTableWithSlots("public-binding", legacySlots("public-binding"))
                addTableWithSlots("unset", emptyList())
                addTableWithSlots("custom", legacySlots("custom").map { it.copy(startTime = "08:00") })
                db.timeTableDao().insert(TimeTable("public", "公共作息", 1L, 45, 10))
                timeSchedule.bindCourseTableToTimeSchedule("public-binding", TargetType.SINGLE, "public")

                migrator().startupMigration.join()
                assertEquals(manualSlots, db.timeSlotDao().getTimeSlotsOnceByTimeTableId("manual"))
                assertFalse(db.courseDao().getCourseWithWeeksById("manual")!!.course.isCustomTime)
                assertFalse(db.courseDao().getCourseWithWeeksById("public-binding")!!.course.isCustomTime)
                assertFalse(db.courseDao().getCourseWithWeeksById("custom")!!.course.isCustomTime)
                assertTrue(db.courseDao().getCourseWithWeeksById("unset")!!.course.isCustomTime)
                val migrated = db.courseDao().getCourseWithWeeksById("legacy")!!.course
                assertEquals("09:30", migrated.customStartTime)
                assertEquals("13:10", migrated.customEndTime)
                assertEquals("旧别名", db.timeSlotDao().getTimeSlot(1, "legacy")?.alias)
                assertEquals(1, prefs.data.value[timeVersion])
                assertEquals(2, prefs.data.value[semesterVersion])
            }
        }
    }

    @Test
    fun failedTimeWriteRollsBackOnlyItsTableAndDoesNotMarkComplete() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            with(fixture) {
                addTableWithSlots("failed", legacySlots("failed"))
                addTableWithSlots("good", legacySlots("good"))
                execSql("""
                    CREATE TRIGGER fail_migration BEFORE INSERT ON time_slots
                    WHEN NEW.timeTableId = 'failed' BEGIN SELECT RAISE(ABORT, 'time write failed'); END
                """.trimIndent())

                val migrator = migrator()
                migrator.startupMigration.join()
                assertFalse(db.courseDao().getCourseWithWeeksById("failed")!!.course.isCustomTime)
                assertEquals(legacySlots("failed"), db.timeSlotDao().getTimeSlotsOnceByTimeTableId("failed"))
                assertTrue(db.courseDao().getCourseWithWeeksById("good")!!.course.isCustomTime)
                assertNull(prefs.data.value[timeVersion])

                execSql("DROP TRIGGER fail_migration")
                assertTrue(migrator.runMigrationIfNeeded())
                assertTrue(db.courseDao().getCourseWithWeeksById("failed")!!.course.isCustomTime)
                assertEquals(1, prefs.data.value[timeVersion])
            }
        }
    }

    @Test
    fun failedSemesterWriteLeavesMarkerUnsetUntilRetry() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            with(fixture) {
                addTable("failed")
                addTable("good")
                execSql("""
                    CREATE TRIGGER fail_config BEFORE INSERT ON course_table_config
                    WHEN NEW.courseTableId = 'failed' BEGIN SELECT RAISE(ABORT, 'config write failed'); END
                """.trimIndent())

                val migrator = migrator()
                migrator.startupMigration.join()
                assertNull(appSettings.getCourseConfigOnce("failed"))
                assertEquals("2026-09-01", appSettings.getCourseConfigOnce("good")?.semesterStartDate)
                assertNull(prefs.data.value[semesterVersion])

                execSql("DROP TRIGGER fail_config")
                assertTrue(migrator.runSemesterStartMigrationIfNeeded())
                assertEquals("2026-09-01", appSettings.getCourseConfigOnce("failed")?.semesterStartDate)
                assertEquals(2, prefs.data.value[semesterVersion])
            }
        }
    }

    private suspend fun ScheduleTestDatabase.addTableWithSlots(id: String, slots: List<TimeSlot>) {
        addTable(id)
        addCourse(testCourse(id, id, end = 2), 1)
        if (slots.isNotEmpty()) {
            db.timeTableDao().insert(TimeTable(id, null, 1L, 45, 10))
            db.timeSlotDao().insertAll(slots)
        }
    }

    private fun legacySlots(table: String) = listOf(
        TimeSlot(table, 1, "10:00", "11:40", "旧别名"),
        TimeSlot(table, 2, "12:10", "13:50"),
        TimeSlot(table, 3, "16:00", "17:40"),
        TimeSlot(table, 4, "18:00", "19:30"),
        TimeSlot(table, 5, "20:30", "22:00")
    )
}
