package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.xingheyuzhuan.shiguangschedule.data.model.AppSettingsModel
import com.xingheyuzhuan.shiguangschedule.data.model.AppThemeMode
import com.xingheyuzhuan.shiguangschedule.data.model.migrateLegacyStyle
import com.xingheyuzhuan.shiguangschedule.ui.theme.DefaultThemeColor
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
 */
@OptIn(ExperimentalEncodingApi::class)
class ColorSchemeCodecTest {

    /** v10.0.0 默认 10 组双套配色（浅色严格对齐用户调校的 LDCS1 浅色，深色采用优化后的星夜琉璃色板） */
    private val defaultColors = listOf(
        listOf(252, 185, 235, 0x4B, 0x23, 0x40), // 柔粉 / 深玫紫
        listOf(253, 250, 133, 0x4A, 0x41, 0x1B), // 鹅黄 / 深琥珀
        listOf(181, 222, 253, 0x1B, 0x3A, 0x57), // 天蓝 / 深海蓝
        listOf(254, 155, 155, 0x54, 0x25, 0x2A), // 珊瑚粉 / 深绯红
        listOf(190, 187, 255, 0x2D, 0x2B, 0x5E), // 薰衣草 / 深星云紫
        listOf(228, 194, 252, 0x41, 0x27, 0x59), // 丁香紫 / 深紫罗兰
        listOf(102, 246, 174, 0x16, 0x43, 0x36), // 薄荷绿 / 深翡翠
        listOf(206, 246, 126, 0x2E, 0x45, 0x1E), // 青苹果 / 深橄榄
        listOf(160, 255, 155, 0x1F, 0x47, 0x28), // 嫩草绿 / 深森苔
        listOf(82, 245, 237, 0x15, 0x44, 0x48),  // 冰湖青 / 深碧湖
    )

    private val userSharedCode =
        "LDCS1-MjUyLDE4NSwyMzUsNzQsMzQsNTF8MjUzLDI1MCwxMzMsNzcsMzgsMzJ8MTgxLDIyMiwyNTMsMjcsNTQsNzd8MjU0LDE1NSwxNTUsNzQsNTksMjJ8MTkwLDE4NywyNTUsNDIsNDAsODJ8MjI4LDE5NCwyNTIsNjEsMzYsODB8MTAyLDI0NiwxNzQsMjYsNjIsNDZ8MjA2LDI0NiwxMjYsNDcsNjIsMjZ8MTYwLDI1NSwxNTUsNzQsNTEsMjh8ODIsMjQ1LDIzNywyNSw2MCw1OQ-25"

    private fun argb(r: Int, g: Int, b: Int): Long = 0xFF000000L or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()

    @Test
    fun 默认配色与十组浅色和深色方案逐一对应() {
        val maps = ScheduleGridStyle.DEFAULT_COLOR_MAPS
        assertEquals(10, maps.size, "默认配色应为 10 组")

        defaultColors.forEachIndexed { index, v ->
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
        assertEquals(ScheduleGridStyle.DEFAULT_COLOR_MAPS, decoded.colors)
    }

    @Test
    fun 用户分享代码可被解码且浅色与默认配色逐一对齐() {
        val decoded = ColorSchemeCodec.decode(userSharedCode)
        assertIs<ColorSchemeCodec.DecodeResult.Success>(decoded)
        assertEquals(10, decoded.colors.size)
        decoded.colors.forEachIndexed { index, dual ->
            assertEquals(
                ScheduleGridStyle.DEFAULT_COLOR_MAPS[index].light,
                dual.light,
                "第 ${index + 1} 组浅色应与用户分享码完全一致"
            )
        }
    }

    @Test
    fun 旧版默认配色均平滑升级为v10双套色板() {
        for (legacy in listOf(
            ScheduleGridStyle.LEGACY_NEON_COLOR_MAPS,
            ScheduleGridStyle.LEGACY_V944_PALE_COLOR_MAPS,
            ScheduleGridStyle.LEGACY_UNALIGNED_DARK_COLOR_MAPS
        )) {
            val proto = ScheduleGridStyleProto(
                course_block_corner_radius_dp = 4f,
                course_color_maps = legacy.map { it.toProto() }
            )
            val migrated = proto.toCompose()
            assertEquals(ScheduleGridStyle.DEFAULT_COLOR_MAPS, migrated.courseColorMaps)
            assertEquals(ScheduleGridStyle.DEFAULT_BLOCK_CORNER_RADIUS, migrated.courseBlockCornerRadiusDp)
        }
    }

    @Test
    fun 空色板和已迁移色板允许重新设置4dp圆角() {
        val empty = ScheduleGridStyleProto(course_block_corner_radius_dp = 4f)
        assertEquals(4f, empty.toCompose().courseBlockCornerRadiusDp)
        val legacy = empty.copy(course_color_maps = ScheduleGridStyle.LEGACY_NEON_COLOR_MAPS.map { it.toProto() })
        val edited = legacy.migrateLegacyStyle().copy(course_block_corner_radius_dp = 4f)
        assertEquals(4f, edited.toCompose().courseBlockCornerRadiusDp)
    }

    @Test
    fun 历史天蓝色兼容两种存储形式且保留自定义设置() {
        val prefs = mutablePreferencesOf()
        prefs[AppSettingsModel.KEY_THEME_MODE] = AppThemeMode.FOLLOW_SYSTEM.value
        prefs[AppSettingsModel.KEY_USE_DYNAMIC_COLOR] = true
        for (legacy in listOf(0xFF73CAF8L, 0xFF73CAF8.toInt().toLong())) {
            prefs[AppSettingsModel.KEY_CUSTOM_LIGHT_PRIMARY] = legacy
            prefs[AppSettingsModel.KEY_CUSTOM_DARK_PRIMARY] = legacy
            val migrated = AppSettingsModel.fromPreferences(prefs, "")
            assertEquals(false, migrated.useDynamicColor)
            assertEquals(DefaultThemeColor.toArgb().toLong(), migrated.customLightPrimary)
            assertEquals(DefaultThemeColor.toArgb().toLong(), migrated.customDarkPrimary)
        }
        prefs[AppSettingsModel.KEY_CUSTOM_LIGHT_PRIMARY] = 0xFF123456L
        prefs[AppSettingsModel.KEY_CUSTOM_DARK_PRIMARY] = 0xFF654321L
        val custom = AppSettingsModel.fromPreferences(prefs, "")
        assertEquals(0xFF123456L, custom.customLightPrimary)
        assertEquals(0xFF654321L, custom.customDarkPrimary)
        assertEquals(true, custom.useDynamicColor)

        prefs[AppSettingsModel.KEY_UI_THEME_MIGRATED_V10] = true
        prefs[AppSettingsModel.KEY_CUSTOM_LIGHT_PRIMARY] = 0xFF73CAF8L
        assertEquals(0xFF73CAF8L, AppSettingsModel.fromPreferences(prefs, "").customLightPrimary)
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
