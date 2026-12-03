package com.xingheyuzhuan.shiguangschedule.tool

import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/**
 * 下一节课的实时状态。
 *
 * 用于课表页/今日页顶部的「下一节课」提示条：
 * 一眼看清「下节课是什么、在哪、还有多久」。
 */
sealed interface NextClassState {

    /** 正在上课 */
    data class Ongoing(
        val name: String,
        val position: String,
        val endTime: String,
        /** 距离下课还有多少分钟（向上取整） */
        val minutesLeft: Int
    ) : NextClassState

    /** 即将开始下一节课 */
    data class Upcoming(
        val name: String,
        val position: String,
        val startTime: String,
        val endTime: String,
        /** 距离上课还有多少分钟（向上取整） */
        val minutesLeft: Int
    ) : NextClassState

    /** 今天已无课（可能还有明天的课） */
    data class AllDoneToday(
        val tomorrowFirstName: String? = null,
        val tomorrowFirstTime: String? = null
    ) : NextClassState

    /** 今天是节假日：不提示倒计时 */
    data object Holiday : NextClassState

    /** 无法计算（未设置开学日期 / 没有作息时间 / 当前不在学期内） */
    data object Unavailable : NextClassState
}

/**
 * 「下一节课」计算器。
 *
 * 纯本地计算，不依赖网络：用当前时间 + 作息时间表 + 今日课程即可得出。
 */
object NextClassCalculator {

    /** 把 "10:00" 解析成「从 0 点起的分钟数」，解析失败返回 null */
    fun parseMinutes(hhmm: String): Int? {
        val parts = hhmm.trim().split(":")
        if (parts.size < 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    /** 当前时间（分钟） */
    fun nowMinutes(): Int {
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        return now.hour * 60 + now.minute
    }

    /** 当前是星期几（1=周一 … 7=周日） */
    fun todayDayOfWeek(): Int {
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        return now.dayOfWeek.isoDayNumber
    }

    /** 剩余时间显示文案 */
    fun formatRemaining(minutes: Int): String = when {
        minutes <= 0 -> "马上开始"
        minutes < 60 -> "$minutes 分钟后"
        else -> {
            val h = minutes / 60
            val m = minutes % 60
            if (m == 0) "$h 小时后" else "$h 小时 $m 分后"
        }
    }

    /**
     * 计算下一节课。
     *
     * @param todayCourses 今天的所有课程块（已按时间排序更佳，内部会再排）
     * @param slotStartTime 取某节次的开始时间 "10:00"
     * @param slotEndTime   取某节次的结束时间 "11:40"
     * @param nowMin       当前时间（分钟），默认取系统时间；便于测试注入
     * @param tomorrowCourses 明天的课程块，用于"今天已无课"时预告第一节
     */
    fun compute(
        todayCourses: List<NextClassCandidate>,
        tomorrowCourses: List<NextClassCandidate> = emptyList(),
        nowMin: Int = nowMinutes()
    ): NextClassState {
        if (todayCourses.isEmpty()) {
            val firstTomorrow = tomorrowCourses.minByOrNull { it.startMinutes }
            return NextClassState.AllDoneToday(
                tomorrowFirstName = firstTomorrow?.name,
                tomorrowFirstTime = firstTomorrow?.startTime
            )
        }

        val sorted = todayCourses.sortedBy { it.startMinutes }

        // 1) 正在上的课：开始 <= 现在 < 结束
        val ongoing = sorted.firstOrNull { nowMin >= it.startMinutes && nowMin < it.endMinutes }
        if (ongoing != null) {
            // 注意：startMinutes/endMinutes/nowMin 都已经是「分钟」，
            // 直接相减即可。早先这里多除了一个 60（把分钟当成小时换算），
            // 导致 156 分钟被显示成「3 分钟后」。
            val left = (ongoing.endMinutes - nowMin).coerceAtLeast(1)
            return NextClassState.Ongoing(
                name = ongoing.name,
                position = ongoing.position,
                endTime = ongoing.endTime,
                minutesLeft = left
            )
        }

        // 2) 还没开始的最近一节课
        val next = sorted.firstOrNull { it.startMinutes > nowMin }
        if (next != null) {
            val left = (next.startMinutes - nowMin).coerceAtLeast(1)
            return NextClassState.Upcoming(
                name = next.name,
                position = next.position,
                startTime = next.startTime,
                endTime = next.endTime,
                minutesLeft = left
            )
        }

        // 3) 今天的课都上完了
        val firstTomorrow = tomorrowCourses.minByOrNull { it.startMinutes }
        return NextClassState.AllDoneToday(
            tomorrowFirstName = firstTomorrow?.name,
            tomorrowFirstTime = firstTomorrow?.startTime
        )
    }
}

/**
 * 计算「下一节课」时的候选课程。
 * 只保留计算所需的最小字段，便于单测构造数据。
 */
data class NextClassCandidate(
    val name: String,
    val position: String,
    /** 第几节开始（用于取作息时间） */
    val startSlotNumber: Int,
    /** 第几节结束 */
    val endSlotNumber: Int,
    /** 开始时间 "10:00" */
    val startTime: String,
    /** 结束时间 "11:40" */
    val endTime: String
) {
    val startMinutes: Int get() = NextClassCalculator.parseMinutes(startTime) ?: 0
    val endMinutes: Int get() = NextClassCalculator.parseMinutes(endTime) ?: 0
}
