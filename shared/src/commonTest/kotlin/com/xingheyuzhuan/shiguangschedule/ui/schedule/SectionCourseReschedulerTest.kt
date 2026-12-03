package com.xingheyuzhuan.shiguangschedule.ui.schedule

import com.xingheyuzhuan.shiguangschedule.data.db.main.Course
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SectionCourseReschedulerTest {
    private fun course(position: String = "南6116", name: String = "英语", start: String = "10:00", end: String = "11:40") = Course(
        id = "test", courseTableId = "table", name = name, teacher = "", position = position,
        day = 1, startSection = 1, endSection = 1, isCustomTime = true,
        customStartTime = start, customEndTime = end, colorInt = 0
    )

    @Test
    fun 仅横向移动保留错峰及手工自定义时间() {
        for (original in listOf(course(), course(start = "10:15", end = "11:25"))) {
            assertEquals(original.copy(day = 3), rescheduleCourseSections(original, 3, 1, 1))
        }
    }

    @Test
    fun B组课程改到第二大节仍使用B组时间() {
        val moved = rescheduleCourseSections(course(), 2, 2, 2)
        assertEquals(2, moved.startSection)
        assertEquals(2, moved.endSection)
        assertEquals("12:00", moved.customStartTime)
        assertEquals("13:40", moved.customEndTime)
        assertEquals("南6116", moved.position)
        assertTrue(moved.isCustomTime)
    }

    @Test
    fun A组和体育课移动后沿用A组() {
        for (original in listOf(
            course(position = "南1304", start = "09:30", end = "11:10"),
            course(name = "大学体育", start = "09:30", end = "11:10")
        )) {
            val moved = rescheduleCourseSections(original, 2, 3, 3)
            assertEquals("15:30", moved.customStartTime)
            assertEquals("17:10", moved.customEndTime)
            assertEquals(original.position, moved.position)
        }
    }

    @Test
    fun 延长错峰课程至多个大节采用末节结束时间() {
        val resized = rescheduleCourseSections(course(), 1, 1, 2)
        assertEquals("10:00", resized.customStartTime)
        assertEquals("13:40", resized.customEndTime)
        assertEquals(2, resized.endSection)
    }

    @Test
    fun 普通节次课程不自动变成错峰自定义课程() {
        val plain = course().copy(isCustomTime = false, customStartTime = null, customEndTime = null)
        val moved = rescheduleCourseSections(plain, 2, 2, 2)
        assertFalse(moved.isCustomTime)
        assertEquals(null, moved.customStartTime)
        assertEquals(null, moved.customEndTime)
    }
}
