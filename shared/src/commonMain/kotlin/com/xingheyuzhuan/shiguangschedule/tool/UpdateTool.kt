package com.xingheyuzhuan.shiguangschedule.tool

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Single

/**
 * 更新渠道。
 *
 * 本改造版只保留一个自建更新源（[UpdateConfig.LATEST_JSON_URL]），
 * 走的是静态站点上的 latest.json，不再指向上游官方项目
 * —— 否则会把官方版当成"新版本"下载下来，覆盖掉昌吉学院的定制适配。
 */
enum class UpdatePlatform(val title: String) {
    CUSTOM("牢大课程表更新源")
}

sealed class UpdateStatus {
    data class Found(
        val versionName: String,
        val changelog: String,
        val targetUrl: String,
        val isDirectDownload: Boolean
    ) : UpdateStatus()

    data class Latest(val currentVersion: String) : UpdateStatus()
    data class Error(val message: String) : UpdateStatus()
    data object NotSupported : UpdateStatus()
    data object Checking : UpdateStatus()
    data object Idle : UpdateStatus()
}

/** 应用内下载 + 安装的进度状态 */
sealed class UpdateInstallState {
    data object Idle : UpdateInstallState()

    /** @param percent 0..100；-1 表示总长度未知 */
    data class Downloading(val percent: Int) : UpdateInstallState()

    /** 下载完成，等待拉起安装器 */
    data object ReadyToInstall : UpdateInstallState()

    /** 没有「安装未知应用」权限，需要用户先去授权 */
    data object NeedInstallPermission : UpdateInstallState()

    data class Failed(val message: String) : UpdateInstallState()
}

/**
 * latest.json 的结构。
 * 刻意与 GitHub Releases API 的字段保持一致（tag_name / body / assets[].browser_download_url），
 * 这样以后想换成 GitHub Releases，服务端只要产出同样结构的 JSON 即可，App 无需改动。
 */
@Serializable
data class ApiReleaseResponse(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("body") val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("versionCode") val versionCode: Int = 0,
    @SerialName("assets") val assets: List<ApiAsset> = emptyList()
)

@Serializable
data class ApiAsset(
    @SerialName("name") val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = "",
    @SerialName("size") val size: Long = 0,
    @SerialName("sha256") val sha256: String = ""
)

data class UpdateArtifactIntegrity(val size: Long = 0, val sha256: String = "", val versionCode: Int = 0)

expect object PlatformUpdateStrategy {
    val isUpdateSupported: Boolean
    fun parseTargetUrl(response: ApiReleaseResponse): String?
    fun openUrl(url: String)

    /**
     * 应用内下载安装包。
     *
     * @param url 下载地址
     * @param versionTag 版本号标记，用于生成本次专属的缓存文件名
     *        （避免下载到与上次同名的旧包）
     * @param onProgress 回调 0..100；-1 表示总长度未知
     * @return true 表示下载成功
     */
    suspend fun downloadApk(
        url: String,
        versionTag: String,
        integrity: UpdateArtifactIntegrity,
        onProgress: suspend (Int) -> Unit
    ): Boolean

    /** 下载完成后拉起系统安装器 */
    suspend fun installDownloadedApk(): Boolean

    /** 是否已获得「安装未知应用」权限 */
    fun canInstallPackages(): Boolean

    /** 缓存中是否已存在**指定版本**的安装包（避免重复下载，也避免装到上一次的旧包） */
    fun hasDownloadedApk(versionTag: String, integrity: UpdateArtifactIntegrity): Boolean

    /** 跳转到「安装未知应用」授权页 */
    fun openInstallPermissionSettings()
}

/**
 * 添加 @Single 注解，SharedModule 的 @ComponentScan 会自动发现并注册为单例
 */
@Single
class UpdateChecker(
    private val httpClient: HttpClient = defaultHttpClient
) {
    // Keep manifest integrity tied to both the version and URL, including permission-return retries.
    private val artifacts = MutableStateFlow<Map<String, UpdateArtifactIntegrity>>(emptyMap())

    companion object {
        private val updateFlowMutex = Mutex()
        /** 解析 latest.json 用的 Json 配置（与 httpClient 里保持一致） */
        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        val defaultHttpClient by lazy {
            HttpClient {
                install(HttpRequestRetry) {
                    retryOnExceptionOrServerErrors(maxRetries = 1)
                    delayMillis { 500L }
                }
                install(HttpTimeout) {
                    connectTimeoutMillis = 10_000
                    requestTimeoutMillis = 25_000
                    socketTimeoutMillis = 20_000
                }
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        coerceInputValues = true
                    })
                }
            }
        }
    }

    suspend fun checkUpdate(
        platform: UpdatePlatform,
        currentVersionName: String
    ): UpdateStatus = withContext(Dispatchers.IO) {
        if (!PlatformUpdateStrategy.isUpdateSupported) {
            return@withContext UpdateStatus.NotSupported
        }

        try {
            // 依次尝试候选地址，第一个能取到版本信息的就用它。
            // 只用一个域名的话，那个域名一旦被墙/被污染，更新检查就永远失败。
            var response: ApiReleaseResponse? = null
            var lastError: String? = null
            var sawHtml = false

            for (url in UpdateConfig.LATEST_JSON_URLS) {
                val result = runCatching {
                    val resp = httpClient.get(url)

                    // 关键：先看 HTTP 状态码，再看内容类型。
                    //
                    // 不检查的话，错误页（比如 CDN 返回的 401/404 HTML）会被
                    // 直接丢给 JSON 解析器，报出
                    //   "Unexpected JSON token ... had '<' instead"
                    // 这种让人完全看不懂的错误 —— 用户根本不知道是没连上。
                    if (!resp.status.isSuccess()) {
                        throw IllegalStateException("HTTP ${resp.status.value}")
                    }

                    val text = resp.bodyAsText()
                    val head = text.trimStart()
                    if (!head.startsWith("{") && !head.startsWith("[")) {
                        // 拿到的不是 JSON（多半是网关/错误页 HTML）
                        sawHtml = true
                        throw IllegalStateException("返回内容不是 JSON")
                    }

                    json.decodeFromString(ApiReleaseResponse.serializer(), text)
                }

                val body = result.getOrNull()
                val failure = result.exceptionOrNull()
                if (failure is CancellationException) throw failure
                if (failure != null) println("Update check failed: $url; ${failure::class.simpleName}: ${failure.message}")
                if (body != null && body.tagName.isNotBlank()) {
                    response = body
                    break
                }
                lastError = result.exceptionOrNull()?.message
            }

            val info = response
                ?: return@withContext UpdateStatus.Error(
                    when {
                        sawHtml -> "更新服务器返回了错误页面，请稍后重试"
                        lastError != null -> "无法连接更新服务器（$lastError）"
                        else -> "无法连接更新服务器，请检查网络后重试"
                    }
                )

            if (info.tagName.isBlank()) {
                return@withContext UpdateStatus.Error("更新信息为空，请稍后重试")
            }

            val latestVersion = info.tagName.removePrefix("v").removePrefix("V").trim()
            val currentVersion = currentVersionName.removePrefix("v").removePrefix("V").trim()

            if (!isNewerVersion(latestVersion, currentVersion)) {
                return@withContext UpdateStatus.Latest(currentVersionName)
            }

            val downloadUrl = PlatformUpdateStrategy.parseTargetUrl(info)
            info.assets.forEach { asset ->
                artifacts.update { it + ("${info.tagName}\n${asset.downloadUrl}" to UpdateArtifactIntegrity(asset.size, asset.sha256, info.versionCode)) }
            }

            val (targetUrl, isDirectDownload) = if (!downloadUrl.isNullOrEmpty()) {
                Pair(downloadUrl, true)
            } else if (info.htmlUrl.isNotBlank()) {
                Pair(info.htmlUrl, false)
            } else {
                return@withContext UpdateStatus.Error("未找到可用的下载地址")
            }

            UpdateStatus.Found(
                versionName = info.tagName,
                changelog = info.body,
                targetUrl = targetUrl,
                isDirectDownload = isDirectDownload
            )

        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // 把「证书有问题」单独识别出来。
            // 不然用户只会看到一句笼统的「连接失败」，完全不知道
            // 是服务器证书没配好 —— 那种情况换个网络、重启 App 都没用。
            val msg = (e.message ?: "") + " " + (e.cause?.message ?: "")
            UpdateStatus.Error(
                if (msg.contains("certificate", ignoreCase = true) ||
                    msg.contains("SSL", ignoreCase = true) ||
                    msg.contains("trust", ignoreCase = true) ||
                    msg.contains("CertPath", ignoreCase = true)
                ) {
                    "更新服务器的安全证书异常，暂时无法检查更新。\n请联系开发者修复证书后再试。"
                } else {
                    "连接更新服务器失败，请检查网络后重试"
                }
            )
        }
    }

    /**
     * 比较版本号：判断 latest 是否大于 current
     */
    private fun isNewerVersion(latest: String, current: String): Boolean {
        val latestParts = latest.split('.', '-').mapNotNull { it.toIntOrNull() }
        val currentParts = current.split('.', '-').mapNotNull { it.toIntOrNull() }

        val maxLen = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l > c) return true
            if (l < c) return false
        }
        return false
    }

    fun launchUpdate(targetUrl: String) {
        PlatformUpdateStrategy.openUrl(targetUrl)
    }

    fun canInstallPackages(): Boolean = PlatformUpdateStrategy.canInstallPackages()

    fun openInstallPermissionSettings() = PlatformUpdateStrategy.openInstallPermissionSettings()

    /**
     * 执行「下载 → 安装」整条流程。
     *
     * 关键行为：**全程不会重复下载**。
     * - 没有安装权限时先去下载，下完再返回 [UpdateFlowResult.NeedPermission]
     * - 用户去授权回来后，调用本函数会检测到包已在缓存中，**直接安装，不再下载**
     *
     * @param onProgress 下载进度回调 0..100（-1 表示长度未知）；包已存在时不会触发
     */
    suspend fun runUpdateFlow(
        url: String,
        versionTag: String,
        onProgress: suspend (Int) -> Unit
    ): UpdateFlowResult = withContext(Dispatchers.IO) {
      updateFlowMutex.withLock {
        try {
            val integrity = artifacts.value["$versionTag\n$url"]
                ?: return@withLock UpdateFlowResult.DownloadFailed
            if (integrity.size <= 0 || !integrity.sha256.matches(Regex("[A-Fa-f0-9]{64}"))) {
                return@withLock UpdateFlowResult.DownloadFailed
            }
            // 关键：只有当缓存里的包确实是「本次这个版本」时才算已下载，
            // 否则一律重新下载。这样绝不会把上一次的旧包装上去。
            val alreadyDownloaded = PlatformUpdateStrategy.hasDownloadedApk(versionTag, integrity)

            if (!PlatformUpdateStrategy.canInstallPackages()) {
                if (!alreadyDownloaded) {
                    val ok = PlatformUpdateStrategy.downloadApk(url, versionTag, integrity, onProgress)
                    if (!ok) return@withLock UpdateFlowResult.DownloadFailed
                }
                return@withLock UpdateFlowResult.NeedPermission
            }

            if (!alreadyDownloaded) {
                val ok = PlatformUpdateStrategy.downloadApk(url, versionTag, integrity, onProgress)
                if (!ok) return@withLock UpdateFlowResult.DownloadFailed
            }

            if (PlatformUpdateStrategy.installDownloadedApk()) {
                UpdateFlowResult.InstallLaunched
            } else {
                UpdateFlowResult.InstallFailed
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            UpdateFlowResult.DownloadFailed
        }
      }
    }
}

/** [UpdateChecker.runUpdateFlow] 的结果 */
sealed interface UpdateFlowResult {
    /** 已拉起系统安装器 */
    data object InstallLaunched : UpdateFlowResult

    /** 缺少「安装未知应用」权限，包已下载好，等用户授权后重试即可直接安装 */
    data object NeedPermission : UpdateFlowResult

    /** 下载失败（网络问题等） */
    data object DownloadFailed : UpdateFlowResult

    /** 包已就绪但无法拉起安装器 */
    data object InstallFailed : UpdateFlowResult
}

/**
 * 「等待授权安装」这套流程的公共文案。
 *
 * 顶部横幅（App.kt）和设置页弹窗（MoreOptionsDialogs.kt）都要用，
 * 放这里统一维护，避免两处说法不一致。
 */
object UpdatePermissionMessages {

    /** 正在等待授权（已自动跳到系统设置页） */
    const val WAITING = "已打开系统授权页，请允许「安装未知应用」后返回。"

    /** 从系统设置页回来了，但权限还没给 */
    const val STILL_DENIED = "还没授权，安装无法继续。你可以点下面的「去授权」再试一次。"

    /** 副标题：授权完成后会自动继续安装，不需要再点 */
    const val AUTO_INSTALL_TIP = "授权完成后返回即自动安装"
}
