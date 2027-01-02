package com.zhige.app.feature.me

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zhige.app.core.network.ReadProgressSummaryVo
import com.zhige.app.core.network.UserProfileVo
import com.zhige.app.data.local.UserPreferencesStore
import com.zhige.app.data.repository.AuthRepository
import com.zhige.app.data.repository.CacheStats
import com.zhige.app.data.repository.PortalRepository
import com.zhige.app.ui.theme.ReaderFontScale
import com.zhige.app.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 「我的」与设置页面 UI 状态模型。
 */
data class MeUiState(
    val user: UserProfileVo? = null,
    val progressSummary: ReadProgressSummaryVo? = null,
    val cacheStats: CacheStats = CacheStats(0, 0L),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val fontScale: ReaderFontScale = ReaderFontScale.MEDIUM,
    val busy: Boolean = false,
    val feedbackMessage: String? = null,
)

/**
 * 「我的」页面 ViewModel：管理个人资料更新、修改密码、阅读进度汇总、主题字号偏好及离线缓存清理。
 *
 * @property authRepository   认证与账号仓库
 * @property portalRepository 门户与缓存仓库
 * @property preferencesStore 本地外观偏好存储器
 */
class MeViewModel(
    private val authRepository: AuthRepository,
    private val portalRepository: PortalRepository,
    private val preferencesStore: UserPreferencesStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MeUiState())

    /** 对外暴露的只读状态流。 */
    val uiState: StateFlow<MeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.sessionFlow.collect { session ->
                _uiState.update { it.copy(user = session?.user) }
            }
        }
        viewModelScope.launch {
            preferencesStore.preferencesFlow.collect { prefs ->
                _uiState.update {
                    it.copy(
                        themeMode = prefs.themeMode,
                        fontScale = prefs.readerFontScale,
                    )
                }
            }
        }
        refreshStats()
    }

    /**
     * 刷新个人资料、阅读进度汇总与离线缓存占用统计。
     */
    fun refreshStats() {
        viewModelScope.launch {
            val stats = portalRepository.getCacheStats()
            val cachedProgress = portalRepository.readCachedProgressSummary()
            _uiState.update { it.copy(cacheStats = stats, progressSummary = cachedProgress ?: it.progressSummary) }

            runCatching { authRepository.refreshMe() }
            runCatching { portalRepository.refreshProgressSummary() }.onSuccess { summary ->
                _uiState.update { it.copy(progressSummary = summary) }
            }
        }
    }

    /**
     * 切换主题显示模式。
     *
     * @param mode 目标主题模式
     */
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesStore.setThemeMode(mode) }
    }

    /**
     * 切换正文阅读字号档位。
     *
     * @param scale 目标字号档位
     */
    fun setFontScale(scale: ReaderFontScale) {
        viewModelScope.launch { preferencesStore.setReaderFontScale(scale) }
    }

    /**
     * 提交个人资料修改（昵称、简介与头像链接）。
     */
    fun updateProfile(nickname: String, bio: String, avatarUrl: String) {
        if (nickname.isBlank()) {
            _uiState.update { it.copy(feedbackMessage = "昵称不能为空") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            runCatching {
                authRepository.updateProfile(nickname, bio, avatarUrl)
            }.onSuccess {
                _uiState.update { it.copy(busy = false, feedbackMessage = "个人资料已更新") }
            }.onFailure { err ->
                _uiState.update { it.copy(busy = false, feedbackMessage = err.message ?: "更新个人资料失败") }
            }
        }
    }

    /**
     * 提交修改密码操作（成功后将自动清空本地会话并返回登录页）。
     */
    fun changePassword(oldPassword: String, newPassword: String, confirmPassword: String) {
        when {
            oldPassword.isBlank() -> {
                _uiState.update { it.copy(feedbackMessage = "请输入原密码") }
                return
            }
            newPassword.length < 6 -> {
                _uiState.update { it.copy(feedbackMessage = "新密码长度不能少于 6 位") }
                return
            }
            newPassword != confirmPassword -> {
                _uiState.update { it.copy(feedbackMessage = "两次输入的新密码不一致") }
                return
            }
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            runCatching {
                authRepository.changePassword(oldPassword, newPassword)
            }.onSuccess {
                _uiState.update { it.copy(busy = false, feedbackMessage = "密码已修改，请重新登录") }
            }.onFailure { err ->
                _uiState.update { it.copy(busy = false, feedbackMessage = err.message ?: "修改密码失败") }
            }
        }
    }

    /**
     * 清空全部离线缓存并刷新占用统计。
     */
    fun clearOfflineCaches() {
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            portalRepository.clearAllOfflineCaches()
            val stats = portalRepository.getCacheStats()
            _uiState.update {
                it.copy(
                    busy = false,
                    cacheStats = stats,
                    feedbackMessage = "已清空全部离线文章、AI 历史与图片缓存",
                )
            }
        }
    }

    /**
     * 退出当前登录账号。
     */
    fun logout() {
        viewModelScope.launch {
            authRepository.logout()
        }
    }

    /**
     * 消费提示消息，避免重复弹窗。
     */
    fun consumeFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }
}
