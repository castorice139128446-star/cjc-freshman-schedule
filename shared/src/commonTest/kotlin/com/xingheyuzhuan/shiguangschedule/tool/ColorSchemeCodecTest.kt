package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.xingheyuzhuan.shiguangschedule.data.model.DualColor
import com.xingheyuzhuan.shiguangschedule.data.model.ScheduleGridStyle
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.ScheduleGridStyleProto
import com.xingheyuzhuan.shiguangschedule.data.model.toCompose
import com.xingheyuzhuan.shiguangschedule.data.model.toProto
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * 颜色方案分享代码（`LDCS1-…`）与默认配色的联动测试。
 *
 * 覆盖三个目标：
 * 1. 锁住新版默认晨光莫兰迪柔和色板（10 组浅色/深色同色系配色）；
 * 2. 用仓库自己的编解码函数跑一遍往返，确保分享代码导出/导入精确还原，并兼容旧分享码；
 * 3. 验证旧版默认荧光色配置可平滑升级为新版柔和色板，且不覆盖用户的自定义配色。
 */
@OptIn(ExperimentalEncodingApi::class)
class ColorSchemeCodecTest {

    /** 新版默认 10 组莫兰迪柔和配色，顺序即 colorInt 索引 */
    private val defaultMorandiColors = listOf(
        listOf(0xFC, 0xE8, 0xF0, 0x4A, 0x22, 0x33), // 樱花粉
        listOf(0xFD, 0xEA, 0xE5, 0x4D, 0x26, 0x20), // 珊瑚橘
        listOf(0xE3, 0xF2, 0xFD, 0x1B, 0x36, 0x4D), // 晴空蓝
        listOf(0xFE, 0xF5, 0xDA, 0x4A, 0x3B, 0x16), // 暖杏黄
        listOf(0xEC, 0xEB, 0xFF, 0x2A, 0x28, 0x52), // 鸢尾紫
        listOf(0xF4, 0xE9, 0xFC, 0x3D, 0x24, 0x50), // 丁香紫
        listOf(0xE2, 0xF6, 0xEC, 0x1A, 0x3E, 0x2E), // 青柠绿
        listOf(0xEE, 0xF6, 0xDE, 0x2F, 0x3E, 0x1A), // 抹茶绿
        listOf(0xFD, 0xF0, 0xDF, 0x4A, 0x33, 0x1C), // 蜜桃杏
        listOf(0xE1, 0xF5, 0xF4, 0x19, 0x3C, 0x3B), // 海盐青
    )

    /** 旧版 10 组配色，用于校验分享码向后兼容 */
    private val legacyColors = listOf(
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
    fun 默认配色与十组莫兰迪柔和色逐一对应() {
        val maps = ScheduleGridStyle.DEFAULT_COLOR_MAPS
        assertEquals(10, maps.size, "默认配色应为 10 组")

        defaultMorandiColors.forEachIndexed { index, v ->
            val dual = maps[index]
            assertEquals(argb(v[0], v[1], v[2]), dual.light.toArgb().toLong() and 0xFFFFFFFFL, "第 ${index + 1} 组浅色不符")
            assertEquals(argb(v[3], v[4], v[5]), dual.dark.toArgb().toLong() and 0xFFFFFFFFL, "第 ${index + 1} 组深色不符")
        }
    }

    @Test
    fun 默认配色编码再解码可以原样还原() {
        val code = ColorSchemeCodec.encode(ScheduleGridStyle.DEFAULT_COLOR_MAPS)
        assertEquals(true, code.startsWith("LDCS1-"), "分享代码应带 LDCS1- 前缀")

        val decoded = ColorSchemeCodec.decode(code)
        assertIs<ColorSchemeCodec.DecodeResult.Success>(decoded)

        val expected = defaultMorandiColors.map { v ->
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
    fun 手写与旧版分享代码均可被解码为期望颜色() {
        val colors = legacyColors.map { v ->
            DualColor(
                light = Color(0xFF000000L.toInt() or (v[0] shl 16) or (v[1] shl 8) or v[2]),
                dark = Color(0xFF000000L.toInt() or (v[3] shl 16) or (v[4] shl 8) or v[5])
            )
        }
        val decoded = ColorSchemeCodec.decode(ColorSchemeCodec.encode(colors))
        assertIs<ColorSchemeCodec.DecodeResult.Success>(decoded)
        assertEquals(colors, decoded.colors)
    }

    @Test
    fun 旧版默认荧光配色升级为新版柔和色板并同步圆角() {
        val legacyProto = ScheduleGridStyleProto(
            course_block_corner_radius_dp = 4f,
            course_color_maps = ScheduleGridStyle.LEGACY_NEON_COLOR_MAPS.map { it.toProto() }
        )

        val migrated = legacyProto.toCompose()
        assertEquals(ScheduleGridStyle.DEFAULT_COLOR_MAPS, migrated.courseColorMaps)
        assertEquals(ScheduleGridStyle.DEFAULT_BLOCK_CORNER_RADIUS, migrated.courseBlockCornerRadiusDp)
    }

    @Test
    fun 自定义配色和圆角不会被自动覆盖() {
        val customColors = listOf(
            DualColor(light = Color(0xFF123456), dark = Color(0xFF654321)),
            DualColor(light = Color(0xFFABCDEF), dark = Color(0xFF112233)),
        )
        val customProto = ScheduleGridStyleProto(
            course_block_corner_radius_dp = 4f,
            course_color_maps = customColors.map { it.toProto() }
        )

        val restored = customProto.toCompose()
        assertEquals(customColors, restored.courseColorMaps)
        assertEquals(4f, restored.courseBlockCornerRadiusDp)
    }
}
