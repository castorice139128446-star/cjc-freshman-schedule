package com.xingheyuzhuan.shiguangschedule.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.Destination
import com.xingheyuzhuan.shiguangschedule.data.model.AppThemeMode
import com.xingheyuzhuan.shiguangschedule.ui.components.DatePickerModal
import com.xingheyuzhuan.shiguangschedule.ui.components.NativeNumberPicker
import com.xingheyuzhuan.shiguangschedule.ui.theme.LocalIsDarkTheme
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.qualifier.named
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.account_circle_24px
import shiguangschedule.shared.generated.resources.action_cancel
import shiguangschedule.shared.generated.resources.action_confirm
import shiguangschedule.shared.generated.resources.archive_24px
import shiguangschedule.shared.generated.resources.arrow_forward_24px
import shiguangschedule.shared.generated.resources.calendar_today_24px
import shiguangschedule.shared.generated.resources.chevron_right_24px
import shiguangschedule.shared.generated.resources.date_format_year_month_day
import shiguangschedule.shared.generated.resources.day_of_week_monday
import shiguangschedule.shared.generated.resources.day_of_week_sunday
import shiguangschedule.shared.generated.resources.dialog_title_manual_set_week
import shiguangschedule.shared.generated.resources.dialog_title_select_total_weeks
import shiguangschedule.shared.generated.resources.dialog_title_set_first_day_of_week
import shiguangschedule.shared.generated.resources.download_24px
import shiguangschedule.shared.generated.resources.edit_24px
import shiguangschedule.shared.generated.resources.list_alt_24px
import shiguangschedule.shared.generated.resources.more_horiz_24px
import shiguangschedule.shared.generated.resources.palette_24px
import shiguangschedule.shared.generated.resources.schedule_24px
import shiguangschedule.shared.generated.resources.status_current_week_format
import shiguangschedule.shared.generated.resources.status_not_set
import shiguangschedule.shared.generated.resources.status_set_start_date_first
import shiguangschedule.shared.generated.resources.swap_horiz_24px
import shiguangschedule.shared.generated.resources.sync_alt_24px
import shiguangschedule.shared.generated.resources.title_schedule_settings
import shiguangschedule.shared.generated.resources.title_vacation
import shiguangschedule.shared.generated.resources.tune_24px
import shiguangschedule.shared.generated.resources.update_24px
import shiguangschedule.shared.generated.resources.view_week_24px

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigate: (Destination) -> Unit,
    onBack: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val appVersionName: String = koinInject(named("AppVersionName"))
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(Res.string.title_schedule_settings),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                )
            )
        }
    ) { innerPadding ->
        if (!uiState.isReady) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding))
        } else {
            val appSettings = uiState.appSettings
            val courseTableConfig = uiState.courseConfig
            val displayCurrentWeek = uiState.currentWeek

            val showWeekends = courseTableConfig?.showWeekends ?: false
            val semesterStartDateString = courseTableConfig?.semesterStartDate
            val semesterTotalWeeks = courseTableConfig?.semesterTotalWeeks ?: 20
            val firstDayOfWeekInt = courseTableConfig?.firstDayOfWeek ?: DayOfWeek.MONDAY.isoDayNumber

            val semesterStartDate: LocalDate? = remember(semesterStartDateString) {
                semesterStartDateString?.let {
                    runCatching { LocalDate.parse(it) }.getOrNull()
                }
            }

            var showTotalWeeksDialog by remember { mutableStateOf(false) }
            var showManualWeekDialog by remember { mutableStateOf(false) }
            var showDatePickerModal by remember { mutableStateOf(false) }
            var showFirstDayOfWeekDialog by remember { mutableStateOf(false) }

            val formattedDate = semesterStartDate?.let {
                stringResource(
                    Res.string.date_format_year_month_day,
                    it.year.toString(),
                    it.month.number.toString(),
                    it.day.toString()
                )
            } ?: stringResource(Res.string.status_not_set)

            val weekStatusText = when {
                semesterStartDate == null -> stringResource(Res.string.status_set_start_date_first)
                displayCurrentWeek == null -> stringResource(Res.string.title_vacation)
                else -> stringResource(Res.string.status_current_week_format, displayCurrentWeek)
            }

            val firstDayText = when (firstDayOfWeekInt) {
                DayOfWeek.SUNDAY.isoDayNumber -> stringResource(Res.string.day_of_week_sunday)
                else -> stringResource(Res.string.day_of_week_monday)
            }

            val themeModeText = when (appSettings.themeMode) {
                AppThemeMode.LIGHT -> "浅色"
                AppThemeMode.DARK -> "深色"
                AppThemeMode.FOLLOW_SYSTEM -> "跟随系统"
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(
                    top = 4.dp,
                    bottom = 96.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                )
            ) {
                // 1. 顶部主卡：一键导入课表
                item {
                    ImportScheduleHeroCard(
                        onClick = { onNavigate(Destination.CourseTableConversion) }
                    )
                }

                // 2. 分组一：学期与显示（最常用的状态一目了然）
                item {
                    SettingsSectionCard(title = "学期与显示") {
                        SettingsActionRow(
                            icon = vectorResource(Res.drawable.calendar_today_24px),
                            iconBg = Color(0xFFE8F1FF),
                            iconTint = Color(0xFF2F6FED),
                            title = "开学日期",
                            subtitle = "自动推算当前第几周",
                            badgeText = formattedDate,
                            onClick = { showDatePickerModal = true }
                        )
                        SettingsRowDivider()
                        SettingsActionRow(
                            icon = vectorResource(Res.drawable.view_week_24px),
                            iconBg = Color(0xFFE7F7F0),
                            iconTint = Color(0xFF159A64),
                            title = "当前周次",
                            subtitle = "周次不准时可直接校准",
                            badgeText = weekStatusText,
                            onClick = { showManualWeekDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsSwitchRow(
                            icon = vectorResource(Res.drawable.schedule_24px),
                            iconBg = Color(0xFFFFF4E3),
                            iconTint = Color(0xFFD97706),
                            title = "显示周末",
                            subtitle = "课表展示周六与周日",
                            checked = showWeekends,
                            onCheckedChange = viewModel::onShowWeekendsChanged
                        )
                        SettingsRowDivider()
                        SettingsSwitchRow(
                            icon = vectorResource(Res.drawable.tune_24px),
                            iconBg = Color(0xFFF3EEFF),
                            iconTint = Color(0xFF7C3AED),
                            title = "显示非本周课程",
                            subtitle = "淡化展示其他周次的课",
                            checked = appSettings.showNonCurrentWeekCourses,
                            onCheckedChange = viewModel::onShowNonCurrentWeekChanged
                        )
                    }
                }

                // 3. 分组二：常用功能（把最常用的人话功能放到第一层）
                item {
                    SettingsSectionCard(title = "常用功能") {
                        SettingsActionRow(
                            icon = vectorResource(Res.drawable.account_circle_24px),
                            iconBg = Color(0xFFE8F1FF),
                            iconTint = Color(0xFF2F6FED),
                            title = "教务自动登录",
                            subtitle = "保存学号密码，导入时自动填充",
                            onClick = { onNavigate(Destination.CredentialSettings) }
                        )
                        SettingsRowDivider()
                        SettingsActionRow(
                            icon = vectorResource(Res.drawable.schedule_24px),
                            iconBg = Color(0xFFFDECEF),
                            iconTint = Color(0xFFE11D48),
                            title = "上课提醒",
                            subtitle = if (appSettings.reminderEnabled) "已开启 · 课前 ${appSettings.remindBeforeMinutes} 分钟提醒" else "课前通知与自动静音",
                            onClick = { onNavigate(Destination.NotificationSettings) }
                        )
                        SettingsRowDivider()
                        SettingsActionRow(
                            icon = vectorResource(Res.drawable.palette_24px),
                            iconBg = Color(0xFFECFAF4),
                            iconTint = Color(0xFF0D9488),
                            title = "外观与课块配色",
                            subtitle = "调整课块颜色、圆角与壁纸",
                            onClick = { onNavigate(Destination.StyleSettings) }
                        )
                        SettingsRowDivider()
                        SettingsActionRow(
                            icon = vectorResource(Res.drawable.tune_24px),
                            iconBg = Color(0xFFFFF3E6),
                            iconTint = Color(0xFFEA580C),
                            title = "主题模式",
                            subtitle = "切换浅色、深色或跟随系统",
                            badgeText = themeModeText,
                            onClick = { onNavigate(Destination.ThemeSettings) }
                        )
                    }
                }

                // 4. 分组三：课表管理（清晰归纳，不再看不懂）
                item {
                    SettingsSectionCard(title = "课表管理") {
                        SettingsActionRow(
                            icon = vectorResource(Res.drawable.swap_horiz_24px),
                            iconBg = Color(0xFFEBF2FF),
                            iconTint = Color(0xFF3B82F6),
                            title = "切换与管理课表",
                            subtitle = "新建、切换或删除多张课表",
                            onClick = { onNavigate(Destination.ManageCourseTables) }
                        )
                        SettingsRowDivider()
                        SettingsActionRow(
                            icon = vectorResource(Res.drawable.list_alt_24px),
                            iconBg = Color(0xFFF3EEFF),
                            iconTint = Color(0xFF6D28D9),
                            title = "全部课程列表",
                            subtitle = "按课程名集中查看或修改",
                            onClick = { onNavigate(Destination.CourseManagementList) }
                        )
                        SettingsRowDivider()
                        SettingsActionRow(
                            icon = vectorResource(Res.drawable.edit_24px),
                            iconBg = Color(0xFFE7F7F0),
                            iconTint = Color(0xFF059669),
                            title = "作息时间表",
                            subtitle = "自定义各大节上下课时间",
                            onClick = { onNavigate(Destination.TimeScheduleManagement) }
                        )
                        SettingsRowDivider()
                        SettingsActionRow(
                            icon = vectorResource(Res.drawable.archive_24px),
                            iconBg = Color(0xFFFFF4E3),
                            iconTint = Color(0xFFD97706),
                            title = "备份、导出与恢复",
                            subtitle = "导入文件、同步日历与自动恢复点",
                            onClick = { onNavigate(Destination.CourseTableConversion) }
                        )
                        SettingsRowDivider()
                        SettingsActionRow(
                            icon = vectorResource(Res.drawable.sync_alt_24px),
                            iconBg = Color(0xFFFDECEF),
                            iconTint = Color(0xFFDB2777),
                            title = "调课与批量清理",
                            subtitle = "临时调课或按条件批量删除",
                            onClick = { onNavigate(Destination.QuickActions) }
                        )
                        SettingsRowDivider()
                        // 低频学期小参数：紧凑双胶囊，不占整页高度
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CompactSettingChip(
                                label = "学期总周数",
                                value = "共 $semesterTotalWeeks 周",
                                modifier = Modifier.weight(1f),
                                onClick = { showTotalWeeksDialog = true }
                            )
                            CompactSettingChip(
                                label = "每周起始日",
                                value = firstDayText,
                                modifier = Modifier.weight(1f),
                                onClick = { showFirstDayOfWeekDialog = true }
                            )
                        }
                    }
                }

                // 5. 分组四：更新与关于
                item {
                    SettingsSectionCard(title = "关于与更新") {
                        SettingsActionRow(
                            icon = vectorResource(Res.drawable.update_24px),
                            iconBg = Color(0xFFE8F1FF),
                            iconTint = Color(0xFF2F6FED),
                            title = "检查更新与更多",
                            subtitle = "版本更新、启动页、语言与开源信息",
                            badgeText = "v$appVersionName",
                            trailingIcon = vectorResource(Res.drawable.more_horiz_24px),
                            onClick = { onNavigate(Destination.MoreOptions) }
                        )
                    }
                }
            }

            if (showDatePickerModal) {
                DatePickerModal(
                    onDateSelected = { selectedDateMillis ->
                        viewModel.onSemesterStartDateSelected(selectedDateMillis)
                    },
                    onDismiss = { showDatePickerModal = false }
                )
            }

            if (showTotalWeeksDialog) {
                NumberPickerDialog(
                    title = stringResource(Res.string.dialog_title_select_total_weeks),
                    range = 1..30,
                    initialValue = semesterTotalWeeks,
                    onDismiss = { showTotalWeeksDialog = false },
                    onConfirm = { selectedWeeks ->
                        viewModel.onSemesterTotalWeeksSelected(selectedWeeks)
                        showTotalWeeksDialog = false
                    }
                )
            }

            if (showManualWeekDialog) {
                ManualWeekPickerDialog(
                    totalWeeks = semesterTotalWeeks,
                    currentWeek = displayCurrentWeek,
                    onDismiss = { showManualWeekDialog = false },
                    onConfirm = { weekNumber ->
                        viewModel.onCurrentWeekManuallySet(weekNumber)
                        showManualWeekDialog = false
                    }
                )
            }

            if (showFirstDayOfWeekDialog) {
                DayOfWeekPickerDialog(
                    initialDayOfWeekInt = firstDayOfWeekInt,
                    onDismiss = { showFirstDayOfWeekDialog = false },
                    onConfirm = { selectedDayInt ->
                        viewModel.onFirstDayOfWeekSelected(selectedDayInt)
                        showFirstDayOfWeekDialog = false
                    }
                )
            }
        }
    }
}

@Composable
private fun ImportScheduleHeroCard(onClick: () -> Unit) {
    val isDark = LocalIsDarkTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val gradient = if (isDark) {
        Brush.linearGradient(
            colors = listOf(Color(0xFF2855A8), Color(0xFF1A3873))
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                primary,
                Color(
                    red = (primary.red * 0.82f).coerceIn(0f, 1f),
                    green = (primary.green * 0.82f).coerceIn(0f, 1f),
                    blue = (primary.blue * 0.96f).coerceIn(0f, 1f),
                    alpha = 1f
                )
            )
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(gradient)
            .then(
                if (isDark) Modifier.border(1.dp, Color(0xFF477AE0).copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(Color.White.copy(alpha = 0.2f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = vectorResource(Res.drawable.download_24px),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "导入 / 更新课表",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "昌吉学院教务一键导入，或从本地备份恢复",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.88f)
                )
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = vectorResource(Res.drawable.arrow_forward_24px),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
            shadowElevation = 1.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    badgeText: String? = null,
    trailingIcon: ImageVector = vectorResource(Res.drawable.chevron_right_24px),
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val resolvedIconBg = if (isDark) iconTint.copy(alpha = 0.18f) else iconBg
    val resolvedIconTint = if (isDark) {
        Color(
            red = (iconTint.red + (1f - iconTint.red) * 0.36f).coerceIn(0f, 1f),
            green = (iconTint.green + (1f - iconTint.green) * 0.36f).coerceIn(0f, 1f),
            blue = (iconTint.blue + (1f - iconTint.blue) * 0.36f).coerceIn(0f, 1f),
            alpha = 1f
        )
    } else iconTint

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(resolvedIconBg, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = resolvedIconTint,
                modifier = Modifier.size(19.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (badgeText != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.primaryContainer,
                        RoundedCornerShape(999.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = badgeText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val resolvedIconBg = if (isDark) iconTint.copy(alpha = 0.18f) else iconBg
    val resolvedIconTint = if (isDark) {
        Color(
            red = (iconTint.red + (1f - iconTint.red) * 0.36f).coerceIn(0f, 1f),
            green = (iconTint.green + (1f - iconTint.green) * 0.36f).coerceIn(0f, 1f),
            blue = (iconTint.blue + (1f - iconTint.blue) * 0.36f).coerceIn(0f, 1f),
            alpha = 1f
        )
    } else iconTint

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(resolvedIconBg, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = resolvedIconTint,
                modifier = Modifier.size(19.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CompactSettingChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SettingsRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 60.dp, end = 14.dp),
        thickness = 0.75.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    )
}

/**
 * 手动周数选择器对话框
 */
@Composable
fun ManualWeekPickerDialog(
    totalWeeks: Int,
    currentWeek: Int?,
    onDismiss: () -> Unit,
    onConfirm: (Int?) -> Unit
) {
    val optionOnVacationText = stringResource(Res.string.title_vacation)

    val weekOptions = listOf(optionOnVacationText) + (1..totalWeeks).map {
        stringResource(Res.string.status_current_week_format, it)
    }

    val initialSelectedValue = when (currentWeek) {
        null -> optionOnVacationText
        else -> stringResource(Res.string.status_current_week_format, currentWeek)
    }

    var dialogSelectedValue by remember { mutableStateOf(initialSelectedValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.dialog_title_manual_set_week)) },
        text = {
            NativeNumberPicker(
                values = weekOptions,
                selectedValue = dialogSelectedValue,
                onValueChange = { newValue ->
                    dialogSelectedValue = newValue
                },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = {
                val weekNumber = if (dialogSelectedValue == optionOnVacationText) {
                    null
                } else {
                    dialogSelectedValue.filter { it.isDigit() }.toIntOrNull()
                }
                onConfirm(weekNumber)
            }) {
                Text(stringResource(Res.string.action_confirm))
            }
        },
        dismissButton = {
            Button(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        }
    )
}

/**
 * 每周起始日选择器对话框
 */
@Composable
fun DayOfWeekPickerDialog(
    initialDayOfWeekInt: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val dayOfWeekMondayText = stringResource(Res.string.day_of_week_monday)
    val dayOfWeekSundayText = stringResource(Res.string.day_of_week_sunday)

    val dayOptionsMap = mapOf(
        dayOfWeekMondayText to DayOfWeek.MONDAY.isoDayNumber,
        dayOfWeekSundayText to DayOfWeek.SUNDAY.isoDayNumber
    )
    val dayOptions = dayOptionsMap.keys.toList()

    val initialSelectedDayText = dayOptionsMap.entries.firstOrNull { it.value == initialDayOfWeekInt }?.key
        ?: dayOfWeekMondayText

    var dialogSelectedText by remember { mutableStateOf(initialSelectedDayText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.dialog_title_set_first_day_of_week)) },
        text = {
            NativeNumberPicker(
                values = dayOptions,
                selectedValue = dialogSelectedText,
                onValueChange = { newValue ->
                    dialogSelectedText = newValue
                },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = {
                val selectedDayInt = dayOptionsMap[dialogSelectedText] ?: DayOfWeek.MONDAY.isoDayNumber
                onConfirm(selectedDayInt)
            }) {
                Text(stringResource(Res.string.action_confirm))
            }
        },
        dismissButton = {
            Button(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        }
    )
}

/**
 * 数字选择器对话框
 */
@Composable
private fun NumberPickerDialog(
    title: String,
    range: IntRange,
    initialValue: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var dialogSelectedValue by remember { mutableIntStateOf(initialValue.coerceIn(range)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            NativeNumberPicker(
                values = range.toList(),
                selectedValue = initialValue.coerceIn(range),
                onValueChange = { newValue ->
                    dialogSelectedValue = newValue
                },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(dialogSelectedValue) }) {
                Text(stringResource(Res.string.action_confirm))
            }
        },
        dismissButton = {
            Button(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        }
    )
}
