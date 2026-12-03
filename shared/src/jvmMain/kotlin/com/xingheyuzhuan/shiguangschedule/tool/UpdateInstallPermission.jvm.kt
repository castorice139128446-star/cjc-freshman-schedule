package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.runtime.Composable

/**
 * 桌面端（JVM）没有「安装未知应用」这一步（更新走的是 pc 端自己的流程），
 * 所以这里只把内容原样渲染，不做任何前后台感知。
 */
@Composable
actual fun UpdateInstallPermissionEffect(
    onResumed: suspend () -> Unit,
    content: @Composable () -> Unit
) {
    content()
}
