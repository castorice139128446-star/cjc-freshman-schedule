package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.runtime.Composable

/**
 * iOS 不支持应用内安装 APK（[PlatformUpdateStrategy.isUpdateSupported] 为 false），
 * 因此这里只渲染内容，不做任何前后台感知。
 */
@Composable
actual fun UpdateInstallPermissionEffect(
    onResumed: suspend () -> Unit,
    content: @Composable () -> Unit
) {
    content()
}
