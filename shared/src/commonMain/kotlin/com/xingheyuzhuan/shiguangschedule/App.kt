package com.xingheyuzhuan.shiguangschedule

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.metadata
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.xingheyuzhuan.shiguangschedule.data.api.date.ApiDateImporter
import com.xingheyuzhuan.shiguangschedule.data.model.AppThemeMode
import com.xingheyuzhuan.shiguangschedule.data.model.StartScreen
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CredentialRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.SchoolHistoryRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.SchoolRepository
import com.xingheyuzhuan.shiguangschedule.tool.UpdateChecker
import com.xingheyuzhuan.shiguangschedule.tool.UpdateInstallState
import com.xingheyuzhuan.shiguangschedule.tool.UpdatePlatform
import com.xingheyuzhuan.shiguangschedule.tool.UpdateStatus
import com.xingheyuzhuan.shiguangschedule.tool.rememberUpdateInstallation
import com.xingheyuzhuan.shiguangschedule.ui.components.AdaptiveNavigationScaffold
import com.xingheyuzhuan.shiguangschedule.ui.components.ToastManager
import com.xingheyuzhuan.shiguangschedule.ui.components.ImportSemesterDateDialog
import com.xingheyuzhuan.shiguangschedule.ui.components.UpdateBanner
import com.xingheyuzhuan.shiguangschedule.ui.components.UpdateBannerState
import com.xingheyuzhuan.shiguangschedule.ui.gate.CredentialGateScreen
import com.xingheyuzhuan.shiguangschedule.ui.schedule.WeeklyScheduleScreen
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list.AdapterSelectionScreen
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list.SchoolSelectionListScreen
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web.WebViewScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.SettingsScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.SettingsViewModel
import com.xingheyuzhuan.shiguangschedule.ui.settings.additional.LanguageSettingScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.additional.MoreOptionsScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.additional.OpenSourceLicensesScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.backup.BackupScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.conversion.CourseTableConversionScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.credential.CredentialSettingsScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.course.AddEditCourseScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.coursemanagement.CourseInstanceListScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.coursemanagement.CourseNameListScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.coursetables.ManageCourseTablesScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.notification.NotificationSettingsScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.quickactions.QuickActionsScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.quickactions.delete.QuickDeleteScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.quickactions.tweaks.TweakScheduleScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.style.StyleSettingsScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.themesettings.ThemeSettingsScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.time.ComboScheduleEditScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.time.SingleScheduleEditScreen
import com.xingheyuzhuan.shiguangschedule.ui.settings.time.TimeScheduleManagementScreen
import com.xingheyuzhuan.shiguangschedule.ui.theme.ShiguangScheduleTheme
import com.xingheyuzhuan.shiguangschedule.ui.today.TodayScheduleScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.qualifier.named
import school_index.AdapterCategory

/**
 * 解析「自动跳去教务系统导入」的目标页面。
 *
 * 取上次选过的学校 → 读它的适配器 → 拼出 WebView 目的地。
 * 学校还没选过时返回 null（此时只能让用户自己走一遍选择学校流程）。
 */
private suspend fun resolveAutoImportDest(
    schoolRepository: SchoolRepository,
    schoolHistoryRepository: SchoolHistoryRepository
): Destination? {
    return try {
        val history = schoolHistoryRepository.historyFlow.first()
        var school = history.bachelor.takeIf { !it.isEmpty }
            ?: history.postgraduate.takeIf { !it.isEmpty }
            ?: history.general.takeIf { !it.isEmpty }

        // 首次安装时还没有任何学校选择记录。
        // 因为本包只内置了本校适配，这里直接兜底用列表里的第一所学校，
        // 否则「填完账号密码」之后会因为拿不到学校而卡住、不跳转。
        var resourceFolder = school?.resourceFolder.orEmpty()
        var schoolId = school?.id.orEmpty()

        if (schoolId.isEmpty()) {
            val first = schoolRepository.getSchools().firstOrNull() ?: return null
            schoolId = first.id
            resourceFolder = first.resource_folder
        }

        val adapter = schoolRepository.getAdaptersForSchool(schoolId).firstOrNull()
            ?: return null

        val jsFileName = adapter.asset_js_path
        val assetJsPath = if (!jsFileName.isNullOrBlank()) {
            "$resourceFolder/$jsFileName"
        } else {
            "$resourceFolder/${adapter.adapter_id}.js"
        }

        Destination.WebView(
            initialUrl = (adapter.import_url ?: "").ifBlank { "about:blank" },
            assetJsPath = assetJsPath,
            autoImport = true
        )
    } catch (e: Exception) {
        null
    }
}

@Composable
fun App() {
    val viewModel: SettingsViewModel = koinViewModel()
    val state by viewModel.uiState.collectAsState()
    val updateChecker: UpdateChecker = koinInject()
    val installation = rememberUpdateInstallation(updateChecker)
    val checkForUpdates = remember { installation.pending == null }

    // 首次引导：当「当前课表里一节课都没有」时，提示去教务系统导入。
    //  - 没保存过账号密码 → 先显示账号密码页，填完自动跳教务
    //  - 已保存过账号密码 → 直接跳教务，自动填充 + 自动登录 + 自动导入
    // 导入成功后课表就有课了，之后打开不会再提示。
    val credentialRepository: CredentialRepository = koinInject()
    val schoolRepository: SchoolRepository = koinInject()
    val schoolHistoryRepository: SchoolHistoryRepository = koinInject()

    val hasSavedCredential by credentialRepository.enabledFlow.collectAsState(initial = null)
    var showGate by rememberSaveable { mutableStateOf(false) }
    // 恢复已进入的导航，避免授权返回时重新进入启动引导。
    var startResolved by rememberSaveable { mutableStateOf(false) }
    var gateChecked by remember { mutableStateOf(startResolved) }
    // 启动引导判定出的「自动打开教务导入」目的地；作为 AppNavigation 的初始页面
    var autoOpenDest by remember { mutableStateOf<Destination?>(null) }
    val scope = rememberCoroutineScope()

    if (state.isReady) {
        ShiguangScheduleTheme(settings = state.appSettings) {
            ImportSemesterDateDialog()
            // 只判断一次，避免后续状态变化把用户弹回引导页
            LaunchedEffect(state.isReady, hasSavedCredential) {
                if (!gateChecked && hasSavedCredential != null) {
                    if (!state.hasAnyCourses) {
                        if (hasSavedCredential == true) {
                            // 已存过账号密码：直接去教务系统自动导入
                            autoOpenDest = resolveAutoImportDest(
                                schoolRepository,
                                schoolHistoryRepository
                            )
                            showGate = autoOpenDest == null
                        } else {
                            showGate = true
                        }
                    }
                    gateChecked = true
                    startResolved = true
                }
            }

            if (showGate) {
                CredentialGateScreen(
                    onProceed = {
                        showGate = false
                        gateChecked = true
                        startResolved = false
                        // 账号密码已保存，接着自动打开教务系统导入
                        scope.launch {
                            autoOpenDest = resolveAutoImportDest(
                                schoolRepository,
                                schoolHistoryRepository
                            )
                            startResolved = true
                        }
                    },
                    onSkip = {
                        showGate = false
                        gateChecked = true
                        startResolved = true
                    }
                )
                return@ShiguangScheduleTheme
            }

            // 引导判定还没结束（比如刚点完「跳过」），先不渲染导航，避免初始页面闪烁
            if (!startResolved) {
                Surface(modifier = Modifier.fillMaxSize()) {}
                return@ShiguangScheduleTheme
            }

            // 起始页面：首次引导判定要求去教务导入时优先；否则按用户设置的启动页
            val startDest = remember(state.appSettings.startScreen, autoOpenDest) {
                autoOpenDest ?: when (state.appSettings.startScreen) {
                    StartScreen.COURSE_SCHEDULE -> Destination.CourseSchedule
                    StartScreen.TODAY_SCHEDULE -> Destination.TodaySchedule
                }
            }

            // 启动时自动检查更新；
            // 有新版时用顶部横幅提示（不弹窗），不影响看课表。
            val appVersionName: String = koinInject(named("AppVersionName"))
            var bannerState by remember { mutableStateOf<UpdateBannerState>(UpdateBannerState.Hidden) }

            LaunchedEffect(Unit) {
                if (!checkForUpdates) return@LaunchedEffect
                val result = updateChecker.checkUpdate(UpdatePlatform.CUSTOM, appVersionName)
                if (result is UpdateStatus.Found) {
                    bannerState = UpdateBannerState.Available(
                        versionName = result.versionName,
                        changelog = result.changelog,
                        downloadUrl = result.targetUrl,
                        isDirectDownload = result.isDirectDownload
                    )
                }
            }

            // 节假日信息每 30 天更新一次，首次获取时提示结果。
            val holidayRepository: AppSettingsRepository = koinInject()
            LaunchedEffect(Unit) {
                try {
                    if (!ApiDateImporter.shouldAutoUpdate(holidayRepository)) return@LaunchedEffect
                    val existing = holidayRepository.getAppSettingsOnce().skippedDates
                    val updated = ApiDateImporter.importAndSaveSkippedDates(holidayRepository)
                    if (existing.isEmpty()) {
                        ToastManager.show(
                            if (updated) "节假日信息已获取"
                            else "节假日获取失败：${ApiDateImporter.lastError ?: "未知原因"}"
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ToastManager.show("节假日获取异常：${e.message ?: "未知"}")
                }
            }

            fun dismissUpdate() {
                installation.dismiss()
                bannerState = UpdateBannerState.Hidden
            }

            val visibleBanner = installation.pending?.let { request ->
                when (val installState = installation.state) {
                    UpdateInstallState.Idle -> UpdateBannerState.Hidden
                    is UpdateInstallState.Downloading -> UpdateBannerState.Downloading(request.versionTag, installState.percent)
                    UpdateInstallState.ReadyToInstall -> UpdateBannerState.ReadyToInstall(request.versionTag)
                    UpdateInstallState.NeedInstallPermission -> UpdateBannerState.NeedPermission(
                        request.versionTag,
                        waiting = installation.waitingForPermission
                    )
                    is UpdateInstallState.Failed -> UpdateBannerState.Failed(installState.message, request.versionTag, request.downloadUrl)
                }
            } ?: bannerState

            Column(modifier = Modifier.fillMaxSize()) {
                UpdateBanner(
                    state = visibleBanner,
                    onDownload = {
                        when (visibleBanner) {
                            is UpdateBannerState.Available -> {
                                if (visibleBanner.isDirectDownload) {
                                    if (installation.start(visibleBanner.versionName, visibleBanner.downloadUrl)) {
                                        bannerState = UpdateBannerState.Hidden
                                    }
                                } else {
                                    dismissUpdate()
                                    updateChecker.launchUpdate(visibleBanner.downloadUrl)
                                }
                            }
                            is UpdateBannerState.Failed -> installation.retry()
                            else -> Unit
                        }
                    },
                    onOpenPermission = installation::requestPermission,
                    onDismiss = ::dismissUpdate
                )

                AppNavigation(startDestination = startDest)
            }

            // 当系统处于深色模式且应用默认跟随系统时，首次友好询问是否切换为浅色主题
            val isSystemDark = isSystemInDarkTheme()
            val shouldSuggestLightMode = isSystemDark &&
                state.appSettings.themeMode == AppThemeMode.FOLLOW_SYSTEM &&
                !state.appSettings.darkModeLightPromptDismissed
            if (shouldSuggestLightMode) {
                AlertDialog(
                    onDismissRequest = {
                        viewModel.onDarkModeLightPromptAction(switchToLight = false)
                    },
                    title = { Text("浅色主题效果更佳") },
                    text = {
                        Text("检测到你的手机当前为深色模式。本应用在浅色主题下的配色与层次更清透舒适，是否切换为默认浅色模式？（随时可在「设置 → 主题模式」中改回）")
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                viewModel.onDarkModeLightPromptAction(switchToLight = true)
                            }
                        ) {
                            Text("切换为浅色")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                viewModel.onDarkModeLightPromptAction(switchToLight = false)
                            }
                        ) {
                            Text("继续使用深色")
                        }
                    }
                )
            }
        }
    } else {
        Surface(modifier = Modifier.fillMaxSize()) {}
    }
}

@Composable
fun AppNavigation(startDestination: Destination) {
    val backStack = rememberNavBackStack(
        configuration = navSavedStateConfig,
        startDestination
    )

    val currentDestination = backStack.lastOrNull() as? Destination ?: startDestination

    var navHideFraction by remember { mutableFloatStateOf(0f) }

    val onNavigate: (Destination) -> Unit = remember(backStack) {
        { dest ->
            if (dest.isMainScreen) {
                if (backStack.lastOrNull() != dest) {
                    backStack.clear()
                    backStack.add(dest)
                }
            } else {
                if (backStack.lastOrNull() != dest) {
                    backStack.add(dest)
                }
            }
        }
    }

    val onBack: () -> Unit = remember(backStack) {
        {
            if (backStack.size > 1) {
                backStack.removeAt(backStack.lastIndex)
            }
        }
    }

    /**
     * 压栈式跳转（返回键能退回上一页）。
     *
     * 主页面之间的跳转（onNavigate）会清空回退栈，那是给底栏切换用的；
     * 但「课表页 → 今日课表」这种由页面内按钮触发的跳转必须能返回，
     * 否则用户进去就出不来了。
     */
    val onNavigatePushed: (Destination) -> Unit = remember(backStack) {
        { dest ->
            if (backStack.lastOrNull() != dest) {
                backStack.add(dest)
            }
        }
    }

    val animSpec = tween<IntOffset>(300)

    AdaptiveNavigationScaffold(
        currentDestination = currentDestination,
        onTabSelected = onNavigate,
        showNavigation = currentDestination.isMainScreen,
        navHideFractionProvider = { navHideFraction }
    ) { _ ->
        NavDisplay(
            backStack = backStack,
            onBack = onBack,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                slideInHorizontally(initialOffsetX = { it }, animationSpec = animSpec) togetherWith
                        slideOutHorizontally(targetOffsetX = { -it / 3 }, animationSpec = animSpec) + fadeOut()
            },
            popTransitionSpec = {
                slideInHorizontally(initialOffsetX = { -it / 3 }, animationSpec = animSpec) + fadeIn() togetherWith
                        slideOutHorizontally(targetOffsetX = { it }, animationSpec = animSpec)
            },
            predictivePopTransitionSpec = {
                slideInHorizontally(initialOffsetX = { -it / 3 }, animationSpec = animSpec) + fadeIn() togetherWith
                        slideOutHorizontally(targetOffsetX = { it }, animationSpec = animSpec)
            },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator()
            )
        ) { key ->
            val destination = key as Destination

            NavEntry(
                key = key,
                metadata = metadata {
                    put(ShiguangNavMetadata.IsMainScreenKey, destination.isMainScreen)
                }
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ScreenContent(
                        targetDest = destination,
                        onNavigate = onNavigate,
                        onNavigatePushed = onNavigatePushed,
                        onBack = onBack,
                        onNavHideFractionChanged = { navHideFraction = it }
                    )
                }
            }
        }
    }
}

@Composable
fun ScreenContent(
    targetDest: Destination,
    onNavigate: (Destination) -> Unit,
    onNavigatePushed: (Destination) -> Unit,
    onBack: () -> Unit,
    onNavHideFractionChanged: (Float) -> Unit
) {
    when (targetDest) {
        Destination.CourseSchedule -> WeeklyScheduleScreen(
            onNavigate = onNavigate,
            onNavigatePushed = onNavigatePushed,
            onBack = onBack,
            onNavHideFractionChanged = onNavHideFractionChanged
        )
        Destination.Settings -> SettingsScreen(onNavigate, onBack)
        Destination.TodaySchedule -> TodayScheduleScreen(onNavigate, onBack)
        Destination.ManageCourseTables -> ManageCourseTablesScreen(onBack)
        Destination.SchoolSelectionListScreen -> SchoolSelectionListScreen(onNavigate, onBack)
        Destination.CourseTableConversion -> CourseTableConversionScreen(onNavigate, onBack)
        Destination.NotificationSettings -> NotificationSettingsScreen(onBack)
        Destination.MoreOptions -> MoreOptionsScreen(onNavigate, onBack)
        Destination.OpenSourceLicenses -> OpenSourceLicensesScreen(onBack)
        Destination.QuickActions -> QuickActionsScreen(onNavigate, onBack)
        Destination.TweakSchedule -> TweakScheduleScreen(onBack)
        Destination.CourseManagementList -> CourseNameListScreen(onNavigate, onBack)
        Destination.StyleSettings -> StyleSettingsScreen(onBack)
        Destination.QuickDelete -> QuickDeleteScreen(onBack)
        Destination.ThemeSettings -> ThemeSettingsScreen(onBack)
        Destination.BackupAndRestore -> BackupScreen(onBack)
        Destination.LanguageSettings -> LanguageSettingScreen(onBack)
        Destination.CredentialSettings -> CredentialSettingsScreen(onBack)

        Destination.TimeScheduleManagement -> TimeScheduleManagementScreen(
            onBack = onBack,
            onEditSingleSchedule = { tableId, isPublic, copyFromId ->
                onNavigate(Destination.SingleScheduleEdit(tableId, isPublic, copyFromId))
            },
            onEditComboSchedule = { comboId, copyFromId ->
                onNavigate(Destination.ComboScheduleEdit(comboId, copyFromId))
            }
        )

        // 单一/公共作息编辑页面路由
        is Destination.SingleScheduleEdit -> SingleScheduleEditScreen(
            tableId = targetDest.tableId,
            isPublic = targetDest.isPublic,
            copyFromId = targetDest.copyFromId,
            onBack = onBack
        )

        // 组合作息编辑页面路由
        is Destination.ComboScheduleEdit -> ComboScheduleEditScreen(
            comboId = targetDest.comboId,
            copyFromId = targetDest.copyFromId,
            onBack = onBack
        )

        is Destination.AdapterSelection -> AdapterSelectionScreen(
            onNavigate, onBack, targetDest.schoolId, targetDest.schoolName, targetDest.categoryNumber, targetDest.resourceFolder
        )
        is Destination.WebView -> WebViewScreen(
            onNavigate, onBack, targetDest.initialUrl, targetDest.assetJsPath,
            autoImport = targetDest.autoImport
        )
        is Destination.AddEditCourse -> AddEditCourseScreen(
            onBack, targetDest.courseId
        )
        is Destination.CourseManagementDetail -> CourseInstanceListScreen(
            targetDest.courseName, onBack, onNavigate
        )
    }
}
