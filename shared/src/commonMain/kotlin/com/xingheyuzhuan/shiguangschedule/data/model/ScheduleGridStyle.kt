package com.xingheyuzhuan.shiguangschedule.data.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.BorderTypeProto
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.DualColorProto
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.ScheduleGridStyleProto
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.ScheduleModeProto

// 1. Compose 业务模型

/**
 * 浅色和深色模式下的颜色对。
 */
data class DualColor(val light: Color, val dark: Color)

/**
 * 课表网格样式配置的业务模型
 * 所有尺寸（Dp）属性使用 Float，颜色（Color）属性使用 Long。
 */
data class ScheduleGridStyle(
    // Grid 尺寸 (单位: Float/Dp)
    val timeColumnWidthDp: Float = DEFAULT_TIME_COLUMN_WIDTH,
    val dayHeaderHeightDp: Float = DEFAULT_DAY_HEADER_HEIGHT,
    val sectionHeightDp: Float = DEFAULT_SECTION_HEIGHT,

    // CourseBlock 外观 (单位: Float/Dp & Float)
    val courseBlockCornerRadiusDp: Float = DEFAULT_BLOCK_CORNER_RADIUS,
    val courseBlockOuterPaddingDp: Float = DEFAULT_BLOCK_OUTER_PADDING,
    val courseBlockInnerPaddingDp: Float = DEFAULT_BLOCK_INNER_PADDING,
    val courseBlockAlphaFloat: Float = DEFAULT_BLOCK_ALPHA,

    // 颜色列表
    val courseColorMaps: List<DualColor> = DEFAULT_COLOR_MAPS,

    val courseBlockFontScale: Float = DEFAULT_FONT_SCALE,

    // 界面开关与布局控制
    val hideGridLines: Boolean = false,
    val hideSectionTime: Boolean = false,
    val hideDateUnderDay: Boolean = false,
    val showStartTime: Boolean = false,
    val hideLocation: Boolean = false,
    val hideTeacher: Boolean = true,
    val removeLocationAt: Boolean = false,
    val textAlignCenterHorizontal: Boolean = false,
    val textAlignCenterVertical: Boolean = false,
    val borderType: BorderTypeProto = BorderTypeProto.BORDER_TYPE_NONE,
    val scheduleMode: ScheduleModeProto = ScheduleModeProto.SECTION_MODE,
    val pageTextColorLong: Long? = null,
    val courseTextColorLong: Long? = null,

    // 背景壁纸路径 (存储在私有目录下的绝对路径)
    val backgroundImagePath: String? = null
) {

    fun generateRandomColorIndex(): Int {
        if (courseColorMaps.isEmpty()) return 0
        return kotlin.random.Random.nextInt(courseColorMaps.size)
    }

    companion object {
        // --- 默认常量
        val DEFAULT_TIME_COLUMN_WIDTH = 38f
        val DEFAULT_DAY_HEADER_HEIGHT = 46f
        val DEFAULT_SECTION_HEIGHT = 72f
        val DEFAULT_BLOCK_CORNER_RADIUS = 10f
        val DEFAULT_BLOCK_OUTER_PADDING = 2f
        val DEFAULT_BLOCK_INNER_PADDING = 5f
        val DEFAULT_BLOCK_ALPHA = 1f
        val DEFAULT_FONT_SCALE = 1f

        /** 旧版默认高饱和荧光配色（用于识别未自定义的老用户并平滑升级到新版色板） */
        internal val LEGACY_NEON_COLOR_MAPS = listOf(
            DualColor(light = Color(0xFFFF66C0), dark = Color(0xFF663300)),
            DualColor(light = Color(0xFFFF2727), dark = Color(0xFF664D00)),
            DualColor(light = Color(0xFF4FE6FF), dark = Color(0xFF6B2E14)),
            DualColor(light = Color(0xFFF2FF0D), dark = Color(0xFF6E3A00)),
            DualColor(light = Color(0xFF6774FF), dark = Color(0xFF660000)),
            DualColor(light = Color(0xFFE981FF), dark = Color(0xFF66003A)),
            DualColor(light = Color(0xFF5EFF92), dark = Color(0xFF4D6600)),
            DualColor(light = Color(0xFFB3FF0E), dark = Color(0xFF336600)),
            DualColor(light = Color(0xFFF2C83C), dark = Color(0xFF3A5A20)),
            DualColor(light = Color(0xFFFFCC99), dark = Color(0xFF663300)),
        )

        /** v9.44 过渡期较淡的莫兰迪色板（覆盖升级到 v10.0.0 时平滑升级到新版糖果/星夜双套色板） */
        internal val LEGACY_V944_PALE_COLOR_MAPS = listOf(
            DualColor(light = Color(0xFFFCE8F0), dark = Color(0xFF4A2233)),
            DualColor(light = Color(0xFFFDEAE5), dark = Color(0xFF4D2620)),
            DualColor(light = Color(0xFFE3F2FD), dark = Color(0xFF1B364D)),
            DualColor(light = Color(0xFFFEF5DA), dark = Color(0xFF4A3B16)),
            DualColor(light = Color(0xFFECEBFF), dark = Color(0xFF2A2852)),
            DualColor(light = Color(0xFFF4E9FC), dark = Color(0xFF3D2450)),
            DualColor(light = Color(0xFFE2F6EC), dark = Color(0xFF1A3E2E)),
            DualColor(light = Color(0xFFEEF6DE), dark = Color(0xFF2F3E1A)),
            DualColor(light = Color(0xFFFDF0DF), dark = Color(0xFF4A331C)),
            DualColor(light = Color(0xFFE1F5F4), dark = Color(0xFF193C3B)),
        )

        /** 过渡期分享码配色（浅色已更新、深色沿用旧值），自动升级为对齐优化后的深色色板 */
        internal val LEGACY_UNALIGNED_DARK_COLOR_MAPS = listOf(
            DualColor(light = Color(0xFFFCB9EB), dark = Color(0xFF4A2233)),
            DualColor(light = Color(0xFFFDFA85), dark = Color(0xFF4D2620)),
            DualColor(light = Color(0xFFB5DEFD), dark = Color(0xFF1B364D)),
            DualColor(light = Color(0xFFFE9B9B), dark = Color(0xFF4A3B16)),
            DualColor(light = Color(0xFFBEBBFF), dark = Color(0xFF2A2852)),
            DualColor(light = Color(0xFFE4C2FC), dark = Color(0xFF3D2450)),
            DualColor(light = Color(0xFF66F6AE), dark = Color(0xFF1A3E2E)),
            DualColor(light = Color(0xFFCEF67E), dark = Color(0xFF2F3E1A)),
            DualColor(light = Color(0xFFA0FF9B), dark = Color(0xFF4A331C)),
            DualColor(light = Color(0xFF52F5ED), dark = Color(0xFF193C3B)),
        )

        /**
         * 默认配色池（v10.0.0 浅色糖果柔彩 + 深色星夜琉璃双套色板）。
         *
         * - `light`：严格采用用户调校的 10 组明快清爽配色，一眼区分又不刺眼；
         * - `dark`：切换深色模式时自动启用另一套同色系深沉琉璃色板，与午夜靛蓝画布和谐统一。
         */
        val DEFAULT_COLOR_MAPS = listOf(
            DualColor(light = Color(0xFFFCB9EB), dark = Color(0xFF4B2340)), // 柔粉 / 深玫紫
            DualColor(light = Color(0xFFFDFA85), dark = Color(0xFF4A411B)), // 鹅黄 / 深琥珀
            DualColor(light = Color(0xFFB5DEFD), dark = Color(0xFF1B3A57)), // 天蓝 / 深海蓝
            DualColor(light = Color(0xFFFE9B9B), dark = Color(0xFF54252A)), // 珊瑚粉 / 深绯红
            DualColor(light = Color(0xFFBEBBFF), dark = Color(0xFF2D2B5E)), // 薰衣草 / 深星云紫
            DualColor(light = Color(0xFFE4C2FC), dark = Color(0xFF412759)), // 丁香紫 / 深紫罗兰
            DualColor(light = Color(0xFF66F6AE), dark = Color(0xFF164336)), // 薄荷绿 / 深翡翠
            DualColor(light = Color(0xFFCEF67E), dark = Color(0xFF2E451E)), // 青苹果 / 深橄榄
            DualColor(light = Color(0xFFA0FF9B), dark = Color(0xFF1F4728)), // 嫩草绿 / 深森苔
            DualColor(light = Color(0xFF52F5ED), dark = Color(0xFF154448)), // 冰湖青 / 深碧湖
        )

        /**
         * 默认样式对象，用于首次启动或重置样式。
         */
        val DEFAULT = ScheduleGridStyle(
            timeColumnWidthDp = DEFAULT_TIME_COLUMN_WIDTH,
            dayHeaderHeightDp = DEFAULT_DAY_HEADER_HEIGHT,
            sectionHeightDp = DEFAULT_SECTION_HEIGHT,
            courseBlockCornerRadiusDp = DEFAULT_BLOCK_CORNER_RADIUS,
            courseBlockOuterPaddingDp = DEFAULT_BLOCK_OUTER_PADDING,
            courseBlockInnerPaddingDp = DEFAULT_BLOCK_INNER_PADDING,
            courseBlockAlphaFloat = DEFAULT_BLOCK_ALPHA,
            courseColorMaps = DEFAULT_COLOR_MAPS,
            courseBlockFontScale = DEFAULT_FONT_SCALE,
            hideGridLines = false,
            hideSectionTime = false,
            hideDateUnderDay = false,
            showStartTime = false,
            hideLocation = false,
            hideTeacher = true,
            removeLocationAt = false,
            textAlignCenterHorizontal = false,
            textAlignCenterVertical = false,
            borderType = BorderTypeProto.BORDER_TYPE_NONE,
            scheduleMode = ScheduleModeProto.SECTION_MODE,
            pageTextColorLong = null,
            courseTextColorLong = null,
            backgroundImagePath = null
        )
    }
}


// 2. Proto ⇔ Compose 转换扩展函数

fun DualColorProto.toCompose(): DualColor {
    // Wire 中属性是直接访问的，long 类型不需要 toInt (除非颜色存储逻辑需要)
    return DualColor(
        light = Color(this.light_color), // Wire 属性名是下划线风格
        dark = Color(this.dark_color)
    )
}

fun DualColor.toProto(): DualColorProto {
    // Wire 不使用 Builder，而是直接构造类或使用 copy()
    return DualColorProto(
        light_color = this.light.toArgb().toLong(),
        dark_color = this.dark.toArgb().toLong()
    )
}

/** 空色板也用于新装和重置，只有明确存过旧色板才迁移旧圆角。 */
internal fun ScheduleGridStyleProto.migrateLegacyStyle(): ScheduleGridStyleProto {
    if (course_color_maps.isEmpty()) return this
    val colors = course_color_maps.map { it.toCompose() }
    if (colors != ScheduleGridStyle.LEGACY_NEON_COLOR_MAPS &&
        colors != ScheduleGridStyle.LEGACY_V944_PALE_COLOR_MAPS &&
        colors != ScheduleGridStyle.LEGACY_UNALIGNED_DARK_COLOR_MAPS
    ) return this
    return copy(
        course_color_maps = emptyList(),
        course_block_corner_radius_dp = if (course_block_corner_radius_dp == 4f) {
            ScheduleGridStyle.DEFAULT_BLOCK_CORNER_RADIUS
        } else course_block_corner_radius_dp
    )
}

fun ScheduleGridStyleProto.toCompose(): ScheduleGridStyle {
    val d = ScheduleGridStyle.DEFAULT
    val migrated = migrateLegacyStyle()
    val resolvedColors = migrated.course_color_maps.map { it.toCompose() }.ifEmpty { d.courseColorMaps }
    val resolvedCorner = migrated.course_block_corner_radius_dp ?: d.courseBlockCornerRadiusDp

    return ScheduleGridStyle(
        // Wire 中不使用 hasXXX() 判定，而是直接判定是否为 null 或默认值 (Proto3)
        // 1. 基础布局尺寸 (Wire 生成的是可空或带默认值的属性)
        timeColumnWidthDp = this.time_column_width_dp ?: d.timeColumnWidthDp,
        dayHeaderHeightDp = this.day_header_height_dp ?: d.dayHeaderHeightDp,
        sectionHeightDp = this.section_height_dp ?: d.sectionHeightDp,

        // 2. 课程块外观
        courseBlockCornerRadiusDp = resolvedCorner,
        courseBlockOuterPaddingDp = this.course_block_outer_padding_dp ?: d.courseBlockOuterPaddingDp,
        courseBlockInnerPaddingDp = this.course_block_inner_padding_dp ?: d.courseBlockInnerPaddingDp,

        // 3. 透明度与缩放
        courseBlockAlphaFloat = this.course_block_alpha_float ?: d.courseBlockAlphaFloat,
        courseBlockFontScale = this.course_block_font_scale ?: d.courseBlockFontScale,

        // 5. 列表转换 (Wire 中 List 不会是 null，为空则是 EmptyList)
        courseColorMaps = resolvedColors,

        // 6. 开关映射
        hideGridLines = this.hide_grid_lines ?: d.hideGridLines,
        hideSectionTime = this.hide_section_time ?: d.hideSectionTime,
        hideDateUnderDay = this.hide_date_under_day ?: d.hideDateUnderDay,
        showStartTime = this.show_start_time ?: d.showStartTime,
        hideLocation = this.hide_location ?: d.hideLocation,
        hideTeacher = this.hide_teacher ?: d.hideTeacher,
        removeLocationAt = this.remove_location_at ?: d.removeLocationAt,
        pageTextColorLong = this.page_text_color_long,
        courseTextColorLong = this.course_text_color_long,

        // 7. 对齐与边框（统一固定使用节次模式，避免 24 小时模式将首屏落在凌晨空白段）
        textAlignCenterHorizontal = this.text_align_center_horizontal ?: d.textAlignCenterHorizontal,
        textAlignCenterVertical = this.text_align_center_vertical ?: d.textAlignCenterVertical,
        borderType = this.border_type ?: d.borderType,
        scheduleMode = ScheduleModeProto.SECTION_MODE,

        // 8. 背景图路径映射
        backgroundImagePath = if (!this.background_image_path.isNullOrEmpty()) this.background_image_path else null
    )
}

/**
 * ScheduleGridStyle -> Protobuf 转换 (用于写入)
 */
fun ScheduleGridStyle.toProto(): ScheduleGridStyleProto {
    return ScheduleGridStyleProto(
        time_column_width_dp = this.timeColumnWidthDp,
        day_header_height_dp = this.dayHeaderHeightDp,
        section_height_dp = this.sectionHeightDp,
        course_block_corner_radius_dp = this.courseBlockCornerRadiusDp,
        course_block_outer_padding_dp = this.courseBlockOuterPaddingDp,
        course_block_inner_padding_dp = this.courseBlockInnerPaddingDp,
        course_block_alpha_float = this.courseBlockAlphaFloat,
        course_block_font_scale = this.courseBlockFontScale,
        course_color_maps = this.courseColorMaps.map { it.toProto() },
        hide_grid_lines = this.hideGridLines,
        hide_section_time = this.hideSectionTime,
        hide_date_under_day = this.hideDateUnderDay,
        show_start_time = this.showStartTime,
        hide_location = this.hideLocation,
        hide_teacher = this.hideTeacher,
        remove_location_at = this.removeLocationAt,
        text_align_center_horizontal = this.textAlignCenterHorizontal,
        text_align_center_vertical = this.textAlignCenterVertical,
        border_type = this.borderType,
        schedule_mode = this.scheduleMode,

        page_text_color_long = this.pageTextColorLong,
        course_text_color_long = this.courseTextColorLong,
        background_image_path = this.backgroundImagePath ?: ""
    )
}