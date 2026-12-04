package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

actual val isDesktopPlatform: Boolean = false

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
}

internal class AndroidWebDocumentState {
    private var committedOrigin: SchoolWebOrigin? = null
    private var awaitingLoadProgress = false

    fun onNavigationStarted() {
        committedOrigin = null
        awaitingLoadProgress = true
    }

    fun onProgressChanged(progress: Int) {
        if (progress < 100) awaitingLoadProgress = false
    }

    fun onPageCommitVisible(url: String?, viewUrl: String?) {
        onPageCommitted(url?.takeIf { it.isNotBlank() } ?: viewUrl)
    }

    fun onPageFinished(url: String?, viewUrl: String?) {
        onPageCommitted(viewUrl?.takeIf { it.isNotBlank() } ?: url)
    }

    private fun onPageCommitted(url: String?) {
        committedOrigin = SchoolWebOrigin.parse(url)
    }

    fun currentDocumentUrl(url: String?, progress: Int): String {
        val origin = SchoolWebOrigin.parse(url) ?: return ""
        // Immediately after navigation, 100 can still describe the previous page.
        val ready = origin == committedOrigin ||
            (committedOrigin == null && !awaitingLoadProgress && progress == 100)
        return if (ready) url.orEmpty() else ""
    }
}

/**
 * Android 端的 WebViewController 实现
 */
class AndroidWebViewController : WebViewController {
    var webViewInstance: WebView? = null
    var onMainFrameNavigation: (() -> Unit)? = null
    internal val documentState = AndroidWebDocumentState()
    override var hasSecureImportBridge: Boolean = false

    override val currentUrl: String
        get() = webViewInstance?.url ?: ""

    override val currentDocumentUrl: String
        get() = webViewInstance?.let { documentState.currentDocumentUrl(it.url, it.progress) }.orEmpty()

    fun onNavigationStarted() {
        documentState.onNavigationStarted()
        onMainFrameNavigation?.invoke()
    }

    override fun reload() {
        onNavigationStarted()
        webViewInstance?.reload()
    }

    override fun goBack(): Boolean {
        return if (webViewInstance?.canGoBack() == true) {
            onNavigationStarted()
            webViewInstance?.goBack()
            true
        } else {
            false
        }
    }

    override fun canGoBack(): Boolean {
        return webViewInstance?.canGoBack() == true
    }

    override fun setDevToolsEnabled(enabled: Boolean) {
        WebView.setWebContentsDebuggingEnabled(enabled)
    }

    override fun executeScript(jsCode: String) {
        evaluateJavascript(jsCode, null)
    }

    override fun evaluateJavascript(script: String, callback: ((String?) -> Unit)?) {
        webViewInstance?.post {
            evaluate(script, callback)
        }
    }

    override fun evaluateJavascriptForOrigin(expectedOrigin: String, script: String, callback: ((String?) -> Unit)?) {
        if (SchoolWebOrigin.parse(currentDocumentUrl)?.value != expectedOrigin) {
            callback?.invoke(null)
            return
        }
        evaluate(script, callback, expectedOrigin)
    }

    private fun evaluate(script: String, callback: ((String?) -> Unit)?, expectedOrigin: String? = null) {
        val view = webViewInstance
        if (view == null) {
            callback?.invoke(null)
            return
        }
        view.evaluateJavascript(buildAndroidEvaluationScript(script, expectedOrigin)) { callback?.invoke(it) }
    }
}

internal fun buildAndroidEvaluationScript(script: String, expectedOrigin: String?): String {
    val guardedScript = if (expectedOrigin == null) {
        script
    } else {
        val origin = bridgeJson.encodeToString(expectedOrigin)
        "if (window === window.top && window.location.origin === $origin) {\n$script\n}"
    }
    return "$JS_BRIDGE_INIT\n$guardedScript"
}

@Composable
actual fun rememberWebViewController(): WebViewController {
    return remember { AndroidWebViewController() }
}

@SuppressLint("JavascriptInterface", "SetJavaScriptEnabled")
@Composable
actual fun PlatformWebView(
    modifier: Modifier,
    url: String,
    isDesktopMode: Boolean,
    isDevToolsEnabled: Boolean,
    controller: WebViewController,
    bridgeHandler: WebBridgeHandler,
    onProgressChange: (Float) -> Unit,
    onTitleChange: (String) -> Unit,
    onNavigateToSchedule: () -> Unit
) {
    val androidController = controller as? AndroidWebViewController

    val currentOnProgressChange by rememberUpdatedState(onProgressChange)
    val currentOnTitleChange by rememberUpdatedState(onTitleChange)

    val currentIsDesktopMode by rememberUpdatedState(isDesktopMode)

    var loadedBaseUrl by remember { mutableStateOf("") }

    var isFirstLaunch by remember { mutableStateOf(true) }

    // 监听外部强制 URL 变更
    LaunchedEffect(url) {
        if (url.isNotBlank() && url != "about:blank" && url != loadedBaseUrl) {
            loadedBaseUrl = url
            androidController?.webViewInstance?.let { wv ->
                if (wv.url != url) {
                    androidController.onNavigationStarted()
                    wv.loadUrl(url)
                }
            }
        }
    }

    // 监听 桌面/移动 模式动态切换
    LaunchedEffect(isDesktopMode) {
        if (isFirstLaunch) {
            isFirstLaunch = false
            return@LaunchedEffect
        }

        androidController?.webViewInstance?.let { wv ->
            val delegate = WebCompatDelegate(wv)
            delegate.enhanceSettings(isDesktopMode)

            val currentRealUrl = wv.url?.takeIf { it.isNotBlank() && it != "about:blank" } ?: url
            if (currentRealUrl.isNotBlank() && currentRealUrl != "about:blank") {
                androidController.onNavigationStarted()
                wv.loadUrl(currentRealUrl)
            }
        }
    }

    // 3. 监听 开发者工具 开关
    LaunchedEffect(isDevToolsEnabled) {
        WebView.setWebContentsDebuggingEnabled(isDevToolsEnabled)
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )

                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        setSupportZoom(true)
                        builtInZoomControls = true
                        displayZoomControls = false
                    }

                    androidController?.webViewInstance = this
                    androidController?.onMainFrameNavigation = { bridgeHandler.invalidateImport() }

                    val delegate = WebCompatDelegate(this)
                    delegate.enhanceSettings(isDesktopMode)

                    addJavascriptInterface(WebPostBridge(), "WebPostService")
                    val policy = bridgeHandler.policy
                    if (androidController != null && policy != null &&
                        WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                    ) {
                        WebViewCompat.addWebMessageListener(
                            this, "_shiguangNativeBridge", policy.bridgeOriginRules
                        ) { view, message, sourceOrigin, isMainFrame, _ ->
                            if (!isMainFrame || view !== androidController.webViewInstance ||
                                message.type != WebMessageCompat.TYPE_STRING
                            ) return@addWebMessageListener
                            val current = androidController.currentDocumentUrl
                            val origin = policy.allowedOrigin(current) ?: return@addWebMessageListener
                            if (SchoolWebOrigin.parse(sourceOrigin.toString()) != origin) return@addWebMessageListener
                            message.data?.let { bridgeHandler.onMessageReceived(it, sourceOrigin.toString(), current, true) }
                        }
                        androidController.hasSecureImportBridge = true
                    }

                    val baseChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            androidController?.documentState?.onProgressChanged(newProgress)
                            currentOnProgressChange(newProgress / 100f)
                        }

                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            if (!title.isNullOrBlank() && !title.startsWith("http")) {
                                currentOnTitleChange(title)
                            }
                        }
                    }

                    val baseViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            if (request?.isForMainFrame == true) bridgeHandler.invalidateImport()
                            return false
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            androidController?.onNavigationStarted()
                            currentOnProgressChange(0.1f)
                        }

                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                            androidController?.documentState?.onPageCommitVisible(url, view?.url)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            androidController?.documentState?.onPageFinished(url, view?.url)
                            currentOnProgressChange(1.0f)
                            view?.evaluateJavascript("document.title") { value ->
                                val unquoted = value?.trim('"')?.replace("\\\"", "\"")?.trim() ?: ""
                                if (unquoted.isNotBlank() && unquoted != "null") {
                                    currentOnTitleChange(unquoted)
                                }
                            }
                        }
                    }

                    webChromeClient = delegate.wrapWebChromeClient(baseChromeClient) { progressInt ->
                        currentOnProgressChange(progressInt.toFloat())
                    }

                    webViewClient = delegate.wrapWebViewClient(baseViewClient) { currentIsDesktopMode }

                    if (url.isNotBlank() && url != "about:blank") {
                        loadedBaseUrl = url
                        loadUrl(url)
                    }
                }
            },
            update = { webView ->
                androidController?.webViewInstance = webView
            }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            bridgeHandler.invalidateImport()
            androidController?.onMainFrameNavigation = null
            androidController?.onNavigationStarted()
            androidController?.hasSecureImportBridge = false
            androidController?.webViewInstance?.let { wv ->
                wv.stopLoading()
                wv.webChromeClient = null
                wv.webViewClient = WebViewClient()
                (wv.parent as? ViewGroup)?.removeView(wv)

                wv.clearHistory()
                wv.clearCache(true)
                wv.clearFormData()
                wv.clearSslPreferences()
                wv.destroy()
            }

            val cookieManager = android.webkit.CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.flush()

            androidController?.webViewInstance = null
        }
    }
}
