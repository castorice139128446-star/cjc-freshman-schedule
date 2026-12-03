package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Android 实现：用生命周期观察者监听 ON_RESUME，用户从系统授权页回来时回调一次。
 *
 * 只看 ON_RESUME，不用 ActivityResultLauncher —— 跳系统设置页是拿不到 result 的。
 */
@Composable
actual fun UpdateInstallPermissionEffect(
    onResumed: suspend () -> Unit,
    content: @Composable () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    // 用 rememberUpdatedState 避免把回调写进 DisposableEffect 的 key
    // （否则每次重组都会重新注册观察者）
    val currentOnResumed by rememberUpdatedState(onResumed)

    // 回到前台的次数。挂载时观察者注册发生在 Lifecycle 已经 RESUMED 之后，
    // 所以这个初始值 0 天然代表「首次进入」，第一次真实的 ON_RESUME 才会变成 1。
    var resumedCount by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumedCount++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // 只处理「第二次及以后」的 ON_RESUME，即用户离开又回来的那一次
    LaunchedEffect(resumedCount) {
        if (resumedCount > 0) currentOnResumed()
    }

    content()
}
