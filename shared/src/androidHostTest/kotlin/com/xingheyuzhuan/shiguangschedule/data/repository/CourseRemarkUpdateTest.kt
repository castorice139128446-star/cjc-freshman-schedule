package com.xingheyuzhuan.shiguangschedule.data.repository

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

class CourseRemarkUpdateTest {
    @Test
    fun onlyTargetRemarkChangesAndWeeksArePreserved() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            fixture.addTable("table")
            val course = testCourse("course", "table", day = 3, start = 2, end = 4).copy(
                isCustomTime = true, customStartTime = "09:30", customEndTime = "11:40",
                colorInt = 7, remark = "旧备注"
            )
            val other = course.copy(id = "other")
            fixture.addCourse(course, 1, 3, 8)
            fixture.addCourse(other, 2)
            fixture.courseTables.updateCourseRemark(course.id, "  带实验报告  ")
            val dao = fixture.db.courseDao()
            val updated = assertNotNull(dao.getCourseWithWeeksById(course.id))
            assertEquals(course.copy(remark = "带实验报告"), updated.course)
            assertEquals(listOf(1, 3, 8), updated.weeks.map { it.weekNumber }.sorted())
            assertEquals(other, dao.getCourseWithWeeksById(other.id)?.course)
        }
    }

    @Test
    fun blankEmptyAndNullClearTheRemark() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            fixture.addTable("table")
            fixture.addCourse(testCourse("course", "table"), 1)
            for (value in listOf(" \t\n ", "", null)) {
                fixture.courseTables.updateCourseRemark("course", "old")
                fixture.courseTables.updateCourseRemark("course", value)
                val stored = assertNotNull(fixture.db.courseDao().getCourseWithWeeksById("course"))
                assertNull(stored.course.remark)
            }
        }
    }

    @Test
    fun trimsBeforeTakingFirst300Characters() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            fixture.addTable("table")
            fixture.addCourse(testCourse("course", "table"), 1)
            val expected = "文".repeat(300)
            fixture.courseTables.updateCourseRemark("course", "  ${expected}多余内容  ")
            assertEquals(expected, fixture.db.courseDao().getCourseWithWeeksById("course")?.course?.remark)
        }
    }
}
