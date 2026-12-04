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
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.tool.NextClassCalculator
import com.xingheyuzhuan.shiguangschedule.tool.NextClassState
import org.jetbrains.compose.resources.vectorResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.class_24px

/**
 * 顶部「下一节课」提示条。
 *
 * 一眼看清：下节课是什么、在哪、还有多久。
 * 只占一行高度，放在课表上方，不影响看课表。
 *
 */
@Composable
fun NextClassBar(
    state: NextClassState,
    nowMinutes: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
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
