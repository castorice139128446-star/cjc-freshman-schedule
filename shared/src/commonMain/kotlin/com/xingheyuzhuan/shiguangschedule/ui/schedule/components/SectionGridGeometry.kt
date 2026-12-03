package com.xingheyuzhuan.shiguangschedule.ui.schedule.components

import kotlin.math.floor
import kotlin.math.roundToInt

/** 持久化使用整节范围；显示坐标允许包含错峰时间产生的行内比例。 */
internal data class SectionRange(val start: Int, val endExclusive: Int)

internal class SectionGridGeometry(private val rowHeights: List<Float>) {
    private val rowTops = rowHeights.runningFold(0f) { top, height -> top + height }
    val totalHeight: Float get() = rowTops.last()

    init {
        require(rowHeights.all { it.isFinite() && it > 0f })
    }

    fun toPx(section: Float): Float {
        if (rowHeights.isEmpty()) return 0f
        val clamped = section.coerceIn(0f, rowHeights.size.toFloat())
        val row = floor(clamped).toInt().coerceAtMost(rowHeights.lastIndex)
        return rowTops[row] + (clamped - row) * rowHeights[row]
    }

    fun toSection(y: Float): Float {
        if (rowHeights.isEmpty()) return 0f
        val clamped = y.coerceIn(0f, totalHeight)
        val row = rowHeights.indices.firstOrNull { clamped < rowTops[it + 1] } ?: rowHeights.lastIndex
        return row + (clamped - rowTops[row]) / rowHeights[row]
    }

    fun rowAt(y: Float): Int = floor(toSection(y)).toInt().coerceIn(0, rowHeights.lastIndex.coerceAtLeast(0))

    fun movedRange(original: SectionRange, visualStart: Float, deltaY: Float): SectionRange {
        val span = original.endExclusive - original.start
        val fraction = visualStart - original.start
        val target = (toSection(toPx(visualStart) + deltaY) - fraction).roundToInt()
            .coerceIn(0, (rowHeights.size - span).coerceAtLeast(0))
        return SectionRange(target, target + span)
    }

    fun resizedRange(original: SectionRange, visualStart: Float, visualEnd: Float, deltaY: Float, top: Boolean): SectionRange {
        return if (top) {
            val fraction = visualStart - original.start
            val start = (toSection(toPx(visualStart) + deltaY) - fraction).roundToInt()
                .coerceIn(0, original.endExclusive - 1)
            original.copy(start = start)
        } else {
            val fraction = visualEnd - original.endExclusive
            val end = (toSection(toPx(visualEnd) + deltaY) - fraction).roundToInt()
                .coerceIn(original.start + 1, rowHeights.size)
            original.copy(endExclusive = end)
        }
    }
}
