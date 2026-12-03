package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.xingheyuzhuan.shiguangschedule.tool.SecureCrypto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single

/**
 * 教务系统登录凭据。
 *
 * @param username 账号（学号）
 * @param password 明文密码，仅在内存中短暂存在
 * @param enabled 是否启用自动填充
 */
data class Credential(
    val username: String,
    val password: String,
    val enabled: Boolean
)

/**
 * 登录凭据仓库。
 *
 * 安全设计：
 * - 密码用 [SecureCrypto] 加密后才落盘，密钥存放在 **Android Keystore**（系统级，不进 App 备份）
 * - DataStore 文件里只有密文与 IV，直接拷走文件也解不开
 * - 只存一份"当前账号"，不保存历史、不联网上传
 */
@Single
class CredentialRepository(
    @Named("Credential") private val dataStore: DataStore<Preferences>,
    private val secureCrypto: SecureCrypto
) {

    private object Keys {
        val USERNAME = stringPreferencesKey("edu_username")
        val ENCRYPTED_PASSWORD = stringPreferencesKey("edu_password_enc")
        val CRYPTO_IV = stringPreferencesKey("edu_password_iv")
        val ENABLED = booleanPreferencesKey("edu_autofill_enabled")
        val AUTO_SUBMIT = booleanPreferencesKey("edu_auto_submit")
    }

    /** 是否启用自动填充（供 WebView 注入时快速判断） */
    val isAutoFillEnabledFlow: Flow<Boolean> = dataStore.data.map { it[Keys.ENABLED] ?: false }

    /** 是否填完自动提交 */
    val isAutoSubmitFlow: Flow<Boolean> = dataStore.data.map { it[Keys.AUTO_SUBMIT] ?: false }

    /** 账号（明文，用于界面回显） */
    val usernameFlow: Flow<String> = dataStore.data.map { it[Keys.USERNAME] ?: "" }

    val enabledFlow: Flow<Boolean> = isAutoFillEnabledFlow

    /** 读取完整凭据（解密密码）。未保存或不完整时返回 null */
    suspend fun getCredential(): Credential? {
        val prefs = dataStore.data.firstOrNull() ?: return null
        val enabled = prefs[Keys.ENABLED] ?: false
        if (!enabled) return null

        val username = prefs[Keys.USERNAME].orEmpty()
        val encrypted = prefs[Keys.ENCRYPTED_PASSWORD]
        val iv = prefs[Keys.CRYPTO_IV]
        if (username.isBlank() || encrypted.isNullOrBlank() || iv.isNullOrBlank()) return null

        val password = secureCrypto.decrypt(encrypted, iv) ?: return null
        return Credential(username = username, password = password, enabled = true)
    }

    /** 保存凭据（密码加密后落盘） */
    suspend fun saveCredential(username: String, password: String): Boolean {
        val crypto = secureCrypto.encrypt(password) ?: return false
        dataStore.edit { prefs ->
            prefs[Keys.USERNAME] = username.trim()
            prefs[Keys.ENCRYPTED_PASSWORD] = crypto.encryptedData
            prefs[Keys.CRYPTO_IV] = crypto.iv
            prefs[Keys.ENABLED] = true
        }
        return true
    }

    /** 只更新账号（不改密码） */
    suspend fun updateUsername(username: String) {
        dataStore.edit { it[Keys.USERNAME] = username.trim() }
    }

    suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.ENABLED] = enabled }
    }

    suspend fun setAutoSubmit(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_SUBMIT] = enabled }
    }

    /** 清空凭据（连同密文一起删除） */
    suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.USERNAME)
            prefs.remove(Keys.ENCRYPTED_PASSWORD)
            prefs.remove(Keys.CRYPTO_IV)
            prefs[Keys.ENABLED] = false
            prefs[Keys.AUTO_SUBMIT] = false
        }
    }

    /** 是否已经保存过可用的凭据 */
    suspend fun hasCredential(): Boolean {
        val prefs = dataStore.data.firstOrNull() ?: return false
        return !prefs[Keys.USERNAME].isNullOrBlank() &&
            !prefs[Keys.ENCRYPTED_PASSWORD].isNullOrBlank()
    }
}
