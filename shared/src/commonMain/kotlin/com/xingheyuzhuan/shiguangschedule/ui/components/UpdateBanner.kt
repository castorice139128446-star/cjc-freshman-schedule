package com.xingheyuzhuan.shiguangschedule.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.tool.UpdatePermissionMessages
import org.jetbrains.compose.resources.vectorResource
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.close_24px
import shiguangschedule.shared.generated.resources.download_24px

/**
 * 顶部更新横幅的状态。
 *
 * 用横幅而不是弹窗，是为了在发现新版本时不打断用户看课表。
 */
@Immutable
sealed interface UpdateBannerState {

    /** 不显示横幅 */
    data object Hidden : UpdateBannerState

    /** 发现新版本，等待用户点「更新」 */
    data class Available(
        val versionName: String,
        val changelog: String,
        val downloadUrl: String,
        val isDirectDownload: Boolean = true
    ) : UpdateBannerState

    /** 正在应用内下载 */
    data class Downloading(
        val versionName: String,
        /** 0..100；-1 表示总长度未知 */
        val percent: Int
    ) : UpdateBannerState

    /** 下载完成，等待拉起安装器 */
    data class ReadyToInstall(val versionName: String) : UpdateBannerState

    /** 缺少「安装未知应用」权限；[waiting] 为 true 表示正等着用户去授权 */
    data class NeedPermission(
        val versionName: String,
        val waiting: Boolean = false
    ) : UpdateBannerState

    /** 出错（下载失败 / 无法拉起安装器），保留下载地址以便重试 */
    data class Failed(
        val message: String,
        val versionName: String = "",
        val downloadUrl: String = ""
    ) : UpdateBannerState
}

/**
 * 应用顶部更新提示横幅。
 *
 * 设计取舍：
 * - 只占一行高度（约 44dp），显示在最顶部，所有页面内容自动下移，不遮挡课表
 * - 下载进度在横幅内以细进度条呈现，不需要弹窗
 * - 可随时点右侧 × 关闭，本轮不再打扰（下次启动若仍有新版会再出现）
 */
@Composable
fun UpdateBanner(
    state: UpdateBannerState,
    onDownload: () -> Unit = {},
    onInstall: () -> Unit = {},
    onOpenPermission: () -> Unit = {},
    onDismiss: () -> Unit = {}
) {
    val visible = state !is UpdateBannerState.Hidden

    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.statusBarsPadding()) {

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = vectorResource(Res.drawable.download_24px),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )

                    Spacer(Modifier.width(10.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = bannerTitle(state),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        val subtitle = bannerSubtitle(state)
                        if (subtitle != null) {
                            Text(
                                text = subtitle,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                            )
                        }
                    }

                    Spacer(Modifier.width(6.dp))

                    bannerAction(state, onDownload, onInstall, onOpenPermission)

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.close_24px),
                            contentDescription = "关闭",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // 下载中：底部一条细进度条
                if (state is UpdateBannerState.Downloading) {
                    if (state.percent >= 0) {
                        LinearProgressIndicator(
                            progress = { state.percent / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun bannerAction(
    state: UpdateBannerState,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenPermission: () -> Unit
) {
    when (state) {
        is UpdateBannerState.Available -> {
            TextButton(onClick = onDownload) {
                Text("更新", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        is UpdateBannerState.Downloading -> {
            Box(modifier = Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
            }
        }

        is UpdateBannerState.ReadyToInstall -> {
            TextButton(onClick = onInstall) {
                Text("安装", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        is UpdateBannerState.NeedPermission -> {
            // 等待授权中不显示按钮，避免用户以为要再点一次；
            // 从授权页空手回来时才给出「去授权」重新尝试。
            if (!state.waiting) {
                TextButton(onClick = onOpenPermission) {
                    Text("去授权", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        is UpdateBannerState.Failed -> {
            TextButton(onClick = onDownload) {
                Text("重试", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        UpdateBannerState.Hidden -> Unit
    }
}

private fun bannerTitle(state: UpdateBannerState): String = when (state) {
    is UpdateBannerState.Available -> "发现新版本 ${state.versionName}"
    is UpdateBannerState.Downloading -> "正在下载更新"
    is UpdateBannerState.ReadyToInstall -> "更新已下载"
    is UpdateBannerState.NeedPermission ->
        if (state.waiting) "等待安装授权" else "还需要安装权限"
    is UpdateBannerState.Failed -> state.message
    UpdateBannerState.Hidden -> ""
}

private fun bannerSubtitle(state: UpdateBannerState): String? = when (state) {
    is UpdateBannerState.Available ->
        state.changelog.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
    is UpdateBannerState.Downloading ->
        if (state.percent >= 0) "${state.versionName}　${state.percent}%" else state.versionName
    is UpdateBannerState.ReadyToInstall -> "点右侧「安装」完成升级"
    is UpdateBannerState.NeedPermission ->
        if (state.waiting) UpdatePermissionMessages.WAITING else UpdatePermissionMessages.STILL_DENIED
    is UpdateBannerState.Failed -> "点击「重试」重新下载"
    UpdateBannerState.Hidden -> null
}
