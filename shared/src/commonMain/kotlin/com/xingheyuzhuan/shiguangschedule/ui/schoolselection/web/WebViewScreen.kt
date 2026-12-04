package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.Destination
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseConversionRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.ImportSemesterSetup
import com.xingheyuzhuan.shiguangschedule.ui.components.CourseTablePickerDialog
import com.xingheyuzhuan.shiguangschedule.ui.components.ToastManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.a11y_back
import shiguangschedule.shared.generated.resources.a11y_cancel_editing
import shiguangschedule.shared.generated.resources.a11y_devtools
import shiguangschedule.shared.generated.resources.a11y_enter_url
import shiguangschedule.shared.generated.resources.a11y_load
import shiguangschedule.shared.generated.resources.a11y_more_options
import shiguangschedule.shared.generated.resources.a11y_refresh
import shiguangschedule.shared.generated.resources.action_execute_import
import shiguangschedule.shared.generated.resources.action_refresh
import shiguangschedule.shared.generated.resources.action_switch_to_desktop_mode
import shiguangschedule.shared.generated.resources.action_switch_to_phone_mode
import shiguangschedule.shared.generated.resources.arrow_back_24px
import shiguangschedule.shared.generated.resources.arrow_forward_24px
import shiguangschedule.shared.generated.resources.build_24px
import shiguangschedule.shared.generated.resources.desktop_windows_24px
import shiguangschedule.shared.generated.resources.dialog_title_select_table_for_import
import shiguangschedule.shared.generated.resources.item_devtools_debug
import shiguangschedule.shared.generated.resources.link_24px
import shiguangschedule.shared.generated.resources.more_vert_24px
import shiguangschedule.shared.generated.resources.phone_android_24px
import shiguangschedule.shared.generated.resources.placeholder_enter_url_full
import shiguangschedule.shared.generated.resources.refresh_24px
import shiguangschedule.shared.generated.resources.status_disabled
import shiguangschedule.shared.generated.resources.status_enabled
import shiguangschedule.shared.generated.resources.text_import_guide
import shiguangschedule.shared.generated.resources.title_enter_url
import shiguangschedule.shared.generated.resources.title_loading
import shiguangschedule.shared.generated.resources.toast_auto_import_guide
import shiguangschedule.shared.generated.resources.toast_devtools_enabled_format
import shiguangschedule.shared.generated.resources.toast_executing_import_script
import shiguangschedule.shared.generated.resources.toast_import_bridge_unavailable
import shiguangschedule.shared.generated.resources.toast_import_page_loading
import shiguangschedule.shared.generated.resources.toast_import_page_untrusted
import shiguangschedule.shared.generated.resources.toast_import_script_execution_failed
import shiguangschedule.shared.generated.resources.toast_import_script_not_found
import shiguangschedule.shared.generated.resources.toast_import_script_timed_out
import shiguangschedule.shared.generated.resources.toast_load_import_script_failed
import shiguangschedule.shared.generated.resources.toast_no_script_manual_import
import shiguangschedule.shared.generated.resources.toast_switched_to_desktop
import shiguangschedule.shared.generated.resources.toast_switched_to_phone

internal class ManualImportPicker(private val invalidateImport: () -> Unit) {
    var isOpen by mutableStateOf(false)
        private set
    var wasRequested by mutableStateOf(false)
        private set

    fun open() {
        wasRequested = true
        invalidateImport()
        isOpen = true
    }

    // The picker calls this after confirmation as well as on cancellation.
    fun close() {
        isOpen = false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebViewScreen(
    onNavigate: (Destination) -> Unit,
    onBack: () -> Unit,
    initialUrl: String?,
    assetJsPath: String?,
    /** 首次引导：登录成功后自动执行导入，不用用户再点一次 */
    autoImport: Boolean = false,
    /** 账号或密码输错时，一键返回重新输入教务凭据 */
    onReenterCredentials: (() -> Unit)? = null,
    viewModel: WebViewModel = koinViewModel()
) {
    val keyboardController = LocalSoftwareKeyboardController.current

    val isDeveloperModeEnabled by viewModel.isDeveloperModeEnabled.collectAsState()
    val startedEmpty = remember { initialUrl.isNullOrBlank() || initialUrl == "about:blank" }
    val showAddressBarToggleButton = startedEmpty || isDeveloperModeEnabled

    val titleEnterUrl = stringResource(Res.string.title_enter_url)
    val titleLoading = stringResource(Res.string.title_loading)
    val toastSwitchedToDesktop = stringResource(Res.string.toast_switched_to_desktop)
    val toastSwitchedToPhone = stringResource(Res.string.toast_switched_to_phone)
    val toastNoManualImport = stringResource(Res.string.toast_no_script_manual_import)
    val toastExecutingImport = stringResource(Res.string.toast_executing_import_script)
    val toastImportBridgeUnavailable = stringResource(Res.string.toast_import_bridge_unavailable)
    val toastImportPageLoading = stringResource(Res.string.toast_import_page_loading)
    val toastImportPageUntrustedFmt = stringResource(Res.string.toast_import_page_untrusted, "%s")
    val toastImportScriptFailed = stringResource(Res.string.toast_import_script_execution_failed)
    val toastImportScriptTimedOut = stringResource(Res.string.toast_import_script_timed_out)
    // 自动进入首页后，引导用户自己点菜单
    val toastAutoImportGuide = stringResource(Res.string.toast_auto_import_guide)
    val toastImportNotFoundFmt = stringResource(Res.string.toast_import_script_not_found, "%s")
    val toastLoadImportFailedFmt = stringResource(Res.string.toast_load_import_script_failed, "%s")
    val statusEnabled = stringResource(Res.string.status_enabled)
    val statusDisabled = stringResource(Res.string.status_disabled)
    val toastDevToolsEnabled = stringResource(Res.string.toast_devtools_enabled_format, statusEnabled)
    val toastDevToolsDisabled = stringResource(Res.string.toast_devtools_enabled_format, statusDisabled)

    var currentUrl by remember { mutableStateOf(initialUrl ?: "about:blank") }
    var inputUrl by remember { mutableStateOf(if (startedEmpty) "" else (initialUrl ?: "")) }
    var loadingProgress by remember { mutableFloatStateOf(0f) }
    var pageTitle by remember { mutableStateOf(if (startedEmpty) titleEnterUrl else titleLoading) }

    var expanded by remember { mutableStateOf(false) }
    var isDesktopMode by remember { mutableStateOf(false) }
    var isEditingUrl by remember { mutableStateOf(startedEmpty) }
    var isDevToolsEnabled by remember { mutableStateOf(false) }
    var importEvaluationJob by remember { mutableStateOf<Job?>(null) }

    val webViewController = rememberWebViewController()
    val schoolPolicy = remember(initialUrl) { SchoolWebPolicy.fromInitialUrl(initialUrl) }

    val coroutineScope = rememberCoroutineScope()
    val courseConversionRepository: CourseConversionRepository = koinInject()
    val importSemesterSetup: ImportSemesterSetup = koinInject()
    val uiEventChannel = remember { Channel<WebUiEvent>(Channel.UNLIMITED) }
    val uiEventsFlow = remember(uiEventChannel) { uiEventChannel.receiveAsFlow() }

    val bridgeHandler = remember(coroutineScope, courseConversionRepository, webViewController, schoolPolicy) {
        WebBridgeHandler(
            coroutineScope = coroutineScope,
            uiEventChannel = uiEventChannel,
            policy = schoolPolicy,
            importCourseTable = { tableId, model -> courseConversionRepository.importCourseTableFromJson(tableId, model) },
            importMetadata = courseConversionRepository::importCourseTableMetadata,
            requestSemesterSetup = importSemesterSetup::request,
            onTaskCompleted = { onNavigate(Destination.CourseSchedule) },
            evaluateJs = { origin, script, callback ->
                webViewController.evaluateJavascriptForOrigin(origin.value, script, callback)
            }
        )
    }
    val manualImportPicker = remember(bridgeHandler) { ManualImportPicker { bridgeHandler.invalidateImport() } }

    fun executeImport(tableId: String, jsCode: String) {
        val url = webViewController.currentDocumentUrl
        if (url.isBlank()) {
            ToastManager.show(toastImportPageLoading)
            return
        }
        val origin = schoolPolicy?.allowedOrigin(url)
        if (origin == null) {
            val hostAndPort = SchoolWebOrigin.parse(url)?.let { "${it.host}:${it.port}" } ?: "—"
            ToastManager.show(toastImportPageUntrustedFmt.replace("%s", hostAndPort))
            return
        }
        if (!webViewController.hasSecureImportBridge) {
            ToastManager.show("当前系统 WebView 不支持安全导入，请更新系统 WebView。")
            return
        }
        val token = bridgeHandler.beginImport(tableId, url) ?: return
        importEvaluationJob?.cancel()
        ToastManager.show(toastExecutingImport)
        importEvaluationJob = coroutineScope.launch {
            val script = buildImportScript(token, tableId, origin, jsCode)
            val result = try {
                withTimeoutOrNull(5_000) {
                    suspendCancellableCoroutine<String> { continuation ->
                        webViewController.evaluateJavascriptForOrigin(origin.value, script) { value ->
                            continuation.resume(value ?: "null")
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                "null"
            }
            if (result == "true") return@launch

            bridgeHandler.invalidateImport(token)
            val message = when {
                result == "\"page-changed\"" || schoolPolicy.allowedOrigin(webViewController.currentDocumentUrl) != origin -> toastImportPageLoading
                result == "\"bridge-unavailable\"" -> toastImportBridgeUnavailable
                result == null -> toastImportScriptTimedOut
                else -> toastImportScriptFailed
            }
            ToastManager.show(message)
        }
    }

    // 教务登录表单自动填充：
    // 教务系统的登录页经常是 AJAX 之后才渲染出密码框，没有可靠的单次「加载完成」时机，
    // 所以用轮询注入 —— 注入脚本自身带防重复标记（__laodaAutoFillDone），
    // 同一页面只会真正填充一次，重复调用是安全的。
    LaunchedEffect(schoolPolicy) {
        val policy = schoolPolicy ?: return@LaunchedEffect
        repeat(20) {
            delay(1500)
            val pageUrl = webViewController.currentDocumentUrl
            val origin = policy.allowedOrigin(pageUrl) ?: return@repeat
            val script = viewModel.buildAutoFillScript(policy, pageUrl) ?: return@LaunchedEffect
            webViewController.evaluateJavascriptForOrigin(origin.value, script)
        }
    }

    // 首次引导的自动操作，只做两件确定可靠的事：
    //   1) 登录成功后自动把页面带回教务首页（省一次点击）
    //   2) 用户自己走到「学期理论课表」后，自动执行导入
    //
    // 中间的「培养管理 → 我的课表 → 学期理论课表」交由用户点击：
    // 强智各校菜单层级/框架/文字差异太大，自动连点既不可靠又有误点风险。
    LaunchedEffect(autoImport, assetJsPath, schoolPolicy, manualImportPicker.wasRequested) {
        if (!autoImport || manualImportPicker.wasRequested || assetJsPath == null || schoolPolicy == null) return@LaunchedEffect

        val jsFilePath = viewModel.filesDir / "repo" / "schools" / "resources" / assetJsPath
        if (!viewModel.fileSystem.exists(jsFilePath)) return@LaunchedEffect

        var sawLoginPage = false
        var guideShown = false
        val resetOrigins = mutableSetOf<SchoolWebOrigin>()

        // 轮询间隔 600ms：比原来 2s 更跟得上页面加载，页面一出来就能注入脚本。
        for (attempt in 0 until 500) {
            delay(600)
            val pageUrl = webViewController.currentDocumentUrl
            val origin = schoolPolicy.allowedOrigin(pageUrl) ?: continue
            if (resetOrigins.add(origin)) {
                webViewController.evaluateJavascriptForOrigin(origin.value, AutoPilotScript.buildReset())
            }
            val probe = try {
                withTimeoutOrNull(2500) {
                    suspendCancellableCoroutine<String?> { cont ->
                        webViewController.evaluateJavascriptForOrigin(
                            origin.value,
                            "(function(){try{" +
                                "var hasTable=!!document.querySelector('#kbtable,#kbdiv,.kbtable,.kbcontent');" +
                                "var pw=document.querySelector('input[type=password]');" +
                                "return (hasTable?'T':'-') + (pw?'P':'-');" +
                                "}catch(e){return '--';}})()"
                        ) { result -> cont.resume(result) }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                null
            }
            if (pageUrl != webViewController.currentDocumentUrl) continue

            val hasTable = probe?.contains("T") == true
            val onLogin = probe?.contains("P") == true
            if (onLogin) sawLoginPage = true

            // 用户自己走到了课表页 → 自动执行导入（只做一次），不再弹提示
            if (hasTable) {
                val tableId = viewModel.getCurrentCourseTableId()
                if (pageUrl != webViewController.currentDocumentUrl) continue
                if (tableId != null) {
                    try {
                        executeImport(tableId, viewModel.fileSystem.read(jsFilePath) { readUtf8() })
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        ToastManager.show(toastLoadImportFailedFmt.replace("%s", e.message ?: ""))
                    }
                }
                break
            }

            // 登录成功后：注入「回首页」脚本（脚本自身保证只点一次、自己判断时机）
            if (sawLoginPage && !onLogin && !guideShown) {
                webViewController.evaluateJavascriptForOrigin(origin.value, AutoPilotScript.build())
                // 脚本点击首页后，只提示一次。
                val clicked = try {
                    withTimeoutOrNull(2000) {
                        suspendCancellableCoroutine<String?> { cont ->
                            webViewController.evaluateJavascriptForOrigin(
                                origin.value,
                                AutoPilotScript.buildQueryClicked()
                            ) { result -> cont.resume(result) }
                        }
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    null
                }
                if (clicked != null && clicked.contains("1")) {
                    guideShown = true
                    ToastManager.show(toastAutoImportGuide)
                }
            }
        }
    }

    val handleBackAction: () -> Unit = {
        if (isEditingUrl) {
            isEditingUrl = false
            val rawUrl = webViewController.currentUrl
            inputUrl = if (rawUrl.isBlank() || rawUrl == "about:blank") "" else rawUrl
            keyboardController?.hide()
        } else {
            if (webViewController.canGoBack()) {
                webViewController.goBack()
            } else {
                bridgeHandler.invalidateImport()
                onBack()
            }
        }
    }

    PlatformBackHandler(enabled = true, onBack = handleBackAction)

    val onSearch: (String) -> Unit = { query ->
        val trimmed = query.trim()
        if (trimmed.isNotBlank()) {
            val formattedUrl = if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
                "https://$trimmed"
            } else {
                trimmed
            }
            keyboardController?.hide()
            bridgeHandler.invalidateImport()
            currentUrl = formattedUrl
            isEditingUrl = false
            pageTitle = titleLoading
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = handleBackAction) {
                        Icon(
                            vectorResource(Res.drawable.arrow_back_24px),
                            contentDescription = stringResource(
                                if (isEditingUrl) Res.string.a11y_cancel_editing else Res.string.a11y_back
                            )
                        )
                    }
                },
                title = {
                    if (isEditingUrl) {
                        OutlinedTextField(
                            value = inputUrl,
                            onValueChange = { inputUrl = it },
                            placeholder = { Text(stringResource(Res.string.placeholder_enter_url_full)) },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    onSearch(inputUrl)
                                }
                            ),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                errorBorderColor = Color.Transparent,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                            textStyle = MaterialTheme.typography.bodyLarge,
                        )
                    } else {
                        Text(
                            text = pageTitle,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isEditingUrl) {
                            IconButton(
                                onClick = { onSearch(inputUrl) },
                                enabled = inputUrl.trim().isNotBlank() && inputUrl.trim() != "https://"
                            ) {
                                Icon(vectorResource(Res.drawable.arrow_forward_24px), contentDescription = stringResource(Res.string.a11y_load))
                            }
                        } else {
                            if (onReenterCredentials != null) {
                                Surface(
                                    onClick = {
                                        bridgeHandler.invalidateImport()
                                        onReenterCredentials()
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(end = 2.dp)
                                ) {
                                    Text(
                                        text = "重填账号",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            if (showAddressBarToggleButton) {
                                IconButton(onClick = {
                                    isEditingUrl = true
                                    val rawUrl = webViewController.currentUrl
                                    inputUrl = if (rawUrl.isBlank() || rawUrl == "about:blank") "" else rawUrl
                                    keyboardController?.show()
                                }) {
                                    Icon(vectorResource(Res.drawable.link_24px), contentDescription = stringResource(Res.string.a11y_enter_url))
                                }
                            }
                        }

                        IconButton(onClick = { expanded = true }) {
                            Icon(vectorResource(Res.drawable.more_vert_24px), contentDescription = stringResource(Res.string.a11y_more_options))
                        }

                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.action_refresh)) },
                                onClick = {
                                    webViewController.reload()
                                    expanded = false
                                },
                                leadingIcon = { Icon(vectorResource(Res.drawable.refresh_24px), contentDescription = stringResource(Res.string.a11y_refresh)) }
                            )

                            if (!isDesktopPlatform) {
                                val switchTextId = if (isDesktopMode) Res.string.action_switch_to_phone_mode else Res.string.action_switch_to_desktop_mode
                                val switchIcon = if (isDesktopMode) vectorResource(Res.drawable.phone_android_24px) else vectorResource(Res.drawable.desktop_windows_24px)

                                DropdownMenuItem(
                                    text = { Text(stringResource(switchTextId)) },
                                    onClick = {
                                        val realUrl = webViewController.currentUrl
                                        if (realUrl.isNotBlank() && realUrl != "about:blank") {
                                            currentUrl = realUrl
                                        }
                                        isDesktopMode = !isDesktopMode
                                        val tText = if (isDesktopMode) toastSwitchedToDesktop else toastSwitchedToPhone
                                        ToastManager.show(tText)
                                        expanded = false
                                    },
                                    leadingIcon = {
                                        Icon(
                                            switchIcon,
                                            contentDescription = stringResource(switchTextId)
                                        )
                                    }
                                )
                            }

                            if (isDeveloperModeEnabled) {
                                DropdownMenuItem(
                                    onClick = {
                                        isDevToolsEnabled = !isDevToolsEnabled
                                        webViewController.setDevToolsEnabled(isDevToolsEnabled)

                                        val tText = if (isDevToolsEnabled) toastDevToolsEnabled else toastDevToolsDisabled
                                        ToastManager.show(tText)
                                    },
                                    leadingIcon = { Icon(vectorResource(Res.drawable.build_24px), contentDescription = stringResource(Res.string.a11y_devtools)) },
                                    text = { Text(stringResource(Res.string.item_devtools_debug)) },
                                    trailingIcon = { Switch(checked = isDevToolsEnabled, onCheckedChange = null) }
                                )
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            BottomAppBar(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                content = {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(Res.string.text_import_guide),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(Modifier.width(12.dp))

                        Button(
                            onClick = {
                                if (assetJsPath != null) {
                                    importEvaluationJob?.cancel()
                                    manualImportPicker.open()
                                } else {
                                    ToastManager.show(toastNoManualImport)
                                }
                            },
                            enabled = assetJsPath != null
                        ) {
                            Text(stringResource(Res.string.action_execute_import))
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize()
        ) {
            PlatformWebView(
                modifier = Modifier.fillMaxSize(),
                url = currentUrl,
                isDesktopMode = isDesktopMode,
                isDevToolsEnabled = isDevToolsEnabled,
                controller = webViewController,
                bridgeHandler = bridgeHandler,
                onProgressChange = { loadingProgress = it },
                onTitleChange = { pageTitle = it },
                onNavigateToSchedule = { onNavigate(Destination.CourseSchedule) }
            )

            if (loadingProgress < 1.0f) {
                LinearProgressIndicator(
                    progress = { loadingProgress },
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Transparent
                )
            }

            if (manualImportPicker.isOpen && assetJsPath != null) {
                CourseTablePickerDialog(
                    title = stringResource(Res.string.dialog_title_select_table_for_import),
                    onDismissRequest = manualImportPicker::close,
                    onTableSelected = { selectedTable ->
                        val tableId = selectedTable.id

                        try {
                            val fileSystem = viewModel.fileSystem
                            val jsFilePath = viewModel.filesDir / "repo" / "schools" / "resources" / assetJsPath

                            if (fileSystem.exists(jsFilePath)) {
                                executeImport(tableId, fileSystem.read(jsFilePath) { readUtf8() })
                            } else {
                                ToastManager.show(toastImportNotFoundFmt.replace("%s", jsFilePath.toString()))
                            }
                        } catch (e: Exception) {
                            ToastManager.show(toastLoadImportFailedFmt.replace("%s", e.message ?: ""))
                        }
                    }
                )
            }
            WebDialogHost(uiEvents = uiEventsFlow)
        }
    }
}
