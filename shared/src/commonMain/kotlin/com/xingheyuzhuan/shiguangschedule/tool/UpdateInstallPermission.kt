package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.runtime.Composable

/**
 * 「安装未知应用」授权流程的跨平台挂钩（commonMain 声明，各平台各自实现）。
 *
 * 场景：用户点「更新」→ 包已下载好 → App 自动跳到系统授权页。
 * 用户从系统设置返回 App 时（Android 上是 ON_RESUME），需要有个东西把 UI 叫醒，
 * 让它重新检查权限并自动拉起安装器。
 *
 * [onResumed] 只在「用户从别处回到本 App」时触发，首次进入页面的那次不触发，
 * 所以不会出现「一进页面就弹安装器」的问题；是否真的安装由调用方按自己的
 * 「正在等待授权」状态决定。
 *
 * @param onResumed 回到前台时的回调（挂起函数，Android 上由普通协程派发）
 * @param content 需要感知「回到前台」的界面内容
 */
@Composable
expect fun UpdateInstallPermissionEffect(
    onResumed: suspend () -> Unit,
    content: @Composable () -> Unit
)
