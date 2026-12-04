package com.xingheyuzhuan.shiguangschedule.tool

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.io.File

private val APK_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86", "universal")

internal fun selectTargetUrl(response: ApiReleaseResponse, supportedAbis: List<String>): String? =
    selectTargetAsset(response, supportedAbis)?.downloadUrl

internal fun selectTargetAsset(response: ApiReleaseResponse, supportedAbis: List<String>): ApiAsset? {
    val exactAssets = mutableMapOf<String, ApiAsset>()
    val looseAssets = mutableMapOf<String, ApiAsset>()
    for (asset in response.assets) {
        val fileName = asset.name.lowercase()
        if (!fileName.endsWith(".apk") || asset.downloadUrl.isBlank()) continue

        val exactAbi = APK_ABIS.firstOrNull { fileName.contains("-$it-") || fileName.endsWith("-$it.apk") }
        if (exactAbi != null) {
            exactAssets[exactAbi] = asset
        } else {
            // x86_64 must be checked before its x86 prefix.
            val looseAbi = APK_ABIS.firstOrNull { fileName.contains(it) }
            if (looseAbi != null) looseAssets[looseAbi] = asset
        }
    }

    val assetsByAbi = looseAssets + exactAssets
    return supportedAbis.firstNotNullOfOrNull(assetsByAbi::get) ?: assetsByAbi["universal"]
}

internal actual object PlatformUpdateStrategy : KoinComponent, UpdateInstaller {
    actual val isUpdateSupported: Boolean = true

    /** 下载下来的安装包放在 cacheDir/updates/ 下，与 file_paths.xml 的 update_apk 对应 */
    private const val UPDATE_DIR = "updates"

    private fun apkStore(): UpdateApkStore {
        val context: Context = get()
        return UpdateApkStore(File(context.cacheDir, UPDATE_DIR)) { file, version, integrity ->
            verifyPackage(context, file, version, integrity)
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyPackage(context: Context, file: File, version: String, integrity: UpdateArtifactIntegrity): Boolean {
        return try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES else android.content.pm.PackageManager.GET_SIGNATURES
            val archive = context.packageManager.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
            val installed = context.packageManager.getPackageInfo(context.packageName, flags)
            val archiveCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) archive.longVersionCode else archive.versionCode.toLong()
            val installedCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) installed.longVersionCode else installed.versionCode.toLong()
            fun signers(info: android.content.pm.PackageInfo): Set<String> =
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.signingInfo?.apkContentsSigners else info.signatures)
                    ?.map { it.toCharsString() }?.toSet().orEmpty()
            archive.packageName == context.packageName &&
                archive.versionName == version.removePrefix("v").removePrefix("V") &&
                (integrity.versionCode <= 0 || archiveCode == integrity.versionCode.toLong()) &&
                archiveCode >= installedCode && signers(archive).isNotEmpty() && signers(archive) == signers(installed)
        } catch (_: Exception) { false }
    }

    /**
     * 给下载地址加上防缓存参数。
     * 同一个 URL 在版本更新后内容变了，网络缓存可能直接返回上一次下载的旧包。
     */
    private fun cacheBusted(url: String): String {
        val sep = if (url.contains("?")) "&" else "?"
        return "$url${sep}_t=${System.currentTimeMillis()}"
    }

    actual fun selectTargetAsset(response: ApiReleaseResponse): ApiAsset? =
        selectTargetAsset(response, Build.SUPPORTED_ABIS.orEmpty().asList())

    /** 用系统浏览器打开（备用方式，不下载时使用） */
    actual fun openUrl(url: String) {
        try {
            val context: Context = get()
            val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * 下载安装包到 cacheDir/updates/。
     * 内部在 IO 线程执行，进度通过 [onProgress] 回调（挂起函数，已切回主线程）。
     */
    override suspend fun downloadApk(
        url: String,
        versionTag: String,
        integrity: UpdateArtifactIntegrity,
        onProgress: suspend (Int) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            apkStore().download(cacheBusted(url), versionTag, integrity) { percent ->
                withContext(Dispatchers.Main) { onProgress(percent) }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /** 拉起系统安装器安装刚下载好的 APK */
    override suspend fun installDownloadedApk(versionTag: String, integrity: UpdateArtifactIntegrity): Boolean {
        val file = findReadyApk(versionTag, integrity) ?: return false
        return withContext(Dispatchers.Main) {
            try {
                val context: Context = get()
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(intent)
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }
    }

    /**
     * 缓存中是否已有**指定版本**的可用安装包。
     * 按版本号检查，所以绝不会把上一次下载的旧包当成"已下载"。
     */
    override suspend fun hasDownloadedApk(versionTag: String, integrity: UpdateArtifactIntegrity): Boolean =
        findReadyApk(versionTag, integrity) != null

    private suspend fun findReadyApk(versionTag: String, integrity: UpdateArtifactIntegrity): File? {
        val context = currentCoroutineContext()
        return apkStore().findReady(versionTag, integrity, context::ensureActive)
    }

    /**
     * 当前是否已被允许「安装未知来源应用」。
     * Android 8.0 起需要按应用单独授权。
     */
    override fun canInstallPackages(): Boolean {
        return try {
            val context: Context = get()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.packageManager.canRequestPackageInstalls()
            } else {
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    /** 跳转到本应用的「安装未知应用」授权页 */
    actual fun openInstallPermissionSettings(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return try {
            val context: Context = get()
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}
