package com.zhige.app.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zhige.app.core.network.InitialCredentialsRequest
import com.zhige.app.core.network.SiteInfoVo
import com.zhige.app.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 登录页 UI 状态模型。
 *
 * @property siteInfo   站点基础品牌信息（名称与标语）
 * @property account    用户输入的账号或邮箱
 * @property password   用户输入的密码
 * @property submitting 是否正在提交登录请求
 * @property error      中文错误提示文案
 */
data class LoginUiState(
    val siteInfo: SiteInfoVo = SiteInfoVo(title = "知阁", tagline = "个人笔记与技术知识库"),
    val account: String = "",
    val password: String = "",
    val submitting: Boolean = false,
    val error: String? = null,
)

/**
 * 登录页面状态管理 ViewModel。
 *
 * @property authRepository 认证仓库
 */
class LoginViewModel(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())

    /** 对外暴露的只读登录页状态流。 */
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    init {
        loadSiteInfo()
    }

    /**
     * 拉取登录页所需的站点品牌名称与标语。
     */
    private fun loadSiteInfo() {
        viewModelScope.launch {
            val info = authRepository.fetchPublicSiteInfo()
            _uiState.update { it.copy(siteInfo = info) }
        }
    }

    /**
     * 更新账号输入框文本并清空旧错误提示。
     *
     * @param value 最新账号文本
     */
    fun onAccountChange(value: String) {
        _uiState.update { it.copy(account = value, error = null) }
    }

    /**
     * 更新密码输入框文本并清空旧错误提示。
     *
     * @param value 最新密码文本
     */
    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(password = value, error = null) }
    }

    /**
     * 校验输入并发起登录请求，成功后登录态由根组件监听自动跳转。
     */
    fun submitLogin() {
        val current = _uiState.value
        if (current.submitting) return
        if (current.account.isBlank()) {
            _uiState.update { it.copy(error = "请输入用户名或邮箱") }
            return
        }
        if (current.password.isBlank()) {
            _uiState.update { it.copy(error = "请输入登录密码") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(submitting = true, error = null) }
            runCatching {
                authRepository.login(current.account, current.password)
            }.onSuccess {
                _uiState.update { it.copy(submitting = false, password = "") }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        submitting = false,
                        error = err.message ?: "登录失败，请检查账号和密码",
                    )
                }
            }
        }
    }
}

/**
 * 首次登录强制修改默认凭证页面状态。
 */
data class InitialCredentialsUiState(
    val currentPassword: String = "",
    val username: String = "",
    val email: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val submitting: Boolean = false,
    val error: String? = null,
)

/**
 * 首次登录强制改密与初始化账号 ViewModel。
 *
 * @property authRepository 认证仓库
 */
class InitialCredentialsViewModel(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(InitialCredentialsUiState())

    /** 对外暴露的只读初始化凭证表单状态流。 */
    val uiState: StateFlow<InitialCredentialsUiState> = _uiState.asStateFlow()

    /** 更新表单字段值。 */
    fun updateForm(transform: (InitialCredentialsUiState) -> InitialCredentialsUiState) {
        _uiState.update { transform(it).copy(error = null) }
    }

    /**
     * 校验全部字段规则并提交首次凭证初始化请求。
     */
    fun submit() {
        val s = _uiState.value
        if (s.submitting) return
        when {
            s.currentPassword.isBlank() -> {
                _uiState.update { it.copy(error = "请输入当前默认密码") }
                return
            }
            !Regex("^[a-zA-Z0-9_-]{3,32}$").matches(s.username.trim()) -> {
                _uiState.update { it.copy(error = "用户名需为 3~32 位字母、数字、下划线或短横线") }
                return
            }
            !s.email.trim().contains("@") -> {
                _uiState.update { it.copy(error = "请输入有效的电子邮箱地址") }
                return
            }
            s.newPassword.length < 8 -> {
                _uiState.update { it.copy(error = "新密码长度不能少于 8 位") }
                return
            }
            s.newPassword != s.confirmPassword -> {
                _uiState.update { it.copy(error = "两次输入的新密码不一致") }
                return
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(submitting = true, error = null) }
            runCatching {
                authRepository.completeInitialCredentials(
                    InitialCredentialsRequest(
                        currentPassword = s.currentPassword,
                        username = s.username.trim(),
                        email = s.email.trim(),
                        newPassword = s.newPassword,
                    ),
                )
            }.onSuccess {
                _uiState.update { it.copy(submitting = false) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        submitting = false,
                        error = err.message ?: "提交失败，请检查表单内容",
                    )
                }
            }
        }
    }

    /**
     * 退出当前尚未完成初始化的默认账号。
     */
    fun logout() {
        viewModelScope.launch {
            authRepository.logout()
        }
    }
}
