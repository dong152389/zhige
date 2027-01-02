package com.zhige.app.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 后端统一响应包装体，对应 `com.zhige.common.api.Result`。
 *
 * @param T 业务负载数据类型
 * @property code      业务状态码（`0` 表示成功）
 * @property message   提示消息
 * @property data      业务数据负载
 * @property timestamp 服务端响应毫秒时间戳
 */
@Serializable
data class ResultEnvelope<T>(
    val code: Int = 0,
    val message: String = "",
    val data: T? = null,
    val timestamp: Long = 0L,
)

/**
 * 通用分页结果包装，对应 `com.zhige.common.api.PageVO`（用于 `/api/home/articles`）。
 *
 * @param T 单条记录类型
 * @property records 当前页数据列表
 * @property total   总记录数
 * @property page    当前页码（从 1 开始）
 * @property size    每页条数
 */
@Serializable
data class PageVo<T>(
    val records: List<T> = emptyList(),
    val total: Long = 0L,
    val page: Long = 1L,
    val size: Long = 12L,
)

/**
 * 业务接口异常，封装后端错误码与面向用户的中文错误描述。
 *
 * @property code 后端业务错误码或 HTTP 状态码
 * @property userMessage 面向界面展示的中文错误文案
 */
class ApiException(
    val code: Int,
    val userMessage: String,
    cause: Throwable? = null,
) : RuntimeException(userMessage, cause) {
    companion object {
        /** 未登录或访问令牌已过期。 */
        const val CODE_UNAUTHORIZED = 40101

        /** 刷新令牌无效或已被吊销。 */
        const val CODE_REFRESH_INVALID = 40102

        /** 账号已被封禁。 */
        const val CODE_ACCOUNT_BANNED = 40304

        /** 首次登录必须先修改默认用户名、邮箱与密码。 */
        const val CODE_CREDENTIALS_CHANGE_REQUIRED = 40306

        /** 触发反爬策略拦截。 */
        const val CODE_ANTI_CRAWL_BLOCKED = 40307

        /** IP 被风控封禁。 */
        const val CODE_ANTI_CRAWL_IP_BANNED = 40308

        /** 请求签名无效。 */
        const val CODE_ANTI_CRAWL_SIGNATURE_INVALID = 40309

        /** 请求防重放或时间戳偏移过大。 */
        const val CODE_ANTI_CRAWL_REPLAY_DETECTED = 40310

        /** AI 功能未启用。 */
        const val CODE_AI_DISABLED = 40311

        /** 请求频率超限。 */
        const val CODE_TOO_MANY_REQUESTS = 42901

        /** AI 请求频率超限。 */
        const val CODE_AI_RATE_LIMITED = 42904

        /**
         * 将后端错误码与原始提示转换为清晰友好的中文错误文案。
         *
         * @param code       业务错误码
         * @param rawMessage 后端返回的原始消息
         * @return 规范化中文提示文本
         */
        fun resolveFriendlyMessage(code: Int, rawMessage: String?): String {
            val trimmed = rawMessage?.trim().orEmpty()
            return when (code) {
                CODE_UNAUTHORIZED -> "登录状态已失效，请重新登录"
                CODE_REFRESH_INVALID -> "会话已过期，请重新登录"
                CODE_ACCOUNT_BANNED -> "当前账号已被禁用，请联系站长"
                CODE_CREDENTIALS_CHANGE_REQUIRED -> "首次登录请先修改默认账号与密码"
                CODE_ANTI_CRAWL_BLOCKED, CODE_ANTI_CRAWL_SIGNATURE_INVALID ->
                    "客户端签名校验未通过，请检查客户端配置与密钥"
                CODE_ANTI_CRAWL_REPLAY_DETECTED -> "设备时间与服务器偏差过大，请校准系统时间后重试"
                CODE_ANTI_CRAWL_IP_BANNED -> "当前网络请求异常受限，请稍后再试"
                CODE_TOO_MANY_REQUESTS, CODE_AI_RATE_LIMITED -> "请求过于频繁，请稍候再试"
                CODE_AI_DISABLED -> "站长暂未开启 AI 知识库问答功能"
                else -> trimmed.ifEmpty { "服务请求失败（错误码：$code）" }
            }
        }
    }
}

/**
 * 拆包后端统一响应体，业务码非 `0` 时统一抛出 [ApiException]。
 *
 * @param T 目标业务数据类型
 * @return 非空业务数据
 * @throws ApiException 当业务码非 `0` 或返回数据为空时抛出
 */
fun <T> ResultEnvelope<T>.requireData(): T {
    if (code != 0) {
        throw ApiException(code, ApiException.resolveFriendlyMessage(code, message))
    }
    return data ?: throw ApiException(code, "服务返回数据为空")
}

/**
 * 校验无数据负载的响应体是否成功，失败时抛出 [ApiException]。
 *
 * @throws ApiException 当业务码非 `0` 时抛出
 */
fun ResultEnvelope<Unit>.requireSuccess() {
    if (code != 0) {
        throw ApiException(code, ApiException.resolveFriendlyMessage(code, message))
    }
}

// ==================== 认证与用户 ====================

/**
 * 登录请求参数。
 *
 * @property account  用户名或邮箱
 * @property password 登录密码
 */
@Serializable
data class LoginRequest(
    val account: String,
    val password: String,
)

/**
 * 刷新令牌请求参数。
 *
 * @property refreshToken 当前有效的刷新令牌
 */
@Serializable
data class RefreshRequest(
    val refreshToken: String,
)

/**
 * 退出登录请求参数。
 *
 * @property refreshToken 待吊销的刷新令牌（可空）
 */
@Serializable
data class LogoutRequest(
    val refreshToken: String? = null,
)

/**
 * 登录或刷新令牌返回的双 Token 与用户信息。
 *
 * @property accessToken  短期访问令牌（Bearer JWT）
 * @property refreshToken 长期轮换刷新令牌
 * @property expiresIn    访问令牌有效期（秒）
 * @property user         当前登录用户资料
 */
@Serializable
data class AuthTokenVo(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long = 1800L,
    val user: UserProfileVo,
)

/**
 * 当前登录用户个人资料视图对象。
 *
 * @property id                    用户雪花 ID 字符串
 * @property username              登录用户名
 * @property email                 电子邮箱
 * @property nickname              展示昵称
 * @property avatarUrl             头像地址
 * @property bio                   个人简介
 * @property role                  角色标识（如 `ADMIN`、`USER`）
 * @property status                账号状态
 * @property mustChangeCredentials 是否强制要求完成首次凭证修改
 * @property createdAt             创建时间（ISO-8601 字符串）
 */
@Serializable
data class UserProfileVo(
    val id: String = "",
    val username: String = "",
    val email: String = "",
    val nickname: String = "",
    val avatarUrl: String = "",
    val bio: String = "",
    val role: String = "USER",
    val status: Int? = 1,
    val mustChangeCredentials: Boolean = false,
    val createdAt: String? = null,
)

/**
 * 修改个人资料请求参数。
 *
 * @property nickname  新昵称
 * @property bio       个人简介
 * @property avatarUrl 头像 URL
 */
@Serializable
data class UpdateProfileRequest(
    val nickname: String,
    val bio: String? = null,
    val avatarUrl: String? = null,
)

/**
 * 修改密码请求参数。
 *
 * @property oldPassword 原密码
 * @property newPassword 新密码（6..64 位）
 */
@Serializable
data class ChangePasswordRequest(
    val oldPassword: String,
    val newPassword: String,
)

/**
 * 首次登录强制初始化修改默认凭证请求参数。
 *
 * @property currentPassword 当前默认密码
 * @property username        新用户名（3..32 位字母数字下划线横线）
 * @property email           新邮箱
 * @property newPassword     新密码（8..64 位）
 */
@Serializable
data class InitialCredentialsRequest(
    val currentPassword: String,
    val username: String,
    val email: String,
    val newPassword: String,
)

// ==================== 站点与首页 ====================

/**
 * 站点基础品牌信息视图对象。
 *
 * @property title            站点名称
 * @property tagline          站点标语
 * @property uploadMaxImageMb 单图上传上限（MB）
 * @property ownerNickname    站长昵称
 * @property ownerAvatarUrl   站长头像地址
 * @property ownerBio         站长简介
 * @property navLinks         顶栏自定义外链列表
 * @property navSectionIds    顶栏自定义专题 ID 排序列表
 */
@Serializable
data class SiteInfoVo(
    val title: String = "知阁",
    val tagline: String = "",
    val uploadMaxImageMb: Int = 10,
    val ownerNickname: String = "",
    val ownerAvatarUrl: String = "",
    val ownerBio: String = "",
    val navLinks: List<SiteNavLinkVo> = emptyList(),
    val navSectionIds: List<String>? = null,
)

/**
 * 顶栏自定义外链项。
 *
 * @property title 外链标题
 * @property url   外链跳转地址
 */
@Serializable
data class SiteNavLinkVo(
    val title: String = "",
    val url: String = "",
)

/**
 * 首页聚合数据视图对象。
 *
 * @property site               站点基础信息
 * @property firstDocSlug       首篇可读文档 Slug
 * @property totalPublishedDocs 已发布可见文档总数
 * @property topCategories      顶层分类卡片列表
 * @property showcaseSections   专题导览面板数据列表
 * @property articleCategories  文章分类统计列表
 * @property tagCloud           高频标签云列表
 * @property recentDocs         最新文章列表
 */
@Serializable
data class HomeVo(
    val site: SiteInfoVo = SiteInfoVo(),
    val firstDocSlug: String? = null,
    val totalPublishedDocs: Int = 0,
    val topCategories: List<HomeCategoryVo> = emptyList(),
    val showcaseSections: List<HomeShowcaseSectionVo> = emptyList(),
    val articleCategories: List<TaxonomyCountVo> = emptyList(),
    val tagCloud: List<TaxonomyCountVo> = emptyList(),
    val recentDocs: List<RecentDocVo> = emptyList(),
)

/**
 * 首页顶层分类项。
 */
@Serializable
data class HomeCategoryVo(
    val id: String = "",
    val title: String = "",
    val slug: String = "",
    val nodeType: String = "GROUP",
    val docCount: Int = 0,
    val firstDocSlug: String? = null,
)

/**
 * 首页一级专题导览面板项。
 */
@Serializable
data class HomeShowcaseSectionVo(
    val id: String = "",
    val title: String = "",
    val slug: String = "",
    val nodeType: String = "GROUP",
    val firstDocSlug: String? = null,
    val docCount: Int = 0,
    val subPreview: String = "",
    val subGroups: List<ShowcaseSubGroupVo> = emptyList(),
    val featuredDocs: List<ShowcaseDocVo> = emptyList(),
)

/**
 * 专题导览二级子目录项。
 */
@Serializable
data class ShowcaseSubGroupVo(
    val id: String = "",
    val title: String = "",
    val slug: String = "",
    val docCount: Int = 0,
    val firstDocSlug: String? = null,
)

/**
 * 专题导览精选文章卡片。
 */
@Serializable
data class ShowcaseDocVo(
    val id: String = "",
    val slug: String = "",
    val title: String = "",
    val excerpt: String = "",
    val category: String = "",
    val subGroupId: String = "",
    val subGroupTitle: String = "",
    val wordCount: Int = 0,
    val lastPublishedAt: String? = null,
)

/**
 * 分类或标签聚合计数项。
 */
@Serializable
data class TaxonomyCountVo(
    val name: String = "",
    val count: Int = 0,
)

/**
 * 最新文章流或筛选分页卡片视图对象。
 */
@Serializable
data class RecentDocVo(
    val id: String = "",
    val slug: String = "",
    val title: String = "",
    val excerpt: String = "",
    val visibility: String = "PUBLIC",
    val category: String = "",
    val tags: List<String> = emptyList(),
    val parentPath: List<String> = emptyList(),
    val wordCount: Int = 0,
    val lastPublishedAt: String? = null,
    val updatedAt: String? = null,
)

// ==================== 目录树与文档正文 ====================

/**
 * 全站 4 级目录树节点视图对象。
 */
@Serializable
data class NoteTreeNodeVo(
    val id: String = "",
    val parentId: String = "0",
    val nodeType: String = "DOC",
    val slug: String = "",
    val title: String = "",
    val externalUrl: String? = null,
    val visibility: String = "PUBLIC",
    val category: String = "",
    val tags: List<String> = emptyList(),
    val sortOrder: Int = 0,
    val depth: Int = 1,
    @SerialName("isPublished")
    val isPublished: Boolean = true,
    val hasUnpublishedChanges: Boolean = false,
    val currentVersionNo: Int = 0,
    val wordCount: Int = 0,
    val readable: Boolean = true,
    val lastPublishedAt: String? = null,
    val updatedAt: String? = null,
    val children: List<NoteTreeNodeVo> = emptyList(),
)

/**
 * 文章阅读详情视图对象。
 */
@Serializable
data class NoteDetailVo(
    val id: String = "",
    val slug: String = "",
    val title: String = "",
    val content: String = "",
    val toc: List<TocItemVo> = emptyList(),
    val visibility: String = "PUBLIC",
    val category: String = "",
    val tags: List<String> = emptyList(),
    @SerialName("isPublished")
    val isPublished: Boolean = true,
    val hasUnpublishedChanges: Boolean = false,
    val currentVersionNo: Int = 0,
    val wordCount: Int = 0,
    val excerpt: String = "",
    val lastPublishedAt: String? = null,
    val updatedAt: String? = null,
    val breadcrumbs: List<DocBreadcrumbVo> = emptyList(),
    val prevDoc: DocNavLinkVo? = null,
    val nextDoc: DocNavLinkVo? = null,
)

/**
 * 文章右侧目录大纲条目（`H2`–`H4`）。
 */
@Serializable
data class TocItemVo(
    val id: String = "",
    val title: String = "",
    val level: Int = 2,
)

/**
 * 文章顶部面包屑路径项。
 */
@Serializable
data class DocBreadcrumbVo(
    val title: String = "",
    val slug: String = "",
    val readable: Boolean = false,
)

/**
 * 文章底部「上一篇 / 下一篇」导航链接项。
 */
@Serializable
data class DocNavLinkVo(
    val id: String = "",
    val slug: String = "",
    val title: String = "",
)

// ==================== 阅读进度 ====================

/**
 * 上报单篇文档阅读进度请求体。
 *
 * @property progressPercent 阅读进度百分比（0..100）
 * @property lastHeadingId   当前阅读到的标题锚点 ID
 */
@Serializable
data class UpsertReadProgressRequest(
    val progressPercent: Int,
    val lastHeadingId: String? = null,
)

/**
 * 个人总体阅读进度汇总视图对象。
 */
@Serializable
data class ReadProgressSummaryVo(
    val readDocCount: Int = 0,
    val completedDocCount: Int = 0,
    val totalDocCount: Int = 0,
    val overallPercent: Int = 0,
    val recentReads: List<ReadProgressItemVo> = emptyList(),
    val sectionProgress: List<SectionProgressVo> = emptyList(),
)

/**
 * 单篇文档的个人阅读进度条目。
 */
@Serializable
data class ReadProgressItemVo(
    val docId: String = "",
    val slug: String = "",
    val title: String = "",
    val sectionTitle: String = "",
    val progressPercent: Int = 0,
    val lastHeadingId: String = "",
    val readCount: Int = 0,
    val lastReadAt: String? = null,
)

/**
 * 一级专题阅读进度汇总项。
 */
@Serializable
data class SectionProgressVo(
    val sectionId: String = "",
    val sectionTitle: String = "",
    val firstDocSlug: String = "",
    val readCount: Int = 0,
    val totalCount: Int = 0,
    val percent: Int = 0,
)

// ==================== 全文检索 ====================

/**
 * 全文搜索响应视图对象。
 */
@Serializable
data class SearchResultVo(
    val query: String = "",
    val total: Long = 0L,
    val page: Int = 1,
    val size: Int = 10,
    val hits: List<SearchHitVo> = emptyList(),
)

/**
 * 单条搜索命中结果项。
 */
@Serializable
data class SearchHitVo(
    val docId: String = "",
    val slug: String = "",
    val title: String = "",
    val snippet: String = "",
    val visibility: String = "PUBLIC",
    val updatedAt: String? = null,
)

// ==================== AI 知识库问答 ====================

/**
 * AI 门户元数据视图对象（模型列表、总开关、向量库状态）。
 */
@Serializable
data class AiPortalMetaVo(
    val enabled: Boolean = false,
    val pgVectorReady: Boolean = false,
    val webSearchReady: Boolean = false,
    val hasDefaultChatModel: Boolean = false,
    val hasDefaultEmbeddingModel: Boolean = false,
    val defaultChatModelId: String? = null,
    val chatModels: List<AiChatModelOptionVo> = emptyList(),
)

/**
 * 可选对话模型条目。
 */
@Serializable
data class AiChatModelOptionVo(
    val id: String = "",
    val name: String = "",
    val provider: String = "",
    val modelName: String = "",
    val supportsReasoning: Boolean = false,
    @SerialName("isDefault")
    val isDefault: Boolean = false,
)

/**
 * AI 历史会话视图对象。
 */
@Serializable
data class AiSessionVo(
    val id: String = "",
    val title: String = "",
    val scopeType: String = "ALL",
    val docId: String? = null,
    val docSlug: String? = null,
    val docTitle: String? = null,
    val modelConfigId: String? = null,
    val strictKbOnly: Boolean = false,
    val lastMessageAt: String? = null,
)

/**
 * 新建 AI 会话请求参数。
 */
@Serializable
data class CreateAiSessionRequest(
    val title: String? = null,
    val scopeType: String = "ALL",
    val docId: String? = null,
    val modelConfigId: String? = null,
    val strictKbOnly: Boolean = false,
)

/**
 * 更新 AI 会话（重命名、模型偏好或严格知识库开关）请求参数。
 */
@Serializable
data class UpdateAiSessionRequest(
    val title: String? = null,
    val modelConfigId: String? = null,
    val strictKbOnly: Boolean? = null,
)

/**
 * AI 对话消息视图对象（含思考过程、引用来源与 Agent 工具步骤）。
 */
@Serializable
data class AiMessageVo(
    val id: String = "",
    val sessionId: String = "",
    val role: String = "ASSISTANT",
    val content: String = "",
    val reasoningContent: String? = null,
    val citations: List<AiCitationVo> = emptyList(),
    val toolSteps: List<AiToolStepVo> = emptyList(),
    val modelConfigId: String? = null,
    val modelName: String = "",
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
    val status: String = "COMPLETED",
    val createdAt: String? = null,
)

/**
 * AI 回答引用来源卡片项（支持知识库章节定位或联网来源）。
 */
@Serializable
data class AiCitationVo(
    val sourceType: String? = "NOTE",
    val docId: String? = null,
    val docSlug: String? = null,
    val docTitle: String? = null,
    val headingId: String? = null,
    val headingPath: String? = null,
    val url: String? = null,
    val snippet: String? = null,
    val score: Double? = null,
)

/**
 * Agentic ReAct 工具执行步骤状态项。
 */
@Serializable
data class AiToolStepVo(
    val stepId: String = "",
    val toolName: String = "",
    val label: String = "",
    val summary: String? = null,
    val status: String = "RUNNING",
)

/**
 * AI 流式对话请求体。
 */
@Serializable
data class AiChatStreamRequest(
    val sessionId: String? = null,
    val scopeType: String? = "ALL",
    val docId: String? = null,
    val modelConfigId: String? = null,
    val strictKbOnly: Boolean? = null,
    val message: String,
    val regenerateMessageId: String? = null,
)

/**
 * SSE 增量文本片段载荷（用于 `delta` 与 `reasoning` 事件）。
 */
@Serializable
data class AiStreamDeltaVo(
    val delta: String = "",
)

/**
 * SSE 流式结束汇总载荷（用于 `done` 事件）。
 */
@Serializable
data class AiStreamDoneVo(
    val sessionId: String = "",
    val userMessageId: String = "",
    val assistantMessageId: String = "",
    val modelName: String = "",
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
    val status: String = "COMPLETED",
)

/**
 * SSE 错误事件载荷（用于 `error` 事件）。
 */
@Serializable
data class AiStreamErrorVo(
    val code: Int? = null,
    val message: String = "",
)
