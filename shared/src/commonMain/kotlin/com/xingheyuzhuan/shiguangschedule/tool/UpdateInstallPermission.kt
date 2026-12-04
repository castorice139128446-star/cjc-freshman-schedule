package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 「安装未知应用」授权流程的跨平台挂钩（commonMain 声明，各平台各自实现）。
 *
 * 场景：用户点「更新」→ 包已下载好 → App 自动跳到系统授权页。
 * 用户从系统设置返回 App 时（Android 上是 ON_RESUME），需要有个东西把 UI 叫醒，
 * 让它重新检查权限并自动拉起安装器。
 *
 * [onResumed] 也会在宿主重建后首次进入前台时触发，由待安装请求决定是否继续。
 */
@Composable
internal expect fun UpdateInstallPermissionEffect(onResumed: () -> Unit)

@Serializable
internal enum class UpdateInstallPhase {
    Running, OpenPermission, AwaitingPermission, PermissionDenied, DownloadFailed, InstallFailed
}

@Serializable
internal data class PendingUpdateInstall(
    val versionTag: String,
    val downloadUrl: String,
    val integrity: UpdateArtifactIntegrity,
    val phase: UpdateInstallPhase
)

private val pendingInstallSaver = Saver<PendingUpdateInstall?, String>(
    save = { request -> request?.let { Json.encodeToString(it) } },
    restore = { saved ->
        val request = Json.decodeFromString<PendingUpdateInstall>(saved)
        if (request.phase == UpdateInstallPhase.Running) {
            request.copy(phase = UpdateInstallPhase.DownloadFailed)
        } else {
            request
        }
    }
)

@Composable
internal fun rememberUpdateInstallation(updateChecker: UpdateChecker): UpdateInstallation {
    val scope = rememberCoroutineScope()
    val request = rememberSaveable(stateSaver = pendingInstallSaver) {
        mutableStateOf<PendingUpdateInstall?>(null)
    }
    val installation = remember(updateChecker, scope, request) { UpdateInstallation(updateChecker, scope, request) }
    installation.ObservePermission()
    return installation
}

internal class UpdateInstallation(
    private val updateChecker: UpdateChecker,
    private val scope: CoroutineScope,
    request: MutableState<PendingUpdateInstall?>
) {
    var pending by request
        private set
    private var progress by mutableIntStateOf(0)
    private var job: Job? = null

    val waitingForPermission: Boolean
        get() = pending?.phase == UpdateInstallPhase.OpenPermission ||
            pending?.phase == UpdateInstallPhase.AwaitingPermission

    val state: UpdateInstallState
        get() = when (pending?.phase) {
            null -> UpdateInstallState.Idle
            UpdateInstallPhase.Running -> UpdateInstallState.Downloading(progress)
            UpdateInstallPhase.OpenPermission, UpdateInstallPhase.AwaitingPermission,
            UpdateInstallPhase.PermissionDenied -> UpdateInstallState.NeedInstallPermission
            UpdateInstallPhase.DownloadFailed -> UpdateInstallState.Failed("安装包缺失、下载未完成或校验失败，请重试。")
            UpdateInstallPhase.InstallFailed -> UpdateInstallState.Failed("无法拉起安装程序，请重试。")
        }

    fun start(versionTag: String, downloadUrl: String): Boolean {
        if (pending != null) return false
        val integrity = updateChecker.artifactIntegrity(versionTag, downloadUrl) ?: return false
        run(PendingUpdateInstall(versionTag, downloadUrl, integrity, UpdateInstallPhase.Running), allowDownload = true)
        return true
    }

    fun retry() {
        val request = pending ?: return
        if (state is UpdateInstallState.Failed) run(request, allowDownload = true)
    }

    fun dismiss() {
        job?.cancel()
        job = null
        pending = null
    }

    fun requestPermission() {
        val request = pending ?: return
        if (request.phase == UpdateInstallPhase.PermissionDenied) {
            pending = request.copy(phase = UpdateInstallPhase.OpenPermission)
        }
    }

    @Composable
    internal fun ObservePermission() {
        UpdateInstallPermissionEffect(onResumed = ::onResumed)
        LaunchedEffect(pending?.phase) { openPermissionIfNeeded() }
    }

    private fun openPermissionIfNeeded() {
        val request = pending ?: return
        if (request.phase != UpdateInstallPhase.OpenPermission) return
        if (updateChecker.canInstallPackages()) {
            run(request, allowDownload = false)
        } else {
            // 保存跳转前的状态，宿主重建后只处理返回事件。
            pending = request.copy(phase = UpdateInstallPhase.AwaitingPermission)
            if (!updateChecker.openInstallPermissionSettings()) {
                pending = request.copy(phase = UpdateInstallPhase.PermissionDenied)
            }
        }
    }

    private fun onResumed() {
        val request = pending ?: return
        if (request.phase != UpdateInstallPhase.AwaitingPermission) return
        if (updateChecker.canInstallPackages()) {
            run(request, allowDownload = false)
        } else {
            pending = request.copy(phase = UpdateInstallPhase.PermissionDenied)
        }
    }

    private fun run(request: PendingUpdateInstall, allowDownload: Boolean) {
        job?.cancel()
        progress = 0
        pending = request.copy(phase = UpdateInstallPhase.Running)
        job = scope.launch {
            val result = updateChecker.runUpdateFlow(request.downloadUrl, request.versionTag, request.integrity, allowDownload) {
                currentCoroutineContext().ensureActive()
                progress = it
            }
            ensureActive()
            pending = when (result) {
                UpdateFlowResult.InstallLaunched -> null
                UpdateFlowResult.NeedPermission -> request.copy(
                    phase = if (allowDownload) UpdateInstallPhase.OpenPermission else UpdateInstallPhase.PermissionDenied
                )
                UpdateFlowResult.DownloadFailed -> request.copy(phase = UpdateInstallPhase.DownloadFailed)
                UpdateFlowResult.InstallFailed -> request.copy(phase = UpdateInstallPhase.InstallFailed)
            }
        }
    }
}
