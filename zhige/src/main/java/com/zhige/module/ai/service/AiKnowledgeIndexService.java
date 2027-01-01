package com.zhige.module.ai.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.api.PageVO;
import com.zhige.common.exception.BizException;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.ai.constant.AiConstants;
import com.zhige.module.ai.entity.AiDocIndexStatus;
import com.zhige.module.ai.entity.AiModelConfig;
import com.zhige.module.ai.enums.AiModelType;
import com.zhige.module.ai.enums.AiScene;
import com.zhige.module.ai.mapper.AiDocIndexStatusMapper;
import com.zhige.module.ai.model.AiDocChunk;
import com.zhige.module.ai.model.AiEmbeddingResult;
import com.zhige.module.ai.model.PgVectorStatus;
import com.zhige.module.ai.vector.PgVectorStoreService;
import com.zhige.module.ai.vo.AiDocIndexStatusVO;
import com.zhige.module.ai.vo.AiIndexSummaryVO;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.service.NoteReaderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * AI 知识库文档向量索引服务。
 * <p>
 * 负责单篇文档语义切片与向量化同步、哈希去重跳过、文档删除清理、
 * 全量异步防并发重建以及管理后台索引概览/分页状态查询。
 */
@Slf4j
@Service
public class AiKnowledgeIndexService {

    private static final int EMBED_BATCH_SIZE = 10;

    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final AiDocIndexStatusMapper indexStatusMapper;
    private final AiModelConfigService modelConfigService;
    private final AiModelClientFactory clientFactory;
    private final MarkdownSemanticChunker chunker;
    private final PgVectorStoreService pgVectorStoreService;
    private final AiUsageService aiUsageService;
    private final Executor aiIndexExecutor;

    private final AtomicBoolean rebuildRunning = new AtomicBoolean(false);

    /**
     * 构造知识库索引服务并注入独立索引异步线程池。
     *
     * @param docNodeMapper        文档节点 Mapper
     * @param docContentMapper     文档正文 Mapper
     * @param indexStatusMapper    索引状态 Mapper
     * @param modelConfigService   模型配置服务
     * @param clientFactory        模型客户端工厂
     * @param chunker              Markdown 语义切片器
     * @param pgVectorStoreService PostgreSQL 向量库服务
     * @param aiUsageService       Token 用量统计服务
     * @param aiIndexExecutor      独立索引异步执行器
     */
    public AiKnowledgeIndexService(
            DocNodeMapper docNodeMapper,
            DocContentMapper docContentMapper,
            AiDocIndexStatusMapper indexStatusMapper,
            AiModelConfigService modelConfigService,
            AiModelClientFactory clientFactory,
            MarkdownSemanticChunker chunker,
            PgVectorStoreService pgVectorStoreService,
            AiUsageService aiUsageService,
            @Qualifier("aiIndexExecutor") Executor aiIndexExecutor
    ) {
        this.docNodeMapper = docNodeMapper;
        this.docContentMapper = docContentMapper;
        this.indexStatusMapper = indexStatusMapper;
        this.modelConfigService = modelConfigService;
        this.clientFactory = clientFactory;
        this.chunker = chunker;
        this.pgVectorStoreService = pgVectorStoreService;
        this.aiUsageService = aiUsageService;
        this.aiIndexExecutor = aiIndexExecutor;
    }

    /**
     * 同步单篇文档的向量索引；若内容哈希与 Embedding 模型未变化且非强制模式，则跳过重复向量化。
     *
     * @param docId 文档节点 ID
     * @param force 是否强制重新切片与向量化
     */
    public void syncDoc(Long docId, boolean force) {
        if (docId == null) {
            return;
        }
        DocNode node = docNodeMapper.selectById(docId);
        if (!isIndexableNode(node)) {
            removeDoc(docId);
            return;
        }
        DocContent content = docContentMapper.selectById(docId);
        String published = content == null ? "" : StrUtil.nullToEmpty(content.getPublishedContent());
        String visibility = NoteReaderService.effectiveVisibility(node);
        String contentHash = DigestUtil.sha256Hex(node.getTitle() + "\n" + node.getSlug() + "\n" + visibility + "\n" + published);

        if (!pgVectorStoreService.isReady()) {
            saveStatus(node, visibility, contentHash, null, "", 0, 0,
                    AiConstants.INDEX_STATUS_PENDING, "向量库当前不可用：" + pgVectorStoreService.getStatus().message(), null);
            return;
        }
        AiModelConfig embeddingModel = modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING);
        if (embeddingModel == null) {
            saveStatus(node, visibility, contentHash, null, "", 0, 0,
                    AiConstants.INDEX_STATUS_PENDING, "尚未配置启用的 Embedding 向量模型", null);
            return;
        }

        AiDocIndexStatus existing = indexStatusMapper.selectById(docId);
        if (!force && existing != null
                && AiConstants.INDEX_STATUS_INDEXED.equals(existing.getIndexStatus())
                && Objects.equals(existing.getContentHash(), contentHash)
                && Objects.equals(existing.getEmbeddingModelId(), embeddingModel.getId())) {
            int expectedChunks = existing.getChunkCount() == null ? 0 : existing.getChunkCount();
            if (expectedChunks <= 0) {
                if (StrUtil.isBlank(published) || chunker.chunk(node.getTitle(), published).isEmpty()) {
                    log.debug("文档 {} 为空正文或零分块且内容与模型未变更，跳过重复索引", docId);
                    return;
                }
            }
            long actualChunks = pgVectorStoreService.countDocChunks(docId);
            if (actualChunks > 0) {
                log.debug("文档 {} 内容与向量模型未变更且向量库已存在 {} 个分块，跳过重复索引", docId, actualChunks);
                return;
            }
            log.info("检测到文档 {} 主库记录为已索引但向量库分块为 0，将重新写入向量库", docId);
        }

        if (StrUtil.isBlank(published)) {
            try {
                pgVectorStoreService.deleteDocChunks(docId);
            } catch (Exception ex) {
                log.warn("清理空白文档 {} 残留向量分块失败：{}", docId, ex.getMessage());
            }
            saveStatus(node, visibility, contentHash, embeddingModel.getId(), embeddingModel.getModelName(),
                    0, 0, AiConstants.INDEX_STATUS_INDEXED, "", LocalDateTime.now());
            log.debug("文档 {} 已发布正文为空白，已清理残留分块并标记索引完成（0 分块）", docId);
            return;
        }

        saveStatus(node, visibility, contentHash, embeddingModel.getId(), embeddingModel.getModelName(),
                embeddingModel.getDimensions() == null ? 0 : embeddingModel.getDimensions(),
                existing == null || existing.getChunkCount() == null ? 0 : existing.getChunkCount(),
                AiConstants.INDEX_STATUS_INDEXING, "", existing == null ? null : existing.getLastIndexedAt());

        try {
            List<AiDocChunk> chunks = chunker.chunk(node.getTitle(), published);
            if (chunks.isEmpty()) {
                pgVectorStoreService.deleteDocChunks(docId);
                saveStatus(node, visibility, contentHash, embeddingModel.getId(), embeddingModel.getModelName(),
                        0, 0, AiConstants.INDEX_STATUS_INDEXED, "", LocalDateTime.now());
                return;
            }
            String apiKey = modelConfigService.decryptApiKey(embeddingModel);
            List<float[]> allVectors = new ArrayList<>(chunks.size());
            int totalPromptTokens = 0;
            int totalTokens = 0;
            int detectedDim = 0;

            for (int i = 0; i < chunks.size(); i += EMBED_BATCH_SIZE) {
                int end = Math.min(chunks.size(), i + EMBED_BATCH_SIZE);
                List<String> batchTexts = new ArrayList<>(end - i);
                for (int j = i; j < end; j++) {
                    AiDocChunk chunk = chunks.get(j);
                    String prefix = StrUtil.isNotBlank(chunk.headingPath())
                            ? chunk.headingPath() + "\n"
                            : node.getTitle() + "\n";
                    batchTexts.add(prefix + chunk.content());
                }
                AiEmbeddingResult result = clientFactory.embed(embeddingModel, apiKey, batchTexts);
                allVectors.addAll(result.vectors());
                detectedDim = result.dimensions() > 0 ? result.dimensions() : detectedDim;
                totalPromptTokens += result.promptTokens();
                totalTokens += result.totalTokens();
            }

            if (detectedDim <= 0) {
                throw new IllegalStateException("Embedding 模型返回向量维度无效");
            }
            pgVectorStoreService.replaceDocChunks(
                    docId,
                    StrUtil.nullToEmpty(node.getSlug()),
                    StrUtil.nullToEmpty(node.getTitle()),
                    visibility,
                    embeddingModel.getId(),
                    detectedDim,
                    chunks,
                    allVectors
            );
            aiUsageService.recordUsage(0L, AiScene.EMBEDDING, embeddingModel.getId(),
                    embeddingModel.getModelName(), totalPromptTokens, 0, totalTokens);
            saveStatus(node, visibility, contentHash, embeddingModel.getId(), embeddingModel.getModelName(),
                    detectedDim, chunks.size(), AiConstants.INDEX_STATUS_INDEXED, "", LocalDateTime.now());
            log.info("文档向量索引同步完成：docId={}, title={}, chunks={}, dim={}",
                    docId, node.getTitle(), chunks.size(), detectedDim);
        } catch (Exception ex) {
            String errMsg = StrUtil.maxLength(StrUtil.blankToDefault(ex.getMessage(), "未知异常"), 480);
            saveStatus(node, visibility, contentHash, embeddingModel.getId(), embeddingModel.getModelName(),
                    embeddingModel.getDimensions() == null ? 0 : embeddingModel.getDimensions(),
                    0, AiConstants.INDEX_STATUS_FAILED, errMsg, null);
            log.warn("文档向量索引同步失败：docId={}, err={}", docId, errMsg);
        }
    }

    /**
     * 管理后台手动触发单篇文档强制重建索引。
     *
     * @param docId 目标文档 ID
     * @throws BizException 当文档不存在、向量库未就绪或未配置 Embedding 模型时抛出
     */
    public void reindexDoc(Long docId) {
        DocNode node = docNodeMapper.selectById(docId);
        if (!isIndexableNode(node)) {
            throw new BizException(ErrorCodeConstants.DOC_NOT_FOUND);
        }
        if (!pgVectorStoreService.isReady()) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_PGVECTOR_UNAVAILABLE, pgVectorStoreService.getStatus().message()));
        }
        if (modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING) == null) {
            throw new BizException(ErrorCodeConstants.AI_EMBEDDING_MODEL_NOT_CONFIGURED);
        }
        syncDoc(docId, true);
    }

    /**
     * 从向量库与索引状态表中移除指定文档记录。
     *
     * @param docId 文档节点 ID
     */
    public void removeDoc(Long docId) {
        if (docId == null) {
            return;
        }
        try {
            pgVectorStoreService.deleteDocChunks(docId);
        } catch (Exception ex) {
            log.warn("删除文档 {} 向量分块失败：{}", docId, ex.getMessage());
        }
        try {
            indexStatusMapper.deleteById(docId);
        } catch (Exception ex) {
            log.warn("删除文档 {} 索引状态记录失败：{}", docId, ex.getMessage());
        }
    }

    /**
     * 一键异步全量重建所有已发布文档的向量索引（带防并发重入锁）。
     *
     * @throws BizException 当向量库不可用、缺少 Embedding 模型或已有重建任务在执行中时抛出
     */
    public void rebuildAllPublishedDocs() {
        if (!pgVectorStoreService.isReady()) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_PGVECTOR_UNAVAILABLE, pgVectorStoreService.getStatus().message()));
        }
        if (modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING) == null) {
            throw new BizException(ErrorCodeConstants.AI_EMBEDDING_MODEL_NOT_CONFIGURED);
        }
        if (!rebuildRunning.compareAndSet(false, true)) {
            throw new BizException(ErrorCodeConstants.AI_REBUILD_IN_PROGRESS);
        }
        aiIndexExecutor.execute(() -> {
            try {
                List<DocNode> docs = loadAllPublishedDocs();
                log.info("开始全量异步重建知识库向量索引，共 {} 篇已发布文档", docs.size());
                for (DocNode doc : docs) {
                    syncDoc(doc.getId(), true);
                }
                log.info("全量知识库向量索引重建任务已完成，共处理 {} 篇文档", docs.size());
            } catch (Exception ex) {
                log.error("全量重建知识库向量索引出现异常：{}", ex.getMessage(), ex);
            } finally {
                rebuildRunning.set(false);
            }
        });
    }

    /**
     * 判断当前是否存在正在执行中的全量重建或存量补齐任务。
     *
     * @return 任务运行中返回 {@code true}
     */
    public boolean isRebuildRunning() {
        return rebuildRunning.get();
    }

    /**
     * 异步扫描并补齐尚未写入向量库（或向量库为空/模型变更待更新/状态异常）的已发布文档。
     * <p>
     * 该方法面向启动初始化、Embedding 模型启用及问答空库自愈场景，不抛出业务异常且具备防并发重入保护。
     *
     * @param reason 触发原因描述（用于中文日志追踪）
     * @return 成功提交后台补齐任务返回 {@code true}；条件未满足或已有任务运行中返回 {@code false}
     */
    public boolean syncUnindexedPublishedDocsAsync(String reason) {
        if (!pgVectorStoreService.isReady()) {
            log.info("跳过自动向量补齐（{}）：{}", reason, pgVectorStoreService.getStatus().message());
            return false;
        }
        AiModelConfig embeddingModel = modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING);
        if (embeddingModel == null) {
            log.info("跳过自动向量补齐（{}）：尚未配置启用的 Embedding 向量模型", reason);
            return false;
        }

        List<DocNode> publishedDocs = loadAllPublishedDocs();
        if (publishedDocs.isEmpty()) {
            log.info("跳过自动向量补齐（{}）：当前暂无已发布文档", reason);
            return false;
        }

        long totalChunksInPg = pgVectorStoreService.countTotalChunks();
        Map<Long, AiDocIndexStatus> statusMap = loadStatusMap();
        List<DocNode> targets = new ArrayList<>();
        int skippedFailedCount = 0;
        for (DocNode doc : publishedDocs) {
            AiDocIndexStatus st = statusMap.get(doc.getId());
            if (totalChunksInPg == 0L || st == null) {
                targets.add(doc);
                continue;
            }
            String effective = computeEffectiveStatus(st, embeddingModel);
            if (AiConstants.INDEX_STATUS_INDEXED.equals(effective)) {
                continue;
            }
            // 同一个 Embedding 模型下明确失败过的文档不在启动/自动巡检中无限重试，留待后台排查后手动重建或切换模型后重试
            if (AiConstants.INDEX_STATUS_FAILED.equals(effective)
                    && Objects.equals(st.getEmbeddingModelId(), embeddingModel.getId())) {
                skippedFailedCount++;
                continue;
            }
            targets.add(doc);
        }
        if (targets.isEmpty()) {
            if (skippedFailedCount > 0) {
                log.info("自动向量补齐检查完成（{}）：无新增待补齐文档，另有 {} 篇文档在当前模型下曾索引失败已跳过自动重试（可在管理后台排查后手动重建）",
                        reason, skippedFailedCount);
            } else {
                log.debug("自动向量补齐检查完成（{}）：全部 {} 篇已发布文档均已建立向量索引（总分块 {}）",
                        reason, publishedDocs.size(), totalChunksInPg);
            }
            return false;
        }
        if (!rebuildRunning.compareAndSet(false, true)) {
            log.info("自动向量补齐任务已在运行中，忽略重复触发（{}）", reason);
            return false;
        }

        boolean forceSync = totalChunksInPg == 0L;
        int finalSkippedFailedCount = skippedFailedCount;
        aiIndexExecutor.execute(() -> {
            try {
                if (finalSkippedFailedCount > 0) {
                    log.info("开始异步补齐知识库向量索引（{}）：待处理 {}/{} 篇已发布文档（已跳过 {} 篇同模型历史失败文档），模型={}",
                            reason, targets.size(), publishedDocs.size(), finalSkippedFailedCount, embeddingModel.getModelName());
                } else {
                    log.info("开始异步补齐知识库向量索引（{}）：待处理 {}/{} 篇已发布文档，模型={}",
                            reason, targets.size(), publishedDocs.size(), embeddingModel.getModelName());
                }
                for (DocNode doc : targets) {
                    syncDoc(doc.getId(), forceSync);
                }
                log.info("知识库向量索引自动补齐完成（{}）：本次处理 {} 篇文档，当前向量库总分块={}",
                        reason, targets.size(), pgVectorStoreService.countTotalChunks());
            } catch (Exception ex) {
                log.error("知识库向量索引自动补齐异常（{}）：{}", reason, ex.getMessage(), ex);
            } finally {
                rebuildRunning.set(false);
            }
        });
        return true;
    }

    /**
     * 查询管理后台向量索引全局概览指标。
     *
     * @return 索引概览视图对象
     */
    public AiIndexSummaryVO getIndexSummary() {
        PgVectorStatus pgStatus = pgVectorStoreService.getStatus();
        AiModelConfig embeddingModel = modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING);
        List<DocNode> publishedDocs = loadAllPublishedDocs();
        Map<Long, AiDocIndexStatus> statusMap = loadStatusMap();
        long totalChunks = pgStatus.ready() ? pgVectorStoreService.countTotalChunks() : 0L;

        long indexedDocs = 0L;
        long pendingDocs = 0L;
        long failedDocs = 0L;
        long staleDocs = 0L;
        LocalDateTime lastIndexedAt = null;

        for (DocNode doc : publishedDocs) {
            AiDocIndexStatus st = statusMap.get(doc.getId());
            if (st == null) {
                pendingDocs++;
                continue;
            }
            if (st.getLastIndexedAt() != null && (lastIndexedAt == null || st.getLastIndexedAt().isAfter(lastIndexedAt))) {
                lastIndexedAt = st.getLastIndexedAt();
            }
            String computed = computeEffectiveStatus(st, embeddingModel);
            // 若向量库实际分块总数为 0，则主库残留的 INDEXED 状态不能算作已索引
            if (pgStatus.ready() && totalChunks == 0L && AiConstants.INDEX_STATUS_INDEXED.equals(computed)) {
                pendingDocs++;
                continue;
            }
            switch (computed) {
                case AiConstants.INDEX_STATUS_INDEXED -> indexedDocs++;
                case AiConstants.INDEX_STATUS_FAILED -> failedDocs++;
                case AiConstants.INDEX_STATUS_STALE -> staleDocs++;
                default -> pendingDocs++;
            }
        }

        List<Integer> indexedDims = pgStatus.ready() ? pgVectorStoreService.findDistinctIndexedDimensions() : List.of();
        Integer indexedDim = indexedDims.isEmpty() ? null : indexedDims.getFirst();
        Integer modelDim = embeddingModel == null ? null : embeddingModel.getDimensions();
        boolean dimensionMismatch = indexedDims.size() > 1
                || (indexedDim != null && modelDim != null && modelDim > 0 && !indexedDim.equals(modelDim));

        return AiIndexSummaryVO.builder()
                .pgVectorReady(pgStatus.ready())
                .pgVectorMessage(pgStatus.message())
                .indexedDocs(indexedDocs)
                .totalPublishedDocs(publishedDocs.size())
                .pendingDocs(pendingDocs)
                .failedDocs(failedDocs)
                .staleDocs(staleDocs)
                .totalChunks(totalChunks)
                .embeddingModelId(embeddingModel == null ? null : String.valueOf(embeddingModel.getId()))
                .embeddingModelName(embeddingModel == null ? null : embeddingModel.getModelName())
                .embeddingDimensions(modelDim)
                .dimensionMismatch(dimensionMismatch)
                .indexedDimensions(indexedDim)
                .lastIndexedAt(lastIndexedAt)
                .rebuilding(rebuildRunning.get())
                .build();
    }

    /**
     * 分页查询已发布文档的向量索引状态明细列表。
     *
     * @param page         页码（从 1 开始）
     * @param size         每页条数
     * @param statusFilter 可选状态过滤
     * @param keyword      可选标题/Slug 关键词过滤
     * @return 文档索引状态分页结果
     */
    public PageVO<AiDocIndexStatusVO> listIndexDocs(int page, int size, String statusFilter, String keyword) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        String normStatus = StrUtil.trimToEmpty(statusFilter).toUpperCase(Locale.ROOT);
        String normKeyword = StrUtil.trimToEmpty(keyword).toLowerCase(Locale.ROOT);

        AiModelConfig embeddingModel = modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING);
        List<DocNode> publishedDocs = loadAllPublishedDocs();
        Map<Long, AiDocIndexStatus> statusMap = loadStatusMap();

        List<AiDocIndexStatusVO> filtered = new ArrayList<>();
        for (DocNode doc : publishedDocs) {
            String title = StrUtil.nullToEmpty(doc.getTitle());
            String slug = StrUtil.nullToEmpty(doc.getSlug());
            if (!normKeyword.isEmpty()
                    && !title.toLowerCase(Locale.ROOT).contains(normKeyword)
                    && !slug.toLowerCase(Locale.ROOT).contains(normKeyword)) {
                continue;
            }
            AiDocIndexStatus st = statusMap.get(doc.getId());
            String effectiveStatus = computeEffectiveStatus(st, embeddingModel);
            if (!normStatus.isEmpty() && !normStatus.equals(effectiveStatus)) {
                continue;
            }
            filtered.add(AiDocIndexStatusVO.builder()
                    .docId(String.valueOf(doc.getId()))
                    .docSlug(slug)
                    .docTitle(title)
                    .status(effectiveStatus)
                    .chunkCount(st == null || st.getChunkCount() == null ? 0 : st.getChunkCount())
                    .tokenCount(null)
                    .embeddingModelName(st == null ? null : StrUtil.emptyToNull(st.getEmbeddingModelName()))
                    .embeddingDimensions(st == null || st.getEmbeddingDimensions() == null || st.getEmbeddingDimensions() <= 0
                            ? null : st.getEmbeddingDimensions())
                    .lastIndexedAt(st == null ? null : st.getLastIndexedAt())
                    .errorMessage(st == null ? null : StrUtil.emptyToNull(st.getErrorMessage()))
                    .build());
        }

        long total = filtered.size();
        int fromIdx = (safePage - 1) * safeSize;
        if (fromIdx >= filtered.size()) {
            return PageVO.of(List.of(), total, safePage, safeSize);
        }
        int toIdx = Math.min(fromIdx + safeSize, filtered.size());
        return PageVO.of(filtered.subList(fromIdx, toIdx), total, safePage, safeSize);
    }

    /**
     * 计算单篇文档面向展示层的有效索引状态（自动识别未索引与模型切换导致的待重建 STALE 状态）。
     *
     * @param status         数据库索引状态记录
     * @param embeddingModel 当前默认 Embedding 模型
     * @return 计算后的状态字符串
     */
    private String computeEffectiveStatus(AiDocIndexStatus status, AiModelConfig embeddingModel) {
        if (status == null) {
            return AiConstants.INDEX_STATUS_UNINDEXED;
        }
        String raw = StrUtil.blankToDefault(status.getIndexStatus(), AiConstants.INDEX_STATUS_PENDING);
        if (AiConstants.INDEX_STATUS_INDEXED.equals(raw) && embeddingModel != null) {
            if (!Objects.equals(status.getEmbeddingModelId(), embeddingModel.getId())) {
                return AiConstants.INDEX_STATUS_STALE;
            }
        }
        return raw;
    }

    /**
     * 查询所有未删除且已发布的文档节点。
     *
     * @return 已发布文档列表
     */
    private List<DocNode> loadAllPublishedDocs() {
        List<DocNode> docs = docNodeMapper.selectList(new LambdaQueryWrapperX<DocNode>()
                .eq(DocNode::getDeletedTs, 0L)
                .eq(DocNode::getNodeType, DocConstants.NODE_TYPE_DOC)
                .eq(DocNode::getIsPublished, true)
                .orderByDesc(DocNode::getLastPublishedAt)
                .orderByAsc(DocNode::getId));
        return CollUtil.isEmpty(docs) ? List.of() : docs;
    }

    /**
     * 批量加载所有索引状态记录并构建 ID 映射。
     *
     * @return 文档 ID 到索引状态实体的映射
     */
    private Map<Long, AiDocIndexStatus> loadStatusMap() {
        List<AiDocIndexStatus> list = indexStatusMapper.selectList(new LambdaQueryWrapperX<>());
        if (CollUtil.isEmpty(list)) {
            return Map.of();
        }
        Map<Long, AiDocIndexStatus> map = new HashMap<>(list.size());
        for (AiDocIndexStatus item : list) {
            map.put(item.getDocId(), item);
        }
        return map;
    }

    /**
     * 判断目录节点是否符合向量化索引条件（未删除、DOC 类型且已发布）。
     *
     * @param node 目录节点实体
     * @return 符合条件返回 {@code true}
     */
    private boolean isIndexableNode(DocNode node) {
        return node != null
                && Long.valueOf(0L).equals(node.getDeletedTs())
                && DocConstants.NODE_TYPE_DOC.equals(node.getNodeType())
                && Boolean.TRUE.equals(node.getIsPublished());
    }

    /**
     * 保存或更新文档向量索引状态记录。
     *
     * @param node           文档节点
     * @param visibility     文档可见性
     * @param contentHash    正文哈希
     * @param modelId        Embedding 模型 ID
     * @param modelName      Embedding 模型名称
     * @param dimensions     向量维度
     * @param chunkCount     分块数量
     * @param status         索引状态
     * @param errorMessage   错误信息
     * @param lastIndexedAt  最后索引时间
     */
    private void saveStatus(
            DocNode node,
            String visibility,
            String contentHash,
            Long modelId,
            String modelName,
            int dimensions,
            int chunkCount,
            String status,
            String errorMessage,
            LocalDateTime lastIndexedAt
    ) {
        AiDocIndexStatus record = AiDocIndexStatus.builder()
                .docId(node.getId())
                .sourceType(AiConstants.SOURCE_TYPE_NOTE)
                .docTitle(StrUtil.maxLength(StrUtil.nullToEmpty(node.getTitle()), 128))
                .docSlug(StrUtil.maxLength(StrUtil.nullToEmpty(node.getSlug()), 64))
                .visibility(visibility)
                .contentHash(contentHash)
                .embeddingModelId(modelId)
                .embeddingModelName(StrUtil.maxLength(StrUtil.nullToEmpty(modelName), 128))
                .embeddingDimensions(Math.max(0, dimensions))
                .chunkCount(Math.max(0, chunkCount))
                .indexStatus(status)
                .errorMessage(StrUtil.maxLength(StrUtil.nullToEmpty(errorMessage), 512))
                .lastIndexedAt(lastIndexedAt)
                .build();
        if (indexStatusMapper.selectById(node.getId()) == null) {
            indexStatusMapper.insert(record);
        } else {
            indexStatusMapper.updateById(record);
        }
    }
}
