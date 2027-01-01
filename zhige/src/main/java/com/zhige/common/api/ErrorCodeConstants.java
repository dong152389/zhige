package com.zhige.common.api;

/**
 * 全站统一业务错误码常量类。
 * <p>
 * 集中定义所有业务异常的状态码与提示信息，业务代码抛出异常时统一引用本类常量，
 * 避免不同业务场景复用同一状态码。五位错误码的前三位与 HTTP 响应状态码保持一致
 * （如 40001 对应 400、40101 对应 401、40401 对应 404、50000 对应 500）。
 */
public final class ErrorCodeConstants {

    /**
     * 私有构造函数，禁止实例化常量类。
     */
    private ErrorCodeConstants() {
    }

    // ==================== 通用与系统 ====================

    /**
     * 请求成功。
     */
    public static final ErrorCode OK = new ErrorCode(0, "ok");

    /**
     * 参数校验失败或非法操作（通用兜底）。
     */
    public static final ErrorCode BAD_REQUEST = new ErrorCode(40001, "参数校验失败或非法操作");

    /**
     * HTTP 请求体格式错误或反序列化失败。
     */
    public static final ErrorCode REQUEST_BODY_NOT_READABLE = new ErrorCode(40002, "请求体格式错误");

    /**
     * 缺少必需请求参数。
     */
    public static final ErrorCode MISSING_REQUEST_PARAM = new ErrorCode(40003, "缺少必需参数");

    /**
     * 请求参数类型转换失败。
     */
    public static final ErrorCode PARAM_TYPE_MISMATCH = new ErrorCode(40004, "参数格式错误");

    /**
     * 上传文件大小超出服务端限制。
     */
    public static final ErrorCode UPLOAD_SIZE_EXCEEDED = new ErrorCode(40005, "上传文件大小超出限制");

    /**
     * 缺少必需的上传文件分片。
     */
    public static final ErrorCode MISSING_UPLOAD_PART = new ErrorCode(40006, "缺少必需上传文件");

    /**
     * 登录账号或密码错误。
     */
    public static final ErrorCode LOGIN_CREDENTIALS_INVALID = new ErrorCode(40007, "账号或密码错误");

    /**
     * 系统内部错误。
     */
    public static final ErrorCode INTERNAL_ERROR = new ErrorCode(50000, "系统内部错误");

    // ==================== 认证、权限与限流 ====================

    /**
     * 未登录或访问令牌已过期。
     */
    public static final ErrorCode UNAUTHORIZED = new ErrorCode(40101, "未登录或访问令牌已过期");

    /**
     * 刷新令牌无效或已失效。
     */
    public static final ErrorCode REFRESH_TOKEN_INVALID = new ErrorCode(40102, "刷新令牌无效或已失效");

    /**
     * 无操作权限（通用兜底）。
     */
    public static final ErrorCode FORBIDDEN = new ErrorCode(40301, "无操作权限或账号已被封禁");

    /**
     * 访问密码凭证无效或已过期。
     */
    public static final ErrorCode BOOK_PASSWORD_REQUIRED = new ErrorCode(40302, "访问密码凭证无效或已过期");

    /**
     * 公开注册已关闭。
     */
    public static final ErrorCode REGISTRATION_DISABLED = new ErrorCode(40303, "公开注册已关闭");

    /**
     * 账号已被封禁。
     */
    public static final ErrorCode ACCOUNT_BANNED = new ErrorCode(40304, "账号已被封禁");

    /**
     * 需要管理员权限。
     */
    public static final ErrorCode ADMIN_PERMISSION_REQUIRED = new ErrorCode(40305, "需要管理员权限");

    /**
     * 首次登录需先修改默认账号、邮箱与密码。
     */
    public static final ErrorCode CREDENTIALS_CHANGE_REQUIRED = new ErrorCode(40306, "首次登录需先修改默认账号、邮箱与密码");

    /**
     * 触发反爬虫规则被拒绝访问。
     */
    public static final ErrorCode ANTI_CRAWL_BLOCKED = new ErrorCode(40307, "访问受限，请使用正常浏览器访问");

    /**
     * 当前来源 IP 触发风控或蜜罐规则已被临时封禁。
     */
    public static final ErrorCode ANTI_CRAWL_IP_BANNED = new ErrorCode(40308, "当前网络请求异常，已被临时限制访问");

    /**
     * 请求动态防爬签名校验失败。
     */
    public static final ErrorCode ANTI_CRAWL_SIGNATURE_INVALID = new ErrorCode(40309, "请求安全校验失败，请刷新页面后重试");

    /**
     * 检测到过期或重放请求。
     */
    public static final ErrorCode ANTI_CRAWL_REPLAY_DETECTED = new ErrorCode(40310, "检测到过期或重复的请求，请刷新页面后重试");

    /**
     * 资源不存在（通用兜底）。
     */
    public static final ErrorCode NOT_FOUND = new ErrorCode(40401, "资源不存在或已下架");

    /**
     * 请求过于频繁触发限流。
     */
    public static final ErrorCode TOO_MANY_REQUESTS = new ErrorCode(42901, "请求过于频繁，请稍后再试");

    /**
     * 相同内容文件正在并发上传处理中。
     */
    public static final ErrorCode FILE_UPLOAD_CONCURRENT_BUSY = new ErrorCode(42902, "相同文件正在上传处理中，请稍后重试");

    // ==================== 目录树与文档编辑 ====================

    /**
     * 节点路径标识已存在。
     */
    public static final ErrorCode DOC_SLUG_EXISTS = new ErrorCode(40010, "节点路径标识已存在");

    /**
     * 上传的 Markdown 文件为空。
     */
    public static final ErrorCode MARKDOWN_FILE_EMPTY = new ErrorCode(40011, "上传的 Markdown 文件不能为空");

    /**
     * Markdown 文件大小超过 5MB。
     */
    public static final ErrorCode MARKDOWN_FILE_TOO_LARGE = new ErrorCode(40012, "Markdown 文件大小不能超过 5MB");

    /**
     * 仅支持导入 .md 或 .markdown 文件。
     */
    public static final ErrorCode MARKDOWN_FILE_TYPE_UNSUPPORTED = new ErrorCode(40013, "仅支持导入 .md 或 .markdown 文件");

    /**
     * 读取上传文件失败。
     */
    public static final ErrorCode FILE_READ_FAILED = new ErrorCode(40014, "读取上传文件失败");

    /**
     * 外链节点地址不能为空。
     */
    public static final ErrorCode LINK_URL_REQUIRED = new ErrorCode(40015, "外链地址不能为空");

    /**
     * 外链节点不能作为父节点。
     */
    public static final ErrorCode LINK_NODE_CANNOT_BE_PARENT = new ErrorCode(40016, "外链节点不能作为父节点");

    /**
     * 不能将节点移动到自身或其子节点下。
     */
    public static final ErrorCode DOC_MOVE_INTO_SELF = new ErrorCode(40017, "不能将节点移动到自身或其子节点下");

    /**
     * 移动后目录层级深度超过 4 级。
     */
    public static final ErrorCode DOC_MOVE_DEPTH_EXCEEDED = new ErrorCode(40018, "移动后目录层级深度不能超过 4 级");

    /**
     * 可见性参数仅支持 PUBLIC 或 PRIVATE。
     */
    public static final ErrorCode DOC_VISIBILITY_INVALID = new ErrorCode(40019, "可见性仅支持 PUBLIC 或 PRIVATE");

    /**
     * 目录层级深度超过 4 级。
     */
    public static final ErrorCode DOC_DEPTH_EXCEEDED = new ErrorCode(40020, "目录层级深度不能超过 4 级");

    /**
     * 节点类型不能为空。
     */
    public static final ErrorCode DOC_NODE_TYPE_REQUIRED = new ErrorCode(40021, "节点类型不能为空");

    /**
     * 不支持的节点类型。
     */
    public static final ErrorCode DOC_NODE_TYPE_UNSUPPORTED = new ErrorCode(40022, "不支持的节点类型");

    /**
     * 节点标题长度非法。
     */
    public static final ErrorCode DOC_TITLE_LENGTH_INVALID = new ErrorCode(40023, "节点标题长度需在 1-128 个字符之间");

    /**
     * 节点路径标识格式非法。
     */
    public static final ErrorCode DOC_SLUG_FORMAT_INVALID = new ErrorCode(40024, "节点路径标识需为 1-64 位字母、数字、短横线或下划线");

    /**
     * 父节点 ID 不合法。
     */
    public static final ErrorCode PARENT_ID_INVALID = new ErrorCode(40025, "父节点 ID 不合法");

    /**
     * 父节点 ID 格式不正确。
     */
    public static final ErrorCode PARENT_ID_FORMAT_INVALID = new ErrorCode(40026, "父节点 ID 格式不正确");

    /**
     * 外链地址为空或超长。
     */
    public static final ErrorCode LINK_URL_LENGTH_INVALID = new ErrorCode(40027, "外链地址不能为空且不超过 512 个字符");

    /**
     * 外链地址格式不合法。
     */
    public static final ErrorCode LINK_URL_INVALID = new ErrorCode(40028, "外链地址格式不合法");

    /**
     * 外链地址协议不受支持。
     */
    public static final ErrorCode LINK_URL_SCHEME_UNSUPPORTED = new ErrorCode(40029, "外链地址仅支持 http:// 或 https://");

    /**
     * 文档标题长度超过 128 个字符。
     */
    public static final ErrorCode DOC_TITLE_TOO_LONG = new ErrorCode(40030, "文档标题不能超过 128 个字符");

    /**
     * 发布备注长度超过 256 个字符。
     */
    public static final ErrorCode DOC_CHANGE_LOG_TOO_LONG = new ErrorCode(40031, "发布备注不能超过 256 个字符");

    /**
     * 仅文档节点支持编辑。
     */
    public static final ErrorCode DOC_EDIT_ONLY_DOC_NODE = new ErrorCode(40032, "仅文档节点支持编辑");

    /**
     * 文档尚未发布，无法还原为已发布版本。
     */
    public static final ErrorCode DOC_NOT_PUBLISHED = new ErrorCode(40070, "文档尚未发布，无法还原为已发布版本");

    /**
     * 目录节点不存在。
     */
    public static final ErrorCode DOC_NODE_NOT_FOUND = new ErrorCode(40402, "目录节点不存在");

    /**
     * 待移动节点不存在。
     */
    public static final ErrorCode DOC_MOVE_SOURCE_NOT_FOUND = new ErrorCode(40403, "待移动节点不存在");

    /**
     * 移动目标父节点不存在。
     */
    public static final ErrorCode DOC_MOVE_TARGET_PARENT_NOT_FOUND = new ErrorCode(40404, "目标父节点不存在");

    /**
     * 父节点不存在。
     */
    public static final ErrorCode PARENT_NODE_NOT_FOUND = new ErrorCode(40405, "父节点不存在");

    /**
     * 文档不存在。
     */
    public static final ErrorCode DOC_NOT_FOUND = new ErrorCode(40406, "文档不存在");

    /**
     * 历史版本不存在。
     */
    public static final ErrorCode DOC_VERSION_NOT_FOUND = new ErrorCode(40407, "历史版本不存在");

    // ==================== 站点配置 ====================

    /**
     * 站点名称长度非法。
     */
    public static final ErrorCode SITE_TITLE_LENGTH_INVALID = new ErrorCode(40033, "站点名称长度需在 1 到 64 个字符之间");

    /**
     * 站点标语长度超过 256 个字符。
     */
    public static final ErrorCode SITE_TAGLINE_TOO_LONG = new ErrorCode(40034, "站点标语长度不能超过 256 个字符");

    /**
     * 图片上传大小上限配置越界。
     */
    public static final ErrorCode SITE_UPLOAD_MAX_IMAGE_MB_INVALID = new ErrorCode(40035, "upload.max_image_mb 需在 1 到 100 之间");

    /**
     * 顶栏外链数量超过上限。
     */
    public static final ErrorCode SITE_NAV_LINKS_TOO_MANY = new ErrorCode(40036, "顶栏外链最多支持 6 个");

    /**
     * 顶栏外链项不能为空。
     */
    public static final ErrorCode SITE_NAV_LINK_ITEM_REQUIRED = new ErrorCode(40037, "顶栏外链项不能为空");

    /**
     * 顶栏外链名称长度非法。
     */
    public static final ErrorCode SITE_NAV_LINK_TITLE_LENGTH_INVALID = new ErrorCode(40038, "顶栏外链名称长度需在 1 到 24 个字符之间");

    /**
     * 顶栏外链 URL 格式非法。
     */
    public static final ErrorCode SITE_NAV_LINK_URL_INVALID = new ErrorCode(40039, "顶栏外链 URL 必须以 http:// 或 https:// 开头且不超过 512 个字符");

    /**
     * 顶栏外链配置序列化失败。
     */
    public static final ErrorCode SITE_NAV_LINKS_SERIALIZE_FAILED = new ErrorCode(50001, "顶栏外链配置序列化失败");

    /**
     * 顶栏自定义专题数量超过上限。
     */
    public static final ErrorCode SITE_NAV_SECTIONS_TOO_MANY = new ErrorCode(40071, "顶栏自定义专题最多支持 24 个");

    /**
     * 顶栏专题节点 ID 格式非法。
     */
    public static final ErrorCode SITE_NAV_SECTION_ID_INVALID = new ErrorCode(40072, "顶栏专题节点 ID 格式不合法");

    /**
     * 顶栏专题配置序列化失败。
     */
    public static final ErrorCode SITE_NAV_SECTIONS_SERIALIZE_FAILED = new ErrorCode(50008, "顶栏专题配置序列化失败");

    // ==================== 回收站 ====================

    /**
     * 回收站请求参数为空。
     */
    public static final ErrorCode RECYCLE_REQUEST_REQUIRED = new ErrorCode(40040, "请求参数不能为空");

    /**
     * 仅主动删除的节点允许恢复。
     */
    public static final ErrorCode RECYCLE_RESTORE_DIRECT_ONLY = new ErrorCode(40041, "只能恢复主动删除的节点");

    /**
     * 回收站恢复时节点路径标识冲突。
     */
    public static final ErrorCode RECYCLE_SLUG_CONFLICT = new ErrorCode(40042, "节点路径标识冲突，请重试");

    /**
     * 仅主动删除的节点允许彻底删除。
     */
    public static final ErrorCode RECYCLE_PURGE_DIRECT_ONLY = new ErrorCode(40043, "只能彻底删除主动删除的节点");

    /**
     * 回收站条目 ID 为空。
     */
    public static final ErrorCode RECYCLE_ITEM_ID_REQUIRED = new ErrorCode(40044, "条目 ID 不能为空");

    /**
     * 回收站条目 ID 不合法。
     */
    public static final ErrorCode RECYCLE_ITEM_ID_INVALID = new ErrorCode(40045, "条目 ID 不合法");

    /**
     * 回收站条目 ID 格式不正确。
     */
    public static final ErrorCode RECYCLE_ITEM_ID_FORMAT_INVALID = new ErrorCode(40046, "条目 ID 格式不正确");

    /**
     * 回收站中未找到目标节点。
     */
    public static final ErrorCode RECYCLE_NODE_NOT_FOUND = new ErrorCode(40408, "回收站中未找到该节点");

    // ==================== 分类与标签 ====================

    /**
     * 文章分类长度超过 64 个字符。
     */
    public static final ErrorCode DOC_CATEGORY_TOO_LONG = new ErrorCode(40047, "文章分类不能超过 64 个字符");

    /**
     * 单个标签长度超过 24 个字符。
     */
    public static final ErrorCode DOC_TAG_TOO_LONG = new ErrorCode(40048, "单个标签不能超过 24 个字符");

    /**
     * 文章标签数量超过 10 个。
     */
    public static final ErrorCode DOC_TAG_COUNT_EXCEEDED = new ErrorCode(40049, "文章标签最多支持 10 个");

    // ==================== 用户 ====================

    /**
     * 用户昵称不能为空。
     */
    public static final ErrorCode USER_NICKNAME_REQUIRED = new ErrorCode(40050, "昵称不能为空");

    /**
     * 原密码不正确。
     */
    public static final ErrorCode USER_OLD_PASSWORD_INCORRECT = new ErrorCode(40051, "原密码不正确");

    /**
     * 头像地址格式不合法。
     */
    public static final ErrorCode USER_AVATAR_URL_INVALID = new ErrorCode(40052, "头像地址格式不合法");

    /**
     * 当前账号已完成初始化，无需重复设置。
     */
    public static final ErrorCode USER_INITIAL_SETUP_ALREADY_DONE = new ErrorCode(40061, "当前账号已完成初始化，无需重复设置");

    /**
     * 首次修改不能继续使用默认用户名。
     */
    public static final ErrorCode USER_USERNAME_MUST_CHANGE = new ErrorCode(40062, "请设置新的管理员用户名，不能继续使用默认账号 admin");

    /**
     * 首次修改不能继续使用默认邮箱。
     */
    public static final ErrorCode USER_EMAIL_MUST_CHANGE = new ErrorCode(40063, "请设置新的常用邮箱，不能继续使用默认邮箱");

    /**
     * 新密码不能与当前密码相同。
     */
    public static final ErrorCode USER_NEW_PASSWORD_SAME_AS_OLD = new ErrorCode(40064, "新密码不能与当前密码相同");

    /**
     * 用户名已被占用。
     */
    public static final ErrorCode USER_USERNAME_EXISTS = new ErrorCode(40065, "该用户名已被占用");

    /**
     * 邮箱已被占用。
     */
    public static final ErrorCode USER_EMAIL_EXISTS = new ErrorCode(40066, "该邮箱已被占用");

    /**
     * 用户不存在。
     */
    public static final ErrorCode USER_NOT_FOUND = new ErrorCode(40409, "用户不存在");

    // ==================== 阅读进度 ====================

    /**
     * 阅读进度百分比越界。
     */
    public static final ErrorCode READ_PROGRESS_PERCENT_INVALID = new ErrorCode(40053, "阅读进度需在 0 到 100 之间");

    /**
     * 章节锚点 ID 超长。
     */
    public static final ErrorCode READ_PROGRESS_HEADING_ID_TOO_LONG = new ErrorCode(40054, "章节锚点 ID 不能超过 128 个字符");

    // ==================== 文件与对象存储 ====================

    /**
     * 存储对象路径不能为空。
     */
    public static final ErrorCode STORAGE_OBJECT_KEY_REQUIRED = new ErrorCode(40055, "存储对象路径不能为空");

    /**
     * 非法文件路径。
     */
    public static final ErrorCode STORAGE_ILLEGAL_PATH = new ErrorCode(40056, "非法文件路径");

    /**
     * 上传图片内容不能为空。
     */
    public static final ErrorCode IMAGE_CONTENT_EMPTY = new ErrorCode(40057, "上传图片内容不能为空");

    /**
     * 图片格式不受支持。
     */
    public static final ErrorCode IMAGE_FORMAT_UNSUPPORTED = new ErrorCode(40058, "仅支持 PNG、JPEG、GIF、WEBP 图片格式（禁止 SVG 等非位图文件）");

    /**
     * 上传图片不能为空。
     */
    public static final ErrorCode IMAGE_UPLOAD_REQUIRED = new ErrorCode(40059, "上传图片不能为空");

    /**
     * 图片大小超出上传限制。
     */
    public static final ErrorCode IMAGE_SIZE_EXCEEDED = new ErrorCode(40060, "图片大小不能超过上传限制");

    /**
     * 文件上传至对象存储失败。
     */
    public static final ErrorCode STORAGE_S3_UPLOAD_FAILED = new ErrorCode(50002, "文件上传至对象存储失败");

    /**
     * 本地存储文件保存失败。
     */
    public static final ErrorCode STORAGE_LOCAL_SAVE_FAILED = new ErrorCode(50003, "文件保存失败");

    /**
     * 文件存储配置不存在。
     */
    public static final ErrorCode FILE_CONFIG_NOT_EXISTS = new ErrorCode(40410, "文件存储配置不存在");

    /**
     * 不支持的文件存储器类型。
     */
    public static final ErrorCode FILE_STORAGE_TYPE_INVALID = new ErrorCode(40067, "不支持的文件存储器类型");

    /**
     * 主文件存储配置不允许删除。
     */
    public static final ErrorCode FILE_CONFIG_DELETE_FAIL_MASTER = new ErrorCode(40068, "该存储配置为当前主配置，请先切换其他主配置后再删除");

    /**
     * 存储配置参数校验失败。
     */
    public static final ErrorCode FILE_CONFIG_PARAM_INVALID = new ErrorCode(40069, "文件存储配置参数不合法");

    /**
     * 尚未配置可用的主文件存储器。
     */
    public static final ErrorCode FILE_MASTER_CONFIG_NOT_FOUND = new ErrorCode(50004, "系统尚未配置可用的主文件存储器，请先在设置页添加并启用存储配置");

    /**
     * 文件存储客户端初始化失败。
     */
    public static final ErrorCode FILE_CLIENT_INIT_FAILED = new ErrorCode(50005, "文件存储客户端初始化失败");

    /**
     * 文件存储读写失败。
     */
    public static final ErrorCode FILE_STORAGE_IO_FAILED = new ErrorCode(50006, "文件存储读写操作失败");

    /**
     * 文件存储配置测试失败。
     */
    public static final ErrorCode FILE_CONFIG_TEST_FAILED = new ErrorCode(50007, "文件存储配置测试失败");

    // ==================== AI 知识库问答 ====================

    /**
     * 门户 AI 知识库问答功能已关闭。
     */
    public static final ErrorCode AI_DISABLED = new ErrorCode(40311, "AI 知识库问答功能暂未开启");

    /**
     * 无权访问目标私密或未发布文档进行问答。
     */
    public static final ErrorCode AI_DOC_NOT_ACCESSIBLE = new ErrorCode(40312, "无权访问该文档进行 AI 问答");

    /**
     * AI 模型配置不存在。
     */
    public static final ErrorCode AI_MODEL_NOT_FOUND = new ErrorCode(40411, "AI 模型配置不存在");

    /**
     * AI 会话不存在或无权访问。
     */
    public static final ErrorCode AI_SESSION_NOT_FOUND = new ErrorCode(40412, "AI 会话不存在");

    /**
     * AI 消息不存在或无权访问。
     */
    public static final ErrorCode AI_MESSAGE_NOT_FOUND = new ErrorCode(40413, "AI 消息不存在");

    /**
     * AI 模型配置参数非法。
     */
    public static final ErrorCode AI_MODEL_PARAM_INVALID = new ErrorCode(40073, "AI 模型配置参数不合法");

    /**
     * 所选 AI 模型已被禁用。
     */
    public static final ErrorCode AI_MODEL_DISABLED = new ErrorCode(40074, "所选 AI 模型已禁用，请切换其他模型");

    /**
     * 尚未配置可用的 Chat 对话模型。
     */
    public static final ErrorCode AI_CHAT_MODEL_NOT_CONFIGURED = new ErrorCode(40075, "尚未配置可用的对话模型，请联系管理员在设置中添加并启用");

    /**
     * 尚未配置可用的 Embedding 向量模型。
     */
    public static final ErrorCode AI_EMBEDDING_MODEL_NOT_CONFIGURED = new ErrorCode(40076, "尚未配置可用的向量（Embedding）模型，请先添加并启用");

    /**
     * AI 策略配置参数非法。
     */
    public static final ErrorCode AI_SETTINGS_INVALID = new ErrorCode(40077, "AI 策略配置参数不合法");

    /**
     * AI 会话参数非法。
     */
    public static final ErrorCode AI_SESSION_PARAM_INVALID = new ErrorCode(40078, "AI 会话参数不合法");

    /**
     * AI 提问请求参数非法。
     */
    public static final ErrorCode AI_CHAT_REQUEST_INVALID = new ErrorCode(40079, "AI 提问请求参数不合法");

    /**
     * 全量向量索引重建任务正在执行中。
     */
    public static final ErrorCode AI_REBUILD_IN_PROGRESS = new ErrorCode(42903, "全量索引重建任务正在执行中，请稍后再试");

    /**
     * AI 提问触发分钟级或日级频率限流。
     */
    public static final ErrorCode AI_RATE_LIMITED = new ErrorCode(42904, "AI 提问过于频繁，请稍后再试");

    /**
     * 向量库 PostgreSQL pgvector 当前不可用。
     */
    public static final ErrorCode AI_PGVECTOR_UNAVAILABLE = new ErrorCode(50009, "向量数据库当前未启用或连接不可用");

    /**
     * AI 模型连通性测试失败。
     */
    public static final ErrorCode AI_MODEL_TEST_FAILED = new ErrorCode(50010, "AI 模型连通性测试失败");

    /**
     * AI API Key 加解密失败。
     */
    public static final ErrorCode AI_SECRET_CRYPTO_FAILED = new ErrorCode(50011, "AI 密钥加解密处理失败");

    // ==================== 动态错误码构造方法 ====================

    /**
     * 基于基础错误码的状态码与自定义提示信息构造新的错误码对象。
     *
     * @param base 基础错误码常量
     * @param msg  自定义错误提示信息
     * @return 新的错误码对象
     */
    public static ErrorCode withMsg(ErrorCode base, String msg) {
        return new ErrorCode(base.getCode(), msg);
    }

    /**
     * 构造缺少必需请求参数的错误码。
     *
     * @param paramName 缺失的参数名称
     * @return 包含缺失参数名称的错误码对象
     */
    public static ErrorCode missingRequestParam(String paramName) {
        return new ErrorCode(MISSING_REQUEST_PARAM.getCode(), MISSING_REQUEST_PARAM.getMsg() + ": " + paramName);
    }

    /**
     * 构造请求参数类型转换失败的错误码。
     *
     * @param paramName 类型不匹配的参数名称
     * @return 包含异常参数名称的错误码对象
     */
    public static ErrorCode paramTypeMismatch(String paramName) {
        return new ErrorCode(PARAM_TYPE_MISMATCH.getCode(), PARAM_TYPE_MISMATCH.getMsg() + ": " + paramName);
    }

    /**
     * 构造缺少必需上传文件分片的错误码。
     *
     * @param partName 缺失的上传分片名称
     * @return 包含缺失分片名称的错误码对象
     */
    public static ErrorCode missingUploadPart(String partName) {
        return new ErrorCode(MISSING_UPLOAD_PART.getCode(), MISSING_UPLOAD_PART.getMsg() + ": " + partName);
    }

    /**
     * 构造图片大小超出当前站点上传上限的错误码。
     *
     * @param maxImageMb 当前允许的单张图片最大体积（MB）
     * @return 包含具体体积上限提示的错误码对象
     */
    public static ErrorCode imageSizeExceeded(int maxImageMb) {
        return new ErrorCode(IMAGE_SIZE_EXCEEDED.getCode(), "图片大小不能超过 " + maxImageMb + "MB");
    }
}
