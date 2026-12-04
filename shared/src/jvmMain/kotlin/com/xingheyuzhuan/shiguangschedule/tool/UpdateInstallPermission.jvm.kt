package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.runtime.Composable

 * 所以这里只把内容原样渲染，不做任何前后台感知。
/** 桌面端无 Android APK 安装授权流程。 */
@Composable
internal actual fun UpdateInstallPermissionEffect(onResumed: () -> Unit) = Unit
