package com.xingheyuzhuan.shiguangschedule.widget

/** 小组件的静态时间文案使用课程原定起止时间。 */
object WidgetCountdown {
    fun timeText(startTime: String, endTime: String): String =
        "${startTime.take(5)}-${endTime.take(5)}"
}
