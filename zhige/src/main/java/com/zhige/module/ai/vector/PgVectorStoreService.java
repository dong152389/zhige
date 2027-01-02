package com.zhige.module.ai.vector;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.ai.constant.AiConstants;
import com.zhige.module.ai.model.AiDocChunk;
import com.zhige.module.ai.model.PgVectorStatus;
import com.zhige.module.ai.model.VectorSearchHit;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 独立 PostgreSQL + pgvector 向量存储与同库混合检索服务。
 * <p>
 * 内部自行维护轻量 {@link HikariDataSource}，绝不干扰 Spring Boot 主 MySQL 数据源与 MyBatis-Plus；
 * 当未启用或连接失败时不会阻塞应用启动，仅记录中文告警日志并在 {@link #getStatus()} 中暴露原因。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PgVectorStoreService {

    private static final String TABLE_NAME = "ai_doc_chunk";
    private static final int MAX_VALID_DIM = 8192;

    private final ZhigeProperties zhigeProperties;

    private volatile HikariDataSource dataSource;
    private volatile boolean ready;
    private volatile boolean trgmAvailable;
    private volatile String statusMessage = "向量库尚未初始化";
    private final Set<Integer> initializedHnswDims = new HashSet<>();

    /**
     * 应用启动后按配置尝试连接独立 PostgreSQL 向量库并初始化表结构（失败绝不中断启动）。
     */
    @PostConstruct
    public void initialize() {
        ZhigeProperties.Ai.PgVector cfg = getPgConfig();
        if (!cfg.isEnabled()) {
            this.ready = false;
            this.statusMessage = "未启用 PostgreSQL pgvector（zhige.ai.pgvector.enabled=false）";
            log.info("AI 向量库未启用，全库问答将使用关键词检索降级模式");
            return;
        }
        try {
            HikariConfig hikari = new HikariConfig();
            hikari.setPoolName("zhige-pgvector-pool");
            hikari.setDriverClassName("org.postgresql.Driver");
            hikari.setJdbcUrl(cfg.getUrl());
            hikari.setUsername(cfg.getUsername());
            hikari.setPassword(cfg.getPassword());
            hikari.setMaximumPoolSize(Math.min(Math.max(cfg.getMaxPoolSize(), 1), 20));
            hikari.setMinimumIdle(0);
            hikari.setConnectionTimeout(5000);
            hikari.setIdleTimeout(60000);
            hikari.setInitializationFailTimeout(-1);
            this.dataSource = new HikariDataSource(hikari);

            try (Connection conn = this.dataSource.getConnection()) {
                if (cfg.isAutoInitSchema()) {
                    initSchema(conn);
                } else {
                    detectTrgmExtension(conn);
                }
            }
            this.ready = true;
            this.statusMessage = trgmAvailable
                    ? "PostgreSQL pgvector 与 pg_trgm 已就绪"
                    : "PostgreSQL pgvector 已就绪（未检测到 pg_trgm，关键词检索将使用 ILIKE 模式）";
            log.info("AI 独立向量库连接成功：{}", this.statusMessage);
        } catch (Exception ex) {
            this.ready = false;
            this.statusMessage = "PostgreSQL pgvector 连接或初始化失败：" + StrUtil.maxLength(StrUtil.nullToEmpty(ex.getMessage()), 200);
            log.warn("AI 独立向量库暂不可用（不阻塞启动）：{}", ex.getMessage());
            closeDataSourceQuietly();
        }
    }

    /**
     * 应用关闭时安全释放独立 PostgreSQL 连接池资源。
     */
    @PreDestroy
    public void destroy() {
        closeDataSourceQuietly();
    }

    /**
     * 获取向量库当前就绪状态与原因说明。
     *
     * @return 向量库状态记录
     */
    public PgVectorStatus getStatus() {
        return new PgVectorStatus(ready && dataSource != null, statusMessage);
    }

    /**
     * 判断向量库当前是否处于可读写就绪状态。
     *
     * @return 就绪返回 {@code true}
     */
    public boolean isReady() {
        return ready && dataSource != null;
    }

    /**
     * 在单事务内替换指定文档的全部向量分块（先删除旧分块再批量写入新分块）。
     *
     * @param docId            文档 ID
     * @param docSlug          文档路径标识
     * @param docTitle         文档标题
     * @param visibility       文档可见性（PUBLIC / PRIVATE）
     * @param embeddingModelId 生成向量所用的模型配置 ID
     * @param embeddingDim     向量维度
     * @param chunks           语义分块列表
     * @param vectors          与分块一一对应的向量列表
     * @throws SQLException 数据库写入失败时抛出
     */
    public void replaceDocChunks(
            long docId,
            String docSlug,
            String docTitle,
            String visibility,
            Long embeddingModelId,
            int embeddingDim,
            List<AiDocChunk> chunks,
            List<float[]> vectors
    ) throws SQLException {
        ensureReady();
        validateDimension(embeddingDim);
        if (chunks.size() != vectors.size()) {
            throw new IllegalArgumentException("文档分块数量与向量数量不一致");
        }
        ensureHnswIndexForDimension(embeddingDim);

        String deleteSql = "DELETE FROM " + TABLE_NAME + " WHERE source_type = ? AND doc_id = ?";
        String insertSql = "INSERT INTO " + TABLE_NAME + " ("
                + "id, source_type, doc_id, doc_slug, doc_title, visibility, chunk_index, heading_path, heading_id, "
                + "content, char_count, embedding_dim, embedding, updated_at"
                + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::vector, NOW())";

        try (Connection conn = dataSource.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement delStmt = conn.prepareStatement(deleteSql)) {
                    delStmt.setString(1, AiConstants.SOURCE_TYPE_NOTE);
                    delStmt.setLong(2, docId);
                    delStmt.executeUpdate();
                }
                if (!chunks.isEmpty()) {
                    try (PreparedStatement insStmt = conn.prepareStatement(insertSql)) {
                        for (int i = 0; i < chunks.size(); i++) {
                            AiDocChunk chunk = chunks.get(i);
                            float[] vec = vectors.get(i);
                            insStmt.setLong(1, IdUtil.getSnowflakeNextId());
                            insStmt.setString(2, AiConstants.SOURCE_TYPE_NOTE);
                            insStmt.setLong(3, docId);
                            insStmt.setString(4, sanitizePgText(docSlug, 64));
                            insStmt.setString(5, sanitizePgText(docTitle, 128));
                            insStmt.setString(6, sanitizePgText(StrUtil.blankToDefault(visibility, "PUBLIC"), 16));
                            insStmt.setInt(7, chunk.chunkIndex());
                            insStmt.setString(8, sanitizePgText(chunk.headingPath(), 512));
                            insStmt.setString(9, sanitizePgText(chunk.headingId(), 128));
                            insStmt.setString(10, sanitizePgText(chunk.content(), 0));
                            insStmt.setInt(11, chunk.charCount());
                            insStmt.setInt(12, embeddingDim);
                            insStmt.setString(13, formatVector(vec));
                            insStmt.addBatch();
                        }
                        insStmt.executeBatch();
                    }
                }
                conn.commit();
            } catch (Exception ex) {
                conn.rollback();
                if (ex instanceof SQLException sqlEx) {
                    throw sqlEx;
                }
                throw new SQLException("替换文档向量分块失败：" + ex.getMessage(), ex);
            } finally {
                conn.setAutoCommit(originalAutoCommit);
            }
        }
    }

    /**
     * 清洗并按严格最大字符数截断待写入 PostgreSQL 的文本字段。
     * <p>
     * 去除 PostgreSQL UTF-8 文本禁止的 NUL（{@code \u0000}）字节，并在指定正数 {@code maxLen} 时
     * 严格截取前 {@code maxLen} 个字符，避免 Hutool {@code StrUtil.maxLength} 额外追加 {@code "..."}
     * 导致超出 {@code VARCHAR(N)} 长度限制。
     *
     * @param raw    原始文本（可为 {@code null}）
     * @param maxLen 允许的最大字符数；传入 {@code <= 0} 表示不限长（如 {@code TEXT} 列）
     * @return 清洗并严格截断后的安全文本
     */
    static String sanitizePgText(String raw, int maxLen) {
        String text = StrUtil.nullToEmpty(raw);
        if (text.indexOf('\u0000') >= 0) {
            text = text.replace("\u0000", "");
        }
        if (maxLen > 0 && text.length() > maxLen) {
            return text.substring(0, maxLen);
        }
        return text;
    }

    /**
     * 删除指定文档在向量库中的全部分块记录。
     *
     * @param docId 文档 ID
     * @throws SQLException 数据库删除异常时抛出
     */
    public void deleteDocChunks(long docId) throws SQLException {
        if (!isReady()) {
            return;
        }
        String sql = "DELETE FROM " + TABLE_NAME + " WHERE source_type = ? AND doc_id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, AiConstants.SOURCE_TYPE_NOTE);
            stmt.setLong(2, docId);
            stmt.executeUpdate();
        }
    }

    /**
     * 执行同库分块级混合检索（向量余弦相似度 + pg_trgm/ILIKE 关键词相似度 + RRF 融合排序）。
     * <p>
     * SQL {@code WHERE} 子句中强制执行 {@code source_type = 'NOTE' AND embedding_dim = ? AND (? OR visibility = 'PUBLIC')}
     * 权限隔离，严防未授权用户越权检索私密文档。
     *
     * @param queryText    用户检索原文
     * @param queryVector  查询向量数组
     * @param embeddingDim 向量维度
     * @param allowPrivate 是否允许检索私密文档（仅管理员为 {@code true}）
     * @param docIdFilter  可选文档 ID 过滤（用于超长单篇文章内部检索）
     * @param topK         最大返回分块数
     * @param minScore     最低向量余弦相似度阈值
     * @return 按 RRF 融合得分降序排列的命中分块列表
     */
    public List<VectorSearchHit> hybridSearch(
            String queryText,
            float[] queryVector,
            int embeddingDim,
            boolean allowPrivate,
            Long docIdFilter,
            int topK,
            double minScore
    ) {
        if (!isReady() || queryVector == null || queryVector.length == 0) {
            return List.of();
        }
        validateDimension(embeddingDim);
        int safeTopK = Math.min(Math.max(topK, 1), 30);
        int recallLimit = Math.max(safeTopK * 4, 24);
        String vecLiteral = formatVector(queryVector);
        String trimmedQuery = StrUtil.trimToEmpty(queryText);
        String ilikePattern = "%" + trimmedQuery.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String dimType = "vector(" + embeddingDim + ")";

        String keywordExpr = trgmAvailable
                ? "GREATEST(COALESCE(similarity(content, ?), 0.0), COALESCE(similarity(doc_title, ?), 0.0), "
                  + "CASE WHEN content ILIKE ? OR doc_title ILIKE ? THEN 0.5 ELSE 0.0 END)"
                : "CASE WHEN doc_title ILIKE ? THEN 0.8 WHEN content ILIKE ? THEN 0.5 ELSE 0.0 END";

        StringBuilder sql = new StringBuilder();
        sql.append("WITH scoped AS MATERIALIZED ( ")
                .append("SELECT id, doc_id, doc_slug, doc_title, visibility, chunk_index, heading_id, heading_path, content, embedding ")
                .append("FROM ").append(TABLE_NAME).append(' ')
                .append("WHERE source_type = ? AND embedding_dim = ? AND (? OR visibility = 'PUBLIC') ");
        if (docIdFilter != null) {
            sql.append("AND doc_id = ? ");
        }
        sql.append("), filtered AS ( ")
                .append("SELECT id, doc_id, doc_slug, doc_title, visibility, chunk_index, heading_id, heading_path, content, ")
                .append("(1.0 - ((embedding::").append(dimType).append(") <=> ?::").append(dimType).append(")) AS vector_score, ")
                .append(keywordExpr).append(" AS keyword_score ")
                .append("FROM scoped ")
                .append("), vec_ranked AS ( ")
                .append("SELECT *, ROW_NUMBER() OVER (ORDER BY vector_score DESC, id ASC) AS v_rank ")
                .append("FROM filtered WHERE vector_score >= ? ORDER BY vector_score DESC LIMIT ? ")
                .append("), kw_ranked AS ( ")
                .append("SELECT *, ROW_NUMBER() OVER (ORDER BY keyword_score DESC, id ASC) AS k_rank ")
                .append("FROM filtered WHERE keyword_score > 0 ORDER BY keyword_score DESC LIMIT ? ")
                .append("), combined AS ( ")
                .append("SELECT COALESCE(v.id, k.id) AS id, ")
                .append("COALESCE(v.doc_id, k.doc_id) AS doc_id, ")
                .append("COALESCE(v.doc_slug, k.doc_slug) AS doc_slug, ")
                .append("COALESCE(v.doc_title, k.doc_title) AS doc_title, ")
                .append("COALESCE(v.visibility, k.visibility) AS visibility, ")
                .append("COALESCE(v.chunk_index, k.chunk_index) AS chunk_index, ")
                .append("COALESCE(v.heading_id, k.heading_id) AS heading_id, ")
                .append("COALESCE(v.heading_path, k.heading_path) AS heading_path, ")
                .append("COALESCE(v.content, k.content) AS content, ")
                .append("COALESCE(v.vector_score, k.vector_score, 0.0) AS vector_score, ")
                .append("COALESCE(k.keyword_score, v.keyword_score, 0.0) AS keyword_score, ")
                .append("(COALESCE(1.0 / (60.0 + v.v_rank), 0.0) + COALESCE(1.0 / (60.0 + k.k_rank), 0.0)) AS rrf_score ")
                .append("FROM vec_ranked v FULL OUTER JOIN kw_ranked k ON v.id = k.id ")
                .append(") ")
                .append("SELECT doc_id, doc_slug, doc_title, visibility, heading_id, heading_path, chunk_index, content, ")
                .append("vector_score, keyword_score, rrf_score ")
                .append("FROM combined ORDER BY rrf_score DESC, vector_score DESC LIMIT ?");

        List<VectorSearchHit> hits = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql.toString())) {
            int p = 1;
            stmt.setString(p++, AiConstants.SOURCE_TYPE_NOTE);
            stmt.setInt(p++, embeddingDim);
            stmt.setBoolean(p++, allowPrivate);
            if (docIdFilter != null) {
                stmt.setLong(p++, docIdFilter);
            }
            stmt.setString(p++, vecLiteral);
            if (trgmAvailable) {
                stmt.setString(p++, trimmedQuery);
                stmt.setString(p++, trimmedQuery);
                stmt.setString(p++, ilikePattern);
                stmt.setString(p++, ilikePattern);
            } else {
                stmt.setString(p++, ilikePattern);
                stmt.setString(p++, ilikePattern);
            }
            stmt.setDouble(p++, minScore);
            stmt.setInt(p++, recallLimit);
            stmt.setInt(p++, recallLimit);
            stmt.setInt(p, safeTopK);

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    hits.add(new VectorSearchHit(
                            rs.getLong("doc_id"),
                            rs.getString("doc_slug"),
                            rs.getString("doc_title"),
                            rs.getString("visibility"),
                            rs.getString("heading_id"),
                            rs.getString("heading_path"),
                            rs.getInt("chunk_index"),
                            rs.getString("content"),
                            rs.getDouble("vector_score"),
                            rs.getDouble("keyword_score"),
                            rs.getDouble("rrf_score")
                    ));
                }
            }
        } catch (Exception ex) {
            log.warn("执行 PostgreSQL pgvector 混合检索失败：{}", ex.getMessage());
            return List.of();
        }
        return hits;
    }

    /**
     * 统计当前向量库中存储的笔记分块总数。
     *
     * @return 分块总数；向量库不可用时返回 0
     */
    public long countTotalChunks() {
        if (!isReady()) {
            return 0L;
        }
        String sql = "SELECT COUNT(*) FROM " + TABLE_NAME + " WHERE source_type = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, AiConstants.SOURCE_TYPE_NOTE);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        } catch (Exception ex) {
            log.warn("统计向量分块总数失败：{}", ex.getMessage());
            return 0L;
        }
    }

    /**
     * 统计指定文档在向量库中实际存在的分块数量，用于校验主库状态与向量库数据一致性。
     *
     * @param docId 文档节点 ID
     * @return 该文档在向量库中的实际分块数；向量库不可用或查询异常时返回 0
     */
    public long countDocChunks(long docId) {
        if (!isReady()) {
            return 0L;
        }
        String sql = "SELECT COUNT(*) FROM " + TABLE_NAME + " WHERE source_type = ? AND doc_id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, AiConstants.SOURCE_TYPE_NOTE);
            stmt.setLong(2, docId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        } catch (Exception ex) {
            log.warn("统计文档 {} 的向量分块数失败：{}", docId, ex.getMessage());
            return 0L;
        }
    }

    /**
     * 查询当前向量库中已存在的不同向量维度列表，用于检测模型维度变更警告。
     *
     * @return 存在的维度集合（降序排列）
     */
    public List<Integer> findDistinctIndexedDimensions() {
        if (!isReady()) {
            return List.of();
        }
        String sql = "SELECT DISTINCT embedding_dim FROM " + TABLE_NAME
                + " WHERE source_type = ? ORDER BY embedding_dim DESC";
        List<Integer> dims = new ArrayList<>();
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, AiConstants.SOURCE_TYPE_NOTE);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    dims.add(rs.getInt(1));
                }
            }
        } catch (Exception ex) {
            log.warn("查询已索引向量维度列表失败：{}", ex.getMessage());
        }
        return dims;
    }

    /**
     * 计算单条候选在向量检索与关键词检索排名下的 RRF（Reciprocal Rank Fusion）融合得分。
     *
     * @param vectorRank  向量检索排名（从 1 开始，未命中传 {@code null}）
     * @param keywordRank 关键词检索排名（从 1 开始，未命中传 {@code null}）
     * @return RRF 融合得分
     */
    public static double computeRrfScore(Integer vectorRank, Integer keywordRank) {
        double score = 0.0;
        if (vectorRank != null && vectorRank > 0) {
            score += 1.0 / (AiConstants.RRF_K + vectorRank);
        }
        if (keywordRank != null && keywordRank > 0) {
            score += 1.0 / (AiConstants.RRF_K + keywordRank);
        }
        return score;
    }

    /**
     * 对内存中的两路检索候选执行 RRF 融合排序（同时服务于单元验证与降级融合场景）。
     *
     * @param vectorHits  按向量相似度降序排列的候选列表
     * @param keywordHits 按关键词相似度降序排列的候选列表
     * @param topK        最大返回条数
     * @return 按 RRF 得分降序排列的融合结果列表
     */
    public static List<VectorSearchHit> fuseRankings(
            List<VectorSearchHit> vectorHits,
            List<VectorSearchHit> keywordHits,
            int topK
    ) {
        Map<String, VectorSearchHit> baseMap = new HashMap<>();
        Map<String, Integer> vectorRankMap = new HashMap<>();
        Map<String, Integer> keywordRankMap = new HashMap<>();

        if (CollUtil.isNotEmpty(vectorHits)) {
            for (int i = 0; i < vectorHits.size(); i++) {
                VectorSearchHit hit = vectorHits.get(i);
                String key = hit.docId() + "#" + hit.chunkIndex();
                baseMap.putIfAbsent(key, hit);
                vectorRankMap.putIfAbsent(key, i + 1);
            }
        }
        if (CollUtil.isNotEmpty(keywordHits)) {
            for (int i = 0; i < keywordHits.size(); i++) {
                VectorSearchHit hit = keywordHits.get(i);
                String key = hit.docId() + "#" + hit.chunkIndex();
                baseMap.putIfAbsent(key, hit);
                keywordRankMap.putIfAbsent(key, i + 1);
            }
        }

        List<VectorSearchHit> fused = new ArrayList<>(baseMap.size());
        for (Map.Entry<String, VectorSearchHit> entry : baseMap.entrySet()) {
            String key = entry.getKey();
            VectorSearchHit raw = entry.getValue();
            double rrf = computeRrfScore(vectorRankMap.get(key), keywordRankMap.get(key));
            fused.add(new VectorSearchHit(
                    raw.docId(),
                    raw.docSlug(),
                    raw.docTitle(),
                    raw.visibility(),
                    raw.headingId(),
                    raw.headingPath(),
                    raw.chunkIndex(),
                    raw.content(),
                    raw.vectorScore(),
                    raw.keywordScore(),
                    rrf
            ));
        }
        fused.sort(Comparator
                .comparingDouble(VectorSearchHit::rrfScore).reversed()
                .thenComparing(Comparator.comparingDouble(VectorSearchHit::vectorScore).reversed()));
        int limit = Math.max(1, topK);
        return fused.size() > limit ? fused.subList(0, limit) : fused;
    }

    /**
     * 初始化 pgvector/pg_trgm 扩展及分块存储表结构，权限不足时记录清晰中文提示而不中断连接。
     *
     * @param conn 已建立的 PostgreSQL 连接
     * @throws SQLException 建表失败时抛出
     */
    private void initSchema(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            try {
                stmt.execute("CREATE EXTENSION IF NOT EXISTS vector");
            } catch (SQLException ex) {
                log.warn("自动创建 pgvector 扩展失败（可能缺少权限，请确认数据库管理员已安装）：{}", ex.getMessage());
            }
            try {
                stmt.execute("CREATE EXTENSION IF NOT EXISTS pg_trgm");
                this.trgmAvailable = true;
            } catch (SQLException ex) {
                log.warn("自动创建 pg_trgm 扩展失败，关键词检索将降级为 ILIKE 模式：{}", ex.getMessage());
                detectTrgmExtension(conn);
            }

            stmt.execute("""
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
                    )
                    """);
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_ai_doc_chunk_doc_id ON ai_doc_chunk (doc_id)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_ai_doc_chunk_source_vis_dim ON ai_doc_chunk (source_type, visibility, embedding_dim)");
            if (trgmAvailable) {
                try {
                    stmt.execute("CREATE INDEX IF NOT EXISTS idx_ai_doc_chunk_content_trgm ON ai_doc_chunk USING gin (content gin_trgm_ops)");
                    stmt.execute("CREATE INDEX IF NOT EXISTS idx_ai_doc_chunk_title_trgm ON ai_doc_chunk USING gin (doc_title gin_trgm_ops)");
                } catch (SQLException ex) {
                    log.warn("创建 pg_trgm GIN 索引失败：{}", ex.getMessage());
                }
            }
        }
    }

    /**
     * 按需检测数据库中是否已安装 {@code pg_trgm} 扩展。
     *
     * @param conn PostgreSQL 连接
     */
    private void detectTrgmExtension(Connection conn) {
        try (PreparedStatement stmt = conn.prepareStatement(
                "SELECT 1 FROM pg_extension WHERE extname = 'pg_trgm'");
             ResultSet rs = stmt.executeQuery()) {
            this.trgmAvailable = rs.next();
        } catch (SQLException ex) {
            this.trgmAvailable = false;
        }
    }

    /**
     * 为指定维度按需尝试创建局部表达式 HNSW 余弦距离索引（容错处理，不阻断写入）。
     *
     * @param dim 向量维度
     */
    private void ensureHnswIndexForDimension(int dim) {
        if (dim <= 0 || dim > 2000) {
            // pgvector HNSW 对 standard vector 默认上限为 2000 维，超宽向量跳过索引创建避免报错
            return;
        }
        synchronized (initializedHnswDims) {
            if (initializedHnswDims.contains(dim)) {
                return;
            }
            initializedHnswDims.add(dim);
        }
        String indexSql = "CREATE INDEX IF NOT EXISTS idx_ai_doc_chunk_hnsw_d" + dim
                + " ON " + TABLE_NAME + " USING hnsw ((embedding::vector(" + dim + ")) vector_cosine_ops)"
                + " WHERE embedding_dim = " + dim;
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute(indexSql);
            log.info("已确保向量维度 {} 的 HNSW 表达式索引存在", dim);
        } catch (SQLException ex) {
            log.warn("创建维度 {} 的 HNSW 索引失败（将回退顺序扫描）：{}", dim, ex.getMessage());
        }
    }

    /**
     * 校验向量库是否处于就绪状态。
     *
     * @throws SQLException 未就绪时抛出
     */
    private void ensureReady() throws SQLException {
        if (!isReady()) {
            throw new SQLException("PostgreSQL pgvector 向量库当前不可用：" + statusMessage);
        }
    }

    /**
     * 校验向量维度合法性，防止 SQL 拼接异常。
     *
     * @param dim 向量维度
     */
    private void validateDimension(int dim) {
        if (dim <= 0 || dim > MAX_VALID_DIM) {
            throw new IllegalArgumentException("非法向量维度：" + dim);
        }
    }

    /**
     * 将浮点向量数组格式化为 PostgreSQL pgvector 字面量（如 {@code [0.1,0.2,0.3]}）。
     *
     * @param vector 浮点向量
     * @return pgvector 文本字面量
     */
    private String formatVector(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 10 + 2);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            float val = Float.isFinite(vector[i]) ? vector[i] : 0.0f;
            sb.append(val);
        }
        sb.append(']');
        return sb.toString();
    }

    /**
     * 安全读取 pgvector 配置对象。
     *
     * @return PgVector 配置对象
     */
    private ZhigeProperties.Ai.PgVector getPgConfig() {
        if (zhigeProperties.getAi() == null || zhigeProperties.getAi().getPgvector() == null) {
            return new ZhigeProperties.Ai.PgVector();
        }
        return zhigeProperties.getAi().getPgvector();
    }

    /**
     * 安静关闭独立 HikariDataSource 连接池。
     */
    private void closeDataSourceQuietly() {
        HikariDataSource ds = this.dataSource;
        this.dataSource = null;
        if (ds != null) {
            try {
                ds.close();
            } catch (Exception ex) {
                log.warn("关闭 PostgreSQL 向量库连接池异常：{}", ex.getMessage());
            }
        }
    }
}
