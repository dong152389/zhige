-- ZhiGe (知阁) V2 一体化初始化脚本（建表 + 系统配置 + 默认管理员 + 入门教程，手动执行，严禁引入 Flyway/Liquibase）
-- 默认管理员：用户名 admin / 邮箱 admin@zhige.local / 密码 admin（首次登录后将强制修改账号、邮箱与密码）
-- 用法：mysql -u root -p --default-character-set=utf8mb4 < sql/init.sql

CREATE DATABASE IF NOT EXISTS zhige
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

USE zhige;

-- 1. 用户表（站长/管理员账号）
CREATE TABLE IF NOT EXISTS sys_user (
    id              BIGINT       NOT NULL COMMENT '主键ID',
    username        VARCHAR(32)  NOT NULL COMMENT '唯一用户名',
    email           VARCHAR(128) NOT NULL COMMENT '唯一邮箱',
    password_hash   VARCHAR(128) NOT NULL COMMENT 'BCrypt 密码哈希',
    nickname        VARCHAR(64)  NOT NULL COMMENT '显示昵称',
    avatar_url      VARCHAR(512) DEFAULT '' COMMENT '头像地址',
    bio             VARCHAR(256) DEFAULT '' COMMENT '个人简介',
    role            VARCHAR(16)  NOT NULL DEFAULT 'ADMIN' COMMENT '角色: ADMIN / USER',
    status          TINYINT      NOT NULL DEFAULT 1 COMMENT '状态: 1正常 0禁用',
    must_change_credentials TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '首次登录是否强制修改账号、邮箱与密码: 1需要 0不需要',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username),
    UNIQUE KEY uk_email (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';

-- 2. 站点与系统配置表
CREATE TABLE IF NOT EXISTS sys_config (
    config_key      VARCHAR(64)  NOT NULL COMMENT '配置键',
    config_value    VARCHAR(512) NOT NULL COMMENT '配置值',
    description     VARCHAR(256) DEFAULT '' COMMENT '配置说明',
    updated_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (config_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='站点与系统配置表';

-- 3. 全站目录树节点轻表（高频查询、冷热分离）
CREATE TABLE IF NOT EXISTS doc_node (
    id                      BIGINT       NOT NULL COMMENT '节点/文档ID',
    parent_id               BIGINT       NOT NULL DEFAULT 0 COMMENT '父节点ID，0表示根节点',
    node_type               VARCHAR(16)  NOT NULL COMMENT 'DOC(文档) / GROUP(纯分组) / LINK(外链)',
    slug                    VARCHAR(64)  NOT NULL COMMENT '文档URL路径标识，全站未删除维度唯一',
    title                   VARCHAR(128) NOT NULL COMMENT '标题',
    external_url            VARCHAR(512) DEFAULT NULL COMMENT '外链地址(仅LINK有效)',
    visibility              VARCHAR(16)  NOT NULL DEFAULT 'PUBLIC' COMMENT '单篇可见性: PUBLIC / PRIVATE',
    category                VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '文章分类',
    tags                    VARCHAR(512) NOT NULL DEFAULT '' COMMENT '文章标签（英文逗号分隔，最多10个）',
    sort_order              INT          NOT NULL DEFAULT 0 COMMENT '同级排序号(升序)',
    depth                   TINYINT      NOT NULL DEFAULT 1 COMMENT '层级深度: 1~4',
    is_published            TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否至少发布过一次(访客可见前提)',
    has_unpublished_changes TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '草稿是否有未发布改动',
    current_version_no      INT          NOT NULL DEFAULT 0 COMMENT '当前最新已发布版本号',
    word_count              INT          NOT NULL DEFAULT 0 COMMENT '已发布正文字数',
    excerpt                 VARCHAR(300) NOT NULL DEFAULT '' COMMENT '已发布纯文本摘要(用于首页展示)',
    last_published_at       DATETIME(3)  DEFAULT NULL COMMENT '最后发布时间',
    deleted_ts              BIGINT       NOT NULL DEFAULT 0 COMMENT '0未删除，非0为删除毫秒时间戳',
    delete_source           VARCHAR(16)  DEFAULT NULL COMMENT 'DIRECT(主动删除) / CASCADE(父级删除连带)',
    created_at              DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at              DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_slug_del (slug, deleted_ts),
    KEY idx_parent_sort (deleted_ts, parent_id, sort_order),
    KEY idx_recent_pub (deleted_ts, node_type, is_published, visibility, last_published_at DESC),
    KEY idx_category_pub (deleted_ts, node_type, is_published, visibility, category),
    KEY idx_recycle (deleted_ts, delete_source)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='全站目录树节点表';

-- 4. 文档正文分离表（与 doc_node 1:1 关联，仅 DOC 类型有记录）
CREATE TABLE IF NOT EXISTS doc_content (
    doc_id              BIGINT       NOT NULL COMMENT '关联 doc_node.id',
    draft_content       MEDIUMTEXT   NOT NULL COMMENT '草稿 Markdown 原文',
    published_content   MEDIUMTEXT   DEFAULT NULL COMMENT '线上已发布 Markdown 原文',
    published_toc_json  JSON         DEFAULT NULL COMMENT '预提取的 H2-H4 标题大纲 JSON',
    updated_at          DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (doc_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文档正文分离表';

-- 5. 文档历史版本快照表（每次发布写入，单文档上限 50 版）
CREATE TABLE IF NOT EXISTS doc_version (
    id              BIGINT       NOT NULL,
    doc_id          BIGINT       NOT NULL COMMENT '文档ID',
    version_no      INT          NOT NULL COMMENT '递增版本号: 1, 2, 3...',
    title           VARCHAR(128) NOT NULL COMMENT '发布时的标题快照',
    content         MEDIUMTEXT   NOT NULL COMMENT '发布时的 Markdown 快照',
    change_log      VARCHAR(256) DEFAULT '' COMMENT '发布备注',
    creator_id      BIGINT       NOT NULL COMMENT '发布人ID',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_doc_ver (doc_id, version_no),
    KEY idx_doc_created (doc_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文档发布历史版本表';

-- 6. 文件存储配置表（支持 DB / LOCAL / FTP / SFTP / S3 多配置动态切换与热生效）
CREATE TABLE IF NOT EXISTS sys_file_config (
    id              BIGINT       NOT NULL COMMENT '配置ID',
    name            VARCHAR(64)  NOT NULL COMMENT '配置名称',
    storage         INT          NOT NULL COMMENT '存储器类型: 1=DB, 10=LOCAL, 11=FTP, 12=SFTP, 20=S3, 30=CF_IMGBED',
    remark          VARCHAR(256) NOT NULL DEFAULT '' COMMENT '备注说明',
    master          TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否为主配置: 1是 0否',
    config_json     JSON         NOT NULL COMMENT '存储器具体配置 JSON',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_master (master)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文件存储配置表';

-- 7. 数据库文件二进制内容表（仅当存储器为 DB 时写入）
CREATE TABLE IF NOT EXISTS sys_file_content (
    id              BIGINT       NOT NULL COMMENT '主键ID',
    config_id       BIGINT       NOT NULL COMMENT '所属文件配置ID',
    path            VARCHAR(512) NOT NULL COMMENT '文件相对路径',
    content         LONGBLOB     NOT NULL COMMENT '文件二进制内容',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_config_path (config_id, path(255))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数据库文件二进制内容表';

-- 8. 文件上传记录表
CREATE TABLE IF NOT EXISTS sys_file (
    id              BIGINT       NOT NULL,
    config_id       BIGINT       NOT NULL DEFAULT 1 COMMENT '所属文件存储配置ID',
    uploader_id     BIGINT       NOT NULL,
    storage_type    VARCHAR(16)  NOT NULL COMMENT 'DB / LOCAL / FTP / SFTP / S3 / CF_IMGBED',
    object_key      VARCHAR(256) NOT NULL COMMENT '存储对象路径',
    access_url      VARCHAR(512) NOT NULL COMMENT '对外访问URL',
    original_name   VARCHAR(256) NOT NULL COMMENT '原始文件名',
    mime_type       VARCHAR(64)  NOT NULL COMMENT '实际检测到的 MIME 类型',
    size_bytes      BIGINT       NOT NULL COMMENT '字节大小',
    sha256          CHAR(64)     NOT NULL COMMENT '文件哈希（全局唯一，保障同内容文件仅存一份）',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_config_key (config_id, object_key(255)),
    KEY idx_uploader (uploader_id),
    UNIQUE KEY uk_sha256 (sha256)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文件资源表';

-- 9. 用户阅读进度记录表
CREATE TABLE IF NOT EXISTS user_read_progress (
    id                BIGINT       NOT NULL COMMENT '主键ID',
    user_id           BIGINT       NOT NULL COMMENT '用户ID',
    doc_id            BIGINT       NOT NULL COMMENT '文档ID(关联 doc_node.id)',
    progress_percent  TINYINT      NOT NULL DEFAULT 0 COMMENT '阅读进度百分比 0~100',
    last_heading_id   VARCHAR(128) NOT NULL DEFAULT '' COMMENT '上次阅读停留的章节锚点ID',
    read_count        INT          NOT NULL DEFAULT 1 COMMENT '累计阅读次数',
    last_read_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '最后阅读时间',
    created_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_doc (user_id, doc_id),
    KEY idx_user_recent (user_id, last_read_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户阅读进度记录表';

-- 10. AI 模型配置表（支持 Chat / Embedding / Rerank 多配置动态切换与加密密钥存储）
CREATE TABLE IF NOT EXISTS ai_model_config (
    id                  BIGINT        NOT NULL COMMENT '主键ID',
    name                VARCHAR(64)   NOT NULL COMMENT '配置展示名称',
    model_type          VARCHAR(16)   NOT NULL COMMENT '模型用途: CHAT / EMBEDDING / RERANK',
    provider            VARCHAR(32)   NOT NULL DEFAULT 'OPENAI' COMMENT '供应商标识: OPENAI / DEEPSEEK / DASHSCOPE / ZHIPU / SILICONFLOW / OLLAMA / CUSTOM',
    base_url            VARCHAR(256)  NOT NULL COMMENT 'OpenAI 兼容接口根地址',
    api_key_encrypted   VARCHAR(512)  NOT NULL DEFAULT '' COMMENT 'AES-GCM 加密后的 API Key',
    api_key_masked      VARCHAR(64)   NOT NULL DEFAULT '' COMMENT '脱敏展示密钥',
    model_name          VARCHAR(128)  NOT NULL COMMENT '模型标识名称',
    dimensions          INT           DEFAULT NULL COMMENT 'Embedding 向量维度(仅 EMBEDDING 类型有效)',
    max_tokens          INT           DEFAULT 4096 COMMENT '单次最大输出 Token 数',
    temperature         DECIMAL(3,2)  DEFAULT 0.30 COMMENT '默认采样温度',
    supports_reasoning  TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '是否为推理模型(支持思考过程折叠): 1是 0否',
    enabled             TINYINT(1)    NOT NULL DEFAULT 1 COMMENT '是否启用: 1启用 0禁用',
    is_default          TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '是否为同类型默认主模型: 1是 0否',
    remark              VARCHAR(256)  NOT NULL DEFAULT '' COMMENT '备注说明',
    created_at          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_type_enabled (model_type, enabled, is_default)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 模型配置表';

-- 11. AI 对话会话表（按用户隔离持久化）
CREATE TABLE IF NOT EXISTS ai_session (
    id                  BIGINT        NOT NULL COMMENT '会话ID',
    user_id             BIGINT        NOT NULL COMMENT '所属用户ID',
    title               VARCHAR(128)  NOT NULL COMMENT '会话标题',
    scope_type          VARCHAR(16)   NOT NULL DEFAULT 'ALL' COMMENT '问答范围: DOC(当前文章) / ALL(全部知识库)',
    doc_id              BIGINT        DEFAULT NULL COMMENT '绑定文档ID(scope_type=DOC时有效)',
    doc_slug            VARCHAR(64)   DEFAULT NULL COMMENT '绑定文档Slug快照',
    doc_title           VARCHAR(128)  DEFAULT NULL COMMENT '绑定文档标题快照',
    model_config_id     BIGINT        DEFAULT NULL COMMENT '首选 Chat 模型配置ID',
    strict_kb_only      TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '是否仅基于知识库回答: 1是 0否',
    last_message_at     DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '最后消息时间',
    created_at          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_user_last (user_id, last_message_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 对话会话表';

-- 12. AI 对话消息记录表
CREATE TABLE IF NOT EXISTS ai_message (
    id                  BIGINT        NOT NULL COMMENT '消息ID',
    session_id          BIGINT        NOT NULL COMMENT '所属会话ID',
    user_id             BIGINT        NOT NULL COMMENT '所属用户ID',
    role                VARCHAR(16)   NOT NULL COMMENT '消息角色: USER / ASSISTANT',
    content             MEDIUMTEXT    NOT NULL COMMENT '消息正文(Markdown)',
    reasoning_content   MEDIUMTEXT    DEFAULT NULL COMMENT '推理模型思考过程内容',
    citations_json      JSON          DEFAULT NULL COMMENT '引用来源列表 JSON',
    tool_steps_json     JSON          DEFAULT NULL COMMENT 'Agent 工具调用步骤 JSON',
    model_config_id     BIGINT        DEFAULT NULL COMMENT '实际使用的模型配置ID',
    model_name          VARCHAR(128)  NOT NULL DEFAULT '' COMMENT '实际使用的模型名称快照',
    prompt_tokens       INT           NOT NULL DEFAULT 0 COMMENT '输入 Token 数',
    completion_tokens   INT           NOT NULL DEFAULT 0 COMMENT '输出 Token 数',
    total_tokens        INT           NOT NULL DEFAULT 0 COMMENT '总 Token 数',
    status              VARCHAR(16)   NOT NULL DEFAULT 'COMPLETED' COMMENT '消息状态: COMPLETED / STOPPED / FAILED',
    created_at          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_session_created (session_id, created_at ASC),
    KEY idx_user_created (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 对话消息记录表';

-- 13. AI 知识库文档向量索引状态表
CREATE TABLE IF NOT EXISTS ai_doc_index_status (
    doc_id                  BIGINT        NOT NULL COMMENT '关联 doc_node.id',
    source_type             VARCHAR(32)   NOT NULL DEFAULT 'NOTE' COMMENT '来源类型(预留扩展): NOTE / PDF / EXTERNAL',
    doc_title               VARCHAR(128)  NOT NULL DEFAULT '' COMMENT '文档标题快照',
    doc_slug                VARCHAR(64)   NOT NULL DEFAULT '' COMMENT '文档Slug快照',
    visibility              VARCHAR(16)   NOT NULL DEFAULT 'PUBLIC' COMMENT '文档可见性: PUBLIC / PRIVATE',
    content_hash            CHAR(64)      NOT NULL DEFAULT '' COMMENT '已发布正文 SHA-256 哈希',
    embedding_model_id      BIGINT        DEFAULT NULL COMMENT '生成向量所用的 Embedding 模型配置ID',
    embedding_model_name    VARCHAR(128)  NOT NULL DEFAULT '' COMMENT 'Embedding 模型名称快照',
    embedding_dimensions    INT           NOT NULL DEFAULT 0 COMMENT '向量维度',
    chunk_count             INT           NOT NULL DEFAULT 0 COMMENT '切片分块数量',
    index_status            VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT '索引状态: PENDING / INDEXING / INDEXED / FAILED',
    error_message           VARCHAR(512)  NOT NULL DEFAULT '' COMMENT '最近一次失败错误信息',
    last_indexed_at         DATETIME(3)   DEFAULT NULL COMMENT '最后索引完成时间',
    updated_at              DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (doc_id),
    KEY idx_status_updated (index_status, updated_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI 知识库文档向量索引状态表';

-- 14. AI Token 用量明细表（涵盖对话、改写、向量化、重排、连通测试）
CREATE TABLE IF NOT EXISTS ai_usage_log (
    id                  BIGINT        NOT NULL COMMENT '主键ID',
    user_id             BIGINT        NOT NULL DEFAULT 0 COMMENT '触发用户ID(系统任务为0)',
    scene               VARCHAR(24)   NOT NULL COMMENT '调用场景: CHAT / REWRITE / EMBEDDING / RERANK / TEST',
    model_config_id     BIGINT        DEFAULT NULL COMMENT '模型配置ID',
    model_name          VARCHAR(128)  NOT NULL DEFAULT '' COMMENT '模型名称快照',
    prompt_tokens       INT           NOT NULL DEFAULT 0 COMMENT '输入 Token 数',
    completion_tokens   INT           NOT NULL DEFAULT 0 COMMENT '输出 Token 数',
    total_tokens        INT           NOT NULL DEFAULT 0 COMMENT '总 Token 数',
    created_at          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_created_scene (created_at, scene),
    KEY idx_user_created (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI Token 用量明细表';

-- 初始站点与系统配置
INSERT IGNORE INTO sys_config (config_key, config_value, description) VALUES
    ('site.title', '知阁', '站点名称'),
    ('site.tagline', '沉淀思考，构建清晰优雅的技术笔记与数字花园', '首页副标题标语'),
    ('site.nav_links', '[]', '顶栏自定义外链配置(JSON数组)'),
    ('upload.max_image_mb', '10', '单张图片最大上传体积(MB)'),
    ('ai.enabled', 'true', '是否启用门户 AI 知识库问答助手'),
    ('ai.system_prompt_extra', '', 'AI 问答附加系统提示词指令(不超过500字)'),
    ('ai.top_k', '6', '知识库混合检索返回的最大分块数'),
    ('ai.min_score', '0.25', '知识库向量检索最低相似度阈值'),
    ('ai.max_react_steps', '4', 'AgentScope 全库问答最大推理工具调用步数'),
    ('ai.full_doc_char_limit', '12000', '当前文章模式直喂全文的最大字符阈值'),
    ('ai.rate_limit_per_minute', '10', '普通用户每分钟 AI 提问最大次数'),
    ('ai.rate_limit_per_day', '100', '普通用户每日 AI 提问最大次数'),
    ('ai.admin_rate_limit_exempt', 'true', '管理员是否豁免 AI 提问频率限流'),
    ('ai.query_rewrite_enabled', 'true', '是否开启全库多轮追问指代消解改写');

-- 初始默认文件存储配置（本地磁盘主配置，后续可在设置页新增/编辑/切换为 S3、DB、FTP 或 SFTP）
INSERT IGNORE INTO sys_file_config (id, name, storage, remark, master, config_json) VALUES
    (1, '默认本地存储', 10, '系统默认本地磁盘存储，可在设置页直接修改路径或切换为 S3/DB/FTP/SFTP', 1, '{"basePath":"./uploads","domain":""}');

-- 初始默认管理员账号（用户名: admin / 邮箱: admin@zhige.local / 密码: admin，首次登录后强制修改）
INSERT IGNORE INTO sys_user (id, username, email, password_hash, nickname, avatar_url, bio, role, status, must_change_credentials)
VALUES (1, 'admin', 'admin@zhige.local', '$2a$10$gYHm7tHWE8u7shajuEKjHuhE/tfiP6H.sSI7qtBEsZNp2pVqOExIa', '管理员', '', '记录技术思考与学习沉淀', 'ADMIN', 1, 1);

-- 预置「开始使用」分组与综合使用教程（若尚不存在）
INSERT IGNORE INTO doc_node (
    id, parent_id, node_type, slug, title, visibility, category, tags, sort_order, depth,
    is_published, has_unpublished_changes, current_version_no, word_count, excerpt, last_published_at, deleted_ts
) VALUES
(1001, 0, 'GROUP', 'getting-started', '开始使用', 'PUBLIC', '', '', 0, 1, 0, 0, 0, 0, '', NULL, 0),
(1002, 1001, 'DOC', 'welcome', '知阁使用指南与 Markdown 拓展教程', 'PUBLIC', '使用指南', '知阁,Markdown,写作指南,排版容器', 0, 2, 1, 0, 1, 5061,
 '欢迎来到 知阁（ZhiGe） —— 一套纯粹、现代、克制的个人笔记与技术博客系统。本文整合了站点上手指引与全站全部 Markdown 拓展语法，每个拓展模块均按 「语法 → 讲解 → 案例 → 效果展示」 编排，案例源码与渲染效果 100% 一一对应，你可以直接对照或复制使用。 阅读与写作一体化 点击页面右上角的...',
 NOW(3), 0);

INSERT IGNORE INTO doc_content (doc_id, draft_content, published_content, published_toc_json) VALUES (
1002,
'欢迎来到 **知阁（ZhiGe）** —— 一套纯粹、现代、克制的个人笔记与技术博客系统。本文整合了站点上手指引与全站全部 Markdown 拓展语法，每个拓展模块均按 **「语法 → 讲解 → 案例 → 效果展示」** 编排，案例源码与渲染效果 100% 一一对应，你可以直接对照或复制使用。

## 阅读与写作一体化

点击页面右上角的 **账户** 登录后，无需跳转到复杂后台即可原地完成全部创作与管理：

- **左侧目录树**：原地新建文档、分组与外链（最多 4 级），支持拖拽排序与单篇 `.md` 导入；
- **当前正文区**：点击右上角 **编辑** 原地切换至 CodeMirror 6 分栏编辑器，草稿 1500ms 防抖自动保存；
- **右侧章节大纲**：自动提取正文中的 `H2` / `H3` / `H4` 标题并随阅读滚动实时高亮；
- **快捷交互**：按 `Ctrl + K`（macOS 为 `Cmd + K`）唤起全站瞬时搜索；在编辑器中输入 `/` 唤起快捷块面板，直接粘贴或拖拽图片会自动上传。

::: tip 默认账号提示
初始管理员账号与密码均为 `admin`，首次登录后系统将强制引导修改用户名、邮箱与密码，保障站点安全。
:::

## 基础排版与代码增强

知阁支持标准 GFM 语法，并针对中文技术笔记做了专项优化（单换行即换行、外链自动附带右上箭头、容器内标题不污染大纲、支持 `<mark>` 高亮文本）。

| 能力 | 写法 | 说明 |
| :--- | :--- | :--- |
| 标题与大纲 | `## 二级标题` ~ `#### 四级标题` | `H2–H4` 自动生成锚点并进入右侧大纲 |
| 文本强调 | `**加粗**`、`*斜体*`、`~~删除线~~`、`` `行内代码` `` | 支持 `<mark>荧光高亮</mark>` 标注重点 |
| 引用块 | `> 引用内容` | 支持多行与嵌套，无圆角竖线排版 |
| 外链增强 | `[文字](https://...)` | 自动新窗口打开并附加右上箭头图标 |
| 任务清单 | `- [x] 已完成` / `- [ ] 待办` | 渲染为高对比度自定义青翠复选框 |
| 数学公式 | 行内 `$a^2 + b^2 = c^2$` / 块级 `$$...$$` | 基于 KaTeX 离线渲染 |
| Mermaid 图表 | 围栏语言标注 `mermaid` | 点阵画布渲染，自动随主题切换配色 |

> 好的技术文档排版应当像精印的纸面书籍——克制、清晰、层次分明，让内容本身成为唯一主角。

### 代码块与行聚焦

**语法**

````text
```语言{高亮行号或区间} [自定义标题]
代码内容...
```
````

**讲解**

- `语言`：支持 Shiki 全语种亮暗双主题语法高亮，切换主题无闪屏；
- `{高亮行号或区间}`（可选）：支持单行与区间并用英文逗号分隔，如 `{2,4-6}`，高亮行同时点亮行号；
- `[自定义标题]`（可选）：显示在代码卡片左上角（如文件名），省略时默认显示语言名；右上角自带一键复制按钮。

**案例**

````markdown
```java{2,4} [HelloZhiGe.java]
public class HelloZhiGe {
    public static void main(String[] args) {
        String site = "知阁 ZhiGe";
        System.out.println("Hello, " + site + "!");
    }
}
```
````

**效果展示**

```java{2,4} [HelloZhiGe.java]
public class HelloZhiGe {
    public static void main(String[] args) {
        String site = "知阁 ZhiGe";
        System.out.println("Hello, " + site + "!");
    }
}
```

### 多标签代码组（code-group）

**语法**

````text
::: code-group
```语言 [标签1]
代码 1
```
```语言 [标签2]
代码 2
```
:::
````

**讲解**

- 将多语言实现或多包管理器命令合并为一张可切换的卡片，避免页面被重复代码块拉长；
- 每个围栏块的 `[标签]` 作为顶栏 Tab 标题，未填写时回退为语言名；
- 点击右上角「复制」按钮时，仅复制当前激活 Tab 内的代码内容。

**案例**

````markdown
::: code-group
```bash [pnpm]
pnpm install
pnpm dev
```

```bash [npm]
npm install
npm run dev
```

```ts [renderer.ts]
import { renderMarkdown } from ''@/markdown/renderer''

const { html, toc } = renderMarkdown(''# Hello, 知阁'')
```
:::
````

**效果展示**

::: code-group
```bash [pnpm]
pnpm install
pnpm dev
```

```bash [npm]
npm install
npm run dev
```

```ts [renderer.ts]
import { renderMarkdown } from ''@/markdown/renderer''

const { html, toc } = renderMarkdown(''# Hello, 知阁'')
```
:::

### 任务清单、数学公式与 Mermaid

**语法**

````text
- [x] 已完成事项
- [ ] 待完成事项

行内公式：$E = mc^2$

$$
\\mathcal{L}(\\theta) = -\\frac{1}{N} \\sum_{i=1}^{N} y_i \\log \\hat{y}_i
$$

```mermaid
flowchart LR
  A[草稿] --> B[发布]
```
````

**讲解**

- **任务清单**：使用 `- [x]` 与 `- [ ]`，前端渲染为自定义青翠复选框，避免浏览器禁用态灰暗显示；
- **数学公式**：支持 KaTeX 行内（`$...$`）与块级（`$$...$$`）公式，自动规避 `$100 和 $200` 等货币误判；
- **Mermaid 图表**：围栏语言写 `mermaid`，支持 `flowchart`、`sequenceDiagram`、`classDiagram`、`stateDiagram` 等图表类型，渲染在精密点阵画布中并随亮暗主题自动重绘。

**案例**

````markdown
- [x] 阅读端与编辑器预览 100% 共用同一渲染管线
- [x] 支持亮色纸感与深邃暗黑双主题无闪屏切换
- [ ] 在左侧目录树中新建你的第一篇技术笔记

行内公式示例：质能方程 $E = mc^2$ 与勾股定理 $a^2 + b^2 = c^2$。

$$
\\mathcal{L}(\\theta) = -\\frac{1}{N} \\sum_{i=1}^{N} \\left[ y_i \\log \\hat{y}_i + (1 - y_i) \\log(1 - \\hat{y}_i) \\right]
$$

```mermaid
flowchart LR
  A[原地写作] --> B[1500ms 防抖存草稿]
  B --> C[点击发布]
  C --> D[生成版本快照]
  C --> E[更新检索索引]
```
````

**效果展示**

- [x] 阅读端与编辑器预览 100% 共用同一渲染管线
- [x] 支持亮色纸感与深邃暗黑双主题无闪屏切换
- [ ] 在左侧目录树中新建你的第一篇技术笔记

行内公式示例：质能方程 $E = mc^2$ 与勾股定理 $a^2 + b^2 = c^2$。

$$
\\mathcal{L}(\\theta) = -\\frac{1}{N} \\sum_{i=1}^{N} \\left[ y_i \\log \\hat{y}_i + (1 - y_i) \\log(1 - \\hat{y}_i) \\right]
$$

```mermaid
flowchart LR
  A[原地写作] --> B[1500ms 防抖存草稿]
  B --> C[点击发布]
  C --> D[生成版本快照]
  C --> E[更新检索索引]
```

## 信息框容器（Callout）

知阁同时支持两套信息框容器：**经典预设容器**与**新版自定义信息框容器**（支持 10 种自适应色板、20 个内置线性图标、任意 Emoji 与无标题模式）。

### 经典预设容器

**语法**

```text
::: tip|info|note|warning|danger [自定义标题]
正文内容……
:::
```

**讲解**

| 预设类型 | 默认标题 | 语义图标 | 适用场景 |
| :--- | :--- | :--- | :--- |
| `tip` | 提示 | 灯泡 | 最佳实践、快捷技巧与推荐方案 |
| `info` | 说明 | 信息圆圈 | 背景说明、版本信息与上下文补充 |
| `note` | 笔记 | 钢笔 | 补充笔记、嵌套列表与代码要点 |
| `warning` | 注意 | 警示三角 | 边界条件、兼容性差异与易错配置 |
| `danger` | 警告 | 叉号圆圈 | 不可逆操作、安全红线与高危警告 |

- 仅写预设名（可附带自定义标题）时使用经典语义样式，容器内可正常书写列表、行内代码与多段落；
- 容器内的标题会自动降级为普通强调段落，不会污染右侧章节大纲。

**案例**

```markdown
::: tip 提示（tip）
适合记录最佳实践、快捷技巧与推荐方案，自带灯泡语义图标。
:::

::: info 说明（info）
适合补充背景知识、版本说明或上下文信息，自带信息圆圈图标。
:::

::: note 笔记（note）
支持在容器内嵌套列表与行内代码 `tokens.css`：
- 容器内标题自动降级，不进入右侧大纲；
- 所有容器按嵌套深度正确配对闭合。
:::

::: warning 注意（warning）
适合提醒边界条件、兼容性差异或容易踩坑的配置项。
:::

::: danger 警告（danger）
适合标识不可逆操作、安全红线或高风险变更。
:::
```

**效果展示**

::: tip 提示（tip）
适合记录最佳实践、快捷技巧与推荐方案，自带灯泡语义图标。
:::

::: info 说明（info）
适合补充背景知识、版本说明或上下文信息，自带信息圆圈图标。
:::

::: note 笔记（note）
支持在容器内嵌套列表与行内代码 `tokens.css`：
- 容器内标题自动降级，不进入右侧大纲；
- 所有容器按嵌套深度正确配对闭合。
:::

::: warning 注意（warning）
适合提醒边界条件、兼容性差异或容易踩坑的配置项。
:::

::: danger 警告（danger）
适合标识不可逆操作、安全红线或高风险变更。
:::

### 新版信息框（位置语法）

**语法**

```text
::: [颜色或预设] [图标] [标题]
正文内容……
:::
```

**讲解**

从左到右按位置依次解析：

1. **第一格（必填）**：命名色板、十六进制色（如 `#16a34a`）或预设名（`note / tip / info / warning / danger`）；
2. **第二格（可选）**：图标。仅当命中 20 个内置图标名或为 Emoji 时才识别为图标，否则连同后文一并视为标题；
3. **剩余文字（可选）**：标题文本。通用色板省略标题时不渲染标题栏；预设做底省略标题时回退预设默认标题；
4. 若标题首词恰好与图标名重名（如 `flag`），用引号包住标题即可规避：`::: red "flag 的含义"`。

**案例**

```markdown
::: blue flag 里程碑目标
新版信息框采用柔和通透色相底纹、发丝全框与 22px 圆角图标徽章。
:::

::: danger warn 高危变更提醒
使用预设做底 + 图标即可切换为新版信息框样式。
:::

::: orange 🔥 Emoji 图标支持
第二格也可以直接写任意 Emoji，视觉基线与内置线性图标完全一致。
:::

::: green
不写标题时不显示标题栏，上下留白对称舒适。
:::
```

**效果展示**

::: blue flag 里程碑目标
新版信息框采用柔和通透色相底纹、发丝全框与 22px 圆角图标徽章。
:::

::: danger warn 高危变更提醒
使用预设做底 + 图标即可切换为新版信息框样式。
:::

::: orange 🔥 Emoji 图标支持
第二格也可以直接写任意 Emoji，视觉基线与内置线性图标完全一致。
:::

::: green
不写标题时不显示标题栏，上下留白对称舒适。
:::

### 新版信息框（高级选项与色板图标）

**语法**

```text
::: {color=色板或#hex,icon=图标或Emoji,title="标题",notitle} [裸标题]
正文内容……
:::
```

**讲解**

| 选项 | 取值 | 说明 |
| :--- | :--- | :--- |
| `color` | 命名色板 / `#rgb` / `#rrggbb` | 信息框主题强调色，非法值自动回退默认色 |
| `icon` | 内置图标名 / 任意 Emoji | 标题栏左侧 22px 徽章内展示的图标 |
| `title` | 任意文本（含空格需引号） | 自定义标题文字，优先级高于 `}` 后的裸标题 |
| `notitle` | 布尔标志（`notitle` 或 `notitle=true`） | 强制隐藏标题栏（图标与标题均不显示） |

- **10 种内置命名色板**（自动适配亮 / 暗主题）：`black` · `gray`（`grey`） · `blue` · `green` · `orange` · `red` · `purple` · `cyan` · `yellow` · `pink`；
- **20 个内置线性图标**：`flag` · `warn` · `info` · `check` · `star` · `pin` · `fire` · `bulb` · `note` · `question` · `heart` · `zap` · `bell` · `book` · `code` · `clock` · `link` · `bookmark` · `shield` · `x`。

**案例**

```markdown
::: {color=purple,icon=star,title="高级选项：自定义标题与颜色"}
支持 `color`、`icon`、`title`、`notitle` 四个选项，也可与预设混用，例如 `::: warning 标题 {color=black,icon=shield}`。
:::

::: {color=cyan,notitle}
开启 `notitle` 后隐藏标题栏，适合简洁高亮一段总结。
:::

::: black shield 深墨色系自适应演示
`black` 色板在亮色纸感主题下为深墨灰，在暗黑主题下自动提亮为浅灰蓝，确保对比度。
:::
```

**效果展示**

::: {color=purple,icon=star,title="高级选项：自定义标题与颜色"}
支持 `color`、`icon`、`title`、`notitle` 四个选项，也可与预设混用，例如 `::: warning 标题 {color=black,icon=shield}`。
:::

::: {color=cyan,notitle}
开启 `notitle` 后隐藏标题栏，适合简洁高亮一段总结。
:::

::: black shield 深墨色系自适应演示
`black` 色板在亮色纸感主题下为深墨灰，在暗黑主题下自动提亮为浅灰蓝，确保对比度。
:::

## 布局、折叠与定理容器

### 对齐布局容器（center / right / left / justify）

**语法**

```text
::: center | right | left | justify
内容（文字、图片、列表等）……
:::
```

**讲解**

| 容器名 | 对齐方式 | 典型用途 |
| :--- | :--- | :--- |
| `center` | 水平居中 | 居中标题、居中配图、居中强调句与居中列表 |
| `right` | 靠右对齐 | 图片落款、引言署名、日期注记 |
| `left` | 靠左对齐 | 在居中或右对齐上下文中恢复局部左对齐 |
| `justify` | 两端对齐 | 中文长段落排版，启用 `inter-ideograph` 对齐策略 |

- 容器名须精确匹配且不接受标题或参数；
- 图片会随 `center / right / left` 自动调整左右对齐；表格、代码块与卡片列表始终保持自身左对齐语义。

**案例**

```markdown
::: center
**居中布局（center）与居中配图**

![知阁写作指南配图](/images/tutorial/cover-guide.svg)
:::

::: right
—— 右对齐布局（right），常用于署名与图注落款
:::

::: left
左对齐布局（left），适合在复杂排版中显式复位至左对齐基线。
:::

::: justify
两端对齐布局（justify）启用了中文排版友好的 `inter-ideograph` 对齐策略，适合较长的中文阐述段落，使左右版心边缘整齐统一，同时在窄屏设备上自然折行，不影响阅读节奏。
:::
```

**效果展示**

::: center
**居中布局（center）与居中配图**

![知阁写作指南配图](/images/tutorial/cover-guide.svg)
:::

::: right
—— 右对齐布局（right），常用于署名与图注落款
:::

::: left
左对齐布局（left），适合在复杂排版中显式复位至左对齐基线。
:::

::: justify
两端对齐布局（justify）启用了中文排版友好的 `inter-ideograph` 对齐策略，适合较长的中文阐述段落，使左右版心边缘整齐统一，同时在窄屏设备上自然折行，不影响阅读节奏。
:::

### 折叠详情容器（details）

**语法**

```text
::: details [自定义标题]
默认收起的折叠内容……
:::
```

**讲解**

- 用于折叠长配置、参考答案、排查日志等补充信息，未填写标题时默认显示「详情」；
- 点击标题栏展开后，左侧箭头平滑旋转 90° 并点亮品牌青翠色，内部可嵌套代码块、表格、列表等任意 Markdown；
- 仅支持经典折叠样式，不参与新版信息框的位置与 `{...}` 选项解析。

**案例**

````markdown
::: details 点击展开查看示例配置
展开后可查看完整配置，内部支持代码块与列表嵌套：

```yaml [application-local.yml]
zhige:
  search:
    provider: mysql
  storage:
    provider: local
```
:::
````

**效果展示**

::: details 点击展开查看示例配置
展开后可查看完整配置，内部支持代码块与列表嵌套：

```yaml [application-local.yml]
zhige:
  search:
    provider: mysql
  storage:
    provider: local
```
:::

### 定理容器与嵌套署名（theorem）

**语法**

```text
::: theorem [定理标题]
定理或核心结论陈述……

::: right
来源署名
:::
:::
```

**讲解**

- 渲染为带书签图标与虚线题头分隔的学术卡片，正文采用主文字色提升权威阅读对比度；
- 支持按嵌套深度配对闭合：内部嵌套 `::: right` 写来源署名时，内层与外层须各自使用单独一行 `:::` 闭合。

**案例**

```markdown
::: theorem CAP 定理（Brewer''s Theorem）
在一个分布式数据存储系统中，最多只能同时满足 **一致性**（Consistency）、**可用性**（Availability）与 **分区容错性**（Partition Tolerance）中的两项。

::: right
—— Eric Brewer, PODC 2000
:::
:::
```

**效果展示**

::: theorem CAP 定理（Brewer''s Theorem）
在一个分布式数据存储系统中，最多只能同时满足 **一致性**（Consistency）、**可用性**（Availability）与 **分区容错性**（Partition Tolerance）中的两项。

::: right
—— Eric Brewer, PODC 2000
:::
:::

## 卡片列表容器

知阁提供两种 YAML 驱动的卡片网格容器：**普通卡片列表**（`cardList`）与 **图文卡片列表**（`cardImgList`），均对链接与颜色做严格白名单校验。

### 普通卡片列表（cardList）

**语法**

````text
::: cardList
```yaml
- name: 卡片标题          # 与 desc 至少填一项
  desc: 一句话简介        # 可选，最多显示两行
  avatar: /path/to/a.png  # 可选，圆形头像
  link: https://...       # 可选，外链新窗打开 / 站内写 /notes/xxx
  bgColor: ''#E0F2FE''      # 可选，带 # 必须加引号
  textColor: ''#0C4A6E''    # 可选，不写时按背景亮度自动选对比色
```
:::
````

**讲解**

| 字段 | 必填 | 说明 |
| :--- | :--- | :--- |
| `name` | 否（与 `desc` 至少一项） | 卡片标题，单行省略保护 |
| `desc` | 否 | 卡片简介，最多展示两行，超出省略 |
| `avatar` | 否 | 左侧圆形头像（带 1px 细腻描边环），仅放行 `http(s)` 与站内绝对路径 |
| `link` | 否 | 整卡跳转链接；外链右上角展示 `↗` 并新窗打开，站内链展示 `›`，不写则为静态卡 |
| `bgColor` | 否 | 自定义背景色（`#hex` / `rgb()` / `var(--token)`），带 `#` 时必须加引号避免被当成 YAML 注释 |
| `textColor` | 否 | 自定义文字色；省略且 `bgColor` 为十六进制色时，按背景亮度自动匹配深/浅对比色 |

**案例**

````markdown
::: cardList
```yaml
- name: Vue 3 官方文档
  desc: 渐进式 JavaScript 框架，外链卡片新窗口打开并展示右上箭头。
  avatar: /images/tutorial/avatar-vue.svg
  link: https://cn.vuejs.org/
- name: 知阁使用指南
  desc: 站内路径卡片当前窗口平滑跳转，右侧展示克制的尖括号提示。
  avatar: /images/tutorial/avatar-zhige.svg
  link: /notes/welcome
- name: 自定义浅色配色卡片
  desc: 同时指定 bgColor 与 textColor，自动保留细腻内描边与顶部高光。
  avatar: /images/tutorial/avatar-doc.svg
  bgColor: ''#E0F2FE''
  textColor: ''#0C4A6E''
  link: https://vitepress.dev/
- name: 深色底自动对比色卡片
  desc: 仅填写十六进制 bgColor 且省略 link，自动选浅色文字并渲染为静态卡片。
  avatar: /images/tutorial/avatar-zhige.svg
  bgColor: ''#1E3A5F''
```
:::
````

**效果展示**

::: cardList
```yaml
- name: Vue 3 官方文档
  desc: 渐进式 JavaScript 框架，外链卡片新窗口打开并展示右上箭头。
  avatar: /images/tutorial/avatar-vue.svg
  link: https://cn.vuejs.org/
- name: 知阁使用指南
  desc: 站内路径卡片当前窗口平滑跳转，右侧展示克制的尖括号提示。
  avatar: /images/tutorial/avatar-zhige.svg
  link: /notes/welcome
- name: 自定义浅色配色卡片
  desc: 同时指定 bgColor 与 textColor，自动保留细腻内描边与顶部高光。
  avatar: /images/tutorial/avatar-doc.svg
  bgColor: ''#E0F2FE''
  textColor: ''#0C4A6E''
  link: https://vitepress.dev/
- name: 深色底自动对比色卡片
  desc: 仅填写十六进制 bgColor 且省略 link，自动选浅色文字并渲染为静态卡片。
  avatar: /images/tutorial/avatar-zhige.svg
  bgColor: ''#1E3A5F''
```
:::

### 图文卡片列表（cardImgList）

**语法**

````text
::: cardImgList
```yaml
- img: /path/to/cover.jpg   # 可选，16:9 封面图
  link: https://...         # 可选，跳转链接
  name: 卡片标题            # 与 desc 至少填一项
  desc: 一句话描述          # 可选，最多显示两行
  author: 作者名            # 可选，底部作者栏
  avatar: /path/to/a.png    # 可选，底部作者圆形头像
```
:::
````

**讲解**

| 字段 | 必填 | 说明 |
| :--- | :--- | :--- |
| `img` | 否 | 顶部 16:9 封面图（`object-fit: cover` 裁切，悬停轻柔缩放），省略时不渲染封面区 |
| `name` | 否（与 `desc` 至少一项） | 卡片标题，链接卡片悬停切换强调色并带方向箭头 |
| `desc` | 否 | 卡片描述，最多显示两行，超出自动省略 |
| `link` | 否 | 整卡跳转链接（外链新窗打开、站内路径当前窗口跳转、不写为静态卡片） |
| `author` | 否 | 底部作者栏展示的作者名，由细线与正文区隔 |
| `avatar` | 否 | 底部作者圆形头像（22px 带细腻描边环） |

- 桌面阅读宽度下自动按自适应画廊网格排布（3 张卡片一行并排展示，窄屏自动折行），摘要与搜索仅提取 `name`、`desc` 与 `author`。

**案例**

````markdown
::: cardImgList
```yaml
- img: /images/tutorial/cover-guide.svg
  link: /notes/welcome
  name: 知阁笔记写作指南
  desc: 从基础语法到信息框容器、布局容器与卡片列表，一篇讲清全站 Markdown 拓展能力。
  author: 知阁
  avatar: /images/tutorial/avatar-zhige.svg
- img: /images/tutorial/cover-design.svg
  link: https://mintlify.com/
  name: 技术文档视觉体系
  desc: 对标 Mintlify 与 Linear 的亮暗双主题阅读美学，由统一视觉令牌驱动。
  author: 设计规范
  avatar: /images/tutorial/avatar-vue.svg
- img: /images/tutorial/cover-notes.svg
  name: 原地写作与知识沉淀
  desc: 省略 link 时渲染为静态图文卡片，支持 1500ms 自动存稿与版本快照回滚。
  author: 工程实践
  avatar: /images/tutorial/avatar-doc.svg
```
:::
````

**效果展示**

::: cardImgList
```yaml
- img: /images/tutorial/cover-guide.svg
  link: /notes/welcome
  name: 知阁笔记写作指南
  desc: 从基础语法到信息框容器、布局容器与卡片列表，一篇讲清全站 Markdown 拓展能力。
  author: 知阁
  avatar: /images/tutorial/avatar-zhige.svg
- img: /images/tutorial/cover-design.svg
  link: https://mintlify.com/
  name: 技术文档视觉体系
  desc: 对标 Mintlify 与 Linear 的亮暗双主题阅读美学，由统一视觉令牌驱动。
  author: 设计规范
  avatar: /images/tutorial/avatar-vue.svg
- img: /images/tutorial/cover-notes.svg
  name: 原地写作与知识沉淀
  desc: 省略 link 时渲染为静态图文卡片，支持 1500ms 自动存稿与版本快照回滚。
  author: 工程实践
  avatar: /images/tutorial/avatar-doc.svg
```
:::

## 使用规范与速查

1. **YAML 颜色必须加引号**：在 `cardList` 中写十六进制色时必须包裹引号（如 `bgColor: ''#E0F2FE''`），否则 `#` 会被识别为 YAML 注释。
2. **标题首词与图标重名时加引号**：如 `::: red "flag 的含义"`，或改用高级语法 `::: {color=red} flag 的含义`，避免首词被解析为图标。
3. **成对闭合容器**：嵌套容器（如 `theorem` 内嵌 `right`）时，内层与外层均需单独一行 `:::` 闭合；代码块与行内代码中的 `:::` 不会被解析。
4. **安全与视觉边界**：渲染管线始终保持 `html: false` 并经 DOMPurify 严格白名单清洗；所有样式由全站令牌统一驱动，确保亮暗双主题长期一致。
',
'欢迎来到 **知阁（ZhiGe）** —— 一套纯粹、现代、克制的个人笔记与技术博客系统。本文整合了站点上手指引与全站全部 Markdown 拓展语法，每个拓展模块均按 **「语法 → 讲解 → 案例 → 效果展示」** 编排，案例源码与渲染效果 100% 一一对应，你可以直接对照或复制使用。

## 阅读与写作一体化

点击页面右上角的 **账户** 登录后，无需跳转到复杂后台即可原地完成全部创作与管理：

- **左侧目录树**：原地新建文档、分组与外链（最多 4 级），支持拖拽排序与单篇 `.md` 导入；
- **当前正文区**：点击右上角 **编辑** 原地切换至 CodeMirror 6 分栏编辑器，草稿 1500ms 防抖自动保存；
- **右侧章节大纲**：自动提取正文中的 `H2` / `H3` / `H4` 标题并随阅读滚动实时高亮；
- **快捷交互**：按 `Ctrl + K`（macOS 为 `Cmd + K`）唤起全站瞬时搜索；在编辑器中输入 `/` 唤起快捷块面板，直接粘贴或拖拽图片会自动上传。

::: tip 默认账号提示
初始管理员账号与密码均为 `admin`，首次登录后系统将强制引导修改用户名、邮箱与密码，保障站点安全。
:::

## 基础排版与代码增强

知阁支持标准 GFM 语法，并针对中文技术笔记做了专项优化（单换行即换行、外链自动附带右上箭头、容器内标题不污染大纲、支持 `<mark>` 高亮文本）。

| 能力 | 写法 | 说明 |
| :--- | :--- | :--- |
| 标题与大纲 | `## 二级标题` ~ `#### 四级标题` | `H2–H4` 自动生成锚点并进入右侧大纲 |
| 文本强调 | `**加粗**`、`*斜体*`、`~~删除线~~`、`` `行内代码` `` | 支持 `<mark>荧光高亮</mark>` 标注重点 |
| 引用块 | `> 引用内容` | 支持多行与嵌套，无圆角竖线排版 |
| 外链增强 | `[文字](https://...)` | 自动新窗口打开并附加右上箭头图标 |
| 任务清单 | `- [x] 已完成` / `- [ ] 待办` | 渲染为高对比度自定义青翠复选框 |
| 数学公式 | 行内 `$a^2 + b^2 = c^2$` / 块级 `$$...$$` | 基于 KaTeX 离线渲染 |
| Mermaid 图表 | 围栏语言标注 `mermaid` | 点阵画布渲染，自动随主题切换配色 |

> 好的技术文档排版应当像精印的纸面书籍——克制、清晰、层次分明，让内容本身成为唯一主角。

### 代码块与行聚焦

**语法**

````text
```语言{高亮行号或区间} [自定义标题]
代码内容...
```
````

**讲解**

- `语言`：支持 Shiki 全语种亮暗双主题语法高亮，切换主题无闪屏；
- `{高亮行号或区间}`（可选）：支持单行与区间并用英文逗号分隔，如 `{2,4-6}`，高亮行同时点亮行号；
- `[自定义标题]`（可选）：显示在代码卡片左上角（如文件名），省略时默认显示语言名；右上角自带一键复制按钮。

**案例**

````markdown
```java{2,4} [HelloZhiGe.java]
public class HelloZhiGe {
    public static void main(String[] args) {
        String site = "知阁 ZhiGe";
        System.out.println("Hello, " + site + "!");
    }
}
```
````

**效果展示**

```java{2,4} [HelloZhiGe.java]
public class HelloZhiGe {
    public static void main(String[] args) {
        String site = "知阁 ZhiGe";
        System.out.println("Hello, " + site + "!");
    }
}
```

### 多标签代码组（code-group）

**语法**

````text
::: code-group
```语言 [标签1]
代码 1
```
```语言 [标签2]
代码 2
```
:::
````

**讲解**

- 将多语言实现或多包管理器命令合并为一张可切换的卡片，避免页面被重复代码块拉长；
- 每个围栏块的 `[标签]` 作为顶栏 Tab 标题，未填写时回退为语言名；
- 点击右上角「复制」按钮时，仅复制当前激活 Tab 内的代码内容。

**案例**

````markdown
::: code-group
```bash [pnpm]
pnpm install
pnpm dev
```

```bash [npm]
npm install
npm run dev
```

```ts [renderer.ts]
import { renderMarkdown } from ''@/markdown/renderer''

const { html, toc } = renderMarkdown(''# Hello, 知阁'')
```
:::
````

**效果展示**

::: code-group
```bash [pnpm]
pnpm install
pnpm dev
```

```bash [npm]
npm install
npm run dev
```

```ts [renderer.ts]
import { renderMarkdown } from ''@/markdown/renderer''

const { html, toc } = renderMarkdown(''# Hello, 知阁'')
```
:::

### 任务清单、数学公式与 Mermaid

**语法**

````text
- [x] 已完成事项
- [ ] 待完成事项

行内公式：$E = mc^2$

$$
\\mathcal{L}(\\theta) = -\\frac{1}{N} \\sum_{i=1}^{N} y_i \\log \\hat{y}_i
$$

```mermaid
flowchart LR
  A[草稿] --> B[发布]
```
````

**讲解**

- **任务清单**：使用 `- [x]` 与 `- [ ]`，前端渲染为自定义青翠复选框，避免浏览器禁用态灰暗显示；
- **数学公式**：支持 KaTeX 行内（`$...$`）与块级（`$$...$$`）公式，自动规避 `$100 和 $200` 等货币误判；
- **Mermaid 图表**：围栏语言写 `mermaid`，支持 `flowchart`、`sequenceDiagram`、`classDiagram`、`stateDiagram` 等图表类型，渲染在精密点阵画布中并随亮暗主题自动重绘。

**案例**

````markdown
- [x] 阅读端与编辑器预览 100% 共用同一渲染管线
- [x] 支持亮色纸感与深邃暗黑双主题无闪屏切换
- [ ] 在左侧目录树中新建你的第一篇技术笔记

行内公式示例：质能方程 $E = mc^2$ 与勾股定理 $a^2 + b^2 = c^2$。

$$
\\mathcal{L}(\\theta) = -\\frac{1}{N} \\sum_{i=1}^{N} \\left[ y_i \\log \\hat{y}_i + (1 - y_i) \\log(1 - \\hat{y}_i) \\right]
$$

```mermaid
flowchart LR
  A[原地写作] --> B[1500ms 防抖存草稿]
  B --> C[点击发布]
  C --> D[生成版本快照]
  C --> E[更新检索索引]
```
````

**效果展示**

- [x] 阅读端与编辑器预览 100% 共用同一渲染管线
- [x] 支持亮色纸感与深邃暗黑双主题无闪屏切换
- [ ] 在左侧目录树中新建你的第一篇技术笔记

行内公式示例：质能方程 $E = mc^2$ 与勾股定理 $a^2 + b^2 = c^2$。

$$
\\mathcal{L}(\\theta) = -\\frac{1}{N} \\sum_{i=1}^{N} \\left[ y_i \\log \\hat{y}_i + (1 - y_i) \\log(1 - \\hat{y}_i) \\right]
$$

```mermaid
flowchart LR
  A[原地写作] --> B[1500ms 防抖存草稿]
  B --> C[点击发布]
  C --> D[生成版本快照]
  C --> E[更新检索索引]
```

## 信息框容器（Callout）

知阁同时支持两套信息框容器：**经典预设容器**与**新版自定义信息框容器**（支持 10 种自适应色板、20 个内置线性图标、任意 Emoji 与无标题模式）。

### 经典预设容器

**语法**

```text
::: tip|info|note|warning|danger [自定义标题]
正文内容……
:::
```

**讲解**

| 预设类型 | 默认标题 | 语义图标 | 适用场景 |
| :--- | :--- | :--- | :--- |
| `tip` | 提示 | 灯泡 | 最佳实践、快捷技巧与推荐方案 |
| `info` | 说明 | 信息圆圈 | 背景说明、版本信息与上下文补充 |
| `note` | 笔记 | 钢笔 | 补充笔记、嵌套列表与代码要点 |
| `warning` | 注意 | 警示三角 | 边界条件、兼容性差异与易错配置 |
| `danger` | 警告 | 叉号圆圈 | 不可逆操作、安全红线与高危警告 |

- 仅写预设名（可附带自定义标题）时使用经典语义样式，容器内可正常书写列表、行内代码与多段落；
- 容器内的标题会自动降级为普通强调段落，不会污染右侧章节大纲。

**案例**

```markdown
::: tip 提示（tip）
适合记录最佳实践、快捷技巧与推荐方案，自带灯泡语义图标。
:::

::: info 说明（info）
适合补充背景知识、版本说明或上下文信息，自带信息圆圈图标。
:::

::: note 笔记（note）
支持在容器内嵌套列表与行内代码 `tokens.css`：
- 容器内标题自动降级，不进入右侧大纲；
- 所有容器按嵌套深度正确配对闭合。
:::

::: warning 注意（warning）
适合提醒边界条件、兼容性差异或容易踩坑的配置项。
:::

::: danger 警告（danger）
适合标识不可逆操作、安全红线或高风险变更。
:::
```

**效果展示**

::: tip 提示（tip）
适合记录最佳实践、快捷技巧与推荐方案，自带灯泡语义图标。
:::

::: info 说明（info）
适合补充背景知识、版本说明或上下文信息，自带信息圆圈图标。
:::

::: note 笔记（note）
支持在容器内嵌套列表与行内代码 `tokens.css`：
- 容器内标题自动降级，不进入右侧大纲；
- 所有容器按嵌套深度正确配对闭合。
:::

::: warning 注意（warning）
适合提醒边界条件、兼容性差异或容易踩坑的配置项。
:::

::: danger 警告（danger）
适合标识不可逆操作、安全红线或高风险变更。
:::

### 新版信息框（位置语法）

**语法**

```text
::: [颜色或预设] [图标] [标题]
正文内容……
:::
```

**讲解**

从左到右按位置依次解析：

1. **第一格（必填）**：命名色板、十六进制色（如 `#16a34a`）或预设名（`note / tip / info / warning / danger`）；
2. **第二格（可选）**：图标。仅当命中 20 个内置图标名或为 Emoji 时才识别为图标，否则连同后文一并视为标题；
3. **剩余文字（可选）**：标题文本。通用色板省略标题时不渲染标题栏；预设做底省略标题时回退预设默认标题；
4. 若标题首词恰好与图标名重名（如 `flag`），用引号包住标题即可规避：`::: red "flag 的含义"`。

**案例**

```markdown
::: blue flag 里程碑目标
新版信息框采用柔和通透色相底纹、发丝全框与 22px 圆角图标徽章。
:::

::: danger warn 高危变更提醒
使用预设做底 + 图标即可切换为新版信息框样式。
:::

::: orange 🔥 Emoji 图标支持
第二格也可以直接写任意 Emoji，视觉基线与内置线性图标完全一致。
:::

::: green
不写标题时不显示标题栏，上下留白对称舒适。
:::
```

**效果展示**

::: blue flag 里程碑目标
新版信息框采用柔和通透色相底纹、发丝全框与 22px 圆角图标徽章。
:::

::: danger warn 高危变更提醒
使用预设做底 + 图标即可切换为新版信息框样式。
:::

::: orange 🔥 Emoji 图标支持
第二格也可以直接写任意 Emoji，视觉基线与内置线性图标完全一致。
:::

::: green
不写标题时不显示标题栏，上下留白对称舒适。
:::

### 新版信息框（高级选项与色板图标）

**语法**

```text
::: {color=色板或#hex,icon=图标或Emoji,title="标题",notitle} [裸标题]
正文内容……
:::
```

**讲解**

| 选项 | 取值 | 说明 |
| :--- | :--- | :--- |
| `color` | 命名色板 / `#rgb` / `#rrggbb` | 信息框主题强调色，非法值自动回退默认色 |
| `icon` | 内置图标名 / 任意 Emoji | 标题栏左侧 22px 徽章内展示的图标 |
| `title` | 任意文本（含空格需引号） | 自定义标题文字，优先级高于 `}` 后的裸标题 |
| `notitle` | 布尔标志（`notitle` 或 `notitle=true`） | 强制隐藏标题栏（图标与标题均不显示） |

- **10 种内置命名色板**（自动适配亮 / 暗主题）：`black` · `gray`（`grey`） · `blue` · `green` · `orange` · `red` · `purple` · `cyan` · `yellow` · `pink`；
- **20 个内置线性图标**：`flag` · `warn` · `info` · `check` · `star` · `pin` · `fire` · `bulb` · `note` · `question` · `heart` · `zap` · `bell` · `book` · `code` · `clock` · `link` · `bookmark` · `shield` · `x`。

**案例**

```markdown
::: {color=purple,icon=star,title="高级选项：自定义标题与颜色"}
支持 `color`、`icon`、`title`、`notitle` 四个选项，也可与预设混用，例如 `::: warning 标题 {color=black,icon=shield}`。
:::

::: {color=cyan,notitle}
开启 `notitle` 后隐藏标题栏，适合简洁高亮一段总结。
:::

::: black shield 深墨色系自适应演示
`black` 色板在亮色纸感主题下为深墨灰，在暗黑主题下自动提亮为浅灰蓝，确保对比度。
:::
```

**效果展示**

::: {color=purple,icon=star,title="高级选项：自定义标题与颜色"}
支持 `color`、`icon`、`title`、`notitle` 四个选项，也可与预设混用，例如 `::: warning 标题 {color=black,icon=shield}`。
:::

::: {color=cyan,notitle}
开启 `notitle` 后隐藏标题栏，适合简洁高亮一段总结。
:::

::: black shield 深墨色系自适应演示
`black` 色板在亮色纸感主题下为深墨灰，在暗黑主题下自动提亮为浅灰蓝，确保对比度。
:::

## 布局、折叠与定理容器

### 对齐布局容器（center / right / left / justify）

**语法**

```text
::: center | right | left | justify
内容（文字、图片、列表等）……
:::
```

**讲解**

| 容器名 | 对齐方式 | 典型用途 |
| :--- | :--- | :--- |
| `center` | 水平居中 | 居中标题、居中配图、居中强调句与居中列表 |
| `right` | 靠右对齐 | 图片落款、引言署名、日期注记 |
| `left` | 靠左对齐 | 在居中或右对齐上下文中恢复局部左对齐 |
| `justify` | 两端对齐 | 中文长段落排版，启用 `inter-ideograph` 对齐策略 |

- 容器名须精确匹配且不接受标题或参数；
- 图片会随 `center / right / left` 自动调整左右对齐；表格、代码块与卡片列表始终保持自身左对齐语义。

**案例**

```markdown
::: center
**居中布局（center）与居中配图**

![知阁写作指南配图](/images/tutorial/cover-guide.svg)
:::

::: right
—— 右对齐布局（right），常用于署名与图注落款
:::

::: left
左对齐布局（left），适合在复杂排版中显式复位至左对齐基线。
:::

::: justify
两端对齐布局（justify）启用了中文排版友好的 `inter-ideograph` 对齐策略，适合较长的中文阐述段落，使左右版心边缘整齐统一，同时在窄屏设备上自然折行，不影响阅读节奏。
:::
```

**效果展示**

::: center
**居中布局（center）与居中配图**

![知阁写作指南配图](/images/tutorial/cover-guide.svg)
:::

::: right
—— 右对齐布局（right），常用于署名与图注落款
:::

::: left
左对齐布局（left），适合在复杂排版中显式复位至左对齐基线。
:::

::: justify
两端对齐布局（justify）启用了中文排版友好的 `inter-ideograph` 对齐策略，适合较长的中文阐述段落，使左右版心边缘整齐统一，同时在窄屏设备上自然折行，不影响阅读节奏。
:::

### 折叠详情容器（details）

**语法**

```text
::: details [自定义标题]
默认收起的折叠内容……
:::
```

**讲解**

- 用于折叠长配置、参考答案、排查日志等补充信息，未填写标题时默认显示「详情」；
- 点击标题栏展开后，左侧箭头平滑旋转 90° 并点亮品牌青翠色，内部可嵌套代码块、表格、列表等任意 Markdown；
- 仅支持经典折叠样式，不参与新版信息框的位置与 `{...}` 选项解析。

**案例**

````markdown
::: details 点击展开查看示例配置
展开后可查看完整配置，内部支持代码块与列表嵌套：

```yaml [application-local.yml]
zhige:
  search:
    provider: mysql
  storage:
    provider: local
```
:::
````

**效果展示**

::: details 点击展开查看示例配置
展开后可查看完整配置，内部支持代码块与列表嵌套：

```yaml [application-local.yml]
zhige:
  search:
    provider: mysql
  storage:
    provider: local
```
:::

### 定理容器与嵌套署名（theorem）

**语法**

```text
::: theorem [定理标题]
定理或核心结论陈述……

::: right
来源署名
:::
:::
```

**讲解**

- 渲染为带书签图标与虚线题头分隔的学术卡片，正文采用主文字色提升权威阅读对比度；
- 支持按嵌套深度配对闭合：内部嵌套 `::: right` 写来源署名时，内层与外层须各自使用单独一行 `:::` 闭合。

**案例**

```markdown
::: theorem CAP 定理（Brewer''s Theorem）
在一个分布式数据存储系统中，最多只能同时满足 **一致性**（Consistency）、**可用性**（Availability）与 **分区容错性**（Partition Tolerance）中的两项。

::: right
—— Eric Brewer, PODC 2000
:::
:::
```

**效果展示**

::: theorem CAP 定理（Brewer''s Theorem）
在一个分布式数据存储系统中，最多只能同时满足 **一致性**（Consistency）、**可用性**（Availability）与 **分区容错性**（Partition Tolerance）中的两项。

::: right
—— Eric Brewer, PODC 2000
:::
:::

## 卡片列表容器

知阁提供两种 YAML 驱动的卡片网格容器：**普通卡片列表**（`cardList`）与 **图文卡片列表**（`cardImgList`），均对链接与颜色做严格白名单校验。

### 普通卡片列表（cardList）

**语法**

````text
::: cardList
```yaml
- name: 卡片标题          # 与 desc 至少填一项
  desc: 一句话简介        # 可选，最多显示两行
  avatar: /path/to/a.png  # 可选，圆形头像
  link: https://...       # 可选，外链新窗打开 / 站内写 /notes/xxx
  bgColor: ''#E0F2FE''      # 可选，带 # 必须加引号
  textColor: ''#0C4A6E''    # 可选，不写时按背景亮度自动选对比色
```
:::
````

**讲解**

| 字段 | 必填 | 说明 |
| :--- | :--- | :--- |
| `name` | 否（与 `desc` 至少一项） | 卡片标题，单行省略保护 |
| `desc` | 否 | 卡片简介，最多展示两行，超出省略 |
| `avatar` | 否 | 左侧圆形头像（带 1px 细腻描边环），仅放行 `http(s)` 与站内绝对路径 |
| `link` | 否 | 整卡跳转链接；外链右上角展示 `↗` 并新窗打开，站内链展示 `›`，不写则为静态卡 |
| `bgColor` | 否 | 自定义背景色（`#hex` / `rgb()` / `var(--token)`），带 `#` 时必须加引号避免被当成 YAML 注释 |
| `textColor` | 否 | 自定义文字色；省略且 `bgColor` 为十六进制色时，按背景亮度自动匹配深/浅对比色 |

**案例**

````markdown
::: cardList
```yaml
- name: Vue 3 官方文档
  desc: 渐进式 JavaScript 框架，外链卡片新窗口打开并展示右上箭头。
  avatar: /images/tutorial/avatar-vue.svg
  link: https://cn.vuejs.org/
- name: 知阁使用指南
  desc: 站内路径卡片当前窗口平滑跳转，右侧展示克制的尖括号提示。
  avatar: /images/tutorial/avatar-zhige.svg
  link: /notes/welcome
- name: 自定义浅色配色卡片
  desc: 同时指定 bgColor 与 textColor，自动保留细腻内描边与顶部高光。
  avatar: /images/tutorial/avatar-doc.svg
  bgColor: ''#E0F2FE''
  textColor: ''#0C4A6E''
  link: https://vitepress.dev/
- name: 深色底自动对比色卡片
  desc: 仅填写十六进制 bgColor 且省略 link，自动选浅色文字并渲染为静态卡片。
  avatar: /images/tutorial/avatar-zhige.svg
  bgColor: ''#1E3A5F''
```
:::
````

**效果展示**

::: cardList
```yaml
- name: Vue 3 官方文档
  desc: 渐进式 JavaScript 框架，外链卡片新窗口打开并展示右上箭头。
  avatar: /images/tutorial/avatar-vue.svg
  link: https://cn.vuejs.org/
- name: 知阁使用指南
  desc: 站内路径卡片当前窗口平滑跳转，右侧展示克制的尖括号提示。
  avatar: /images/tutorial/avatar-zhige.svg
  link: /notes/welcome
- name: 自定义浅色配色卡片
  desc: 同时指定 bgColor 与 textColor，自动保留细腻内描边与顶部高光。
  avatar: /images/tutorial/avatar-doc.svg
  bgColor: ''#E0F2FE''
  textColor: ''#0C4A6E''
  link: https://vitepress.dev/
- name: 深色底自动对比色卡片
  desc: 仅填写十六进制 bgColor 且省略 link，自动选浅色文字并渲染为静态卡片。
  avatar: /images/tutorial/avatar-zhige.svg
  bgColor: ''#1E3A5F''
```
:::

### 图文卡片列表（cardImgList）

**语法**

````text
::: cardImgList
```yaml
- img: /path/to/cover.jpg   # 可选，16:9 封面图
  link: https://...         # 可选，跳转链接
  name: 卡片标题            # 与 desc 至少填一项
  desc: 一句话描述          # 可选，最多显示两行
  author: 作者名            # 可选，底部作者栏
  avatar: /path/to/a.png    # 可选，底部作者圆形头像
```
:::
````

**讲解**

| 字段 | 必填 | 说明 |
| :--- | :--- | :--- |
| `img` | 否 | 顶部 16:9 封面图（`object-fit: cover` 裁切，悬停轻柔缩放），省略时不渲染封面区 |
| `name` | 否（与 `desc` 至少一项） | 卡片标题，链接卡片悬停切换强调色并带方向箭头 |
| `desc` | 否 | 卡片描述，最多显示两行，超出自动省略 |
| `link` | 否 | 整卡跳转链接（外链新窗打开、站内路径当前窗口跳转、不写为静态卡片） |
| `author` | 否 | 底部作者栏展示的作者名，由细线与正文区隔 |
| `avatar` | 否 | 底部作者圆形头像（22px 带细腻描边环） |

- 桌面阅读宽度下自动按自适应画廊网格排布（3 张卡片一行并排展示，窄屏自动折行），摘要与搜索仅提取 `name`、`desc` 与 `author`。

**案例**

````markdown
::: cardImgList
```yaml
- img: /images/tutorial/cover-guide.svg
  link: /notes/welcome
  name: 知阁笔记写作指南
  desc: 从基础语法到信息框容器、布局容器与卡片列表，一篇讲清全站 Markdown 拓展能力。
  author: 知阁
  avatar: /images/tutorial/avatar-zhige.svg
- img: /images/tutorial/cover-design.svg
  link: https://mintlify.com/
  name: 技术文档视觉体系
  desc: 对标 Mintlify 与 Linear 的亮暗双主题阅读美学，由统一视觉令牌驱动。
  author: 设计规范
  avatar: /images/tutorial/avatar-vue.svg
- img: /images/tutorial/cover-notes.svg
  name: 原地写作与知识沉淀
  desc: 省略 link 时渲染为静态图文卡片，支持 1500ms 自动存稿与版本快照回滚。
  author: 工程实践
  avatar: /images/tutorial/avatar-doc.svg
```
:::
````

**效果展示**

::: cardImgList
```yaml
- img: /images/tutorial/cover-guide.svg
  link: /notes/welcome
  name: 知阁笔记写作指南
  desc: 从基础语法到信息框容器、布局容器与卡片列表，一篇讲清全站 Markdown 拓展能力。
  author: 知阁
  avatar: /images/tutorial/avatar-zhige.svg
- img: /images/tutorial/cover-design.svg
  link: https://mintlify.com/
  name: 技术文档视觉体系
  desc: 对标 Mintlify 与 Linear 的亮暗双主题阅读美学，由统一视觉令牌驱动。
  author: 设计规范
  avatar: /images/tutorial/avatar-vue.svg
- img: /images/tutorial/cover-notes.svg
  name: 原地写作与知识沉淀
  desc: 省略 link 时渲染为静态图文卡片，支持 1500ms 自动存稿与版本快照回滚。
  author: 工程实践
  avatar: /images/tutorial/avatar-doc.svg
```
:::

## 使用规范与速查

1. **YAML 颜色必须加引号**：在 `cardList` 中写十六进制色时必须包裹引号（如 `bgColor: ''#E0F2FE''`），否则 `#` 会被识别为 YAML 注释。
2. **标题首词与图标重名时加引号**：如 `::: red "flag 的含义"`，或改用高级语法 `::: {color=red} flag 的含义`，避免首词被解析为图标。
3. **成对闭合容器**：嵌套容器（如 `theorem` 内嵌 `right`）时，内层与外层均需单独一行 `:::` 闭合；代码块与行内代码中的 `:::` 不会被解析。
4. **安全与视觉边界**：渲染管线始终保持 `html: false` 并经 DOMPurify 严格白名单清洗；所有样式由全站令牌统一驱动，确保亮暗双主题长期一致。
',
'[{"id":"阅读与写作一体化","title":"阅读与写作一体化","level":2},{"id":"基础排版与代码增强","title":"基础排版与代码增强","level":2},{"id":"代码块与行聚焦","title":"代码块与行聚焦","level":3},{"id":"多标签代码组code-group","title":"多标签代码组（code-group）","level":3},{"id":"任务清单数学公式与-mermaid","title":"任务清单、数学公式与 Mermaid","level":3},{"id":"信息框容器callout","title":"信息框容器（Callout）","level":2},{"id":"经典预设容器","title":"经典预设容器","level":3},{"id":"新版信息框位置语法","title":"新版信息框（位置语法）","level":3},{"id":"新版信息框高级选项与色板图标","title":"新版信息框（高级选项与色板图标）","level":3},{"id":"布局折叠与定理容器","title":"布局、折叠与定理容器","level":2},{"id":"对齐布局容器center-right-left-justify","title":"对齐布局容器（center / right / left / justify）","level":3},{"id":"折叠详情容器details","title":"折叠详情容器（details）","level":3},{"id":"定理容器与嵌套署名theorem","title":"定理容器与嵌套署名（theorem）","level":3},{"id":"卡片列表容器","title":"卡片列表容器","level":2},{"id":"普通卡片列表cardlist","title":"普通卡片列表（cardList）","level":3},{"id":"图文卡片列表cardimglist","title":"图文卡片列表（cardImgList）","level":3},{"id":"使用规范与速查","title":"使用规范与速查","level":2}]'
);
