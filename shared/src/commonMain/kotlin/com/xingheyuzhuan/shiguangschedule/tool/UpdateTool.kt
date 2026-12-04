package com.xingheyuzhuan.shiguangschedule.tool

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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

private val apkSha256Pattern = Regex("[A-Fa-f0-9]{64}")
private val releasePagePattern = Regex("https?://[^/?#\\s]+(?:[/?#]\\S*)?", RegexOption.IGNORE_CASE)

@Serializable
data class UpdateArtifactIntegrity(val size: Long = 0, val sha256: String = "", val versionCode: Int = 0) {
    internal val isComplete: Boolean get() = size > 0 && apkSha256Pattern.matches(sha256)
}

internal interface UpdateInstaller {
    fun canInstallPackages(): Boolean
    suspend fun hasDownloadedApk(versionTag: String, integrity: UpdateArtifactIntegrity): Boolean
    suspend fun downloadApk(
        url: String,
        versionTag: String,
        integrity: UpdateArtifactIntegrity,
        onProgress: suspend (Int) -> Unit
    ): Boolean
    suspend fun installDownloadedApk(versionTag: String, integrity: UpdateArtifactIntegrity): Boolean
}

private data class UpdateSourceFailure(
    val url: String,
    val reason: String,
    val isCertificateError: Boolean = false,
    val isHtml: Boolean = false
) {
    val summary: String get() = if (isHtml) "$reason（HTML 错误页面）" else reason
}

private val certificateErrorKeywords = listOf("certificate", "SSL", "trust", "CertPath")

private fun describeSourceException(url: String, exception: Exception): UpdateSourceFailure {
    val seen = mutableSetOf<Throwable>()
    val causes = generateSequence<Throwable>(exception) { it.cause }.takeWhile(seen::add).map { cause ->
        val type = cause::class.simpleName ?: "Exception"
        val message = cause.message.orEmpty().trim().replace(Regex("\\s+"), " ")
        if (message.isEmpty()) type else "$type: $message"
    }.toList()
    val certificate = causes.lastOrNull { detail ->
        certificateErrorKeywords.any { detail.contains(it, ignoreCase = true) }
    }
    val summary = listOfNotNull(causes.first(), certificate, causes.last()).distinct()
        .joinToString(" → ") { it.take(140) }
    return UpdateSourceFailure(url, summary, isCertificateError = certificate != null)
}

private fun describeSourceFailures(failures: List<UpdateSourceFailure>): String {
    val primary = failures.firstOrNull() ?: return "无法连接更新服务器，请检查网络后重试"
    val headline = if (primary.isCertificateError) {
        "更新服务器的安全证书异常，暂时无法检查更新"
    } else {
        "主更新源检查失败"
    }
    val diagnostics = failures.mapIndexed { index, failure ->
        val label = if (index == 0) "主站" else "备用站"
        "$label（${Url(failure.url).host}）：${failure.summary}"
    }.joinToString("\n")
    return "$headline\n$diagnostics"
}

internal expect object PlatformUpdateStrategy : UpdateInstaller {
    val isUpdateSupported: Boolean
    fun selectTargetAsset(response: ApiReleaseResponse): ApiAsset?
    fun openUrl(url: String)
    fun openInstallPermissionSettings(): Boolean
}

/**
 * 添加 @Single 注解，SharedModule 的 @ComponentScan 会自动发现并注册为单例
 */
@Single
class UpdateChecker(
    private val httpClient: HttpClient = defaultHttpClient
) {
    // Keep manifest integrity tied to both the version and URL, including permission-return retries.
    private val artifacts = MutableStateFlow<Map<Pair<String, String>, UpdateArtifactIntegrity>>(emptyMap())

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
    ): UpdateStatus {
        if (!PlatformUpdateStrategy.isUpdateSupported) {
            return UpdateStatus.NotSupported
        }
        return checkUpdate(currentVersionName, PlatformUpdateStrategy::selectTargetAsset)
    }

    internal suspend fun checkUpdate(
        currentVersionName: String,
        selectAsset: (ApiReleaseResponse) -> ApiAsset?
    ): UpdateStatus = withContext(Dispatchers.IO) {
        try {
            var webFallback: UpdateStatus.Found? = null
            val failures = mutableListOf<UpdateSourceFailure>()
            val currentVersion = currentVersionName.trim().removePrefix("v").removePrefix("V")

            for (url in UpdateConfig.LATEST_JSON_URLS) {
                val failure = try {
                    val resp = httpClient.get(url)
                    val isHtml = resp.contentType()?.match(ContentType.Text.Html) == true
                    if (!resp.status.isSuccess()) {
                        UpdateSourceFailure(url, "HTTP ${resp.status.value}", isHtml = isHtml)
                    } else {
                        val text = resp.bodyAsText()
                        val head = text.trimStart()
                        if (!head.startsWith("{") && !head.startsWith("[")) {
                            UpdateSourceFailure(url, "返回内容不是 JSON", isHtml = isHtml || head.startsWith("<"))
                        } else {
                            val release = json.decodeFromString(ApiReleaseResponse.serializer(), text)
                            if (release.tagName.isBlank()) {
                                UpdateSourceFailure(url, "更新信息缺少版本号")
                            } else {
                                val latestVersion = release.tagName.trim().removePrefix("v").removePrefix("V")
                                if (!isNewerVersion(latestVersion, currentVersion)) {
                                    return@withContext UpdateStatus.Latest(currentVersionName)
                                }

                                val asset = selectAsset(release.copy(assets = release.assets.filter { asset ->
                                    asset.downloadUrl.isNotBlank() && UpdateArtifactIntegrity(asset.size, asset.sha256).isComplete
                                }))
                                if (asset != null) {
                                    val integrity = UpdateArtifactIntegrity(asset.size, asset.sha256, release.versionCode)
                                    artifacts.update { it + ((release.tagName to asset.downloadUrl) to integrity) }
                                    return@withContext UpdateStatus.Found(release.tagName, release.body, asset.downloadUrl, true)
                                }

                                if (releasePagePattern.matches(release.htmlUrl) && Url(release.htmlUrl).host.isNotBlank()) {
                                    if (webFallback == null) {
                                        webFallback = UpdateStatus.Found(release.tagName, release.body, release.htmlUrl, false)
                                    }
                                    continue
                                }
                                UpdateSourceFailure(url, "清单缺少完整安装包校验信息或可用下载地址")
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    describeSourceException(url, e)
                }
                failures += failure
                println("Update check failed: $url; ${failure.summary}")
            }

            webFallback ?: UpdateStatus.Error(describeSourceFailures(failures))

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UpdateStatus.Error("检查更新失败（${e.message ?: e::class.simpleName}）")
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

    fun openInstallPermissionSettings(): Boolean = PlatformUpdateStrategy.openInstallPermissionSettings()

    internal fun artifactIntegrity(versionTag: String, url: String): UpdateArtifactIntegrity? =
        artifacts.value[versionTag to url]

    /**
     * 执行「下载 → 安装」整条流程。
     *
     * - 没有安装权限时先去下载，下完再返回 [UpdateFlowResult.NeedPermission]
     *
     * @param integrity 重建后可用保存的清单校验信息恢复请求
     * @param allowDownload 授权返回时设为 false，只使用已验证缓存。缓存失效后可由用户重试下载。
     * @param onProgress 下载进度回调 0..100（-1 表示长度未知）；包已存在时不会触发
     */
    suspend fun runUpdateFlow(
        url: String,
        versionTag: String,
        integrity: UpdateArtifactIntegrity? = null,
        allowDownload: Boolean = true,
        onProgress: suspend (Int) -> Unit
    ): UpdateFlowResult = runUpdateFlow(url, versionTag, integrity, allowDownload, PlatformUpdateStrategy, onProgress)

    internal suspend fun runUpdateFlow(
        url: String,
        versionTag: String,
        integrity: UpdateArtifactIntegrity?,
        allowDownload: Boolean,
        installer: UpdateInstaller,
        onProgress: suspend (Int) -> Unit
    ): UpdateFlowResult = withContext(Dispatchers.IO) {
        updateFlowMutex.withLock {
            try {
                val expected = integrity ?: artifactIntegrity(versionTag, url)
                if (url.isBlank() || expected == null || !expected.isComplete) {
                    return@withLock UpdateFlowResult.DownloadFailed
                }
                if (!installer.hasDownloadedApk(versionTag, expected) &&
                    (!allowDownload || !installer.downloadApk(url, versionTag, expected, onProgress))) {
                    return@withLock UpdateFlowResult.DownloadFailed
                }
                currentCoroutineContext().ensureActive()
                if (!installer.canInstallPackages()) return@withLock UpdateFlowResult.NeedPermission
                if (installer.installDownloadedApk(versionTag, expected)) {
                    UpdateFlowResult.InstallLaunched
                } else {
                    UpdateFlowResult.InstallFailed
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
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
