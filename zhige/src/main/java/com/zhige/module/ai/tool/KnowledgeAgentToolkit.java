package com.zhige.module.ai.tool;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.ai.constant.AiConstants;
import com.zhige.module.ai.dto.AiSettingsDTO;
import com.zhige.module.ai.entity.AiModelConfig;
import com.zhige.module.ai.enums.AiModelType;
import com.zhige.module.ai.enums.AiScene;
import com.zhige.module.ai.model.AiEmbeddingResult;
import com.zhige.module.ai.model.AiRerankItem;
import com.zhige.module.ai.model.AiRerankResult;
import com.zhige.module.ai.model.VectorSearchHit;
import com.zhige.module.ai.service.AiModelClientFactory;
import com.zhige.module.ai.service.AiModelConfigService;
import com.zhige.module.ai.service.AiUsageService;
import com.zhige.module.ai.vector.PgVectorStoreService;
import com.zhige.module.ai.vo.AiCitationVO;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.service.NoteReaderService;
import com.zhige.module.search.service.SearchService;
import com.zhige.module.search.vo.SearchHitVO;
import com.zhige.module.search.vo.SearchResultVO;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 面向 AgentScope {@code ReActAgent} 的请求级只读知识库工具集。
 * <p>
 * 绑定当前请求用户的 {@code allowPrivate} 权限上下文与请求级引用收集器，
 * 在工具内部强制执行可见性隔离，并在向量库未就绪时自动降级复用站内 {@link SearchService}。
 */
@Slf4j
public class KnowledgeAgentToolkit {

    private static final int MAX_NOTE_CONTENT_CHARS = 8000;
    private static final int MAX_LIST_NOTES_LIMIT = 25;

    private final Long userId;
    private final boolean allowPrivate;
    private final AiSettingsDTO settings;
    private final PgVectorStoreService pgVectorStoreService;
    private final AiModelConfigService modelConfigService;
    private final AiModelClientFactory clientFactory;
    private final AiUsageService aiUsageService;
    private final SearchService searchService;
    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final Runnable emptyVectorBackfillTrigger;

    private final List<AiCitationVO> citations = Collections.synchronizedList(new ArrayList<>());
    private final Set<String> citationKeys = ConcurrentHashMap.newKeySet();

    /**
     * 构造请求级知识库只读工具集实例（无空库自动补齐回调的兼容构造器）。
     *
     * @param userId               当前提问用户 ID
     * @param allowPrivate         是否允许读取/检索私密文档（仅管理员为 {@code true}）
     * @param settings             当前生效的 AI 全局策略配置
     * @param pgVectorStoreService PostgreSQL pgvector 向量存储服务
     * @param modelConfigService   模型配置服务
     * @param clientFactory        模型客户端工厂
     * @param aiUsageService       Token 用量记录服务
     * @param searchService        站内关键词检索降级服务
     * @param docNodeMapper        文档节点 Mapper
     * @param docContentMapper     文档正文 Mapper
     */
    public KnowledgeAgentToolkit(
            Long userId,
            boolean allowPrivate,
            AiSettingsDTO settings,
            PgVectorStoreService pgVectorStoreService,
            AiModelConfigService modelConfigService,
            AiModelClientFactory clientFactory,
            AiUsageService aiUsageService,
            SearchService searchService,
            DocNodeMapper docNodeMapper,
            DocContentMapper docContentMapper
    ) {
        this(userId, allowPrivate, settings, pgVectorStoreService, modelConfigService, clientFactory,
                aiUsageService, searchService, docNodeMapper, docContentMapper, null);
    }

    /**
     * 构造请求级知识库只读工具集实例。
     *
     * @param userId                   当前提问用户 ID
     * @param allowPrivate             是否允许读取/检索私密文档（仅管理员为 {@code true}）
     * @param settings                 当前生效的 AI 全局策略配置
     * @param pgVectorStoreService     PostgreSQL pgvector 向量存储服务
     * @param modelConfigService       模型配置服务
     * @param clientFactory            模型客户端工厂
     * @param aiUsageService           Token 用量记录服务
     * @param searchService            站内关键词检索降级服务
     * @param docNodeMapper            文档节点 Mapper
     * @param docContentMapper         文档正文 Mapper
     * @param emptyVectorBackfillTrigger 检测到向量库为空时触发后台异步补齐的可选回调
     */
    public KnowledgeAgentToolkit(
            Long userId,
            boolean allowPrivate,
            AiSettingsDTO settings,
            PgVectorStoreService pgVectorStoreService,
            AiModelConfigService modelConfigService,
            AiModelClientFactory clientFactory,
            AiUsageService aiUsageService,
            SearchService searchService,
            DocNodeMapper docNodeMapper,
            DocContentMapper docContentMapper,
            Runnable emptyVectorBackfillTrigger
    ) {
        this.userId = userId;
        this.allowPrivate = allowPrivate;
        this.settings = settings;
        this.pgVectorStoreService = pgVectorStoreService;
        this.modelConfigService = modelConfigService;
        this.clientFactory = clientFactory;
        this.aiUsageService = aiUsageService;
        this.searchService = searchService;
        this.docNodeMapper = docNodeMapper;
        this.docContentMapper = docContentMapper;
        this.emptyVectorBackfillTrigger = emptyVectorBackfillTrigger;
    }

    /**
     * 获取本轮对话期间工具执行收集并去重后的引用来源列表快照。
     *
     * @return 引用来源视图对象列表
     */
    public List<AiCitationVO> getCollectedCitations() {
        synchronized (citations) {
            return new ArrayList<>(citations);
        }
    }

    /**
     * 混合检索站内知识库（优先 pgvector + 关键词 RRF + 可选 Rerank，未就绪时自动降级为关键词检索）。
     *
     * @param query 检索问题或关键词短语
     * @param topK  期望返回的相关分块数量
     * @return 供 Agent 阅读与引用的检索结果文本
     */
    @Tool(
            name = AiConstants.TOOL_SEARCH_KB,
            description = "在知阁个人知识库中语义与关键词混合检索相关笔记片段，回答具体知识问题前优先调用此工具。",
            readOnly = true
    )
    public String searchKnowledgeBase(
            @ToolParam(name = "query", description = "检索查询词或完整问题短语") String query,
            @ToolParam(name = "topK", description = "期望返回的相关片段数量（1-12）", required = false) Integer topK
    ) {
        String trimmedQuery = StrUtil.trimToEmpty(query);
        if (trimmedQuery.isEmpty()) {
            return "检索关键词为空，请提供有效的查询内容。";
        }
        int effectiveTopK = topK == null
                ? settings.getTopK()
                : Math.min(Math.max(topK, 1), 12);

        AiModelConfig embeddingModel = modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING);
        if (pgVectorStoreService.isReady() && embeddingModel != null) {
            try {
                return runHybridVectorSearch(trimmedQuery, effectiveTopK, embeddingModel);
            } catch (Exception ex) {
                log.warn("Agent 混合检索异常，将自动降级为站内关键词检索：query={}, err={}",
                        trimmedQuery, ex.getMessage());
            }
        }
        return runKeywordFallbackSearch(trimmedQuery, effectiveTopK);
    }

    /**
     * 按文档 ID 或 Slug 读取单篇已发布笔记的正文内容（严格校验可见性权限）。
     *
     * @param docIdOrSlug 文档雪花 ID 或 URL slug 标识
     * @return 笔记正文内容（超长时截断）或无权/未找到提示
     */
    @Tool(
            name = AiConstants.TOOL_GET_NOTE,
            description = "读取指定已发布笔记的完整正文或前段内容，用于跨文档深入对比或查看完整代码示例。参数可传 docId 或 slug。",
            readOnly = true
    )
    public String getNoteContent(
            @ToolParam(name = "docIdOrSlug", description = "目标笔记的文档 ID 或 slug 路径标识") String docIdOrSlug
    ) {
        String key = StrUtil.trimToEmpty(docIdOrSlug);
        if (key.isEmpty()) {
            return "请提供有效的文档 ID 或 slug。";
        }
        DocNode node = findNodeByIdOrSlug(key);
        if (node == null
                || !Long.valueOf(0L).equals(node.getDeletedTs())
                || !DocConstants.NODE_TYPE_DOC.equals(node.getNodeType())
                || !Boolean.TRUE.equals(node.getIsPublished())) {
            return "未找到对应的已发布笔记：" + key;
        }
        String visibility = NoteReaderService.effectiveVisibility(node);
        if (!allowPrivate && !DocConstants.VISIBILITY_PUBLIC.equals(visibility)) {
            return "无权访问该私密笔记。";
        }
        DocContent content = docContentMapper.selectById(node.getId());
        String published = content == null ? "" : StrUtil.nullToEmpty(content.getPublishedContent());
        if (published.isEmpty()) {
            return "该笔记暂无已发布正文内容。";
        }
        int maxChars = Math.min(Math.max(settings.getDirectDocMaxChars(), 2000), MAX_NOTE_CONTENT_CHARS);
        boolean truncated = published.length() > maxChars;
        String excerpt = truncated ? published.substring(0, maxChars) : published;

        addCitation(AiCitationVO.builder()
                .sourceType(AiConstants.CITATION_SOURCE_NOTE)
                .docId(String.valueOf(node.getId()))
                .docSlug(StrUtil.nullToEmpty(node.getSlug()))
                .docTitle(StrUtil.nullToEmpty(node.getTitle()))
                .snippet(StrUtil.maxLength(excerpt.replace('\n', ' ').trim(), 220))
                .build());

        StringBuilder sb = new StringBuilder();
        sb.append("《").append(node.getTitle()).append("》（docId=").append(node.getId())
                .append(", slug=").append(node.getSlug()).append("）\n\n")
                .append(excerpt);
        if (truncated) {
            sb.append("\n\n[注：全文共 ").append(published.length()).append(" 字符，已截取前 ").append(maxChars).append(" 字符]");
        }
        return sb.toString();
    }

    /**
     * 按关键词、分类或标签浏览可访问的已发布笔记目录（冷查询，仅读元数据表）。
     *
     * @param keywordOrCategory 可选筛选关键词或分类名称，留空返回最近更新目录
     * @return 格式化的笔记目录清单文本
     */
    @Tool(
            name = AiConstants.TOOL_LIST_NOTES,
            description = "列出知识库中符合主题/分类/关键词的已发布笔记标题、分类、标签与摘要目录，便于了解知识库覆盖范围。",
            readOnly = true
    )
    public String listNotesByTopic(
            @ToolParam(name = "keywordOrCategory", description = "可选主题关键词、分类名或标签；留空则返回最近发布的笔记", required = false) String keywordOrCategory
    ) {
        LambdaQueryWrapper<DocNode> wrapper = new LambdaQueryWrapperX<DocNode>()
                .select(DocNode::getId, DocNode::getSlug, DocNode::getTitle, DocNode::getCategory,
                        DocNode::getTags, DocNode::getExcerpt, DocNode::getVisibility, DocNode::getLastPublishedAt)
                .eq(DocNode::getDeletedTs, 0L)
                .eq(DocNode::getNodeType, DocConstants.NODE_TYPE_DOC)
                .eq(DocNode::getIsPublished, true);
        if (!allowPrivate) {
            wrapper.eq(DocNode::getVisibility, DocConstants.VISIBILITY_PUBLIC);
        }
        wrapper.orderByDesc(DocNode::getLastPublishedAt)
                .orderByDesc(DocNode::getId);

        List<DocNode> docs = docNodeMapper.selectList(wrapper);
        if (CollUtil.isEmpty(docs)) {
            return "知识库中暂无符合访问权限的已发布笔记。";
        }
        String kw = StrUtil.trimToEmpty(keywordOrCategory).toLowerCase(Locale.ROOT);
        List<DocNode> matched = new ArrayList<>();
        for (DocNode doc : docs) {
            if (kw.isEmpty()
                    || containsIgnoreCase(doc.getTitle(), kw)
                    || containsIgnoreCase(doc.getCategory(), kw)
                    || containsIgnoreCase(doc.getTags(), kw)
                    || containsIgnoreCase(doc.getExcerpt(), kw)) {
                matched.add(doc);
                if (matched.size() >= MAX_LIST_NOTES_LIMIT) {
                    break;
                }
            }
        }
        if (matched.isEmpty()) {
            return "未找到与主题「" + keywordOrCategory + "」匹配的已发布笔记。";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("共找到 ").append(matched.size()).append(" 篇可访问的已发布笔记：\n");
        for (int i = 0; i < matched.size(); i++) {
            DocNode doc = matched.get(i);
            sb.append(i + 1).append(". 《").append(doc.getTitle()).append("》")
                    .append("（docId=").append(doc.getId())
                    .append(", slug=").append(doc.getSlug()).append(')');
            if (StrUtil.isNotBlank(doc.getCategory())) {
                sb.append(" [分类:").append(doc.getCategory()).append(']');
            }
            if (StrUtil.isNotBlank(doc.getTags())) {
                sb.append(" [标签:").append(doc.getTags()).append(']');
            }
            if (StrUtil.isNotBlank(doc.getExcerpt())) {
                sb.append(" — ").append(StrUtil.maxLength(doc.getExcerpt().trim(), 100));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    /**
     * 执行 pgvector 同库混合检索并在存在启用 Rerank 模型时执行重排。
     *
     * @param query          检索词
     * @param topK           目标返回条数
     * @param embeddingModel Embedding 模型配置
     * @return 格式化后的检索片段文本
     */
    private String runHybridVectorSearch(String query, int topK, AiModelConfig embeddingModel) {
        String embApiKey = modelConfigService.decryptApiKey(embeddingModel);
        AiEmbeddingResult embResult = clientFactory.embed(embeddingModel, embApiKey, List.of(query));
        aiUsageService.recordUsage(userId, AiScene.QUERY_EMBEDDING, embeddingModel.getId(),
                embeddingModel.getModelName(), embResult.promptTokens(), 0, embResult.totalTokens());
        if (embResult.vectors().isEmpty() || embResult.dimensions() <= 0) {
            return runKeywordFallbackSearch(query, topK);
        }

        AiModelConfig rerankModel = modelConfigService.findDefaultEnabledModel(AiModelType.RERANK);
        int recallK = rerankModel != null ? Math.min(topK * 3, 24) : topK;
        List<VectorSearchHit> hits = pgVectorStoreService.hybridSearch(
                query,
                embResult.vectors().getFirst(),
                embResult.dimensions(),
                allowPrivate,
                null,
                recallK,
                settings.getMinSimilarity()
        );
        if (hits.isEmpty()) {
            long totalChunks = pgVectorStoreService.countTotalChunks();
            if (totalChunks == 0L) {
                log.info("Agent 向量检索发现向量库暂无分块数据，触发后台异步补齐并自动降级为关键词检索：query={}", query);
                if (emptyVectorBackfillTrigger != null) {
                    emptyVectorBackfillTrigger.run();
                }
                return runKeywordFallbackSearch(query, topK, "向量库暂无已建索引数据（已自动触发后台异步构建），本次先使用站内关键词检索");
            }
            log.debug("向量混合检索未命中高相似度分块，尝试降级站内关键词检索补充召回：query={}", query);
            return runKeywordFallbackSearch(query, topK, "向量相似度未命中阈值，已尝试站内关键词检索补充召回");
        }

        if (rerankModel != null && hits.size() > 1) {
            hits = applyRerankIfAvailable(rerankModel, query, hits, topK);
        } else if (hits.size() > topK) {
            hits = hits.subList(0, topK);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("向量混合检索共命中 ").append(hits.size()).append(" 条相关片段：\n\n");
        for (int i = 0; i < hits.size(); i++) {
            VectorSearchHit hit = hits.get(i);
            String snippet = StrUtil.maxLength(hit.content().trim(), 650);
            addCitation(AiCitationVO.builder()
                    .sourceType(AiConstants.CITATION_SOURCE_NOTE)
                    .docId(String.valueOf(hit.docId()))
                    .docSlug(StrUtil.nullToEmpty(hit.docSlug()))
                    .docTitle(StrUtil.nullToEmpty(hit.docTitle()))
                    .headingId(StrUtil.emptyToNull(hit.headingId()))
                    .headingPath(StrUtil.emptyToNull(hit.headingPath()))
                    .snippet(StrUtil.maxLength(hit.content().replace('\n', ' ').trim(), 220))
                    .score(Math.round(hit.vectorScore() * 10000.0) / 10000.0)
                    .build());

            sb.append("[").append(i + 1).append("] 《").append(hit.docTitle()).append("》");
            if (StrUtil.isNotBlank(hit.headingPath())) {
                sb.append(" > ").append(hit.headingPath());
            }
            sb.append("（docId=").append(hit.docId()).append(", slug=").append(hit.docSlug())
                    .append(", 相似度=").append(String.format("%.3f", hit.vectorScore())).append("）\n")
                    .append(snippet).append("\n\n");
        }
        return sb.toString();
    }

    /**
     * 调用可选的 Rerank 模型对混合检索候选重排，失败时保留原始 RRF 排序。
     *
     * @param rerankModel 重排模型配置
     * @param query       检索词
     * @param hits        原始混合检索命中列表
     * @param topK        重排后保留数量
     * @return 重排或降级后的命中列表
     */
    private List<VectorSearchHit> applyRerankIfAvailable(
            AiModelConfig rerankModel,
            String query,
            List<VectorSearchHit> hits,
            int topK
    ) {
        List<String> docs = hits.stream()
                .map(h -> StrUtil.nullToEmpty(h.headingPath()) + "\n" + StrUtil.nullToEmpty(h.content()))
                .toList();
        AiRerankResult result = clientFactory.rerank(
                rerankModel,
                modelConfigService.decryptApiKey(rerankModel),
                query,
                docs,
                topK
        );
        if (result.degraded() || result.items().isEmpty()) {
            return hits.size() > topK ? hits.subList(0, topK) : hits;
        }
        aiUsageService.recordUsage(userId, AiScene.RERANK, rerankModel.getId(),
                rerankModel.getModelName(), result.promptTokens(), 0, result.totalTokens());
        List<VectorSearchHit> reordered = new ArrayList<>(result.items().size());
        for (AiRerankItem item : result.items()) {
            VectorSearchHit raw = hits.get(item.index());
            reordered.add(new VectorSearchHit(
                    raw.docId(), raw.docSlug(), raw.docTitle(), raw.visibility(),
                    raw.headingId(), raw.headingPath(), raw.chunkIndex(), raw.content(),
                    item.score(), raw.keywordScore(), raw.rrfScore()
            ));
        }
        return reordered;
    }

    /**
     * 向量库未就绪或未配置 Embedding 模型时，降级调用站内关键词 {@link SearchService}。
     *
     * @param query 检索词
     * @param topK  返回条数
     * @return 降级检索结果文本
     */
    private String runKeywordFallbackSearch(String query, int topK) {
        return runKeywordFallbackSearch(query, topK, "向量库暂未就绪，已自动降级为站内关键词检索");
    }

    /**
     * 使用站内关键词检索服务执行降级召回并附带清晰说明。
     *
     * @param query  检索词
     * @param topK   返回条数
     * @param reason 降级原因中文说明
     * @return 降级检索结果文本
     */
    private String runKeywordFallbackSearch(String query, int topK, String reason) {
        SearchResultVO fallback = searchService.search(query, allowPrivate, 1, topK);
        if (fallback == null || CollUtil.isEmpty(fallback.getHits())) {
            return "[说明：" + reason + "] 未检索到与「" + query + "」匹配的笔记。";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("[说明：").append(reason).append("] 共命中 ")
                .append(fallback.getHits().size()).append(" 篇笔记：\n\n");
        for (int i = 0; i < fallback.getHits().size(); i++) {
            SearchHitVO hit = fallback.getHits().get(i);
            addCitation(AiCitationVO.builder()
                    .sourceType(AiConstants.CITATION_SOURCE_NOTE)
                    .docId(hit.getDocId())
                    .docSlug(StrUtil.nullToEmpty(hit.getSlug()))
                    .docTitle(StrUtil.nullToEmpty(hit.getTitle()))
                    .snippet(StrUtil.maxLength(StrUtil.nullToEmpty(hit.getSnippet()), 220))
                    .build());
            sb.append("[").append(i + 1).append("] 《").append(hit.getTitle()).append("》")
                    .append("（docId=").append(hit.getDocId()).append(", slug=").append(hit.getSlug()).append("）\n")
                    .append(StrUtil.nullToEmpty(hit.getSnippet())).append("\n\n");
        }
        return sb.toString();
    }

    /**
     * 通过纯数字 ID 或 slug 查询目录节点实体。
     *
     * @param idOrSlug 文档 ID 或 slug 字符串
     * @return 文档节点实体或 {@code null}
     */
    private DocNode findNodeByIdOrSlug(String idOrSlug) {
        if (idOrSlug.chars().allMatch(Character::isDigit)) {
            try {
                DocNode byId = docNodeMapper.selectById(Long.parseLong(idOrSlug));
                if (byId != null) {
                    return byId;
                }
            } catch (NumberFormatException ignored) {
                // 回退按 slug 查询
            }
        }
        return docNodeMapper.selectOne(new LambdaQueryWrapperX<DocNode>()
                .eq(DocNode::getSlug, idOrSlug)
                .eq(DocNode::getDeletedTs, 0L)
                .last("LIMIT 1"));
    }

    /**
     * 将单条引用来源去重后加入本轮收集器。
     *
     * @param citation 待加入的引用视图对象
     */
    private void addCitation(AiCitationVO citation) {
        if (citation == null || StrUtil.isBlank(citation.getDocId())) {
            return;
        }
        String snippetKey = StrUtil.maxLength(StrUtil.nullToEmpty(citation.getSnippet()), 32);
        String dedupKey = citation.getDocId() + "|" + StrUtil.nullToEmpty(citation.getHeadingId()) + "|" + snippetKey;
        if (citationKeys.add(dedupKey)) {
            citations.add(citation);
        }
    }

    /**
     * 忽略大小写判断文本是否包含目标关键词。
     *
     * @param text    源文本
     * @param lowerKw 已转小写的关键词
     * @return 包含返回 {@code true}
     */
    private boolean containsIgnoreCase(String text, String lowerKw) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(lowerKw);
    }
}
