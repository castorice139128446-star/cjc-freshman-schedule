package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.xingheyuzhuan.shiguangschedule.data.model.DualColor
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * 课表颜色方案的「分享代码」。
 *
 * 目的：让用户把调好的配色导出成一段代码发给同学，同学粘贴代码就能得到完全一样的配色。
 *
 * 编码格式（v1）：
 * ```
 * LDCS1-<base64url(  "R,G,B,R,G,B|R,G,B,R,G,B|..."  )>-<校验和2位>
 * ```
 * — 每对颜色是 `浅色R,浅色G,浅色B,深色R,深色G,深色B`
 * — 用 `-` 分隔各对，避免和 base64url 的字符集冲突
 * — 末尾 2 位校验和，用于粘贴时快速发现缺字符/错字符
 *
 * 选择 base64 而不是纯十六进制：颜色数量多时更短，方便在聊天里发送；
 * 但整体仍保持可复制、可校验、可读前缀。
 */
@OptIn(ExperimentalEncodingApi::class)
object ColorSchemeCodec {

    private const val PREFIX = "LDCS1"

    /** 编码结果 */
    sealed interface DecodeResult {
        data class Success(val colors: List<DualColor>) : DecodeResult
        data object Empty : DecodeResult
        data object BadFormat : DecodeResult
        data object BadChecksum : DecodeResult
        data class BadColor(val detail: String) : DecodeResult
    }

    /**
     * 把一组颜色对编码成分享代码。
     * 空列表返回空串。
     */
    fun encode(colors: List<DualColor>): String {
        if (colors.isEmpty()) return ""

        val payload = colors.joinToString("|") { dual ->
            val l = dual.light.toArgb()
            val d = dual.dark.toArgb()
            listOf(
                (l shr 16) and 0xFF, (l shr 8) and 0xFF, l and 0xFF,
                (d shr 16) and 0xFF, (d shr 8) and 0xFF, d and 0xFF
            ).joinToString(",")
        }

        val encoded = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
            .encode(payload.toByteArray(Charsets.UTF_8))

        return "$PREFIX-$encoded-${checksum(payload)}"
    }

    /**
     * 解析分享代码。对用户粘贴的内容尽量宽容：
     * 允许首尾空白、大小写差异、换行、以及误带的中文引号。
     */
    fun decode(raw: String): DecodeResult {
        val cleaned = raw.trim()
            .replace("\u201C", "").replace("\u201D", "")
            .replace("\u2018", "").replace("\u2019", "")
            .replace("\"", "")
            .replace("\r", "").replace("\n", "")
            .replace(" ", "")

        if (cleaned.isEmpty()) return DecodeResult.Empty

        val parts = cleaned.split("-")
        if (parts.size < 3) return DecodeResult.BadFormat
        if (!parts[0].equals(PREFIX, ignoreCase = true)) return DecodeResult.BadFormat

        val encoded = parts[1]
        val sum = parts[2]
        if (encoded.isEmpty()) return DecodeResult.BadFormat

        val payload = try {
            String(
                Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
                    .decode(encoded),
                Charsets.UTF_8
            )
        } catch (e: Exception) {
            return DecodeResult.BadFormat
        }

        if (!sum.equals(checksum(payload), ignoreCase = true)) return DecodeResult.BadChecksum

        val colors = mutableListOf<DualColor>()
        for ((index, group) in payload.split("|").withIndex()) {
            val nums = group.split(",")
            if (nums.size != 6) {
                return DecodeResult.BadColor("第 ${index + 1} 组颜色格式不对")
            }
            val values = nums.map { it.trim().toIntOrNull() }
            if (values.any { it == null || it !in 0..255 }) {
                return DecodeResult.BadColor("第 ${index + 1} 组颜色数值超出范围")
            }
            val v = values.map { it!! }
            colors.add(
                DualColor(
                    light = Color(0xFF000000L.toInt() or (v[0] shl 16) or (v[1] shl 8) or v[2]),
                    dark = Color(0xFF000000L.toInt() or (v[3] shl 16) or (v[4] shl 8) or v[5])
                )
            )
        }

        return if (colors.isEmpty()) DecodeResult.Empty else DecodeResult.Success(colors)
    }

    /** 简易校验和：累加字符码后取模，输出 2 位大写十六进制 */
    private fun checksum(payload: String): String {
        var acc = 7
        for (ch in payload) {
            acc = (acc * 31 + ch.code) and 0xFFFF
        }
        return acc.toString(16).uppercase().padStart(4, '0').takeLast(2)
    }
}
