-- ZhiGe (知阁) V1 初始化建表脚本（手动执行，严禁引入 Flyway/Liquibase）
-- 用法：mysql -u root -p < sql/01_init_schema.sql

CREATE DATABASE IF NOT EXISTS zhige
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

USE zhige;

-- 1. 用户表
CREATE TABLE IF NOT EXISTS sys_user (
    id              BIGINT       NOT NULL COMMENT '主键ID',
    username        VARCHAR(32)  NOT NULL COMMENT '唯一用户名，用于 /@username 路由',
    email           VARCHAR(128) NOT NULL COMMENT '唯一邮箱',
    password_hash   VARCHAR(128) NOT NULL COMMENT 'BCrypt 密码哈希',
    nickname        VARCHAR(64)  NOT NULL COMMENT '显示昵称',
    avatar_url      VARCHAR(512) DEFAULT '' COMMENT '头像地址',
    bio             VARCHAR(256) DEFAULT '' COMMENT '个人简介',
    role            VARCHAR(16)  NOT NULL DEFAULT 'USER' COMMENT '角色: USER / ADMIN',
    status          TINYINT      NOT NULL DEFAULT 1 COMMENT '状态: 1正常 0封禁',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username),
    UNIQUE KEY uk_email (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';

-- 2. 系统配置表
CREATE TABLE IF NOT EXISTS sys_config (
    config_key      VARCHAR(64)  NOT NULL COMMENT '配置键',
    config_value    VARCHAR(512) NOT NULL COMMENT '配置值',
    description     VARCHAR(256) DEFAULT '' COMMENT '配置说明',
    updated_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (config_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统全局配置表';

-- 3. 知识库表
CREATE TABLE IF NOT EXISTS kb_book (
    id                    BIGINT       NOT NULL COMMENT '主键ID',
    owner_id              BIGINT       NOT NULL COMMENT '所属作者ID',
    slug                  VARCHAR(64)  NOT NULL COMMENT 'URL路径标识，作者维度唯一',
    name                  VARCHAR(100) NOT NULL COMMENT '知识库名称',
    description           VARCHAR(500) DEFAULT '' COMMENT '简介',
    cover_url             VARCHAR(512) DEFAULT '' COMMENT '封面图',
    category              VARCHAR(32)  NOT NULL DEFAULT 'TECH' COMMENT '分类标签',
    visibility            VARCHAR(16)  NOT NULL DEFAULT 'PRIVATE' COMMENT 'PUBLIC / PASSWORD / PRIVATE',
    show_in_plaza         TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '公开时是否展示在发现广场',
    access_password_hash  VARCHAR(128) DEFAULT NULL COMMENT '加密分享密码哈希',
    password_version      INT          NOT NULL DEFAULT 0 COMMENT '密码版本号，改密递增令旧访问Token失效',
    is_featured           TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否广场置顶推荐(超管)',
    audit_status          VARCHAR(16)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL / TAKEDOWN(违规下架)',
    like_count            INT          NOT NULL DEFAULT 0 COMMENT '点赞数',
    star_count            INT          NOT NULL DEFAULT 0 COMMENT '收藏数',
    view_count            BIGINT       NOT NULL DEFAULT 0 COMMENT '浏览量',
    deleted_ts            BIGINT       NOT NULL DEFAULT 0 COMMENT '0表示未删除，非0为逻辑删除毫秒时间戳',
    created_at            DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at            DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_owner_slug_del (owner_id, slug, deleted_ts),
    KEY idx_plaza (visibility, show_in_plaza, audit_status, deleted_ts, is_featured, updated_at),
    KEY idx_owner_del (owner_id, deleted_ts)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库表';

-- 4. 知识库互动表（点赞 / 收藏）
CREATE TABLE IF NOT EXISTS kb_interaction (
    id              BIGINT       NOT NULL,
    user_id         BIGINT       NOT NULL,
    book_id         BIGINT       NOT NULL,
    action_type     VARCHAR(16)  NOT NULL COMMENT 'LIKE / STAR',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_book_action (user_id, book_id, action_type),
    KEY idx_book_action (book_id, action_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库点赞收藏表';

-- 5. 目录树节点轻表（高频查询、缓存友好）
CREATE TABLE IF NOT EXISTS doc_node (
    id                      BIGINT       NOT NULL COMMENT '节点/文档ID',
    book_id                 BIGINT       NOT NULL COMMENT '所属知识库ID',
    parent_id               BIGINT       NOT NULL DEFAULT 0 COMMENT '父节点ID，0表示根节点',
    node_type               VARCHAR(16)  NOT NULL COMMENT 'DOC(文档) / GROUP(纯分组) / LINK(外链)',
    slug                    VARCHAR(64)  NOT NULL COMMENT '文档URL标识，知识库内唯一',
    title                   VARCHAR(128) NOT NULL COMMENT '标题',
    external_url            VARCHAR(512) DEFAULT NULL COMMENT '外链地址(仅LINK有效)',
    sort_order              INT          NOT NULL DEFAULT 0 COMMENT '同级排序号(升序)',
    depth                   TINYINT      NOT NULL DEFAULT 1 COMMENT '层级深度: 1~4',
    is_published            TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否至少发布过一次(公开端可见)',
    has_unpublished_changes TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '草稿是否有未发布改动',
    current_version_no      INT          NOT NULL DEFAULT 0 COMMENT '当前最新已发布版本号',
    word_count              INT          NOT NULL DEFAULT 0 COMMENT '已发布正文字数',
    last_published_at       DATETIME(3)  DEFAULT NULL COMMENT '最后发布时间',
    deleted_ts              BIGINT       NOT NULL DEFAULT 0 COMMENT '0未删除，非0为删除毫秒时间戳',
    delete_source           VARCHAR(16)  DEFAULT NULL COMMENT 'DIRECT(主动删除) / CASCADE(父级删除连带)',
    created_at              DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at              DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_book_slug_del (book_id, slug, deleted_ts),
    KEY idx_book_parent_sort (book_id, deleted_ts, parent_id, sort_order),
    KEY idx_recycle (deleted_ts, delete_source)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库目录树节点表';

-- 6. 文档正文表（与 doc_node 1:1 关联，仅 DOC 类型有记录）
CREATE TABLE IF NOT EXISTS doc_content (
    doc_id              BIGINT       NOT NULL COMMENT '关联 doc_node.id',
    book_id             BIGINT       NOT NULL COMMENT '冗余 book_id 便于清理与隔离',
    draft_content       MEDIUMTEXT   NOT NULL COMMENT '草稿 Markdown 原文',
    published_content   MEDIUMTEXT   DEFAULT NULL COMMENT '线上已发布 Markdown 原文',
    published_toc_json  JSON         DEFAULT NULL COMMENT '预提取的 H2-H4 标题大纲 JSON',
    updated_at          DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (doc_id),
    KEY idx_book (book_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文档正文分离表';

-- 7. 文档历史版本快照表（每次发布写入，单文档上限 50 版）
CREATE TABLE IF NOT EXISTS doc_version (
    id              BIGINT       NOT NULL,
    doc_id          BIGINT       NOT NULL COMMENT '文档ID',
    book_id         BIGINT       NOT NULL COMMENT '所属知识库ID',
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

-- 8. 文件上传记录表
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

-- 初始系统配置
INSERT IGNORE INTO sys_config (config_key, config_value, description) VALUES
    ('registration.enabled', 'true', '是否开放新用户注册'),
    ('upload.max_image_mb', '10', '单张图片最大上传体积(MB)');
