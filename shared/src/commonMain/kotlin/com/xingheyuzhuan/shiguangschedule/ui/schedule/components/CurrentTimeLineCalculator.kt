package com.xingheyuzhuan.shiguangschedule.ui.schedule.components

import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.ui.schedule.MergedCourseBlock
import com.xingheyuzhuan.shiguangschedule.ui.schedule.parseMinuteOfDay
import kotlin.math.floor

internal data class RowTimeWindow(val startMinutes: Int, val endMinutes: Int)

internal fun buildRowTimeWindows(
    timeSlots: List<TimeSlot>,
    mergedCourses: List<MergedCourseBlock>
): List<RowTimeWindow?> {
    if (timeSlots.isEmpty()) return emptyList()
    val windows = MutableList<RowTimeWindow?>(timeSlots.size) { null }
    for (block in mergedCourses) {
        val start = block.rowWindowStartMinutes ?: continue
        val end = block.rowWindowEndMinutes ?: continue
        if (end <= start) continue
        val row = floor(block.startSection).toInt().coerceIn(timeSlots.indices)
        val previous = windows[row]
        windows[row] = RowTimeWindow(
            minOf(start, previous?.startMinutes ?: start),
            maxOf(end, previous?.endMinutes ?: end)
        )
    }

    // TimeSlotDao 按 number 升序返回，保留无效节次的行号。
    timeSlots.forEachIndexed { row, slot ->
        if (windows[row] != null) return@forEachIndexed
        val start = parseMinuteOfDay(slot.startTime) ?: return@forEachIndexed
        val end = parseMinuteOfDay(slot.endTime) ?: return@forEachIndexed
        if (end > start) windows[row] = RowTimeWindow(start, end)
    }
    return windows
}

internal fun calculateCurrentTimeSection(
    currentMinutes: Int,
    rowWindows: List<RowTimeWindow?>
): Float? {
    val valid = rowWindows.mapIndexedNotNull { row, window ->
        if (window != null && window.endMinutes > window.startMinutes) row to window else null
    }
    if (valid.isEmpty() || currentMinutes < valid.first().second.startMinutes ||
        currentMinutes > valid.last().second.endMinutes
    ) return null

    var divider: Float? = null
    for ((row, window) in valid) {
        if (currentMinutes in window.startMinutes..window.endMinutes) {
            val elapsed = currentMinutes - window.startMinutes
            return row + (elapsed.toFloat() / (window.endMinutes - window.startMinutes)).coerceIn(0f, 1f)
        }
        if (currentMinutes > window.endMinutes) divider = (row + 1).toFloat()
    }
    return divider
}
