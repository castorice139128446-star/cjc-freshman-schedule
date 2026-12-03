package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

/**
 * 平台图片保存能力。
 *
 * 把 [image] 以 PNG 保存到应用缓存目录，返回可分享的文件路径；失败返回 null。
 *
 * 之所以放在平台层：Compose 的 ImageBitmap 在 Android 上是 android.graphics.Bitmap，
 * 落盘需要平台 API。
 */
expect suspend fun saveImageToCache(image: ImageBitmap, fileName: String): String?

/**
 * 生成「课表导出图片」的文件名，例如 `课表-第5周-20261001.png`
 */
fun buildScheduleImageFileName(weekLabel: String?, extra: String? = null): String {
    val now = kotlin.time.Clock.System.now()
        .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault())
    val month = now.month.number.toString().padStart(2, '0')
    val day = now.day.toString().padStart(2, '0')

    val parts = buildList {
        add("课表")
        weekLabel?.takeIf { it.isNotBlank() }?.let { add(it) }
        extra?.takeIf { it.isNotBlank() }?.let { add(it) }
        add("${now.year}$month$day")
    }
    return parts.joinToString("-") + ".png"
}
