package com.xingheyuzhuan.shiguangschedule.tool

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 「下一节课」倒计时的单元测试。
 *
 * 重点覆盖一个真实踩过的 bug：
 * `startMinutes` / `nowMin` 本来就是「分钟」，早先代码里多除了一个 60
 * （把分钟当成小时再换算），导致 156 分钟被显示成「3 分钟后」、
 * 110 分钟显示成「2 分钟后」。
 */
class NextClassCalculatorTest {

    private fun parse(hhmm: String): Int = assertNotNull(
        NextClassCalculator.parseMinutes(hhmm),
        "解析 $hhmm 失败"
    )

    private fun candidate(
        name: String,
        position: String,
        startTime: String,
        endTime: String,
        startSlot: Int = 1,
        endSlot: Int = startSlot
    ) = NextClassCandidate(
        name = name,
        position = position,
        startSlotNumber = startSlot,
        endSlotNumber = endSlot,
        startTime = startTime,
        endTime = endTime
    )

    /** 昌吉学院的 5 个大节 */
    private val slots = listOf(
        candidate("思想道德与法治", "南6116", "10:00", "11:40", 1),
        candidate("高等数学1", "南1304", "12:10", "13:50", 2),
        candidate("无机化学实验1", "南4304", "16:00", "17:40", 3),
        candidate("无机化学实验1", "南4304", "18:00", "19:30", 4)
    )

    @Test
    fun parseMinutes_正常与异常输入() {
        assertEquals(600, NextClassCalculator.parseMinutes("10:00"))
        assertEquals(1320, NextClassCalculator.parseMinutes("22:00"))
        assertEquals(485, NextClassCalculator.parseMinutes("08:05"))
        assertEquals(600, NextClassCalculator.parseMinutes(" 10:00 "))
        assertEquals(null, NextClassCalculator.parseMinutes("25:00"))
        assertEquals(null, NextClassCalculator.parseMinutes("10:99"))
        assertEquals(null, NextClassCalculator.parseMinutes(""))
    }

    @Test
    fun formatRemaining_各区间() {
        assertEquals("马上开始", NextClassCalculator.formatRemaining(0))
        assertEquals("1 分钟后", NextClassCalculator.formatRemaining(1))
        assertEquals("59 分钟后", NextClassCalculator.formatRemaining(59))
        assertEquals("1 小时后", NextClassCalculator.formatRemaining(60))
        assertEquals("1 小时 30 分后", NextClassCalculator.formatRemaining(90))
        assertEquals("2 小时后", NextClassCalculator.formatRemaining(120))
        // 回到这个 bug 的数字：156 分钟
        assertEquals("2 小时 36 分后", NextClassCalculator.formatRemaining(156))
    }

    /**
     * 回归测试：距离上课的分钟数必须等于「开始时间 − 当前时间」的真实分钟差。
     * 这是之前算错的那个点。
     */
    @Test
    fun 未上课时_剩余分钟等于真实分钟差() {
        // 07:24 → 距离 10:00 应为 156 分钟（而不是 3）
        val state = NextClassCalculator.compute(
            todayCourses = slots,
            nowMin = parse("07:24")
        )
        assertTrue(state is NextClassState.Upcoming, "应为 Upcoming，实际 $state")
        state as NextClassState.Upcoming
        assertEquals("思想道德与法治", state.name)
        assertEquals(156, state.minutesLeft)
        assertEquals("2 小时 36 分后", NextClassCalculator.formatRemaining(state.minutesLeft))
    }

    @Test
    fun 未上课时_多处时间点都对得上() {
        // (当前时间, 期望的下一节课, 期望剩余分钟)
        val cases = listOf(
            Triple("09:59", "思想道德与法治", 1),
            Triple("09:00", "思想道德与法治", 60),
            Triple("07:24", "思想道德与法治", 156),
            Triple("11:50", "高等数学1", 20),
            Triple("14:10", "无机化学实验1", 110),
            Triple("15:00", "无机化学实验1", 60),
            Triple("17:50", "无机化学实验1", 10)
        )
        for ((now, expectedName, expectedLeft) in cases) {
            val state = NextClassCalculator.compute(todayCourses = slots, nowMin = parse(now))
            assertTrue(state is NextClassState.Upcoming, "$now 应为 Upcoming，实际 $state")
            state as NextClassState.Upcoming
            assertEquals(expectedName, state.name, "$now 的下一节课不对")
            assertEquals(expectedLeft, state.minutesLeft, "$now 的剩余分钟不对")
        }
    }

    @Test
    fun 正在上课时_剩余分钟等于下课时间减当前时间() {
        // 10:30 正在上第一大节，10:00-11:40 → 距离下课 70 分钟
        val state = NextClassCalculator.compute(todayCourses = slots, nowMin = parse("10:30"))
        assertTrue(state is NextClassState.Ongoing, "应为 Ongoing，实际 $state")
        state as NextClassState.Ongoing
        assertEquals(70, state.minutesLeft)
        assertEquals("剩 70 分", "剩 ${state.minutesLeft} 分")
    }

    @Test
    fun 边界_上课与下课瞬间() {
        // 正好 10:00 → 视为正在上课
        assertTrue(
            NextClassCalculator.compute(slots, nowMin = parse("10:00")) is NextClassState.Ongoing
        )
        // 正好 11:40（下课瞬间）→ 转入下一节
        val atEnd = NextClassCalculator.compute(slots, nowMin = parse("11:40"))
        assertTrue(atEnd is NextClassState.Upcoming)
        assertEquals("高等数学1", (atEnd as NextClassState.Upcoming).name)
        // 最后一节结束 → 今天没课了
        assertTrue(
            NextClassCalculator.compute(slots, nowMin = parse("19:31")) is NextClassState.AllDoneToday
        )
    }

    @Test
    fun 今天没课_预告明天第一节() {
        val tomorrow = listOf(candidate("大学体育1", "南操场", "16:00", "17:40", 3))
        val state = NextClassCalculator.compute(
            todayCourses = emptyList(),
            tomorrowCourses = tomorrow,
            nowMin = parse("09:00")
        )
        assertTrue(state is NextClassState.AllDoneToday)
        state as NextClassState.AllDoneToday
        assertEquals("大学体育1", state.tomorrowFirstName)
        assertEquals("16:00", state.tomorrowFirstTime)
    }

    @Test
    fun 今天课都上完_预告明天第一节() {
        val tomorrow = listOf(
            candidate("大学英语1", "南图书馆", "12:10", "13:50", 2),
            candidate("大学体育1", "南操场", "16:00", "17:40", 3)
        )
        val state = NextClassCalculator.compute(
            todayCourses = slots,
            tomorrowCourses = tomorrow,
            nowMin = parse("21:00")
        )
        assertTrue(state is NextClassState.AllDoneToday)
        state as NextClassState.AllDoneToday
        // 明天最早的是 12:10 的大学英语1
        assertEquals("大学英语1", state.tomorrowFirstName)
    }

    @Test
    fun 今明都没课() {
        val state = NextClassCalculator.compute(emptyList(), emptyList(), parse("09:00"))
        assertEquals(NextClassState.AllDoneToday(), state)
    }
}
