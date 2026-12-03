package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.ui.graphics.ImageBitmap

/**
 * 桌面端（JVM）实现：当前版本不提供图片导出能力，直接返回 null。
 *
 * 说明：本 App 主要面向 Android；桌面端保留占位实现以满足 expect/actual 约束。
 */
actual suspend fun saveImageToCache(image: ImageBitmap, fileName: String): String? = null
