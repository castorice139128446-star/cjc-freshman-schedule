package com.xingheyuzhuan.shiguangschedule.ui.today

import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableConfig
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTimeBinding.TargetType
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeTable
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeTableCombo
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeTableComboRule
import com.xingheyuzhuan.shiguangschedule.data.model.AppSettingsModel
import com.xingheyuzhuan.shiguangschedule.data.repository.ScheduleTestDatabase
import com.xingheyuzhuan.shiguangschedule.data.repository.testCourse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

class TodayScheduleViewModelTest {
    private val sunday = LocalDate.parse("2026-09-06")
    private val monday = LocalDate.parse("2026-09-07")
    private val semester = CourseTableConfig("table", semesterStartDate = "2026-08-31")

    private suspend fun ScheduleTestDatabase.schedule(
        config: CourseTableConfig? = semester,
        holidays: Set<String> = emptySet()
    ) = TodayScheduleViewModel.observeSchedule(
        sunday, AppSettingsModel(currentCourseTableId = "table", skippedDates = holidays),
        config, appSettings, courseTables, timeSchedule
    ).first()

    @Test
    fun coursesOverrideAllReasonsAndSemesterStatusOverridesHolidays() {
        for (status in TodayStatus.entries) {
            assertNull(resolveEmptyReason(status, isHoliday = true, hasCourses = true))
        }
        assertEquals(TodayEmptyReason.NoSemesterConfig, resolveEmptyReason(TodayStatus.NoSemesterConfig, true, false))
        assertEquals(TodayEmptyReason.Vacation, resolveEmptyReason(TodayStatus.Vacation, true, false))
        assertEquals(TodayEmptyReason.SemesterEnded, resolveEmptyReason(TodayStatus.SemesterEnded, true, false))
        assertEquals(TodayEmptyReason.Holiday, resolveEmptyReason(TodayStatus.Normal, true, false))
        assertEquals(TodayEmptyReason.NoCourses, resolveEmptyReason(TodayStatus.Normal, false, false))
    }

    @Test
    fun mondayUsesItsOwnWeekCoursesAndEffectiveTimeSlots() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            with(fixture) {
                addTable("table")
                db.timeTableDao().insert(TimeTable("table", createdAt = 1L))
                db.timeTableDao().insert(TimeTable("special", "Monday", 1L))
                db.timeSlotDao().insertAll(listOf(
                    TimeSlot("table", 1, "08:00", "09:40"),
                    TimeSlot("special", 1, "10:00", "11:40")
                ))
                db.timeTableComboDao().insertCombo(TimeTableCombo("combo", "Combo", "table", 1L))
                db.timeTableComboDao().insertRules(listOf(
                    TimeTableComboRule("rule", "combo", "special", monday.toString(), monday.toString())
                ))
                timeSchedule.bindCourseTableToTimeSchedule("table", TargetType.COMBO, "combo")
                addCourse(testCourse("sunday", "table", day = 7), 1)
                addCourse(testCourse("lastMonday", "table"), 1)
                addCourse(testCourse("monday", "table"), 2)
                addCourse(testCourse("early", "table").copy(
                    isCustomTime = true, customStartTime = "07:30", customEndTime = "08:00"
                ), 2)

                val state = schedule()
                assertEquals(sunday, state.today)
                assertEquals(1, state.weekIndex)
                assertEquals("08:00", state.courses.single().startTime)
                assertNull(state.emptyReason)
                val tomorrow = assertNotNull(state.tomorrow)
                assertEquals(monday, tomorrow.date)
                assertEquals(2, tomorrow.weekIndex)
                assertEquals(listOf("early", "monday"), tomorrow.courses.map { it.course.id })
                assertEquals(listOf("07:30", "10:00"), tomorrow.courses.map { it.startTime })
                assertEquals("11:40", tomorrow.courses.last().endTime)
                assertNull(tomorrow.emptyReason)
            }
        }
    }

    @Test
    fun sundayWeekStartAndHolidayApplyIndependentlyToEachDay() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            fixture.addTable("table")
            fixture.addCourse(testCourse("sun", "table", day = 7), 2)
            fixture.addCourse(testCourse("mon", "table"), 2)
            val config = semester.copy(firstDayOfWeek = 7)
            val today = fixture.schedule(config, setOf(monday.toString()))
            assertEquals(2, today.weekIndex)
            assertFalse(today.isHoliday)
            assertEquals("sun", today.courses.single().course.id)
            val tomorrow = assertNotNull(today.tomorrow)
            assertEquals(2, tomorrow.weekIndex)
            assertTrue(tomorrow.isHoliday)
            assertTrue(tomorrow.courses.isEmpty())
            assertEquals(TodayEmptyReason.Holiday, tomorrow.emptyReason)

            val holiday = fixture.schedule(config, setOf(sunday.toString()))
            assertTrue(holiday.isHoliday)
            assertEquals(TodayEmptyReason.Holiday, holiday.emptyReason)
            assertTrue(holiday.courses.isEmpty())
            assertEquals("mon", assertNotNull(holiday.tomorrow).courses.single().course.id)
        }
    }

    @Test
    fun missingConfigAndSemesterBoundariesHaveDistinctReasons() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            fixture.addTable("table")
            val missing = fixture.schedule(config = null)
            assertEquals(TodayEmptyReason.NoSemesterConfig, missing.emptyReason)
            assertEquals(TodayEmptyReason.NoSemesterConfig, missing.tomorrow?.emptyReason)

            val before = fixture.schedule(semester.copy(semesterStartDate = monday.toString()))
            assertEquals(TodayEmptyReason.Vacation, before.emptyReason)
            assertEquals(TodayStatus.Normal, before.tomorrow?.status)
            assertEquals(1, before.tomorrow?.weekIndex)
            assertEquals(TodayEmptyReason.NoCourses, before.tomorrow?.emptyReason)

            val last = fixture.schedule(semester.copy(semesterTotalWeeks = 1), setOf(monday.toString()))
            assertEquals(TodayStatus.Normal, last.status)
            val after = assertNotNull(last.tomorrow)
            assertEquals(0, after.weekIndex)
            assertTrue(after.isHoliday)
            assertEquals(TodayStatus.SemesterEnded, after.status)
            assertEquals(TodayEmptyReason.SemesterEnded, after.emptyReason)
        }
    }
}
