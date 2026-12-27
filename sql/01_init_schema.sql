-- ZhiGe (知阁) V2 初始化建表脚本（极简单站笔记/博客版，手动执行，严禁引入 Flyway/Liquibase）
-- 用法：mysql -u root -p < sql/01_init_schema.sql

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

-- 6. 文件上传记录表
CREATE TABLE IF NOT EXISTS sys_file (
    id              BIGINT       NOT NULL,
    uploader_id     BIGINT       NOT NULL,
    storage_type    VARCHAR(16)  NOT NULL COMMENT 'LOCAL / S3',
    object_key      VARCHAR(256) NOT NULL COMMENT '存储对象路径',
    access_url      VARCHAR(512) NOT NULL COMMENT '对外访问URL',
    original_name   VARCHAR(256) NOT NULL COMMENT '原始文件名',
    mime_type       VARCHAR(64)  NOT NULL COMMENT '实际检测到的 MIME 类型',
    size_bytes      BIGINT       NOT NULL COMMENT '字节大小',
    sha256          CHAR(64)     NOT NULL COMMENT '文件哈希',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_uploader (uploader_id),
    KEY idx_sha256 (sha256)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文件资源表';

-- 7. 用户阅读进度记录表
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

-- 初始站点与系统配置
INSERT IGNORE INTO sys_config (config_key, config_value, description) VALUES
    ('site.title', '知阁', '站点名称'),
    ('site.tagline', '沉淀思考，构建清晰优雅的技术笔记与数字花园', '首页副标题标语'),
    ('site.nav_links', '[]', '顶栏自定义外链配置(JSON数组)'),
    ('upload.max_image_mb', '10', '单张图片最大上传体积(MB)');
