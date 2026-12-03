package com.xingheyuzhuan.shiguangschedule.ui.settings.additional

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xingheyuzhuan.shiguangschedule.Destination
import com.xingheyuzhuan.shiguangschedule.tool.UpdateChecker
import com.xingheyuzhuan.shiguangschedule.tool.UpdateFlowResult
import com.xingheyuzhuan.shiguangschedule.tool.UpdateInstallPermissionEffect
import com.xingheyuzhuan.shiguangschedule.tool.UpdateInstallState
import com.xingheyuzhuan.shiguangschedule.tool.UpdatePlatform
import com.xingheyuzhuan.shiguangschedule.tool.UpdateStatus
import com.xingheyuzhuan.shiguangschedule.ui.settings.SettingsViewModel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.qualifier.named
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.a11y_back
import shiguangschedule.shared.generated.resources.account_circle_24px
import shiguangschedule.shared.generated.resources.app_name
import shiguangschedule.shared.generated.resources.arrow_back_24px
import shiguangschedule.shared.generated.resources.code_24px
import shiguangschedule.shared.generated.resources.home_24px
import shiguangschedule.shared.generated.resources.item_check_software_update
import shiguangschedule.shared.generated.resources.item_github_repo
import shiguangschedule.shared.generated.resources.item_language_settings
import shiguangschedule.shared.generated.resources.item_open_source_licenses
import shiguangschedule.shared.generated.resources.item_start_screen_settings
import shiguangschedule.shared.generated.resources.label_version_prefix
import shiguangschedule.shared.generated.resources.language_24px
import shiguangschedule.shared.generated.resources.list_alt_24px
import shiguangschedule.shared.generated.resources.palette_24px
import shiguangschedule.shared.generated.resources.theme_settings_title
import shiguangschedule.shared.generated.resources.title_more_options
import shiguangschedule.shared.generated.resources.update_24px

private const val GITHUB_REPO_URL = "https://github.com/XingHeYuZhuan/shiguangschedule"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreOptionsScreen(
    onNavigate: (Destination) -> Unit,
    onBack: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel(),
    updateChecker: UpdateChecker = koinInject()
) {
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val uriHandler = LocalUriHandler.current

    // 从 Koin 动态获取注入的版本号
    val appVersionName: String = koinInject(named("AppVersionName"))

    // 状态观察
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDeveloperModeEnabled = uiState.appSettings.developerModeEnabled

    // 更新逻辑相关状态
    var updateStatus by remember { mutableStateOf<UpdateStatus>(UpdateStatus.Idle) }
    var installState by remember { mutableStateOf<UpdateInstallState>(UpdateInstallState.Idle) }

    // 弹窗可见性控制
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showStartScreenDialog by remember { mutableStateOf(false) }

    // 逻辑：执行更新检查（本改造版只有一个自建更新源，不再弹渠道选择）
    val startUpdateCheck: () -> Unit = {
        installState = UpdateInstallState.Idle
        updateStatus = UpdateStatus.Checking
        showUpdateDialog = true
        coroutineScope.launch {
            updateStatus = updateChecker.checkUpdate(UpdatePlatform.CUSTOM, appVersionName)
        }
    }

    // 记录本轮更新地址与版本号，供「重试 / 立即安装」使用
    var pendingUrl by remember { mutableStateOf("") }
    var pendingVersion by remember { mutableStateOf("") }
    // 本流程是否正停在「等用户去授权安装」这一步。
    // 只有它为 true 时，回到 App 才会自动继续安装 —— 这是防止
    // 「每次回到 App 都弹安装器」的关键开关，成功 / 取消 / 关闭弹窗都会清掉。
    var waitingInstallPermission by remember { mutableStateOf(false) }

    // 统一的更新流程：下载 → （缺权限则引导授权）→ 安装
    // 包已下载过就不会重复下载；版本号用于区分缓存文件，避免装到旧包
    val startDownload: (String) -> Unit = { url ->
        pendingUrl = url
        pendingVersion = (updateStatus as? UpdateStatus.Found)?.versionName ?: pendingVersion
        val version = pendingVersion
        // 每轮流程重新开始，先把等待状态清掉，避免残留导致误装
        waitingInstallPermission = false
        installState = UpdateInstallState.Downloading(0)
        coroutineScope.launch {
            val result = updateChecker.runUpdateFlow(url, version) { percent ->
                installState = UpdateInstallState.Downloading(percent)
            }
            installState = when (result) {
                is UpdateFlowResult.InstallLaunched -> {
                    showUpdateDialog = false
                    updateStatus = UpdateStatus.Idle
                    UpdateInstallState.Idle
                }

                is UpdateFlowResult.NeedPermission -> {
                    // 包已下好，只差授权：进入等待状态，弹窗会显示「等待授权…」
                    waitingInstallPermission = true
                    UpdateInstallState.NeedInstallPermission
                }

                is UpdateFlowResult.DownloadFailed -> UpdateInstallState.Failed("下载未完成或校验失败，未完成的安装包已清理，请重试。")
                is UpdateFlowResult.InstallFailed -> UpdateInstallState.Failed("无法拉起安装程序，请重试。")
            }
        }
    }

    // 「立即安装」：此时包已下好，直接安装（不会重复下载）
    val startInstall: () -> Unit = {
        if (pendingUrl.isNotEmpty()) startDownload(pendingUrl)
    }

    // 缺权限时自动跳系统授权页，不需要用户再点一次「去授权」。
    // key 用 installState：同一轮只跳一次，重新点击「去授权」会重新进入该状态、可再次跳转。
    LaunchedEffect(installState) {
        if (installState is UpdateInstallState.NeedInstallPermission && waitingInstallPermission) {
            updateChecker.openInstallPermissionSettings()
        }
    }

    // 用户从系统授权页回到 App：已授权就自动拉起安装器；没授权只提示一次，不死循环跳授权页
    val resumeInstallIfGranted: suspend () -> Unit = {
        if (waitingInstallPermission && installState is UpdateInstallState.NeedInstallPermission) {
            if (updateChecker.canInstallPackages()) {
                // 先清掉等待状态，再去跑流程：真正的安装只发生在「本流程正在等待」时
                waitingInstallPermission = false
                val version = pendingVersion
                val result = updateChecker.runUpdateFlow(pendingUrl, version) { percent ->
                    installState = UpdateInstallState.Downloading(percent)
                }
                installState = when (result) {
                    is UpdateFlowResult.InstallLaunched -> {
                        showUpdateDialog = false
                        updateStatus = UpdateStatus.Idle
                        UpdateInstallState.Idle
                    }

                    is UpdateFlowResult.InstallFailed -> UpdateInstallState.Failed("无法拉起安装程序，请重试。")
                    is UpdateFlowResult.DownloadFailed -> UpdateInstallState.Failed("下载未完成或校验失败，未完成的安装包已清理，请重试。")
                    is UpdateFlowResult.NeedPermission -> UpdateInstallState.NeedInstallPermission
                }
            } else {
                // 空手回来：停下来给一次明确提示，把决定权交回用户
                waitingInstallPermission = false
                installState = UpdateInstallState.NeedInstallPermission
            }
        }
    }

    // 用生命周期感知的方式监听「回到前台」，用于用户从系统授权页返回后自动继续安装
    UpdateInstallPermissionEffect(onResumed = resumeInstallIfGranted) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(text = stringResource(Res.string.title_more_options)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = vectorResource(Res.drawable.arrow_back_24px),
                                contentDescription = stringResource(Res.string.a11y_back)
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(scrollState),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 应用信息头部
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    DynamicAppIconHeader(
                        isDeveloperModeEnabled = isDeveloperModeEnabled,
                        onTriggerDeveloperMode = { viewModel.onDeveloperModeChanged(true) }
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(Res.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp
                    )
                    Text(
                        text = stringResource(Res.string.label_version_prefix, appVersionName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 设置列表卡片
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {

                        // 开发者模式设置项
                        DeveloperModeSettingItem(
                            isDeveloperModeEnabled = isDeveloperModeEnabled,
                            onDeveloperModeChanged = { viewModel.onDeveloperModeChanged(it) }
                        )

                        // 检查更新
                        SettingListItem(
                            icon = vectorResource(Res.drawable.update_24px),
                            title = stringResource(Res.string.item_check_software_update),
                            onClick = { startUpdateCheck() }
                        )

                        // 教务账号自动填充
                        SettingListItem(
                            icon = vectorResource(Res.drawable.account_circle_24px),
                            title = "教务账号自动填充",
                            onClick = { onNavigate(Destination.CredentialSettings) }
                        )

                        // 语言切换 (导航至独立页面)
                        SettingListItem(
                            icon = vectorResource(Res.drawable.language_24px),
                            title = stringResource(Res.string.item_language_settings),
                            onClick = { onNavigate(Destination.LanguageSettings) }
                        )

                        // 主题设置
                        SettingListItem(
                            icon = vectorResource(Res.drawable.palette_24px),
                            title = stringResource(Res.string.theme_settings_title),
                            onClick = { onNavigate(Destination.ThemeSettings) }
                        )

                        // 启动页面设置
                        SettingListItem(
                            icon = vectorResource(Res.drawable.home_24px),
                            title = stringResource(Res.string.item_start_screen_settings),
                            onClick = { showStartScreenDialog = true },
                            trailingContent = {
                                Text(
                                    text = stringResource(uiState.appSettings.startScreen.labelRes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        )

                        // GitHub 仓库
                        SettingListItem(
                            icon = vectorResource(Res.drawable.code_24px),
                            title = stringResource(Res.string.item_github_repo),
                            onClick = { uriHandler.openUri(GITHUB_REPO_URL) }
                        )

                        // 开源许可证
                        SettingListItem(
                            icon = vectorResource(Res.drawable.list_alt_24px),
                            title = stringResource(Res.string.item_open_source_licenses),
                            onClick = { onNavigate(Destination.OpenSourceLicenses) },
                            showDivider = false
                        )

                        // 鸣谢内容
                        AcknowledgmentContent()
                    }
                }
                Spacer(modifier = Modifier.height(32.dp))
            }
        }

        // --- 弹窗逻辑 ---

        // 启动页切换弹窗
        StartScreenSelectionDialog(
            showDialog = showStartScreenDialog,
            currentSelected = uiState.appSettings.startScreen,
            onDismiss = { showStartScreenDialog = false },
            onConfirm = {
                viewModel.onStartScreenChanged(it)
                showStartScreenDialog = false
            }
        )

        // 检查更新结果弹窗
        UpdateResultDialog(
            showDialog = showUpdateDialog,
            updateStatus = updateStatus,
            installState = installState,
            waitingInstallPermission = waitingInstallPermission,
            onDismiss = {
                showUpdateDialog = false
                installState = UpdateInstallState.Idle
                // 关掉弹窗即视为放弃本轮更新，清掉等待标记，避免下次回到 App 时莫名弹安装器
                waitingInstallPermission = false
                if (updateStatus !is UpdateStatus.Found) updateStatus = UpdateStatus.Idle
            },
            onDownloadClick = { targetUrl ->
                // 应用内下载，不跳浏览器
                startDownload(targetUrl)
            },
            onInstallClick = { startInstall() },
            onOpenInstallPermission = {
                // 手动重试：重新进入等待状态，随后的 ON_RESUME 会再自动装一次
                waitingInstallPermission = true
                installState = UpdateInstallState.NeedInstallPermission
                updateChecker.openInstallPermissionSettings()
            },
            onRetryDownload = { targetUrl ->
                startDownload(targetUrl)
            }
        )
    }
}
