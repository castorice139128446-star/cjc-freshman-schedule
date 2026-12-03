package com.xingheyuzhuan.shiguangschedule.ui.settings.credential

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.xingheyuzhuan.shiguangschedule.data.repository.CredentialRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.koinInject
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.arrow_back_24px

/**
 * 教务账号自动填充设置。
 *
 * 让用户不必每次导入课表都重新输入学号密码：
 * 保存一次，之后打开教务登录页自动填好表单。
 *
 * 安全说明（界面里也会告知用户）：
 * - 密码用 Android Keystore 保护的密钥加密后存储在本地
 * - 不上传服务器、不写入备份文件
 * - 可随时在这里一键清除
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CredentialSettingsScreen(
    onBack: () -> Unit,
    credentialRepository: CredentialRepository = koinInject()
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(false) }
    var autoSubmit by remember { mutableStateOf(false) }
    var isReady by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    // 读取已保存的账号与开关状态（密码只做占位提示，不回显明文）
    LaunchedEffect(Unit) {
        username = credentialRepository.usernameFlow.first()
        enabled = credentialRepository.isAutoFillEnabledFlow.first()
        autoSubmit = credentialRepository.isAutoSubmitFlow.first()
        isReady = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("教务账号自动填充") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.arrow_back_24px),
                            contentDescription = "返回"
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        if (!isReady) {
            Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(12.dp))

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "启用后，打开教务系统登录页会自动填好账号密码，不用每次重打。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "密码使用手机系统级密钥（Android Keystore）加密后保存在本机，不会上传服务器，也不会写进备份文件。可随时一键清除。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("学号") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("密码") },
                placeholder = { Text("cjxy+身份证后6位") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            Text(
                text = "留空密码则保留原先保存的密码不变",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(20.dp))

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("启用自动填充", fontWeight = FontWeight.SemiBold)
                            Text(
                                "打开教务页时自动填好表单",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { checked ->
                                enabled = checked
                                scope.launch { credentialRepository.setEnabled(checked) }
                            }
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("填完自动提交", fontWeight = FontWeight.SemiBold)
                            Text(
                                "开启后会替你点「登录」，请确认账号密码无误再开启",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoSubmit,
                            onCheckedChange = { checked ->
                                autoSubmit = checked
                                scope.launch { credentialRepository.setAutoSubmit(checked) }
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = {
                    if (username.isBlank()) {
                        scope.launch { snackbarHostState.showSnackbar("请先填写学号 / 账号") }
                        return@Button
                    }
                    isSaving = true
                    scope.launch {
                        val ok = if (password.isNotBlank()) {
                            credentialRepository.saveCredential(username, password)
                        } else {
                            // 只改账号，保留原密码
                            credentialRepository.updateUsername(username)
                            credentialRepository.setEnabled(enabled)
                            true
                        }
                        isSaving = false
                        if (ok) {
                            password = ""
                            snackbarHostState.showSnackbar("已保存")
                        } else {
                            snackbarHostState.showSnackbar("保存失败，请重试")
                        }
                    }
                },
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isSaving) "保存中…" else "保存")
            }

            Spacer(Modifier.height(12.dp))

            OutlinedButton(
                onClick = { showClearConfirm = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("清除已保存的账号密码")
            }

            Spacer(Modifier.height(32.dp))
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("确认清除？") },
            text = { Text("将删除本机保存的教务账号与密码，且不再自动填充。此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    scope.launch {
                        credentialRepository.clear()
                        username = ""
                        password = ""
                        enabled = false
                        autoSubmit = false
                        snackbarHostState.showSnackbar("已清除")
                    }
                }) { Text("清除") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            }
        )
    }
}
