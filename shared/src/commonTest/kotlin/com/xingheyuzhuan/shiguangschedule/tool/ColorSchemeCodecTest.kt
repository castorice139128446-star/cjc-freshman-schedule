package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.xingheyuzhuan.shiguangschedule.data.model.DualColor
import com.xingheyuzhuan.shiguangschedule.data.model.ScheduleGridStyle
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * 颜色方案分享代码（`LDCS1-…`）与默认配色的联动测试。
 *
 * 两个目的：
 * 1. 锁住「默认配色 = 用户给的那 10 个颜色」——顺序和数值都不能被顺手改掉；
 * 2. 用仓库自己的编解码函数跑一遍往返，证明 6 个数字的字段语义
 *    （前 3 个是浅色 RGB、后 3 个是深色 RGB）与 `DEFAULT_COLOR_MAPS` 对得上。
 */
@OptIn(ExperimentalEncodingApi::class)
class ColorSchemeCodecTest {

    /** 用户提供的 10 条原始数字，顺序即 colorInt 索引 */
    private val rawColors = listOf(
        listOf(255, 102, 192, 102, 51, 0),
        listOf(255, 39, 39, 102, 77, 0),
        listOf(79, 230, 255, 107, 46, 20),
        listOf(242, 255, 13, 110, 58, 0),
        listOf(103, 116, 255, 102, 0, 0),
        listOf(233, 129, 255, 102, 0, 58),
        listOf(94, 255, 146, 77, 102, 0),
        listOf(179, 255, 14, 51, 102, 0),
        listOf(242, 200, 60, 58, 90, 32),
        listOf(255, 204, 153, 102, 51, 0)
    )

    private fun argb(r: Int, g: Int, b: Int): Long = 0xFF000000L or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()

    @Test
    fun 默认配色与用户给的十组颜色逐一对应() {
        val maps = ScheduleGridStyle.DEFAULT_COLOR_MAPS
        assertEquals(10, maps.size, "默认配色应为 10 组")

        rawColors.forEachIndexed { index, v ->
            val dual = maps[index]
            assertEquals(argb(v[0], v[1], v[2]), dual.light.toArgb().toLong() and 0xFFFFFFFFL, "第 ${index + 1} 组浅色不符")
            assertEquals(argb(v[3], v[4], v[5]), dual.dark.toArgb().toLong() and 0xFFFFFFFFL, "第 ${index + 1} 组深色不符")
        }
    }

    @Test
    fun 默认配色编码再解码可以原样还原() {
        // 先用仓库的编码器把默认配色导出成分享代码
        val code = ColorSchemeCodec.encode(ScheduleGridStyle.DEFAULT_COLOR_MAPS)
        assertEquals(true, code.startsWith("LDCS1-"), "分享代码应带 LDCS1- 前缀")

        // 再用仓库的解码器还原，必须与原始 10 条数字完全一致
        val decoded = ColorSchemeCodec.decode(code)
        assertIs<ColorSchemeCodec.DecodeResult.Success>(decoded)

        val expected = rawColors.map { v ->
            Color(0xFF000000L.toInt() or (v[0] shl 16) or (v[1] shl 8) or v[2]) to
                Color(0xFF000000L.toInt() or (v[3] shl 16) or (v[4] shl 8) or v[5])
        }
        assertEquals(expected.size, decoded.colors.size)
        expected.forEachIndexed { index, (light, dark) ->
            assertEquals(light, decoded.colors[index].light, "第 ${index + 1} 组浅色还原失败")
            assertEquals(dark, decoded.colors[index].dark, "第 ${index + 1} 组深色还原失败")
        }
    }

    @Test
    fun 手写分享代码可被解码为期望颜色() {
        // 用编码器生成「用户那 10 条数字」对应的代码，再解回来，
        // 等价于用户直接粘贴代码导入配色的路径
        val colors = rawColors.map { v ->
            DualColor(
                light = Color(0xFF000000L.toInt() or (v[0] shl 16) or (v[1] shl 8) or v[2]),
                dark = Color(0xFF000000L.toInt() or (v[3] shl 16) or (v[4] shl 8) or v[5])
            )
        }
        val decoded = ColorSchemeCodec.decode(ColorSchemeCodec.encode(colors))
        assertIs<ColorSchemeCodec.DecodeResult.Success>(decoded)
        assertEquals(colors, decoded.colors)
    }
}
