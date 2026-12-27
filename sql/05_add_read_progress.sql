-- ZhiGe (知阁) V2 增量变更脚本：新增用户阅读进度表（user_read_progress）与顶栏外链配置（手动执行）
-- 用法：Get-Content sql/05_add_read_progress.sql -Raw -Encoding UTF8 | mysql -u root -p --default-character-set=utf8mb4 zhige

USE zhige;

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

INSERT IGNORE INTO sys_config (config_key, config_value, description) VALUES
    ('site.nav_links', '[]', '顶栏自定义外链配置(JSON数组)');
