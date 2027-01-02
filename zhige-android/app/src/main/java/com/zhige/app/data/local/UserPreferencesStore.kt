package com.zhige.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.zhige.app.core.network.NetworkFactory
import com.zhige.app.ui.theme.ReaderFontScale
import com.zhige.app.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "zhige_user_prefs",
)

/**
 * 用户外观与阅读偏好快照。
 *
 * @property themeMode       主题显示模式（跟随系统/亮色/暗黑）
 * @property readerFontScale 阅读字号档位（小/标准/大）
 * @property searchHistory   最近搜索历史关键词列表（按时间倒序，最多 12 条）
 */
data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val readerFontScale: ReaderFontScale = ReaderFontScale.MEDIUM,
    val searchHistory: List<String> = emptyList(),
)

/**
 * 非敏感应用偏好设置存储器（主题、正文字号与最近搜索历史）。
 *
 * @param context 应用级上下文
 * @param json    JSON 序列化器
 */
class UserPreferencesStore(
    private val context: Context,
    private val json: Json = NetworkFactory.appJson,
) {

    /**
     * 持续观察用户偏好变化。
     */
    val preferencesFlow: Flow<UserPreferences> = context.userPreferencesDataStore.data.map { prefs ->
        val history = prefs[KEY_SEARCH_HISTORY]?.let { raw ->
            runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
        }.orEmpty()
        UserPreferences(
            themeMode = ThemeMode.fromKey(prefs[KEY_THEME_MODE]),
            readerFontScale = ReaderFontScale.fromKey(prefs[KEY_FONT_SCALE]),
            searchHistory = history,
        )
    }

    /**
     * 持久化更新主题模式。
     *
     * @param mode 目标主题模式
     */
    suspend fun setThemeMode(mode: ThemeMode) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.storageKey
        }
    }

    /**
     * 持久化更新正文阅读字号档位。
     *
     * @param scale 目标字号档位
     */
    suspend fun setReaderFontScale(scale: ReaderFontScale) {
        context.userPreferencesDataStore.edit { prefs ->
            prefs[KEY_FONT_SCALE] = scale.storageKey
        }
    }

    /**
     * 追加一条搜索历史关键词（自动去重并保留最近 12 条）。
     *
     * @param keyword 搜索词
     */
    suspend fun recordSearchKeyword(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return
        context.userPreferencesDataStore.edit { prefs ->
            val current = prefs[KEY_SEARCH_HISTORY]?.let { raw ->
                runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
            }.orEmpty()
            val updated = (listOf(trimmed) + current.filterNot { it.equals(trimmed, ignoreCase = true) })
                .take(MAX_HISTORY_COUNT)
            prefs[KEY_SEARCH_HISTORY] = json.encodeToString(updated)
        }
    }

    /**
     * 清空全部本地搜索历史。
     */
    suspend fun clearSearchHistory() {
        context.userPreferencesDataStore.edit { prefs ->
            prefs.remove(KEY_SEARCH_HISTORY)
        }
    }

    companion object {
        private const val MAX_HISTORY_COUNT = 12
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_FONT_SCALE = stringPreferencesKey("reader_font_scale")
        private val KEY_SEARCH_HISTORY = stringPreferencesKey("search_history_json")
    }
}
