-- ZhiGe (知阁) AI 知识库专用 PostgreSQL 向量检索初始化脚本
-- 依赖扩展：pgvector (建议 >= 0.7.0)、pg_trgm
-- 用法：psql -h <host> -p <port> -U <user> -d <database> -f sql/pg_ai_vector_init.sql

CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- 知识库文档语义分块与向量存储表（支持多维度 Embedding 动态切换与未来外部文档扩展）
CREATE TABLE IF NOT EXISTS ai_doc_chunk (
    id              BIGINT       PRIMARY KEY,
    source_type     VARCHAR(32)  NOT NULL DEFAULT 'NOTE',
    doc_id          BIGINT       NOT NULL,
    doc_slug        VARCHAR(64)  NOT NULL DEFAULT '',
    doc_title       VARCHAR(128) NOT NULL DEFAULT '',
    visibility      VARCHAR(16)  NOT NULL DEFAULT 'PUBLIC',
    chunk_index     INT          NOT NULL DEFAULT 0,
    heading_path    VARCHAR(512) NOT NULL DEFAULT '',
    heading_id      VARCHAR(128) NOT NULL DEFAULT '',
    content         TEXT         NOT NULL,
    char_count      INT          NOT NULL DEFAULT 0,
    embedding_dim   INT          NOT NULL DEFAULT 0,
    embedding       vector       NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE ai_doc_chunk IS 'AI 知识库文档语义分块与向量检索表';
COMMENT ON COLUMN ai_doc_chunk.source_type IS '来源类型（预留扩展）：NOTE / PDF / EXTERNAL';
COMMENT ON COLUMN ai_doc_chunk.doc_id IS '关联主业务库 doc_node.id';
COMMENT ON COLUMN ai_doc_chunk.visibility IS '可见性隔离标记：PUBLIC / PRIVATE';
COMMENT ON COLUMN ai_doc_chunk.heading_path IS '章节标题面包屑路径';
COMMENT ON COLUMN ai_doc_chunk.heading_id IS '对应 Markdown 标题锚点 ID（用于前端精准定位）';
COMMENT ON COLUMN ai_doc_chunk.embedding_dim IS '当前分块向量维度（支持不同维度 Embedding 切换与表达式 HNSW 索引）';

CREATE INDEX IF NOT EXISTS idx_ai_doc_chunk_doc_id
    ON ai_doc_chunk (doc_id);

CREATE INDEX IF NOT EXISTS idx_ai_doc_chunk_source_vis_dim
    ON ai_doc_chunk (source_type, visibility, embedding_dim);

CREATE INDEX IF NOT EXISTS idx_ai_doc_chunk_content_trgm
    ON ai_doc_chunk USING gin (content gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_ai_doc_chunk_title_trgm
    ON ai_doc_chunk USING gin (doc_title gin_trgm_ops);
