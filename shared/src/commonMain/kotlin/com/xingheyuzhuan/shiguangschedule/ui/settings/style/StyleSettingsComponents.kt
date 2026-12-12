package com.xingheyuzhuan.shiguangschedule.ui.settings.style

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.xingheyuzhuan.shiguangschedule.data.model.DualColor
import com.xingheyuzhuan.shiguangschedule.data.model.schedule_style.BorderTypeProto
import com.xingheyuzhuan.shiguangschedule.tool.ColorSchemeCodec
import com.xingheyuzhuan.shiguangschedule.ui.components.AdvancedColorPicker
import com.xingheyuzhuan.shiguangschedule.ui.components.ColorPickerConfig
import com.xingheyuzhuan.shiguangschedule.ui.schedule.MergedCourseBlock
import com.xingheyuzhuan.shiguangschedule.ui.schedule.WeeklyScheduleUiState
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.ScheduleGrid
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.ScheduleGridActions
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.ScheduleGridStyleComposed
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.ScheduleGridViewState
import com.xingheyuzhuan.shiguangschedule.ui.schedule.components.rememberScheduleGridState
import com.xingheyuzhuan.shiguangschedule.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.action_cancel
import shiguangschedule.shared.generated.resources.action_confirm
import shiguangschedule.shared.generated.resources.action_copy
import shiguangschedule.shared.generated.resources.action_export_color_scheme
import shiguangschedule.shared.generated.resources.action_import_color_scheme
import shiguangschedule.shared.generated.resources.action_reset
import shiguangschedule.shared.generated.resources.border_type_dashed
import shiguangschedule.shared.generated.resources.border_type_solid
import shiguangschedule.shared.generated.resources.check_24px
import shiguangschedule.shared.generated.resources.dialog_msg_export_color_scheme
import shiguangschedule.shared.generated.resources.dialog_msg_import_color_scheme
import shiguangschedule.shared.generated.resources.dialog_title_export_color_scheme
import shiguangschedule.shared.generated.resources.dialog_title_import_color_scheme
import shiguangschedule.shared.generated.resources.error_color_scheme_bad_checksum
import shiguangschedule.shared.generated.resources.error_color_scheme_bad_format
import shiguangschedule.shared.generated.resources.error_color_scheme_empty
import shiguangschedule.shared.generated.resources.format_week_display
import shiguangschedule.shared.generated.resources.label_border_type
import shiguangschedule.shared.generated.resources.label_corner_radius
import shiguangschedule.shared.generated.resources.label_course_text_color
import shiguangschedule.shared.generated.resources.label_day_header_height
import shiguangschedule.shared.generated.resources.label_font_scale
import shiguangschedule.shared.generated.resources.label_hide_date_under_day
import shiguangschedule.shared.generated.resources.label_hide_grid_lines
import shiguangschedule.shared.generated.resources.label_hide_location
import shiguangschedule.shared.generated.resources.label_hide_section_time
import shiguangschedule.shared.generated.resources.label_inner_padding
import shiguangschedule.shared.generated.resources.label_none
import shiguangschedule.shared.generated.resources.label_opacity
import shiguangschedule.shared.generated.resources.label_outer_padding
import shiguangschedule.shared.generated.resources.label_page_text_color
import shiguangschedule.shared.generated.resources.label_range
import shiguangschedule.shared.generated.resources.label_remove_location_at
import shiguangschedule.shared.generated.resources.label_section_height
import shiguangschedule.shared.generated.resources.label_text_align_center_h
import shiguangschedule.shared.generated.resources.label_text_align_center_v
import shiguangschedule.shared.generated.resources.label_time_column_width
import shiguangschedule.shared.generated.resources.label_wallpaper
import shiguangschedule.shared.generated.resources.placeholder_input_value
import shiguangschedule.shared.generated.resources.preview_dark_mode
import shiguangschedule.shared.generated.resources.preview_light_mode
import shiguangschedule.shared.generated.resources.refresh_24px
import shiguangschedule.shared.generated.resources.toast_color_scheme_applied
import shiguangschedule.shared.generated.resources.toast_color_scheme_copied
import kotlin.math.roundToInt
import kotlin.time.Clock

@Composable
fun SettingsListContent(
    currentStyle: ScheduleGridStyleComposed,
    viewModel: StyleSettingsViewModel,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    editingDarkPool: Boolean,
    onEditingDarkPoolChange: (Boolean) -> Unit,
    onWallpaperClick: () -> Unit,
    onPick: (isDark: Boolean, index: Int) -> Unit
) {
    val tabs = listOf("配色", "外观", "显示")
    // 三个分页各自记忆滚动位置，切换标签时互不串位
    val colorTabScroll = rememberScrollState()
    val appearanceTabScroll = rememberScrollState()
    val displayTabScroll = rememberScrollState()
    val activeScroll = when (selectedTab) {
        0 -> colorTabScroll
        1 -> appearanceTabScroll
        else -> displayTabScroll
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        StyleSegmentedTabs(
            tabs = tabs,
            selectedIndex = selectedTab,
            onSelect = onSelectTab,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(activeScroll)
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (selectedTab) {
                0 -> {
                    // ── 分页 1：配色（置顶核心，一眼看全 10 种色块）──
                    StyleCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // 浅色 / 深色色池双切胶囊（同步驱动上方预览切换深浅色）
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                listOf(false to "浅色配色", true to "深色配色").forEach { (isDark, title) ->
                                    val active = editingDarkPool == isDark
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (active) MaterialTheme.colorScheme.primary
                                                else Color.Transparent
                                            )
                                            .clickable { onEditingDarkPoolChange(isDark) }
                                            .padding(horizontal = 11.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = title,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (active) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            // 紧凑增减色槽按钮（- / 数量 / +），达到上限 40 自动禁用 +
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                CompactCircleActionButton(
                                    text = "−",
                                    enabled = currentStyle.courseColorMaps.size > 1,
                                    onClick = { viewModel.removeLastColorSlot() }
                                )
                                Text(
                                    text = "${currentStyle.courseColorMaps.size}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                                CompactCircleActionButton(
                                    text = "+",
                                    enabled = currentStyle.courseColorMaps.size < 40,
                                    onClick = { viewModel.appendColorSlot() }
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        // 5 列网格一眼看全所有色块，不用左右滑
                        ColorPoolGrid(
                            isDarkSection = editingDarkPool,
                            colors = currentStyle.courseColorMaps.map {
                                if (editingDarkPool) it.dark else it.light
                            },
                            onEditColor = { index -> onPick(editingDarkPool, index) }
                        )

                        Spacer(Modifier.height(12.dp))

                        ColorSchemeShareSection(
                            colors = currentStyle.courseColorMaps,
                            onApply = { viewModel.applyColorScheme(it) }
                        )
                    }

                    // 壁纸与文字颜色卡（单行极简）
                    StyleCard {
                        WallpaperRow(
                            path = currentStyle.backgroundImagePath,
                            onPick = onWallpaperClick,
                            onRemove = { viewModel.removeWallpaper() }
                        )
                        StyleCardDivider()
                        ColorPickerItem(
                            label = stringResource(Res.string.label_page_text_color),
                            currentColor = currentStyle.pageTextColor,
                            onColorChanged = { viewModel.updatePageTextColor(it) },
                            onReset = { viewModel.updatePageTextColor(null) }
                        )
                        StyleCardDivider()
                        ColorPickerItem(
                            label = stringResource(Res.string.label_course_text_color),
                            currentColor = currentStyle.courseTextColor,
                            onColorChanged = { viewModel.updateCourseTextColor(it) },
                            onReset = { viewModel.updateCourseTextColor(null) }
                        )
                    }
                }

                1 -> {
                    // ── 分页 2：外观（课块样式与有效尺寸，已移除在节次模式下无效的格子高度）──
                    StyleCard {
                        BorderTypeSelector(currentStyle.borderType) { viewModel.updateBorderType(it) }
                        Spacer(Modifier.height(12.dp))
                        StyleSliderItem(stringResource(Res.string.label_corner_radius), currentStyle.courseBlockCornerRadius.value, 0f..24f, 1f) { viewModel.updateCornerRadius(it) }
                        Spacer(Modifier.height(8.dp))
                        StyleSliderItem(
                            label = stringResource(Res.string.label_opacity),
                            value = currentStyle.courseBlockAlpha,
                            range = 0.1f..1f,
                            stepValue = 0.05f,
                            isPercent = true
                        ) { viewModel.updateAlpha(it) }
                        Spacer(Modifier.height(8.dp))
                        StyleSliderItem(stringResource(Res.string.label_font_scale), currentStyle.fontScale, 0.5f..2.0f, 0.1f) { viewModel.updateCourseBlockFontScale(it) }
                    }

                    StyleCard {
                        StyleSliderItem(stringResource(Res.string.label_time_column_width), currentStyle.timeColumnWidth.value, 20f..80f) { viewModel.updateTimeColumnWidth(it) }
                        Spacer(Modifier.height(8.dp))
                        StyleSliderItem(stringResource(Res.string.label_day_header_height), currentStyle.dayHeaderHeight.value, 30f..80f) { viewModel.updateDayHeaderHeight(it) }
                        Spacer(Modifier.height(8.dp))
                        StyleSliderItem(stringResource(Res.string.label_inner_padding), currentStyle.courseBlockInnerPadding.value, 0f..12f, 1f) { viewModel.updateInnerPadding(it) }
                        Spacer(Modifier.height(8.dp))
                        StyleSliderItem(stringResource(Res.string.label_outer_padding), currentStyle.courseBlockOuterPadding.value, 0f..8f, 1f) { viewModel.updateOuterPadding(it) }
                    }
                }

                2 -> {
                    // ── 分页 3：显示（纯有效单行开关，已移除 24 小时模式与无效开关）──
                    StyleCard {
                        StyleSwitchItem(stringResource(Res.string.label_hide_grid_lines), currentStyle.hideGridLines) { viewModel.updateHideGridLines(it) }
                        StyleCardDivider()
                        StyleSwitchItem(stringResource(Res.string.label_hide_section_time), currentStyle.hideSectionTime) { viewModel.updateHideSectionTime(it) }
                        StyleCardDivider()
                        StyleSwitchItem(stringResource(Res.string.label_hide_date_under_day), currentStyle.hideDateUnderDay) { viewModel.updateHideDateUnderDay(it) }
                        StyleCardDivider()
                        StyleSwitchItem(stringResource(Res.string.label_hide_location), currentStyle.hideLocation) { viewModel.updateHideLocation(it) }
                        StyleCardDivider()
                        StyleSwitchItem(stringResource(Res.string.label_remove_location_at), currentStyle.removeLocationAt) { viewModel.updateRemoveLocationAt(it) }
                        StyleCardDivider()
                        StyleSwitchItem(stringResource(Res.string.label_text_align_center_h), currentStyle.textAlignCenterHorizontal) { viewModel.updateTextAlignCenterHorizontal(it) }
                        StyleCardDivider()
                        StyleSwitchItem(stringResource(Res.string.label_text_align_center_v), currentStyle.textAlignCenterVertical) { viewModel.updateTextAlignCenterVertical(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleSegmentedTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEachIndexed { index, title ->
                val selected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.surfaceContainerLowest
                            else Color.Transparent
                        )
                        .clickable { onSelect(index) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun StyleCard(
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            content = content
        )
    }
}

@Composable
private fun StyleCardDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 2.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    )
}

@Composable
private fun CompactCircleActionButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    // 外层 36dp 扩大触控热区，内层保持精致 28dp 圆形视觉
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(
                    if (enabled) MaterialTheme.colorScheme.surfaceContainer
                    else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.4f)
                )
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
        }
    }
}

@Composable
private fun ColorPoolGrid(
    isDarkSection: Boolean,
    colors: List<Color>,
    onEditColor: (Int) -> Unit
) {
    val bgColor = if (isDarkSection) Color(0xFF0E1525) else Color(0xFFF6F8FC)
    val labelColor = if (isDarkSection) Color(0xFF94A3B8) else Color(0xFF64748B)
    val swatchBorder = if (isDarkSection) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f)
    val rows = colors.chunked(5)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        rows.forEachIndexed { rowIndex, rowColors ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowColors.forEachIndexed { colIndex, color ->
                    val globalIndex = rowIndex * 5 + colIndex
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onEditColor(globalIndex) }
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(1.dp, swatchBorder, CircleShape)
                        )
                        Text(
                            text = "${globalIndex + 1}",
                            fontSize = 11.sp,
                            color = labelColor,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                }
                repeat(5 - rowColors.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * 配色方案分享：导出成一段代码发给同学，同学粘贴代码即可得到相同配色。
 */
@Composable
fun ColorSchemeShareSection(
    colors: List<DualColor>,
    onApply: (List<DualColor>) -> Unit
) {
    val clipboard = LocalClipboardManager.current

    val labelExport = stringResource(Res.string.action_export_color_scheme)
    val labelImport = stringResource(Res.string.action_import_color_scheme)
    val labelCopy = stringResource(Res.string.action_copy)
    val labelConfirm = stringResource(Res.string.action_confirm)
    val labelCancel = stringResource(Res.string.action_cancel)
    val titleExport = stringResource(Res.string.dialog_title_export_color_scheme)
    val msgExport = stringResource(Res.string.dialog_msg_export_color_scheme)
    val titleImport = stringResource(Res.string.dialog_title_import_color_scheme)
    val msgImport = stringResource(Res.string.dialog_msg_import_color_scheme)
    val tipCopied = stringResource(Res.string.toast_color_scheme_copied)
    val errEmpty = stringResource(Res.string.error_color_scheme_empty)
    val errBadFormat = stringResource(Res.string.error_color_scheme_bad_format)
    val errBadChecksum = stringResource(Res.string.error_color_scheme_bad_checksum)
    val appliedTemplate = stringResource(Res.string.toast_color_scheme_applied, 0)

    var showExport by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    val exportedCode = remember(colors) { ColorSchemeCodec.encode(colors) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = { showExport = true },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Text(labelExport, fontSize = 13.sp, maxLines = 1)
        }
        OutlinedButton(
            onClick = {
                importText = ""
                importError = null
                showImport = true
            },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Text(labelImport, fontSize = 13.sp, maxLines = 1)
        }
    }

    if (toastMessage != null) {
        LaunchedEffect(toastMessage) {
            delay(2500)
            toastMessage = null
        }
        Text(
            text = toastMessage!!,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 6.dp)
        )
    }

    if (showExport) {
        AlertDialog(
            onDismissRequest = { showExport = false },
            title = { Text(titleExport) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(msgExport, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = exportedCode,
                        onValueChange = {},
                        readOnly = true,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(exportedCode))
                    toastMessage = tipCopied
                    showExport = false
                }) { Text(labelCopy) }
            },
            dismissButton = {
                TextButton(onClick = { showExport = false }) { Text(labelCancel) }
            }
        )
    }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { showImport = false },
            title = { Text(titleImport) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(msgImport, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = importText,
                        onValueChange = {
                            importText = it
                            importError = null
                        },
                        maxLines = 4,
                        isError = importError != null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    importError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when (val result = ColorSchemeCodec.decode(importText)) {
                        is ColorSchemeCodec.DecodeResult.Success -> {
                            onApply(result.colors)
                            toastMessage = appliedTemplate.replace("0", result.colors.size.toString())
                            showImport = false
                        }
                        ColorSchemeCodec.DecodeResult.Empty -> importError = errEmpty
                        ColorSchemeCodec.DecodeResult.BadFormat -> importError = errBadFormat
                        ColorSchemeCodec.DecodeResult.BadChecksum -> importError = errBadChecksum
                        is ColorSchemeCodec.DecodeResult.BadColor -> importError = result.detail
                    }
                }) { Text(labelConfirm) }
            },
            dismissButton = {
                TextButton(onClick = { showImport = false }) { Text(labelCancel) }
            }
        )
    }
}

@Composable
private fun WallpaperRow(
    path: String,
    onPick: () -> Unit,
    onRemove: () -> Unit
) {
    val hasWallpaper = path.isNotEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(Res.string.label_wallpaper),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (hasWallpaper) {
            TextButton(onClick = onRemove) {
                Text("清除", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            }
            TextButton(onClick = onPick) {
                Text("更换", fontSize = 13.sp)
            }
        } else {
            Text(
                text = "未设置",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun BorderTypeSelector(
    currentType: BorderTypeProto,
    onTypeChange: (BorderTypeProto) -> Unit
) {
    val types = listOf(
        BorderTypeProto.BORDER_TYPE_NONE to stringResource(Res.string.label_none),
        BorderTypeProto.BORDER_TYPE_SOLID to stringResource(Res.string.border_type_solid),
        BorderTypeProto.BORDER_TYPE_DASHED to stringResource(Res.string.border_type_dashed)
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(Res.string.label_border_type),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
            verticalAlignment = Alignment.CenterVertically
        ) {
            types.forEach { (type, label) ->
                val isSelected = currentType == type
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(3.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { onTypeChange(type) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun ColorPreviewBox(color: Color, isLightModeUI: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(color),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (isLightModeUI) stringResource(Res.string.preview_light_mode) else stringResource(Res.string.preview_dark_mode),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = if (isLightModeUI) lightColorScheme().onSurface else Color.White
        )
    }
}

@Composable
fun ScheduleGridContent(
    style: ScheduleGridStyleComposed,
    demoUiState: WeeklyScheduleUiState
) {
    val today = remember { Clock.System.todayIn(TimeZone.currentSystemDefault()) }
    val localDates = remember(demoUiState.firstDayOfWeek) {
        val targetDayOfWeek = DayOfWeek.entries.getOrNull(demoUiState.firstDayOfWeek - 1) ?: DayOfWeek.MONDAY
        var startOfWeek = today
        while (startOfWeek.dayOfWeek != targetDayOfWeek) {
            startOfWeek = startOfWeek.minus(1, DateTimeUnit.DAY)
        }
        (0..6).map { startOfWeek.plus(it, DateTimeUnit.DAY) }
    }
    val currentYearString = remember(today) { today.year.toString() }
    val dummyDates = remember(localDates) {
        localDates.map {
            val month = it.month.number.toString().padStart(2, '0')
            val day = it.day.toString().padStart(2, '0')
            "$month/$day"
        }
    }
    val dynamicTodayIndex = remember(localDates) { localDates.indexOf(today) }
    val previewWeekStr = stringResource(Res.string.format_week_display, 1)
    val previewScrollState = rememberScrollState()
    val gridState = rememberScheduleGridState(gridScrollState = previewScrollState)
    val gridViewState = remember(dummyDates, currentYearString, demoUiState, dynamicTodayIndex, previewWeekStr) {
        ScheduleGridViewState(
            dates = dummyDates,
            currentYear = currentYearString,
            currentWeek = previewWeekStr,
            timeSlots = demoUiState.timeSlots,
            mergedCourses = demoUiState.currentMergedCourses,
            showWeekends = demoUiState.showWeekends,
            todayIndex = dynamicTodayIndex,
            firstDayOfWeek = demoUiState.firstDayOfWeek,
            currentSectionIndex = -1
        )
    }

    val gridActions = remember {
        object : ScheduleGridActions {
            override fun onCourseBlockClicked(block: MergedCourseBlock) {}
            override fun onGridCellClicked(day: Int, section: Int) {}
            override fun onTimeSlotClicked() {}
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (style.backgroundImagePath.isNotEmpty()) {
            AsyncImage(
                model = style.backgroundImagePath,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            )
        }

        ScheduleGrid(
            state = gridState,
            viewState = gridViewState,
            actions = gridActions,
            style = style,
            modifier = Modifier
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .scrollable(
                    orientation = Orientation.Vertical,
                    state = ScrollableState { delta ->
                        previewScrollState.dispatchRawDelta(-delta)
                        delta
                    },
                    flingBehavior = ScrollableDefaults.flingBehavior()
                )
                .pointerInput(Unit) {
                    detectTapGestures(onLongPress = {}, onTap = {})
                }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StyleSliderItem(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    stepValue: Float = 1f,
    isPercent: Boolean = false,
    onValueChange: (Float) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    val isIntegerStep = stepValue >= 1f

    fun formatValue(v: Float): String {
        return when {
            isPercent -> "${(v * 100).roundToInt()}%"
            isIntegerStep -> "${v.roundToInt()}"
            else -> {
                val rounded = (v * 10).roundToInt() / 10.0
                if (rounded % 1.0 == 0.0) "${rounded.toInt()}.0" else "$rounded"
            }
        }
    }

    fun formatInput(v: Float): String {
        return when {
            isPercent -> "${(v * 100).roundToInt()}"
            isIntegerStep -> "${v.roundToInt()}"
            else -> {
                val rounded = (v * 10).roundToInt() / 10.0
                if (rounded % 1.0 == 0.0) "${rounded.toInt()}.0" else "$rounded"
            }
        }
    }

    val steps = remember(range, stepValue) {
        if (stepValue > 0f) {
            ((range.endInclusive - range.start) / stepValue).roundToInt() - 1
        } else 0
    }

    if (showDialog) {
        var textFieldValue by remember { mutableStateOf(formatInput(value)) }

        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(label) },
            text = {
                Column {
                    Text(
                        text = "${stringResource(Res.string.label_range)}: ${formatValue(range.start)} - ${formatValue(range.endInclusive)}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    OutlinedTextField(
                        value = textFieldValue,
                        onValueChange = { input ->
                            if (isIntegerStep || isPercent) {
                                if (input.all { it.isDigit() }) textFieldValue = input
                            } else {
                                if (input.all { it.isDigit() || it == '.' }) textFieldValue = input
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        suffix = if (isPercent) { { Text("%") } } else null,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (isIntegerStep || isPercent) KeyboardType.Number
                            else KeyboardType.Decimal
                        ),
                        placeholder = { Text(stringResource(Res.string.placeholder_input_value)) }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val parsed = textFieldValue.toFloatOrNull()
                    val newValue = if (parsed != null && isPercent) parsed / 100f else parsed
                    if (newValue != null) {
                        val clampedValue = newValue.coerceIn(range.start, range.endInclusive)
                        val steppedValue = if (stepValue > 0f) {
                            val count = ((clampedValue - range.start) / stepValue).roundToInt()
                            range.start + count * stepValue
                        } else clampedValue

                        onValueChange(steppedValue)
                        showDialog = false
                    }
                }) {
                    Text(stringResource(Res.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            }
        )
    }

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable { showDialog = true }
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = formatValue(value),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = if (steps > 0) steps else 0,
            modifier = Modifier.height(30.dp),
            thumb = {
                Surface(
                    modifier = Modifier.size(16.dp),
                    shape = CircleShape,
                    color = Color.White,
                    shadowElevation = 1.dp,
                    border = BorderStroke(0.5.dp, Color.LightGray.copy(alpha = 0.5f))
                ) {}
            },
            track = { sliderState ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.CenterStart
                ) {
                    SliderDefaults.Track(
                        sliderState = sliderState,
                        modifier = Modifier.fillMaxWidth().height(12.dp),
                        colors = SliderDefaults.colors(
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.Transparent
                        ),
                        drawStopIndicator = {},
                        drawTick = { _, _ -> },
                        thumbTrackGapSize = 0.dp,
                        trackInsideCornerSize = 0.dp
                    )
                }
            }
        )
    }
}

@Composable
fun StyleSwitchItem(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            thumbContent = if (checked) {
                { Icon(modifier = Modifier.size(SwitchDefaults.IconSize), imageVector = vectorResource(Res.drawable.check_24px), contentDescription = null) }
            } else null
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColorPickerItem(
    label: String,
    currentColor: Color?,
    onColorChanged: (Color) -> Unit,
    onReset: () -> Unit
) {
    var showSheet by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showSheet = true }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )

        if (currentColor != null) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(currentColor)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), CircleShape)
            )
        } else {
            Text(
                text = "默认",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = sheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 40.dp, top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

                    TextButton(onClick = {
                        onReset()
                        showSheet = false
                    }) {
                        Icon(vectorResource(Res.drawable.refresh_24px), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(Res.string.action_reset))
                    }
                }
                val pickerInitialColor = currentColor ?: MaterialTheme.colorScheme.primary

                AdvancedColorPicker(
                    initialColor = pickerInitialColor,
                    onColorChanged = onColorChanged,
                    config = ColorPickerConfig(
                        showAlpha = false,
                        showInputMode = true
                    )
                )
            }
        }
    }
}
