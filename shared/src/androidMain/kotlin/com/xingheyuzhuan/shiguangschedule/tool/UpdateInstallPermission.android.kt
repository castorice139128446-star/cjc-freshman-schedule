package com.xingheyuzhuan.shiguangschedule.tool

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Android 实现通过 ON_RESUME 在系统授权页返回后检查权限。
 */
@Composable
internal actual fun UpdateInstallPermissionEffect(onResumed: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnResumed by rememberUpdatedState(onResumed)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // 注册到已经 RESUMED 的重建宿主也会同步收到此事件。
                currentOnResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
}
