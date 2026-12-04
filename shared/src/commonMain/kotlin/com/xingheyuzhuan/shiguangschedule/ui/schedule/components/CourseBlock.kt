package com.xingheyuzhuan.shiguangschedule.ui.schedule.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseWithWeeks
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.BorderTypeProto
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.ScheduleModeProto
import com.xingheyuzhuan.shiguangschedule.ui.theme.LocalIsDarkTheme

@Composable
fun CourseBlock(
    courseWrapper: CourseWithWeeks,
    isVisualDemoted: Boolean,
    style: ScheduleGridStyleComposed,
    timeSlots: List<TimeSlot>,
    modifier: Modifier = Modifier,
    /** 该课所在日期是节假日：用与非本周课程相同的遮罩样式标识 */
    isHoliday: Boolean = false,
    isFloating: Boolean = false // 标记当前块是否处于长按选中/悬浮状态
) {
    val course = courseWrapper.course
    val isDarkTheme = LocalIsDarkTheme.current

    // 节假日与非本周课程共用同一种「淡化」样式：半透明遮罩 + 对角斜线
    val demoted = isVisualDemoted || isHoliday

    // 颜色适配
    val colorIndex = course.colorInt.takeIf { it in style.courseColorMaps.indices }
    val courseColorAdapted: Color? = colorIndex?.let { index ->
        val baseColorMap = style.courseColorMaps[index]
        if (isDarkTheme) baseColorMap.dark else baseColorMap.light
    }
    val fallbackColorAdapted: Color = if (isDarkTheme) style.courseColorMaps.first().dark else style.courseColorMaps.first().light

    val currentAlpha = if (isFloating) 0.95f else style.courseBlockAlpha
    val baseSurfaceColor = courseColorAdapted ?: fallbackColorAdapted
    val blockColor = baseSurfaceColor.copy(alpha = currentAlpha)
    val accentStripeColor = rememberAccentColor(baseSurfaceColor, isDarkTheme)
    val textColor = style.courseTextColor ?: MaterialTheme.colorScheme.onSurface

    // 字体大小
    // 课名 13→11、时间/教室 10→9：手机上一列只有 40~55dp 宽，
    // 13sp 的中文一行只放得下 2~3 个字，缩一点才能多显示几个字。
    val s13 = (11 * style.fontScale).sp
    val s10 = (9 * style.fontScale).sp

    // 课块上的时间文字：每节课都显示自己的真实起止时间。
    // 普通课程从首节取开始时间、从末节取结束时间。
    val customStartTime = course.customStartTime
    val customEndTime = course.customEndTime
    val timeTextToShow = if (course.isCustomTime && customStartTime != null && customEndTime != null) {
        "$customStartTime - $customEndTime"
    } else {
        timeSlots.find { it.number == course.startSection }?.let { startSlot ->
            val endSlot = timeSlots.find { it.number == course.endSection } ?: startSlot
            "${startSlot.startTime} - ${endSlot.endTime}"
        }
    }

    // 边框样式配置
    val borderColor = if (isFloating) MaterialTheme.colorScheme.primary else accentStripeColor.copy(alpha = if (isDarkTheme) 0.35f else 0.24f)
    val borderWidth = if (isFloating) 2.dp else 0.75.dp
    val borderAlpha = if (isFloating) 1.0f else style.courseBlockAlpha
    val shape = RoundedCornerShape(style.courseBlockCornerRadius)

    val borderModifier = when (style.borderType) {
        BorderTypeProto.BORDER_TYPE_SOLID -> {
            Modifier.border(if (isFloating) 2.dp else 1.dp, borderColor.copy(alpha = borderAlpha), shape)
        }
        BorderTypeProto.BORDER_TYPE_DASHED -> {
            Modifier.drawBehind {
                val strokeWidth = (if (isFloating) 2.dp else 1.dp).toPx()
                val dashPathEffect = PathEffect.dashPathEffect(floatArrayOf(20f, 10f), 0f)
                drawOutline(
                    outline = shape.createOutline(size, layoutDirection, this),
                    color = borderColor.copy(alpha = borderAlpha),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokeWidth, pathEffect = dashPathEffect)
                )
            }
        }
        else -> {
            Modifier.border(borderWidth, borderColor.copy(alpha = borderAlpha), shape)
        }
    }

    val horizontalAlignment = if (style.textAlignCenterHorizontal) Alignment.CenterHorizontally else Alignment.Start
    val verticalArrangement = if (style.textAlignCenterVertical) Arrangement.Center else Arrangement.Top
    val textAlign = if (style.textAlignCenterHorizontal) TextAlign.Center else TextAlign.Start

    // 选中捏起时，增加三维物理阴影
    val floatingShadowModifier = if (isFloating) {
        Modifier.shadow(elevation = 8.dp, shape = shape, clip = false)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(floatingShadowModifier)
            .fillMaxSize()
            .then(borderModifier)
            .clip(shape)
            .background(color = blockColor)
            .drawBehind {
                // 左侧 3dp 精致色条，让柔和浅色课块依然有清晰的节奏感与区分度
                val stripeW = 3.dp.toPx()
                drawRect(
                    color = accentStripeColor.copy(alpha = if (demoted) 0.45f else 0.88f),
                    topLeft = Offset.Zero,
                    size = androidx.compose.ui.geometry.Size(stripeW, size.height)
                )
            }
    ) {
        // 课程文字内容容器
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = style.courseBlockInnerPadding + 3.dp,
                    top = style.courseBlockInnerPadding,
                    end = style.courseBlockInnerPadding,
                    bottom = style.courseBlockInnerPadding
                ),
            horizontalAlignment = horizontalAlignment,
            verticalArrangement = verticalArrangement
        ) {
            if (timeTextToShow != null) {
                Text(
                    text = timeTextToShow,
                    fontSize = s10,
                    color = textColor.copy(alpha = 0.68f),
                    fontWeight = FontWeight.SemiBold,
                    textAlign = textAlign,
                    style = TextStyle(lineHeight = 1.05.em)
                )
            }

            Text(
                text = course.name,
                fontSize = s13,
                fontWeight = FontWeight.Bold,
                color = textColor,
                overflow = TextOverflow.Ellipsis,
                textAlign = textAlign,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .weight(1f, fill = false),
                style = TextStyle(lineHeight = 1.22.em)
            )

            // 课表上只显示课程名和地点，不显示任课教师（老师详情点击课程块后可见）
            val hideTeacherOnGrid = true
            if (!hideTeacherOnGrid && !style.hideTeacher) {
                val teacher = course.teacher
                if (teacher.isNotBlank()) {
                    Text(text = teacher, fontSize = s10, color = textColor.copy(alpha = 0.78f), textAlign = textAlign, overflow = TextOverflow.Ellipsis, style = TextStyle(lineHeight = 1.em))
                }
            }

            if (!style.hideLocation) {
                val position = course.position
                if (position.isNotBlank()) {
                    val prefix = if (style.removeLocationAt) "" else "@"
                    Text(
                        text = "$prefix$position",
                        fontSize = s10,
                        color = textColor.copy(alpha = 0.74f),
                        textAlign = textAlign,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(lineHeight = 1.05.em)
                    )
                }
            }
        }

        // 当单课不是当前周、或当天是节假日时，套用既有的「淡化」模板：
        // 半透明遮罩 + 对角斜线（与非本周课程完全同一套样式）。
        if (demoted && !isFloating) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color = (if (isDarkTheme) Color.Black else Color.White).copy(alpha = 0.618f))
                    .drawBehind {
                        val stripeWidth = 5.dp.toPx()
                        val stripeColor = (if (isDarkTheme) Color.White else Color.Black).copy(alpha = 0.06f)
                        val brush = Brush.linearGradient(
                            0.0f to stripeColor, 0.45f to stripeColor,
                            0.55f to Color.Transparent, 1.0f to Color.Transparent,
                            start = Offset(0f, 0f), end = Offset(stripeWidth, stripeWidth),
                            tileMode = TileMode.Repeated
                        )
                        drawRect(brush = brush)
                    }
            )
        }
    }
}

/** 根据课块底色推导左侧色条与边框的同色系强调色 */
private fun rememberAccentColor(base: Color, isDark: Boolean): Color {
    return if (isDark) {
        // 深色模式下提亮并放大通道差，让每张暗夜琉璃课块拥有柔和发光的同色系色条
        val maxC = maxOf(base.red, base.green, base.blue)
        val minC = minOf(base.red, base.green, base.blue)
        val avg = (base.red + base.green + base.blue) / 3f
        fun lift(c: Float): Float {
            val vivid = avg + (c - avg) * (if (maxC - minC > 0.03f) 2.2f else 1.2f)
            return (vivid * 1.45f + 0.24f).coerceIn(0.32f, 0.96f)
        }
        Color(red = lift(base.red), green = lift(base.green), blue = lift(base.blue), alpha = 1f)
    } else {
        // 压低亮度并适度增强色相，让明快糖果色块生成利落清晰的同色系左侧色条
        val maxC = maxOf(base.red, base.green, base.blue)
        val minC = minOf(base.red, base.green, base.blue)
        val avg = (base.red + base.green + base.blue) / 3f
        fun boost(c: Float): Float {
            val saturated = avg + (c - avg) * (if (maxC - minC > 0.04f) 1.65f else 1.15f)
            return (saturated * 0.72f).coerceIn(0.14f, 0.86f)
        }
        Color(red = boost(base.red), green = boost(base.green), blue = boost(base.blue), alpha = 1f)
    }
}