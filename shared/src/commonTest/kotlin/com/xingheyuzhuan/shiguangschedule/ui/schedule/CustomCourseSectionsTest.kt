package com.xingheyuzhuan.shiguangschedule.ui.schedule

import com.xingheyuzhuan.shiguangschedule.data.db.main.Course
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseWithWeeks
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.ui.settings.course.CourseScheme
import com.xingheyuzhuan.shiguangschedule.ui.settings.course.toCourse
import kotlin.test.Test
import kotlin.test.assertEquals

class CustomCourseSectionsTest {
    private val slots = listOf(
        TimeSlot("cjc", 1, "10:00", "11:40"),
        TimeSlot("cjc", 2, "12:00", "13:40"),
        TimeSlot("cjc", 3, "16:00", "17:40"),
        TimeSlot("cjc", 4, "18:00", "19:40"),
        TimeSlot("cjc", 5, "20:30", "22:10")
    )
    private val scheme = CourseScheme(
        dbId = "course", startSection = 3, endSection = 3,
        isCustomTime = true, customStartTime = "16:00", customEndTime = "17:40"
    )
    private val original = scheme.toCourse("cjc", "高等数学", slots, null)

    private fun layout(course: Course) =
        CourseLayout.mergeCourses(listOf(CourseWithWeeks(course, emptyList())), slots, 1).single()

    @Test
    fun remarkOnlyKeepsThirdSectionAndRow() {
        val saved = scheme.copy(remark = "带教材").toCourse("cjc", original.name, slots, original)
        assertEquals("带教材", saved.remark)
        assertEquals(3, saved.startSection)
        assertEquals(3, saved.endSection)
        assertEquals(2f, layout(saved).startSection)
        // 即使当前作息表与导入时不同，也不能擅自重算有效的原节次。
        val shifted = original.copy(startSection = 2, endSection = 3)
        val preserved = scheme.copy(startSection = 2).toCourse("cjc", original.name, slots, shifted)
        assertEquals(2, preserved.startSection)
        assertEquals(3, preserved.endSection)
    }

    @Test
    fun legacyMissingOrInvalidSectionsUseCustomTimesForWindowAndRow() {
        for (section in listOf(null, 0, 99)) {
            val legacy = original.copy(startSection = section, endSection = section)
            val block = layout(legacy)
            assertEquals(2f, block.startSection)
            assertEquals(16 * 60, block.rowWindowStartMinutes)
            assertEquals(17 * 60 + 40, block.rowWindowEndMinutes)
            val saved = scheme.copy(startSection = 1, endSection = 1).toCourse("cjc", original.name, slots, legacy)
            assertEquals(3, saved.startSection)
            assertEquals(3, saved.endSection)
        }
    }

    @Test
    fun changedCustomTimesInferBothEndsOfStaggeredSpan() {
        val changed = scheme.copy(customStartTime = "11:30", customEndTime = "17:10")
        val saved = changed.toCourse("cjc", original.name, slots, original)
        assertEquals(2, saved.startSection)
        assertEquals(3, saved.endSection)
        assertEquals(1f, layout(saved).startSection)
    }
}
