package com.xingheyuzhuan.shiguangschedule.ui.gate

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.repository.CredentialRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.koinInject
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.account_circle_24px

/**
 * 启动门禁页：打开 App 先填教务账号密码。
 *
 * 设计取舍：
 * - 主按钮「进入并自动登录」→ 保存凭据 + 打开教务系统 + 自动填充登录
 * - **保留一个「跳过，直接看课表」**：教务系统维护 / 断网 / 改密码时，
 *   否则用户会被锁在 App 外面，连已导入的课表都看不了。
 *
 * @param onProceed 凭据已保存，可以进入应用（会带上去自动登录）
 * @param onSkip 不填，直接看课表
 */
@Composable
fun CredentialGateScreen(
    onProceed: () -> Unit,
    onSkip: () -> Unit,
    credentialRepository: CredentialRepository = koinInject()
) {
    val scope = rememberCoroutineScope()

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    // 仅新账号默认开启，已有账号沿用保存的选择。
    var loaded by remember { mutableStateOf(false) }
    var autoFill by remember { mutableStateOf(true) }
    var autoSubmit by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // 返回重填时自动回填上次输入过的学号（密码不回显，方便用户快速修改密码或核对学号）
    LaunchedEffect(Unit) {
        val savedUser = credentialRepository.usernameFlow.first()
        if (savedUser.isNotBlank()) {
            if (username.isBlank()) username = savedUser
            autoFill = credentialRepository.isAutoFillEnabledFlow.first()
            autoSubmit = credentialRepository.isAutoSubmitFlow.first()
        }
        loaded = true
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(72.dp))

            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        RoundedCornerShape(20.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = vectorResource(Res.drawable.account_circle_24px),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp)
                )
            }

            Spacer(Modifier.height(20.dp))

            Text(
                text = "登录教务系统",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = "填写一次，之后自动登录并导入课表",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(36.dp))

            OutlinedTextField(
                value = username,
                onValueChange = {
                    username = it
                    errorText = null
                },
                label = { Text("学号") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(14.dp))

            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    errorText = null
                },
                label = { Text("密码") },
                // 用占位提示说明密码格式（避免把 label 撑得过长）
                placeholder = { Text("cjxy+身份证后6位") },
                supportingText = { Text("密码格式：cjxy+身份证后6位") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(20.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("自动填充账号密码", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                    Switch(checked = autoFill, enabled = loaded && !isSaving, onCheckedChange = { autoFill = it })
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("自动点击登录", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "若教务有验证码，需要你手动补一次",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = autoSubmit, enabled = loaded && !isSaving, onCheckedChange = { autoSubmit = it })
                }
            }

            errorText?.let {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(28.dp))

            Button(
                onClick = {
                    if (username.isBlank() || password.isBlank()) {
                        errorText = "请把账号和密码都填上"
                        return@Button
                    }
                    isSaving = true
                    scope.launch {
                        try {
                            if (credentialRepository.saveCredential(username.trim(), password)) {
                                credentialRepository.setEnabled(autoFill)
                                credentialRepository.setAutoSubmit(autoSubmit)
                                onProceed()
                            } else {
                                errorText = "保存失败，请重试"
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            errorText = "保存失败，请重试"
                        } finally {
                            isSaving = false
                        }
                    }
                },
                enabled = loaded && !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text("进入并自动登录", fontSize = 16.sp)
            }

            Spacer(Modifier.height(10.dp))

            TextButton(onClick = onSkip, enabled = !isSaving) {
                Text(
                    text = "跳过，直接看课表",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(24.dp))

            Text(
                text = "密码使用手机系统级密钥加密后保存在本机，不会上传服务器。\n可在「设置 → 教务自动登录」里随时修改或清除。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 17.sp
            )

            Spacer(Modifier.height(40.dp))
        }
    }
}
