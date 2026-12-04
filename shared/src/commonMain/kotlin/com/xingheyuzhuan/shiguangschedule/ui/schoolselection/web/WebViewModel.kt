package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingheyuzhuan.shiguangschedule.data.repository.AppSettingsRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CourseConversionRepository
import com.xingheyuzhuan.shiguangschedule.data.repository.CredentialRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import okio.FileSystem
import okio.Path
import org.koin.core.annotation.KoinViewModel
import org.koin.core.annotation.Named

@KoinViewModel
class WebViewModel(
    val courseConversionRepository: CourseConversionRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val credentialRepository: CredentialRepository,
    @Named("FilesDir") val filesDir: Path,
    val fileSystem: FileSystem
) : ViewModel() {
    val isDeveloperModeEnabled: StateFlow<Boolean> = appSettingsRepository.getAppSettings()
        .map { it.developerModeEnabled }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    /**
     * 取「登录表单自动填充」脚本。
     *
     * 未启用自动填充、或没保存过凭据时返回 null（调用方据此跳过注入）。
     */
    internal suspend fun buildAutoFillScript(policy: SchoolWebPolicy, pageUrl: String): String? {
        val credential = credentialRepository.getCredential() ?: return null
        val autoSubmit = credentialRepository.isAutoSubmitFlow.first()
        return AutoFillScript.build(
            username = credential.username,
            password = credential.password,
            policy = policy,
            pageUrl = pageUrl,
            autoSubmit = autoSubmit
        )
    }

    /** 当前课表 ID，用于自动导入时写入 window.currentTableId */
    suspend fun getCurrentCourseTableId(): String? =
        appSettingsRepository.getAppSettings().first().currentCourseTableId
            .takeIf { it.isNotBlank() }
}
