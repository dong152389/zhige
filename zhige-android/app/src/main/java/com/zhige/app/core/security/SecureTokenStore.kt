package com.zhige.app.core.security

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.zhige.app.core.log.ZhiGeLog
import com.zhige.app.core.network.UserProfileVo
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 本地持久化会话快照，封装访问令牌、刷新令牌及当前登录用户资料。
 *
 * @property accessToken  短期 Bearer JWT 访问令牌
 * @property refreshToken 长期轮换刷新令牌
 * @property user         当前用户资料快照
 */
data class StoredSession(
    val accessToken: String,
    val refreshToken: String,
    val user: UserProfileVo?,
)

/**
 * 令牌与登录态存储抽象接口，便于生产环境加密存储与单元测试内存注入。
 */
interface TokenStorage {

    /**
     * 观察当前持久化会话变化。
     */
    val sessionFlow: Flow<StoredSession?>

    /**
     * 挂起读取当前存储的完整会话快照。
     *
     * @return 若已登录则返回 [StoredSession]，否则返回 `null`
     */
    suspend fun readSession(): StoredSession?

    /**
     * 写入或轮换双 Token 及用户资料快照。
     *
     * @param accessToken  新访问令牌
     * @param refreshToken 新刷新令牌
     * @param user         当前用户资料
     */
    suspend fun saveSession(accessToken: String, refreshToken: String, user: UserProfileVo?)

    /**
     * 仅更新本地缓存的用户资料（不改动现有双 Token）。
     *
     * @param user 更新后的用户资料
     */
    suspend fun updateUser(user: UserProfileVo)

    /**
     * 清空全部本地登录凭证与用户资料。
     */
    suspend fun clearSession()
}

private val Context.secureAuthDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "zhige_secure_auth",
)

/**
 * 基于 Android Keystore + Google Tink AEAD 的加密 DataStore 令牌存储器。
 *
 * 所有访问令牌、刷新令牌与用户资料在落盘前均通过 AES256-GCM 加密，密钥托管在硬件级 Android Keystore。
 *
 * @param context 应用级上下文
 * @param json    全局 Kotlinx Serialization JSON 解析器
 */
class SecureTokenStore(
    private val context: Context,
    private val json: Json,
) : TokenStorage {

    private val aead: Aead by lazy { createAead(context) }

    override val sessionFlow: Flow<StoredSession?> = context.secureAuthDataStore.data.map { prefs ->
        decodeSession(prefs)
    }

    override suspend fun readSession(): StoredSession? {
        val prefs = context.secureAuthDataStore.data.first()
        return decodeSession(prefs)
    }

    override suspend fun saveSession(
        accessToken: String,
        refreshToken: String,
        user: UserProfileVo?,
    ) {
        context.secureAuthDataStore.edit { prefs ->
            prefs[KEY_ACCESS_TOKEN] = encryptString(accessToken)
            prefs[KEY_REFRESH_TOKEN] = encryptString(refreshToken)
            if (user != null) {
                prefs[KEY_USER_JSON] = encryptString(json.encodeToString(user))
            }
        }
        ZhiGeLog.i(TAG, "已安全加密保存登录双 Token 与用户资料")
    }

    override suspend fun updateUser(user: UserProfileVo) {
        context.secureAuthDataStore.edit { prefs ->
            prefs[KEY_USER_JSON] = encryptString(json.encodeToString(user))
        }
        ZhiGeLog.d(TAG, "已更新本地加密用户资料缓存")
    }

    override suspend fun clearSession() {
        context.secureAuthDataStore.edit { prefs ->
            prefs.remove(KEY_ACCESS_TOKEN)
            prefs.remove(KEY_REFRESH_TOKEN)
            prefs.remove(KEY_USER_JSON)
        }
        ZhiGeLog.i(TAG, "已清空本地加密登录凭证")
    }

    /**
     * 从加密 Preferences 中还原会话快照；若密钥异常损坏则安全返回空并触发重新登录。
     *
     * @param prefs DataStore 键值快照
     * @return 解密后的 [StoredSession] 或 `null`
     */
    private fun decodeSession(prefs: Preferences): StoredSession? {
        val encAccess = prefs[KEY_ACCESS_TOKEN] ?: return null
        val encRefresh = prefs[KEY_REFRESH_TOKEN] ?: return null
        val access = decryptString(encAccess) ?: return null
        val refresh = decryptString(encRefresh) ?: return null
        if (access.isBlank() || refresh.isBlank()) return null
        val user = prefs[KEY_USER_JSON]
            ?.let(::decryptString)
            ?.let { raw ->
                runCatching { json.decodeFromString<UserProfileVo>(raw) }.getOrNull()
            }
        return StoredSession(
            accessToken = access,
            refreshToken = refresh,
            user = user,
        )
    }

    /**
     * 使用 Tink AEAD 对明文字符串加密并编码为 Base64。
     *
     * @param plain 明文字符串
     * @return Base64 密文
     */
    private fun encryptString(plain: String): String {
        val cipherBytes = aead.encrypt(
            plain.toByteArray(StandardCharsets.UTF_8),
            ASSOCIATED_DATA,
        )
        return Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
    }

    /**
     * 将 Base64 密文解密回明文字符串。
     *
     * @param cipherBase64 Base64 密文
     * @return 解密后的明文，失败时返回 `null`
     */
    private fun decryptString(cipherBase64: String): String? {
        return try {
            val cipherBytes = Base64.decode(cipherBase64, Base64.NO_WRAP)
            val plainBytes = aead.decrypt(cipherBytes, ASSOCIATED_DATA)
            String(plainBytes, StandardCharsets.UTF_8)
        } catch (ex: Exception) {
            ZhiGeLog.w(TAG, "本地密文解密失败，可能需要重新登录：${ex.message}", ex)
            null
        }
    }

    /**
     * 初始化 Android Keystore 托管的 Tink AES256-GCM AEAD 实例。
     *
     * @param context 应用上下文
     * @return 可用的 [Aead] 加密器
     */
    private fun createAead(context: Context): Aead {
        AeadConfig.register()
        val keysetHandle = AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, PREF_FILE_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
        return keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    companion object {
        private const val TAG = "知阁安全存储"
        private const val KEYSET_NAME = "zhige_master_keyset"
        private const val PREF_FILE_NAME = "zhige_tink_keyset_prefs"
        private const val MASTER_KEY_URI = "android-keystore://zhige_tink_master_key"
        private val ASSOCIATED_DATA = "zhige-android-v2-auth".toByteArray(StandardCharsets.UTF_8)

        private val KEY_ACCESS_TOKEN = stringPreferencesKey("enc_access_token")
        private val KEY_REFRESH_TOKEN = stringPreferencesKey("enc_refresh_token")
        private val KEY_USER_JSON = stringPreferencesKey("enc_user_json")
    }
}
