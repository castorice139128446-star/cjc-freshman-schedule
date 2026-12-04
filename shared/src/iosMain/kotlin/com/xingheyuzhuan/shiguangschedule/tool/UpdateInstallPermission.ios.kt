package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.runtime.Composable

 * 因此这里只渲染内容，不做任何前后台感知。
/** iOS 暂无应用内 APK 安装流程。 */
@Composable
internal actual fun UpdateInstallPermissionEffect(onResumed: () -> Unit) = Unit
