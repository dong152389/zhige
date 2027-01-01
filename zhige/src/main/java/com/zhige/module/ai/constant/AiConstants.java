package com.zhige.module.ai.constant;

import java.util.Set;

/**
 * AI 知识库问答模块常量定义，集中管理模型类型、会话范围、索引状态、系统配置键与默认阈值。
 */
public final class AiConstants {

    /**
     * 向量分块来源类型：站内笔记文档。
     */
    public static final String SOURCE_TYPE_NOTE = "NOTE";

    /**
     * 模型用途：对话模型。
     */
    public static final String MODEL_TYPE_CHAT = "CHAT";

    /**
     * 模型用途：向量嵌入模型。
     */
    public static final String MODEL_TYPE_EMBEDDING = "EMBEDDING";

    /**
     * 模型用途：重排模型。
     */
    public static final String MODEL_TYPE_RERANK = "RERANK";

    /**
     * 允许的模型用途集合。
     */
    public static final Set<String> ALLOWED_MODEL_TYPES = Set.of(
            MODEL_TYPE_CHAT,
            MODEL_TYPE_EMBEDDING,
            MODEL_TYPE_RERANK
    );

    /**
     * 问答范围：当前文章。
     */
    public static final String SCOPE_DOC = "DOC";

    /**
     * 问答范围：全部知识库。
     */
    public static final String SCOPE_ALL = "ALL";

    /**
     * 消息角色：用户提问。
     */
    public static final String ROLE_USER = "USER";

    /**
     * 消息角色：AI 助手回复。
     */
    public static final String ROLE_ASSISTANT = "ASSISTANT";

    /**
     * 消息状态：完整完成。
     */
    public static final String MSG_STATUS_COMPLETED = "COMPLETED";

    /**
     * 消息状态：用户主动停止或连接中断。
     */
    public static final String MSG_STATUS_STOPPED = "STOPPED";

    /**
     * 消息状态：执行失败。
     */
    public static final String MSG_STATUS_FAILED = "FAILED";

    /**
     * 索引状态：待索引。
     */
    public static final String INDEX_STATUS_PENDING = "PENDING";

    /**
     * 索引状态：索引中。
     */
    public static final String INDEX_STATUS_INDEXING = "INDEXING";

    /**
     * 索引状态：已完成索引。
     */
    public static final String INDEX_STATUS_INDEXED = "INDEXED";

    /**
     * 索引状态：索引失败。
     */
    public static final String INDEX_STATUS_FAILED = "FAILED";

    /**
     * 索引状态：内容或模型已变化待重建（仅展示计算态）。
     */
    public static final String INDEX_STATUS_STALE = "STALE";

    /**
     * 索引状态：尚未建立索引记录（仅展示计算态）。
     */
    public static final String INDEX_STATUS_UNINDEXED = "UNINDEXED";

    /**
     * Agent 工具步骤状态：执行中。
     */
    public static final String STEP_STATUS_RUNNING = "RUNNING";

    /**
     * Agent 工具步骤状态：已完成。
     */
    public static final String STEP_STATUS_DONE = "DONE";

    /**
     * Agent 工具步骤状态：执行异常。
     */
    public static final String STEP_STATUS_ERROR = "ERROR";

    /**
     * 工具名称：检索知识库。
     */
    public static final String TOOL_SEARCH_KB = "search_knowledge_base";

    /**
     * 工具名称：读取单篇笔记正文。
     */
    public static final String TOOL_GET_NOTE = "get_note_content";

    /**
     * 工具名称：按主题列出笔记目录。
     */
    public static final String TOOL_LIST_NOTES = "list_notes_by_topic";

    /**
     * 工具名称：通过 Tavily 实时联网搜索外部公开资料。
     */
    public static final String TOOL_WEB_SEARCH = "web_search";

    /**
     * 引用来源类型：站内知识库笔记。
     */
    public static final String CITATION_SOURCE_NOTE = "NOTE";

    /**
     * 引用来源类型：互联网公开网页（Tavily 联网检索）。
     */
    public static final String CITATION_SOURCE_WEB = "WEB";

    /**
     * 系统配置键：是否启用门户 AI 问答。
     */
    public static final String CFG_ENABLED = "ai.enabled";

    /**
     * 系统配置键：附加系统提示词。
     */
    public static final String CFG_SYSTEM_PROMPT_EXTRA = "ai.system_prompt_extra";

    /**
     * 系统配置键：混合检索返回分块数。
     */
    public static final String CFG_TOP_K = "ai.top_k";

    /**
     * 系统配置键：最低相似度阈值。
     */
    public static final String CFG_MIN_SCORE = "ai.min_score";

    /**
     * 系统配置键：Agent 最大工具调用步数。
     */
    public static final String CFG_MAX_REACT_STEPS = "ai.max_react_steps";

    /**
     * 系统配置键：当前文章直喂最大字符数。
     */
    public static final String CFG_FULL_DOC_CHAR_LIMIT = "ai.full_doc_char_limit";

    /**
     * 系统配置键：普通用户每分钟限流次数。
     */
    public static final String CFG_RATE_LIMIT_PER_MINUTE = "ai.rate_limit_per_minute";

    /**
     * 系统配置键：普通用户每日限流次数。
     */
    public static final String CFG_RATE_LIMIT_PER_DAY = "ai.rate_limit_per_day";

    /**
     * 系统配置键：管理员是否豁免限流。
     */
    public static final String CFG_ADMIN_RATE_LIMIT_EXEMPT = "ai.admin_rate_limit_exempt";

    /**
     * 系统配置键：是否开启全库多轮追问改写。
     */
    public static final String CFG_QUERY_REWRITE_ENABLED = "ai.query_rewrite_enabled";

    /**
     * 系统配置键：Embedding 向量模型每分钟最大请求数（RPM）节流上限。
     */
    public static final String CFG_EMBEDDING_RPM = "ai.embedding_rpm";

    /**
     * 默认检索返回分块数。
     */
    public static final int DEFAULT_TOP_K = 6;

    /**
     * 默认最低相似度阈值。
     */
    public static final double DEFAULT_MIN_SCORE = 0.25;

    /**
     * 默认 Agent 最大步数。
     */
    public static final int DEFAULT_MAX_REACT_STEPS = 4;

    /**
     * 默认单篇直喂字符上限。
     */
    public static final int DEFAULT_FULL_DOC_CHAR_LIMIT = 12000;

    /**
     * 默认每分钟限流次数。
     */
    public static final int DEFAULT_RATE_LIMIT_PER_MINUTE = 10;

    /**
     * 默认每日限流次数。
     */
    public static final int DEFAULT_RATE_LIMIT_PER_DAY = 100;

    /**
     * 默认 Embedding 向量接口每分钟请求上限（默认 8 RPM，适配免费/低配额 RPM=10 模型并留出在线检索余量）。
     */
    public static final int DEFAULT_EMBEDDING_RPM = 8;

    /**
     * 附加系统提示词最大长度。
     */
    public static final int MAX_EXTRA_SYSTEM_PROMPT_LENGTH = 500;

    /**
     * 单篇会话标题最大字符数。
     */
    public static final int MAX_SESSION_TITLE_LENGTH = 128;

    /**
     * 单次用户提问最大字符数。
     */
    public static final int MAX_USER_MESSAGE_LENGTH = 4000;

    /**
     * 默认单分块最大字符长度。
     */
    public static final int DEFAULT_CHUNK_MAX_CHARS = 800;

    /**
     * 默认分块滑动重叠字符长度。
     */
    public static final int DEFAULT_CHUNK_OVERLAP_CHARS = 120;

    /**
     * 历史对话携带最大轮数（按消息条数计，10 条即 5 轮）。
     */
    public static final int MAX_HISTORY_MESSAGES = 10;

    /**
     * RRF 融合平滑常数 k。
     */
    public static final double RRF_K = 60.0;

    /**
     * 私有构造方法，禁止实例化常量类。
     */
    private AiConstants() {
    }
}
