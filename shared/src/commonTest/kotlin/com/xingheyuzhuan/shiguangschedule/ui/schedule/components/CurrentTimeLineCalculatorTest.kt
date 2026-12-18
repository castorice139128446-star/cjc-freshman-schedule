package com.xingheyuzhuan.shiguangschedule.ui.schedule.components

import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.ui.schedule.MergedCourseBlock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CurrentTimeLineCalculatorTest {
    private val slots = listOf(
        TimeSlot("table", 1, "08:00", "09:20"),
        TimeSlot("table", 2, "10:00", "11:30"),
        TimeSlot("table", 3, "14:00", "15:40")
    )

    private fun block(section: Float, start: Int?, end: Int?) = MergedCourseBlock(
        day = 1, startSection = section, endSection = section + 0.5f, courses = emptyList(),
        rowWindowStartMinutes = start, rowWindowEndMinutes = end
    )

    @Test
    fun limitsAndFractionsUseTheFullGrid() {
        val windows = buildRowTimeWindows(slots, emptyList())
        assertNull(calculateCurrentTimeSection(479, windows))
        assertEquals(0f, calculateCurrentTimeSection(480, windows))
        assertEquals(0.5f, calculateCurrentTimeSection(520, windows))
        assertEquals(1f, calculateCurrentTimeSection(560, windows))
        assertEquals(3f, calculateCurrentTimeSection(940, windows))
        assertNull(calculateCurrentTimeSection(941, windows))
    }

    @Test
    fun staggeredBlocksUseTheirUnionAndOtherRowsUseSlotTimes() {
        val windows = buildRowTimeWindows(slots, listOf(
            block(1.2f, 600, 700), block(1f, 570, 670), block(1.3f, 540, 530),
            block(0f, null, 600), block(2f, 800, null)
        ))
        assertEquals(listOf(RowTimeWindow(480, 560), RowTimeWindow(570, 700), RowTimeWindow(840, 940)), windows)
        assertEquals(1f, calculateCurrentTimeSection(570, windows))
        assertEquals(1.5f, calculateCurrentTimeSection(635, windows))
        assertEquals(2f, calculateCurrentTimeSection(700, windows))
        assertEquals(2f, calculateCurrentTimeSection(720, windows))
        assertEquals(2f, calculateCurrentTimeSection(839, windows))
    }

    @Test
    fun overlappingWindowsPreferTheFirstMatchingRow() {
        val windows = listOf(RowTimeWindow(480, 600), RowTimeWindow(540, 660))
        assertEquals(0.75f, calculateCurrentTimeSection(570, windows))
        assertEquals(1f, calculateCurrentTimeSection(600, windows))
        assertEquals(1.75f, calculateCurrentTimeSection(630, windows))
    }

    @Test
    fun invalidRowsKeepTheirIndicesAndBreaksStayAtPreviousDivider() {
        val windows = listOf(null, RowTimeWindow(480, 560), null, RowTimeWindow(610, 600), RowTimeWindow(700, 800), null)
        assertNull(calculateCurrentTimeSection(479, windows))
        assertEquals(1.5f, calculateCurrentTimeSection(520, windows))
        assertEquals(2f, calculateCurrentTimeSection(650, windows))
        assertEquals(4f, calculateCurrentTimeSection(700, windows))
        assertNull(calculateCurrentTimeSection(801, windows))
    }

    @Test
    fun emptyAndMalformedInputsHaveNoLine() {
        assertTrue(buildRowTimeWindows(emptyList(), listOf(block(1f, 570, 700))).isEmpty())
        assertNull(calculateCurrentTimeSection(570, emptyList()))
        val windows = buildRowTimeWindows(listOf(
            TimeSlot("table", 1, "bad", "10:00"),
            TimeSlot("table", 2, "09:30", "25:01"),
            TimeSlot("table", 3, "11:00", "11:00"),
            TimeSlot("table", 4, "12:00", "11:00")
        ), listOf(block(0f, 600, 600)))
        assertEquals(4, windows.size)
        assertTrue(windows.all { it == null })
        assertNull(calculateCurrentTimeSection(570, windows + RowTimeWindow(600, 600)))
    }

    @Test
    fun outOfRangeBlockPositionsClampToGridEdges() {
        val windows = buildRowTimeWindows(slots, listOf(block(-0.1f, 470, 550), block(3f, 830, 950)))
        assertEquals(RowTimeWindow(470, 550), windows.first())
        assertEquals(RowTimeWindow(830, 950), windows.last())
    }
}
