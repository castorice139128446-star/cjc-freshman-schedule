package com.xingheyuzhuan.shiguangschedule.data.repository

import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class CourseOccurrenceMoveTest {
    @Test
    fun boundsOwnershipAndActualSourceWeekAreChecked() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            with(fixture) {
                addTable("table")
                addTable("other")
                appSettings.insertOrUpdateCourseConfig(CourseTableConfig("table", semesterTotalWeeks = 4))
                val source = testCourse("course", "table")
                addCourse(source, 1, 3)
                val target = source.copy(day = 2)
                for (week in listOf(0, 5)) {
                    assertFailsWith<IllegalArgumentException> { courseTables.moveCourseOccurrence("table", 1, week, target) }
                }
                assertFailsWith<IllegalArgumentException> { courseTables.moveCourseOccurrence("table", 2, 4, target) }
                assertFailsWith<IllegalArgumentException> {
                    courseTables.moveCourseOccurrence("other", 1, 4, target.copy(courseTableId = "other"))
                }
                assertEquals(listOf(1, 3), db.courseWeekDao().getWeeksByCourseId(source.id).first().map { it.weekNumber })
                assertEquals(listOf(source), db.courseDao().getCoursesByTableIdOnce("table"))
            }
        }
    }

    @Test
    fun failedNewWeekInsertionRollsBackBothSplitWrites() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            with(fixture) {
                addTable("table")
                val source = testCourse("course", "table")
                addCourse(source, 1, 3)
                execSql("""
                    CREATE TRIGGER fail_split BEFORE INSERT ON course_weeks
                    WHEN NEW.weekNumber = 4 BEGIN SELECT RAISE(ABORT, 'week write failed'); END
                """.trimIndent())

                val target = source.copy(day = 2)
                assertFails { courseTables.moveCourseOccurrence("table", 1, 4, target) }
                assertEquals(listOf(1, 3), db.courseWeekDao().getWeeksByCourseId(source.id).first().map { it.weekNumber })
                assertEquals(listOf(source), db.courseDao().getCoursesByTableIdOnce("table"))

                execSql("DROP TRIGGER fail_split")
                courseTables.moveCourseOccurrence("table", 1, 4, target)
                val split = db.courseDao().getCoursesWithWeeksByDayAndWeek("table", 2, 4).first().single()
                assertEquals(target, split.course.copy(id = source.id))
                assertEquals(listOf(3), db.courseWeekDao().getWeeksByCourseId(source.id).first().map { it.weekNumber })
            }
        }
    }
}
