package com.xingheyuzhuan.shiguangschedule.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseWithWeeks
import com.xingheyuzhuan.shiguangschedule.data.db.main.TimeSlot
import com.xingheyuzhuan.shiguangschedule.tool.NextClassCalculator
import com.xingheyuzhuan.shiguangschedule.tool.NextClassCandidate
import com.xingheyuzhuan.shiguangschedule.tool.NextClassState
import com.xingheyuzhuan.shiguangschedule.ui.schedule.MergedCourseBlock
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.vectorResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.class_24px

/**
 * 顶部「下一节课」提示条。
 *
 * 一眼看清：下节课是什么、在哪、还有多久。
 * 只占一行高度，放在课表上方，不影响看课表。
 *
 * @param courses 今天的课程块（调用方应传「今天」的课，不要传当前显示周的，
 *                否则左右翻页时倒计时会跟着变）
 * @param timeSlots 当前作息时间表（用于把节次换算成具体时间）
 * @param isHoliday 今天是节假日：不提示倒计时，只显示"今天放假"
 */
@Composable
fun NextClassBar(
    courses: List<MergedCourseBlock>,
    timeSlots: List<TimeSlot>,
    modifier: Modifier = Modifier,
    isHoliday: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val lifecycleOwner = LocalLifecycleOwner.current

    // 当前时间（分钟）。
    // 两个刷新时机：
    //  1) 定时刷新（10 秒一次），保证倒计时会走动；
    //  2) **每次回到前台立刻刷新一次** —— 应用在后台待久了，
    //     回来时显示的还是离开前的旧时间，倒计时会明显对不上。
    val nowMinutes by produceState(
        initialValue = NextClassCalculator.nowMinutes(),
        key1 = courses,
        key2 = timeSlots
    ) {
        // 先同步一次，避免首帧用旧值
        value = NextClassCalculator.nowMinutes()

        val ticker = launch {
            while (true) {
                delay(10_000)
                value = NextClassCalculator.nowMinutes()
            }
        }

        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // 每次进入 RESUMED（含从后台回来）都重新取一次时间
            value = NextClassCalculator.nowMinutes()
            // 保持在这个作用域里，直到离开 RESUMED
            awaitCancellation()
        }

        ticker.cancel()
    }

    val state = remember(courses, timeSlots, nowMinutes, isHoliday) {
        when {
            isHoliday -> NextClassState.Holiday
            timeSlots.isEmpty() -> NextClassState.Unavailable
            else -> {
                val today = NextClassCalculator.todayDayOfWeek()
                val tomorrow = if (today == 7) 1 else today + 1

                NextClassCalculator.compute(
                    todayCourses = buildCandidates(courses.filter { it.day == today }, timeSlots),
                    tomorrowCourses = buildCandidates(courses.filter { it.day == tomorrow }, timeSlots),
                    nowMin = nowMinutes
                )
            }
        }
    }

    val presentation = remember(state) { presentNextClass(state) }

    Surface(
        // 与课表网格保持一致：透明背景，直接透出主题色 / 自定义背景图
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        RoundedCornerShape(8.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = vectorResource(Res.drawable.class_24px),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
            }

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = presentation.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                presentation.subtitle?.let { sub ->
                    Text(
                        text = sub,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            presentation.trailing?.let { trailing ->
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.primary,
                            RoundedCornerShape(50)
                        )
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = trailing,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1
                    )
                }
            }

            // 当前时间：用于确认倒计时确实在走动
            Spacer(Modifier.width(7.dp))
            Text(
                text = remember(nowMinutes) {
                    val h = (nowMinutes / 60).toString().padStart(2, '0')
                    val m = (nowMinutes % 60).toString().padStart(2, '0')
                    "$h:$m"
                },
                fontSize = 10.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/** 把课程块转换成计算所需的候选列表（同一时段有多门课时取第一门） */
private fun buildCandidates(
    blocks: List<MergedCourseBlock>,
    timeSlots: List<TimeSlot>
): List<NextClassCandidate> {
    val slotMap = timeSlots.associateBy { it.number }
    return blocks.mapNotNull { block ->
        val course: CourseWithWeeks = block.courses.firstOrNull() ?: return@mapNotNull null

        // 自定义时间的课程直接用它的起止时间
        val customStart = course.course.customStartTime
        val customEnd = course.course.customEndTime
        if (course.course.isCustomTime && customStart != null && customEnd != null) {
            return@mapNotNull NextClassCandidate(
                name = course.course.name,
                position = course.course.position,
                startSlotNumber = 0,
                endSlotNumber = 0,
                startTime = customStart,
                endTime = customEnd
            )
        }

        // 常规节次课程：用 startSection/endSection 去作息表里查时间
        val startNo = course.course.startSection ?: return@mapNotNull null
        val endNo = course.course.endSection ?: startNo
        val startSlot = slotMap[startNo] ?: return@mapNotNull null
        val endSlot = slotMap[endNo] ?: startSlot

        NextClassCandidate(
            name = course.course.name,
            position = course.course.position,
            startSlotNumber = startNo,
            endSlotNumber = endNo,
            startTime = startSlot.startTime,
            endTime = endSlot.endTime
        )
    }
}

/** 把状态转成界面文案 */
private data class NextClassPresentation(
    val title: String,
    val subtitle: String? = null,
    val trailing: String? = null
)

private fun presentNextClass(state: NextClassState): NextClassPresentation = when (state) {
    is NextClassState.Ongoing -> NextClassPresentation(
        title = "正在上：${state.name}",
        subtitle = buildString {
            append(state.position)
            append("　")
            append(state.endTime)
            append(" 下课")
        },
        trailing = "剩 ${state.minutesLeft} 分"
    )

    is NextClassState.Upcoming -> NextClassPresentation(
        title = "下节：${state.name}",
        subtitle = buildString {
            append(state.startTime)
            append("-")
            append(state.endTime)
            if (state.position.isNotBlank()) {
                append("　")
                append(state.position)
            }
        },
        trailing = NextClassCalculator.formatRemaining(state.minutesLeft)
    )

    is NextClassState.AllDoneToday -> if (state.tomorrowFirstName != null) {
        NextClassPresentation(
            title = "今天没课了",
            subtitle = "明天 ${state.tomorrowFirstTime ?: ""} ${state.tomorrowFirstName}"
        )
    } else {
        NextClassPresentation(
            title = "今天没课",
            subtitle = "好好休息～"
        )
    }

    NextClassState.Unavailable -> NextClassPresentation(
        title = "还没有作息时间",
        subtitle = "导入课表后自动生成"
    )

    NextClassState.Holiday -> NextClassPresentation(
        title = "今天放假",
        subtitle = "课表已按节假日淡化显示"
    )
}
