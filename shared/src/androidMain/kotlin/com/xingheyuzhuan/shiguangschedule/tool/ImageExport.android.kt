package com.xingheyuzhuan.shiguangschedule.tool

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import java.io.File

/**
 * Android 实现：把 Compose 的 ImageBitmap 编码成 PNG 写入缓存目录。
 *
 * 写到 `cacheDir/share_temp/` —— 该目录已在 file_paths.xml 中
 * 通过 FileProvider 放行，可直接用于分享。
 */
actual suspend fun saveImageToCache(image: ImageBitmap, fileName: String): String? =
    withContext(Dispatchers.IO) {
        try {
            val context: Context = GlobalContext.get().get()
            val dir = File(context.cacheDir, "share_temp").apply { mkdirs() }
            val target = File(dir, fileName)

            target.outputStream().use { out ->
                image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }

            if (target.exists() && target.length() > 0) target.absolutePath else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
