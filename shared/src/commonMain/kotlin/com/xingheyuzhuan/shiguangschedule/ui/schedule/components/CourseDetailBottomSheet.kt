package com.xingheyuzhuan.shiguangschedule.ui.schedule.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.xingheyuzhuan.shiguangschedule.data.db.main.CourseWithWeeks
import com.xingheyuzhuan.shiguangschedule.ui.schedule.MergedCourseBlock
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.a11y_edit
import shiguangschedule.shared.generated.resources.action_cancel
import shiguangschedule.shared.generated.resources.action_confirm
import shiguangschedule.shared.generated.resources.action_double_week
import shiguangschedule.shared.generated.resources.action_single_week
import shiguangschedule.shared.generated.resources.calendar_today_24px
import shiguangschedule.shared.generated.resources.class_24px
import shiguangschedule.shared.generated.resources.edit_24px
import shiguangschedule.shared.generated.resources.label_section_range_suffix
import shiguangschedule.shared.generated.resources.location_on_24px
import shiguangschedule.shared.generated.resources.person_24px
import shiguangschedule.shared.generated.resources.schedule_24px
import shiguangschedule.shared.generated.resources.sticky_note_2_24px
import shiguangschedule.shared.generated.resources.swap_horiz_24px
import shiguangschedule.shared.generated.resources.week_days_full_names
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 课程详情 UI 数据模型
 */
@Immutable
private data class CourseDetailUIModel(
    val id: String,
    val name: String,
    val teacher: String,
    val position: String,
    val weeksDisplayStr: String,
    val dayStr: String,
    val timeStr: String,
    val remark: String?
)

/**
 * 课程详情底部弹窗组件
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CourseDetailBottomSheet(
    block: MergedCourseBlock,
    onDismissRequest: () -> Unit,
    onEditClick: (String) -> Unit,
    /** 快速更新课程备注 */
    onUpdateRemark: ((courseId: String, remark: String?) -> Unit)? = null,
    /** 快速发起单次调课（仅当前周有效课程可调） */
    onSingleTweakClick: ((CourseWithWeeks) -> Unit)? = null,
    /** 当前页对应的周次，用于判定课程是否支持单次调课 */
    currentWeek: Int? = null,
    /** 该日期被标记为节假日时，提供「取消节假日」入口 */
    onCancelHoliday: (() -> Unit)? = null,
    /** 该日期不是节假日时，提供「标为节假日」入口 */
    onMarkHoliday: (() -> Unit)? = null
) {
    val rawCoursesList = remember(block) {
        block.clusterCourses.ifEmpty { block.courses }
    }
    if (rawCoursesList.isEmpty()) return

    val weekDaysFullNames = stringArrayResource(Res.array.week_days_full_names)
    val sectionSuffix = stringResource(Res.string.label_section_range_suffix)
    val singleLabel = stringResource(Res.string.action_single_week)
    val doubleLabel = stringResource(Res.string.action_double_week)

    val uiModels = remember(block) {
        rawCoursesList.map { wrapper ->
            val course = wrapper.course
            val dayStr = weekDaysFullNames.getOrNull(course.day - 1) ?: ""
            val timeStr = if (course.isCustomTime) {
                "${course.customStartTime} - ${course.customEndTime}"
            } else {
                "${course.startSection ?: 0}-${course.endSection ?: 0} $sectionSuffix"
            }
            CourseDetailUIModel(
                id = course.id,
                name = course.name,
                teacher = course.teacher,
                position = course.position,
                weeksDisplayStr = formatWeeks(wrapper.weeks.map { it.weekNumber }, singleLabel, doubleLabel),
                dayStr = dayStr,
                timeStr = timeStr,
                remark = course.remark
            )
        }
    }

    val clickedCourseId = block.courses.firstOrNull()?.course?.id
    val initialPageIndex = remember(block) {
        val index = uiModels.indexOfFirst { it.id == clickedCourseId }
        if (index >= 0) index else 0
    }

    val pagerState = key(block) {
        rememberPagerState(
            initialPage = initialPageIndex,
            pageCount = { uiModels.size }
        )
    }

    val density = LocalDensity.current
    val pageHeights = remember(block) { mutableStateMapOf<Int, Dp>() }

    val dynamicHeightModifier = Modifier
        .fillMaxWidth()
        .layout { measurable, constraints ->
            val currentPage = pagerState.currentPage
            val offset = pagerState.currentPageOffsetFraction
            val targetPage = when {
                offset > 0f -> currentPage + 1
                offset < 0f -> currentPage - 1
                else -> currentPage
            }.coerceIn(0, uiModels.size - 1)

            val currentHeight = pageHeights[currentPage]
            val targetHeight = pageHeights[targetPage] ?: currentHeight

            if (currentHeight != null && targetHeight != null) {
                val height = lerp(currentHeight, targetHeight, abs(offset))
                val heightPx = with(density) { height.roundToPx() }
                val placeable = measurable.measure(constraints.copy(minHeight = heightPx, maxHeight = heightPx))
                layout(placeable.width, placeable.height) {
                    placeable.placeRelative(0, 0)
                }
            } else {
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    placeable.placeRelative(0, 0)
                }
            }
        }

    val classIcon = vectorResource(Res.drawable.class_24px)
    val personIcon = vectorResource(Res.drawable.person_24px)
    val locationIcon = vectorResource(Res.drawable.location_on_24px)
    val calendarIcon = vectorResource(Res.drawable.calendar_today_24px)
    val scheduleIcon = vectorResource(Res.drawable.schedule_24px)
    val noteIcon = vectorResource(Res.drawable.sticky_note_2_24px)
    val tweakIcon = vectorResource(Res.drawable.swap_horiz_24px)
    val editIcon = vectorResource(Res.drawable.edit_24px)
    val editA11yText = stringResource(Res.string.a11y_edit)

    // 本地即时回显刚保存的备注，不用关闭弹窗就能看到最新内容
    val remarkOverrides = remember(block) { mutableStateMapOf<String, String?>() }
    var editingRemarkTarget by remember(block) { mutableStateOf<Pair<String, String>?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetGesturesEnabled = false
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 36.dp)
        ) {
            Box(modifier = dynamicHeightModifier) {
                HorizontalPager(
                    state = pagerState,
                    key = { page -> uiModels[page].id },
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxWidth()
                ) { page ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .wrapContentHeight(unbounded = true)
                            .onGloballyPositioned { coordinates ->
                                val heightDp = with(density) { coordinates.size.height.toDp() }
                                if (pageHeights[page] != heightDp) {
                                    pageHeights[page] = heightDp
                                }
                            }
                    ) {
                        val rawWrapper = rawCoursesList[page]
                        val displayModel = uiModels[page].let { item ->
                            if (remarkOverrides.containsKey(item.id)) {
                                item.copy(remark = remarkOverrides[item.id])
                            } else {
                                item
                            }
                        }
                        val canSingleTweak = onSingleTweakClick != null &&
                            currentWeek != null &&
                            rawWrapper.weeks.any { it.weekNumber == currentWeek }
                        CourseDetailItemContent(
                            model = displayModel,
                            classIcon = classIcon,
                            personIcon = personIcon,
                            locationIcon = locationIcon,
                            calendarIcon = calendarIcon,
                            scheduleIcon = scheduleIcon,
                            noteIcon = noteIcon,
                            tweakIcon = tweakIcon,
                            editIcon = editIcon,
                            editA11yText = editA11yText,
                            onEditClick = onEditClick,
                            onQuickRemarkClick = if (onUpdateRemark != null) {
                                { editingRemarkTarget = displayModel.id to (displayModel.remark ?: "") }
                            } else null,
                            onSingleTweakClick = if (canSingleTweak) {
                                { onSingleTweakClick(rawWrapper) }
                            } else null,
                            onCancelHoliday = onCancelHoliday,
                            onMarkHoliday = onMarkHoliday
                        )
                    }
                }
            }
            if (uiModels.size > 1) {
                WormPagerIndicator(
                    pagerState = pagerState,
                    pageCount = uiModels.size,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 36.dp, bottom = 0.dp)
                )
            }
        }
    }

    editingRemarkTarget?.let { (courseId, initialRemark) ->
        var draft by remember(courseId, initialRemark) { mutableStateOf(initialRemark) }
        AlertDialog(
            onDismissRequest = { editingRemarkTarget = null },
            title = { Text(if (initialRemark.isBlank()) "添加备注" else "修改备注", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 300) draft = it },
                    placeholder = { Text("例如：带实验报告 / 教室临时调整") },
                    minLines = 2,
                    maxLines = 5,
                    supportingText = { Text("${draft.length}/300") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = draft.trim().take(300).ifBlank { null }
                        remarkOverrides[courseId] = cleaned
                        onUpdateRemark?.invoke(courseId, cleaned)
                        editingRemarkTarget = null
                    }
                ) {
                    Text(stringResource(Res.string.action_confirm))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (initialRemark.isNotBlank()) {
                        TextButton(
                            onClick = {
                                remarkOverrides[courseId] = null
                                onUpdateRemark?.invoke(courseId, null)
                                editingRemarkTarget = null
                            }
                        ) {
                            Text("清空", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = { editingRemarkTarget = null }) {
                        Text(stringResource(Res.string.action_cancel))
                    }
                }
            }
        )
    }
}

/**
 * 胶囊拉伸分页指示器组件
 * 支持手指滑动选择和点击跳转
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WormPagerIndicator(
    pagerState: PagerState,
    pageCount: Int,
    modifier: Modifier = Modifier,
    dotSize: Dp = 6.dp,
    spacing: Dp = 8.dp,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var dragSelectedPage by remember { mutableStateOf<Int?>(null) }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .drawWithContent {
                    drawContent()

                    val dotSizePx = dotSize.toPx()
                    val stepPx = dotSizePx + spacing.toPx()
                    val currentPage = dragSelectedPage ?: pagerState.currentPage
                    val fraction = if (dragSelectedPage != null) 0f else pagerState.currentPageOffsetFraction

                    val startDot = if (fraction >= 0) currentPage else currentPage - 1
                    val progress = if (fraction >= 0) fraction else 1f + fraction

                    val headProgress = (progress * 2f).coerceAtMost(1f)
                    val tailProgress = ((progress - 0.5f) * 2f).coerceAtLeast(0f)

                    val leftX = startDot * stepPx + tailProgress * stepPx
                    val rightX = startDot * stepPx + dotSizePx + headProgress * stepPx

                    drawRoundRect(
                        color = activeColor,
                        topLeft = Offset(x = leftX, y = (size.height - dotSizePx) / 2f),
                        size = Size(width = (rightX - leftX).coerceAtLeast(dotSizePx), height = dotSizePx),
                        cornerRadius = CornerRadius(dotSizePx / 2f, dotSizePx / 2f)
                    )
                }
                .pointerInput(pageCount) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val stepPx = with(density) { (dotSize + spacing).toPx() }
                        val startPage = (down.position.x / stepPx).roundToInt().coerceIn(0, pageCount - 1)
                        dragSelectedPage = startPage

                        scope.launch {
                            pagerState.scrollToPage(startPage)
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val position = event.changes.firstOrNull()?.position ?: break

                            if (event.changes.firstOrNull()?.pressed != true) {
                                dragSelectedPage = null
                                break
                            }

                            val selectedPage = (position.x / stepPx).roundToInt().coerceIn(0, pageCount - 1)
                            if (selectedPage != dragSelectedPage) {
                                dragSelectedPage = selectedPage
                                scope.launch {
                                    pagerState.scrollToPage(selectedPage)
                                }
                            }
                        }
                    }
                }
        ) {
            repeat(pageCount) { _ ->
                Box(
                    modifier = Modifier
                        .size(dotSize)
                        .clip(CircleShape)
                        .background(inactiveColor)
                )
            }
        }
    }
}

/**
 * 课程详情内容组件
 */
@Composable
private fun CourseDetailItemContent(
    model: CourseDetailUIModel,
    classIcon: ImageVector,
    personIcon: ImageVector,
    locationIcon: ImageVector,
    calendarIcon: ImageVector,
    scheduleIcon: ImageVector,
    noteIcon: ImageVector,
    tweakIcon: ImageVector,
    editIcon: ImageVector,
    editA11yText: String,
    onEditClick: (String) -> Unit,
    onQuickRemarkClick: (() -> Unit)? = null,
    onSingleTweakClick: (() -> Unit)? = null,
    /** 有值时显示「取消节假日」（当前是节假日） */
    onCancelHoliday: (() -> Unit)? = null,
    /** 有值时显示「标为节假日」（当前不是节假日） */
    onMarkHoliday: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 48.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(classIcon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        model.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (model.teacher.isNotBlank()) {
                    DetailItem(personIcon, model.teacher)
                }

                if (model.position.isNotBlank()) {
                    DetailItem(locationIcon, model.position)
                }

                if (model.weeksDisplayStr.isNotEmpty()) {
                    DetailItem(calendarIcon, model.weeksDisplayStr)
                }

                DetailItem(scheduleIcon) {
                    Column {
                        Text(model.dayStr, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(model.timeStr, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                    }
                }

                if (!model.remark.isNullOrBlank()) {
                    DetailItem(noteIcon, model.remark)
                }
            }

            FilledIconButton(
                onClick = { onEditClick(model.id) },
                modifier = Modifier.align(Alignment.TopEnd).size(40.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Icon(editIcon, contentDescription = editA11yText, modifier = Modifier.size(20.dp))
            }
        }

        if (onQuickRemarkClick != null || onSingleTweakClick != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onQuickRemarkClick != null) {
                    CourseActionPill(
                        icon = noteIcon,
                        label = if (model.remark.isNullOrBlank()) "加备注" else "改备注",
                        modifier = Modifier.weight(1f),
                        onClick = onQuickRemarkClick
                    )
                }
                if (onSingleTweakClick != null) {
                    CourseActionPill(
                        icon = tweakIcon,
                        label = "单次调课",
                        modifier = Modifier.weight(1f),
                        onClick = onSingleTweakClick
                    )
                }
            }
        }

        if (onCancelHoliday != null) {
            TextButton(
                onClick = onCancelHoliday,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("取消本日节假日")
            }
        } else if (onMarkHoliday != null) {
            TextButton(
                onClick = onMarkHoliday,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("标为本日节假日")
            }
        }
    }
}

@Composable
private fun CourseActionPill(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/**
 * 详情项组件（带图标和文本）
 */
@Composable
private fun DetailItem(icon: ImageVector, text: String) {
    DetailItem(icon = icon) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * 详情项组件（带图标和自定义内容）
 */
@Composable
private fun DetailItem(icon: ImageVector, content: @Composable () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier.size(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        content()
    }
}

/**
 * 格式化周数显示
 * 支持单双周、连续周和混合周的显示
 */
private fun formatWeeks(weeks: List<Int>, singleLabel: String, doubleLabel: String): String {
    if (weeks.isEmpty()) return ""
    val sorted = weeks.distinct().sorted()
    val result = mutableListOf<String>()

    var i = 0
    while (i < sorted.size) {
        // 识别等差序列（单双周）
        if (i + 1 < sorted.size && sorted[i + 1] - sorted[i] == 2) {
            var k = i
            while (k + 1 < sorted.size && sorted[k + 1] - sorted[k] == 2) {
                k++
            }
            val suffix = if (sorted[i] % 2 != 0) singleLabel else doubleLabel
            result.add("${sorted[i]}-${sorted[k]}($suffix)")
            i = k + 1
        }
        // 识别连续区间
        else if (i + 1 < sorted.size && sorted[i + 1] == sorted[i] + 1) {
            val start = sorted[i]
            var k = i
            while (k + 1 < sorted.size && sorted[k + 1] == sorted[k] + 1) {
                k++
            }
            result.add("${start}-${sorted[k]}")
            i = k + 1
        }
        // 孤立的周次
        else {
            result.add("${sorted[i]}")
            i++
        }
    }
    return result.joinToString(", ")
}