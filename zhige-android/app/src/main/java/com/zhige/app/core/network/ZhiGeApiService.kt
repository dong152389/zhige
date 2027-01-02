package com.zhige.app.core.network

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * 知阁门户 REST API Retrofit 接口定义，严格对齐后端各模块 Controller 契约。
 */
interface ZhiGeApiService {

    /**
     * 获取站点基础品牌信息（未登录可调用，用于登录页展示站点名称与标语）。
     *
     * @return 站点信息响应
     */
    @GET("api/site/info")
    suspend fun getSiteInfo(): ResultEnvelope<SiteInfoVo>

    /**
     * 账号密码登录获取双 Token 与个人资料。
     *
     * @param request 登录请求参数
     * @return 双 Token 与用户资料响应
     */
    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): ResultEnvelope<AuthTokenVo>

    /**
     * 使用 RefreshToken 轮换双 Token。
     *
     * @param request 刷新令牌请求体
     * @return 新的双 Token 与用户资料响应
     */
    @POST("api/auth/refresh")
    suspend fun refresh(@Body request: RefreshRequest): ResultEnvelope<AuthTokenVo>

    /**
     * 退出登录并吊销服务端 RefreshToken。
     *
     * @param request 退出登录请求体
     * @return 通用空响应
     */
    @POST("api/auth/logout")
    suspend fun logout(@Body request: LogoutRequest): ResultEnvelope<Unit>

    /**
     * 获取当前登录用户的最新个人资料。
     *
     * @return 用户资料响应
     */
    @GET("api/users/me")
    suspend fun getMe(): ResultEnvelope<UserProfileVo>

    /**
     * 首次登录强制修改默认用户名、邮箱与密码，成功后返回新双 Token。
     *
     * @param request 初始化凭证请求体
     * @return 新双 Token 与更新后的用户资料
     */
    @PUT("api/users/me/initial-credentials")
    suspend fun updateInitialCredentials(
        @Body request: InitialCredentialsRequest,
    ): ResultEnvelope<AuthTokenVo>

    /**
     * 更新当前登录用户的昵称、简介与头像。
     *
     * @param request 个人资料更新请求体
     * @return 更新后的用户资料
     */
    @PUT("api/users/me")
    suspend fun updateProfile(@Body request: UpdateProfileRequest): ResultEnvelope<UserProfileVo>

    /**
     * 修改当前用户密码（服务端将吊销全部旧 RefreshToken）。
     *
     * @param request 改密请求体
     * @return 通用空响应
     */
    @PUT("api/users/me/password")
    suspend fun changePassword(@Body request: ChangePasswordRequest): ResultEnvelope<Unit>

    /**
     * 获取首页聚合数据（站点信息、专题导览、分类统计、标签云、最新文章）。
     *
     * @return 首页聚合响应
     */
    @GET("api/home")
    suspend fun getHome(): ResultEnvelope<HomeVo>

    /**
     * 按一级专题与可选二级子目录筛选专题导览文章。
     *
     * @param sectionId  一级专题节点 ID
     * @param subGroupId 可选二级子目录 ID
     * @param limit      最大返回条数（1..12）
     * @return 精选文章列表
     */
    @GET("api/home/section-docs")
    suspend fun getSectionDocs(
        @Query("sectionId") sectionId: String,
        @Query("subGroupId") subGroupId: String? = null,
        @Query("limit") limit: Int = 6,
    ): ResultEnvelope<List<ShowcaseDocVo>>

    /**
     * 分页查询首页文章流，支持按分类或标签筛选。
     *
     * @param category 可选分类名称
     * @param tag      可选标签名称
     * @param page     页码（1..50）
     * @param size     每页条数（1..50）
     * @return 分页文章结果
     */
    @GET("api/home/articles")
    suspend fun getHomeArticles(
        @Query("category") category: String? = null,
        @Query("tag") tag: String? = null,
        @Query("page") page: Int = 1,
        @Query("size") size: Int = 12,
    ): ResultEnvelope<PageVo<RecentDocVo>>

    /**
     * 获取全站 4 级目录树。
     *
     * @return 根节点列表
     */
    @GET("api/notes/tree")
    suspend fun getNoteTree(): ResultEnvelope<List<NoteTreeNodeVo>>

    /**
     * 按 Slug 获取文章阅读详情（含 Markdown 正文、TOC、面包屑、上下篇）。
     *
     * @param slug 文档唯一短路径标识
     * @return 文章详情响应
     */
    @GET("api/notes/by-slug/{slug}")
    suspend fun getNoteBySlug(@Path("slug") slug: String): ResultEnvelope<NoteDetailVo>

    /**
     * 上报当前用户对指定文档的阅读进度。
     *
     * @param docId   文档雪花 ID
     * @param request 进度与最后阅读章节锚点
     * @return 合并后的最新阅读进度记录
     */
    @PUT("api/progress/{docId}")
    suspend fun upsertReadProgress(
        @Path("docId") docId: String,
        @Body request: UpsertReadProgressRequest,
    ): ResultEnvelope<ReadProgressItemVo>

    /**
     * 获取当前用户的总体阅读进度、各专题进度与最近阅读列表。
     *
     * @return 阅读进度汇总响应
     */
    @GET("api/progress/summary")
    suspend fun getReadProgressSummary(): ResultEnvelope<ReadProgressSummaryVo>

    /**
     * 全文关键词检索。
     *
     * @param query 搜索关键词
     * @param page  页码（1..50）
     * @param size  每页条数（1..50）
     * @return 搜索命中结果
     */
    @GET("api/search")
    suspend fun search(
        @Query("q") query: String,
        @Query("page") page: Int = 1,
        @Query("size") size: Int = 20,
    ): ResultEnvelope<SearchResultVo>

    /**
     * 获取门户 AI 功能状态与可用 Chat 模型列表。
     *
     * @return AI 门户元数据
     */
    @GET("api/ai/meta")
    suspend fun getAiMeta(): ResultEnvelope<AiPortalMetaVo>

    /**
     * 获取当前用户的 AI 历史会话列表。
     *
     * @return 会话列表
     */
    @GET("api/ai/sessions")
    suspend fun getAiSessions(): ResultEnvelope<List<AiSessionVo>>

    /**
     * 创建新的 AI 问答会话。
     *
     * @param request 创建会话参数
     * @return 新建会话信息
     */
    @POST("api/ai/sessions")
    suspend fun createAiSession(@Body request: CreateAiSessionRequest): ResultEnvelope<AiSessionVo>

    /**
     * 更新指定 AI 会话标题、模型偏好或严格知识库开关。
     *
     * @param sessionId 会话 ID
     * @param request   更新参数
     * @return 更新后的会话信息
     */
    @PUT("api/ai/sessions/{sessionId}")
    suspend fun updateAiSession(
        @Path("sessionId") sessionId: String,
        @Body request: UpdateAiSessionRequest,
    ): ResultEnvelope<AiSessionVo>

    /**
     * 删除指定 AI 会话及其消息记录。
     *
     * @param sessionId 会话 ID
     * @return 通用空响应
     */
    @DELETE("api/ai/sessions/{sessionId}")
    suspend fun deleteAiSession(@Path("sessionId") sessionId: String): ResultEnvelope<Unit>

    /**
     * 获取指定 AI 会话的完整历史消息列表。
     *
     * @param sessionId 会话 ID
     * @return 消息列表
     */
    @GET("api/ai/sessions/{sessionId}/messages")
    suspend fun getAiMessages(@Path("sessionId") sessionId: String): ResultEnvelope<List<AiMessageVo>>
}
