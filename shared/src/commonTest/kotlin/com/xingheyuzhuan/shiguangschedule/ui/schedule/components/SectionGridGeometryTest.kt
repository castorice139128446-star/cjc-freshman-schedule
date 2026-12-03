package com.xingheyuzhuan.shiguangschedule.ui.schedule.components

import kotlin.test.Test
import kotlin.test.assertEquals

class SectionGridGeometryTest {
    private val geometry = SectionGridGeometry(listOf(200f, 100f, 100f, 100f, 100f))

    @Test
    fun 不等高行使用真实边界而不是平均行高() {
        assertEquals(200f, geometry.toPx(1f))
        assertEquals(1f, geometry.toSection(200f))
        assertEquals(SectionRange(1, 2), geometry.movedRange(SectionRange(0, 1), 0f, 200f))
    }

    @Test
    fun 所有行内坐标均可往返且边界夹紧() {
        for (i in 0..50) {
            val section = i / 10f
            assertEquals(section, geometry.toSection(geometry.toPx(section)), 0.00001f)
        }
        assertEquals(0f, geometry.toSection(-100f))
        assertEquals(5f, geometry.toSection(10000f))
        assertEquals(0, geometry.rowAt(-1f))
        assertEquals(1, geometry.rowAt(200f))
        assertEquals(4, geometry.rowAt(600f))
    }

    @Test
    fun 错峰课块的显示比例不改变其一个大节的逻辑长度() {
        val mixed = SectionGridGeometry(listOf(130f, 130f, 130f, 130f, 100f))
        val lateStart = 30f / 130f
        assertEquals(SectionRange(0, 1), mixed.movedRange(SectionRange(0, 1), lateStart, 0f))
        assertEquals(SectionRange(1, 2), mixed.movedRange(SectionRange(0, 1), lateStart, 130f))
        assertEquals(SectionRange(4, 5), mixed.movedRange(SectionRange(0, 1), lateStart, 10000f))
    }

    @Test
    fun 跨大节课程移动保留节数且不越出底部() {
        assertEquals(SectionRange(3, 5), geometry.movedRange(SectionRange(1, 3), 1.2f, 10000f))
        assertEquals(SectionRange(0, 2), geometry.movedRange(SectionRange(1, 3), 1.2f, -10000f))
    }

    @Test
    fun 错峰单节课轻点缩放手柄不改变范围() {
        val range = SectionRange(0, 1)
        assertEquals(range, geometry.resizedRange(range, 0.23f, 1f, 0f, true))
        assertEquals(range, geometry.resizedRange(range, 0f, 0.77f, 0f, false))
        assertEquals(range, geometry.resizedRange(range, 0.23f, 1f, 200f, true))
        assertEquals(range, geometry.resizedRange(range, 0f, 0.77f, -200f, false))
    }

    @Test
    fun 缩放上下边界按真实行高并保持至少一节() {
        assertEquals(SectionRange(1, 3), geometry.resizedRange(SectionRange(0, 3), 0f, 3f, 200f, true))
        val endShift = geometry.toPx(1.77f) - geometry.toPx(0.77f)
        assertEquals(SectionRange(0, 2), geometry.resizedRange(SectionRange(0, 1), 0f, 0.77f, endShift, false))
        assertEquals(SectionRange(0, 5), geometry.resizedRange(SectionRange(0, 1), 0f, 1f, 10000f, false))
    }
}
