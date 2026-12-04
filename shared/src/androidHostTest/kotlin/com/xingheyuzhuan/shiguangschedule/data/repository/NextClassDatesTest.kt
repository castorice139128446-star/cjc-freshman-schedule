package com.xingheyuzhuan.shiguangschedule.data.repository

import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTableConfig
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseTimeBinding.TargetType
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeTable
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeTableCombo
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeTableComboRule
import com.xingheyuzhuan.shiguangschedule.tool.NextClassState
import com.xingheyuzhuan.shiguangschedule.ui.schedule.nextClassState
import com.xingheyuzhuan.shiguangschedule.ui.schedule.observeNextClassDays
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

class NextClassDatesTest {
    private val sunday = LocalDate.parse("2026-09-06")
    private val monday = LocalDate.parse("2026-09-07")

    @Test
    fun sundayToMondayUsesDifferentWeeksAndTheScheduleEffectiveOnEachDate() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            with(fixture) {
                seed()
                addCourse(testCourse("wrong-monday", "table", day = 1), 1)
                addCourse(testCourse("right-monday", "table", day = 1), 2)
                addCourse(testCourse("future-sunday", "table", day = 7), 2)
                addCourse(testCourse("right-sunday", "table", day = 7, end = 2), 1)

                val (today, tomorrow) = observeNextClassDays(
                    sunday, CourseTableConfig("table", semesterStartDate = "2026-08-31"),
                    emptySet(), appSettings, courseTables, timeSchedule
                ).first()

                assertEquals(listOf("right-sunday"), today.courses.map { it.name })
                assertEquals("11:40", today.courses.single().endTime)
                assertEquals(NextClassState.AllDoneToday("right-monday", "10:00"), nextClassState(today, tomorrow, 20 * 60))
            }
        }
    }

    @Test
    fun weeksStartingOnSundayUseTheRealSundayAndRespectBothHolidays() = runBlocking {
        ScheduleTestDatabase().use { fixture ->
            with(fixture) {
                seed()
                addCourse(testCourse("sunday", "table", day = 7), 2)
                addCourse(testCourse("monday", "table", day = 1), 2)
                val config = CourseTableConfig("table", semesterStartDate = "2026-08-31", firstDayOfWeek = 7)

                val (today, holidayTomorrow) = observeNextClassDays(
                    sunday, config, setOf(monday.toString()), appSettings, courseTables, timeSchedule
                ).first()
                assertEquals("sunday", today.courses.single().name)
                assertEquals(NextClassState.AllDoneToday(null, null), nextClassState(today, holidayTomorrow, 20 * 60))

                val (holidayToday, tomorrow) = observeNextClassDays(
                    sunday, config, setOf(sunday.toString()), appSettings, courseTables, timeSchedule
                ).first()
                assertEquals(NextClassState.Holiday, nextClassState(holidayToday, tomorrow, 20 * 60))
            }
        }
    }

    private suspend fun ScheduleTestDatabase.seed() {
        addTable("table")
        db.timeTableDao().insert(TimeTable("table", null, 1L, 45, 10))
        db.timeTableDao().insert(TimeTable("monday-slots", "Monday", 1L, 45, 10))
        db.timeSlotDao().insertAll(listOf(
            TimeSlot("table", 1, "08:00", "09:40"),
            TimeSlot("table", 2, "10:00", "11:40"),
            TimeSlot("monday-slots", 1, "10:00", "11:40"),
            TimeSlot("monday-slots", 2, "12:00", "13:40")
        ))
        db.timeTableComboDao().insertCombo(TimeTableCombo("combo", "Combo", "table", 1L))
        db.timeTableComboDao().insertRules(listOf(TimeTableComboRule(
            "rule", "combo", "monday-slots", monday.toString(), monday.toString()
        )))
        timeSchedule.bindCourseTableToTimeSchedule("table", TargetType.COMBO, "combo")
    }
}
