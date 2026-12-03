package com.xingheyuzhuan.shiguangschedule.widget

import java.time.Duration
import java.time.LocalTime

/**
 * 小组件的「下一节课倒计时」文案。
 *
 * 设计取舍：小组件布局（RemoteViews）不能随意加控件，
 * 所以把倒计时拼进已有的时间文本里，例如：
 *
 *     `10:00-11:40`
 *     `10:00-11:40 · 20分钟后`   ← 还没上课
 *     `10:00-11:40 · 剩70分`     ← 正在上课
 *
 * 这样无需改布局，也不会因为新增控件导致旧桌面小部件渲染异常。
 */
object WidgetCountdown {

    /**
     * 生成倒计时后缀。
     *
     * @param startTime 课程开始时间 "10:00"
     * @param endTime 课程结束时间 "11:40"
     * @param now 当前时间
     * @return 形如 " · 20分钟后"；无法解析时间时返回空串
     */
    fun suffix(startTime: String, endTime: String, now: LocalTime = LocalTime.now()): String {
        val start = parse(startTime) ?: return ""
        val end = parse(endTime) ?: return ""

        // 正在上课：显示距离下课还有多久
        if (!now.isBefore(start) && now.isBefore(end)) {
            val left = Duration.between(now, end).toMinutes().coerceAtLeast(1)
            return " · 剩${left}分"
        }

        // 还没开始：显示距离上课还有多久
        if (now.isBefore(start)) {
            val until = Duration.between(now, start).toMinutes()
            return when {
                until <= 0 -> " · 马上开始"
                until < 1 -> " · 马上开始"
                until < 60 -> " · ${until}分钟后"
                else -> {
                    val h = until / 60
                    val m = until % 60
                    if (m == 0L) " · ${h}小时后" else " · ${h}小时${m}分后"
                }
            }
        }

        return ""
    }

    /**
     * 完整时间文本：`10:00-11:40 · 20分钟后`
     */
    fun timeText(
        startTime: String,
        endTime: String,
        now: LocalTime = LocalTime.now()
    ): String {
        val base = "${startTime.take(5)}-${endTime.take(5)}"
        return base + suffix(startTime, endTime, now)
    }

    /** 解析 "10:00" 或 "10:00:00" */
    private fun parse(raw: String): LocalTime? = try {
        val t = raw.trim()
        when (t.length) {
            5 -> LocalTime.parse("$t:00")
            else -> LocalTime.parse(t)
        }
    } catch (_: Exception) {
        null
    }
}
