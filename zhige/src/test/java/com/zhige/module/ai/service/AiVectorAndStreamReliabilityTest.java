package com.zhige.module.ai.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.sun.net.httpserver.HttpServer;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.ai.constant.AiConstants;
import com.zhige.module.ai.dto.AiSettingsDTO;
import com.zhige.module.ai.entity.AiDocIndexStatus;
import com.zhige.module.ai.entity.AiModelConfig;
import com.zhige.module.ai.enums.AiModelType;
import com.zhige.module.ai.mapper.AiDocIndexStatusMapper;
import com.zhige.module.ai.model.AiEmbeddingResult;
import com.zhige.module.ai.tool.KnowledgeAgentToolkit;
import com.zhige.module.ai.vector.PgVectorStoreService;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.search.service.SearchService;
import com.zhige.module.search.vo.SearchHitVO;
import com.zhige.module.search.vo.SearchResultVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * AI 向量索引自愈、Embedding 参数降级重试与空向量库检索降级单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AiVectorAndStreamReliabilityTest {

    @Mock
    private DocNodeMapper docNodeMapper;
    @Mock
    private DocContentMapper docContentMapper;
    @Mock
    private AiDocIndexStatusMapper indexStatusMapper;
    @Mock
    private AiModelConfigService modelConfigService;
    @Mock
    private AiModelClientFactory clientFactory;
    @Mock
    private PgVectorStoreService pgVectorStoreService;
    @Mock
    private AiUsageService aiUsageService;
    @Mock
    private SearchService searchService;

    /**
     * 验证当上游 Embedding 接口拒绝 {@code dimensions} 字段返回 HTTP 400 时，客户端自动去除该参数后重试成功。
     */
    @Test
    void shouldRetryEmbeddingWithoutDimensionsWhenProviderRejectsParam() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        AtomicInteger attempts = new AtomicInteger(0);
        server.createContext("/v1/embeddings", exchange -> {
            int attempt = attempts.incrementAndGet();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (body.contains("\"dimensions\"")) {
                byte[] err = "{\"error\":{\"message\":\"dimensions is not supported\"}}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(400, err.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(err);
                }
                return;
            }
            byte[] ok = "{\"data\":[{\"index\":0,\"embedding\":[0.1,0.2,0.3]}],\"usage\":{\"prompt_tokens\":5,\"total_tokens\":5}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, ok.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(ok);
            }
            assertThat(attempt).isEqualTo(2);
        });
        server.start();
        try {
            AiEmbeddingPacer noSleepPacer = new AiEmbeddingPacer() {
                @Override
                protected void sleepNanos(long nanos) {
                    // 单元测试跳过真实阻塞等待
                }
            };
            AiModelClientFactory factory = new AiModelClientFactory(null, noSleepPacer, 3, 15L);
            AiModelConfig cfg = AiModelConfig.builder()
                    .modelName("BAAI/bge-m3")
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1")
                    .dimensions(1024)
                    .build();

            AiEmbeddingResult result = factory.embed(cfg, "sk-test", List.of("知阁向量测试"));
            assertThat(attempts.get()).isEqualTo(2);
            assertThat(result.dimensions()).isEqualTo(3);
            assertThat(result.vectors()).hasSize(1);
        } finally {
            server.stop(0);
        }
    }

    /**
     * 验证当上游 Embedding 接口返回 HTTP 429 时，客户端自动执行退避重试并最终成功返回向量结果。
     */
    @Test
    void shouldRetryEmbeddingOnHttp429WithBackoff() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        AtomicInteger attempts = new AtomicInteger(0);
        server.createContext("/v1/embeddings", exchange -> {
            int attempt = attempts.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            if (attempt <= 2) {
                byte[] err = "{\"error\":{\"message\":\"rate limit exceeded\"}}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(429, err.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(err);
                }
                return;
            }
            byte[] ok = "{\"data\":[{\"index\":0,\"embedding\":[0.5,0.6,0.7]}],\"usage\":{\"prompt_tokens\":3,\"total_tokens\":3}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, ok.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(ok);
            }
        });
        server.start();
        try {
            AiEmbeddingPacer noSleepPacer = new AiEmbeddingPacer() {
                @Override
                protected void sleepNanos(long nanos) {
                    // 单元测试跳过真实阻塞等待
                }
            };
            AiModelClientFactory factory = new AiModelClientFactory(null, noSleepPacer, 3, 20L);
            AiModelConfig cfg = AiModelConfig.builder()
                    .id(9001L)
                    .modelName("BAAI/bge-m3")
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1")
                    .build();

            AiEmbeddingResult result = factory.embed(cfg, "sk-test", List.of("限流重试测试"));
            assertThat(attempts.get()).isEqualTo(3);
            assertThat(result.dimensions()).isEqualTo(3);
            assertThat(result.vectors()).hasSize(1);
        } finally {
            server.stop(0);
        }
    }

    /**
     * 验证 {@link AiEmbeddingPacer} 在 RPM=10 下空闲首次零等待、连续调用按约 6 秒间隔平滑限速。
     */
    @Test
    void shouldPaceEmbeddingRequestsAccordingToRpm() throws Exception {
        List<Long> sleptMs = new ArrayList<>();
        AiEmbeddingPacer pacer = new AiEmbeddingPacer() {
            @Override
            protected void sleepNanos(long nanos) {
                sleptMs.add(TimeUnit.NANOSECONDS.toMillis(nanos));
            }
        };

        pacer.acquire("model-1", 10);
        pacer.acquire("model-1", 10);
        pacer.acquire("model-1", 10);

        assertThat(sleptMs).hasSize(2);
        assertThat(sleptMs.get(0)).isBetween(5_500L, 6_100L);
        assertThat(sleptMs.get(1)).isBetween(11_500L, 12_100L);
    }

    /**
     * 验证当主库记录为 INDEXED 但 PostgreSQL 向量库实际分块为 0 时，{@code syncDoc} 不会跳过而是重新写入向量。
     */
    @Test
    void shouldReindexDocWhenStatusSaysIndexedButPgVectorHasZeroChunks() throws Exception {
        long docId = 1001L;
        String markdown = "## 架构设计\n\n知阁使用 PostgreSQL pgvector 存储向量分块。";
        DocNode node = DocNode.builder()
                .id(docId)
                .nodeType(DocConstants.NODE_TYPE_DOC)
                .title("向量检索指南")
                .slug("vector-guide")
                .visibility(DocConstants.VISIBILITY_PUBLIC)
                .isPublished(true)
                .deletedTs(0L)
                .build();
        DocContent content = DocContent.builder()
                .docId(docId)
                .publishedContent(markdown)
                .build();
        AiModelConfig embModel = AiModelConfig.builder()
                .id(2001L)
                .modelType(AiConstants.MODEL_TYPE_EMBEDDING)
                .modelName("BAAI/bge-m3")
                .dimensions(3)
                .enabled(true)
                .isDefault(true)
                .build();
        String expectedHash = DigestUtil.sha256Hex("向量检索指南\nvector-guide\nPUBLIC\n" + markdown);
        AiDocIndexStatus staleStatus = AiDocIndexStatus.builder()
                .docId(docId)
                .contentHash(expectedHash)
                .embeddingModelId(2001L)
                .indexStatus(AiConstants.INDEX_STATUS_INDEXED)
                .chunkCount(1)
                .build();

        when(docNodeMapper.selectById(docId)).thenReturn(node);
        when(docContentMapper.selectById(docId)).thenReturn(content);
        when(pgVectorStoreService.isReady()).thenReturn(true);
        when(modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING)).thenReturn(embModel);
        when(indexStatusMapper.selectById(docId)).thenReturn(staleStatus);
        when(pgVectorStoreService.countDocChunks(docId)).thenReturn(0L);
        when(modelConfigService.decryptApiKey(embModel)).thenReturn("sk-emb");
        when(clientFactory.embed(eq(embModel), eq("sk-emb"), anyList()))
                .thenReturn(new AiEmbeddingResult(List.of(new float[]{0.1f, 0.2f, 0.3f}), 10, 10, 3));

        AiKnowledgeIndexService service = new AiKnowledgeIndexService(
                docNodeMapper, docContentMapper, indexStatusMapper, modelConfigService,
                clientFactory, new MarkdownSemanticChunker(), pgVectorStoreService,
                aiUsageService, Runnable::run
        );
        service.syncDoc(docId, false);

        verify(pgVectorStoreService).replaceDocChunks(
                eq(docId), eq("vector-guide"), eq("向量检索指南"), eq("PUBLIC"),
                eq(2001L), eq(3), anyList(), anyList()
        );
    }

    /**
     * 验证当向量库分块为空时，知识库检索工具会自动触发后台补齐回调并降级为站内关键词检索返回命中结果。
     */
    @Test
    void shouldTriggerBackfillAndFallbackToKeywordSearchWhenVectorStoreEmpty() {
        AiModelConfig embModel = AiModelConfig.builder()
                .id(3001L)
                .modelType(AiConstants.MODEL_TYPE_EMBEDDING)
                .modelName("text-embedding-3-small")
                .enabled(true)
                .build();
        AiSettingsDTO settings = AiSettingsDTO.builder()
                .topK(6)
                .minSimilarity(0.25)
                .directDocMaxChars(12000)
                .build();

        when(pgVectorStoreService.isReady()).thenReturn(true);
        when(modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING)).thenReturn(embModel);
        when(modelConfigService.findDefaultEnabledModel(AiModelType.RERANK)).thenReturn(null);
        when(modelConfigService.decryptApiKey(embModel)).thenReturn("sk-emb");
        when(clientFactory.embed(eq(embModel), eq("sk-emb"), anyList()))
                .thenReturn(new AiEmbeddingResult(List.of(new float[]{0.1f, 0.2f, 0.3f}), 4, 4, 3));
        when(pgVectorStoreService.hybridSearch(anyString(), any(), eq(3), eq(true), any(), anyInt(), anyDouble()))
                .thenReturn(List.of());
        when(pgVectorStoreService.countTotalChunks()).thenReturn(0L);
        when(searchService.search(eq("pgvector"), eq(true), eq(1), eq(6)))
                .thenReturn(SearchResultVO.builder()
                        .hits(List.of(SearchHitVO.builder()
                                .docId("888")
                                .slug("pgvector-note")
                                .title("pgvector 实战")
                                .snippet("介绍 pgvector 混合检索配置")
                                .build()))
                        .total(1)
                        .page(1)
                        .size(6)
                        .build());

        AtomicBoolean backfillTriggered = new AtomicBoolean(false);
        KnowledgeAgentToolkit toolkit = new KnowledgeAgentToolkit(
                1L, true, settings, pgVectorStoreService, modelConfigService, clientFactory,
                aiUsageService, searchService, docNodeMapper, docContentMapper,
                () -> backfillTriggered.set(true)
        );

        String output = toolkit.searchKnowledgeBase("pgvector", 6);

        assertThat(backfillTriggered.get()).isTrue();
        assertThat(output).contains("pgvector 实战");
        assertThat(toolkit.getCollectedCitations()).hasSize(1);
    }

    /**
     * 验证已发布但正文为空白的文档同步后不会删除状态记录导致重启死循环，而是标记为 INDEXED（0 分块）且不再触发重复向量化。
     */
    @Test
    void shouldMarkBlankPublishedDocAsIndexedZeroChunksInsteadOfDeletingStatus() throws Exception {
        long docId = 1002L;
        DocNode node = DocNode.builder()
                .id(docId)
                .nodeType(DocConstants.NODE_TYPE_DOC)
                .title("空正文笔记")
                .slug("blank-note")
                .visibility(DocConstants.VISIBILITY_PUBLIC)
                .isPublished(true)
                .deletedTs(0L)
                .build();
        DocContent content = DocContent.builder()
                .docId(docId)
                .publishedContent("   \n\t  ")
                .build();
        AiModelConfig embModel = AiModelConfig.builder()
                .id(2002L)
                .modelType(AiConstants.MODEL_TYPE_EMBEDDING)
                .modelName("qwen3-embedding-0.6b")
                .dimensions(1024)
                .enabled(true)
                .isDefault(true)
                .build();

        when(docNodeMapper.selectById(docId)).thenReturn(node);
        when(docContentMapper.selectById(docId)).thenReturn(content);
        when(pgVectorStoreService.isReady()).thenReturn(true);
        when(modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING)).thenReturn(embModel);
        when(indexStatusMapper.selectById(docId)).thenReturn(null);

        AiKnowledgeIndexService service = new AiKnowledgeIndexService(
                docNodeMapper, docContentMapper, indexStatusMapper, modelConfigService,
                clientFactory, new MarkdownSemanticChunker(), pgVectorStoreService,
                aiUsageService, Runnable::run
        );
        service.syncDoc(docId, false);

        verify(pgVectorStoreService).deleteDocChunks(docId);
        verify(indexStatusMapper, never()).deleteById(docId);
        verifyNoInteractions(clientFactory);

        ArgumentCaptor<AiDocIndexStatus> statusCaptor = ArgumentCaptor.forClass(AiDocIndexStatus.class);
        verify(indexStatusMapper).insert(statusCaptor.capture());
        AiDocIndexStatus saved = statusCaptor.getValue();
        assertThat(saved.getDocId()).isEqualTo(docId);
        assertThat(saved.getIndexStatus()).isEqualTo(AiConstants.INDEX_STATUS_INDEXED);
        assertThat(saved.getChunkCount()).isEqualTo(0);
        assertThat(saved.getEmbeddingModelId()).isEqualTo(2002L);

        // 模拟重启再次检查：已标记 INDEXED（0 分块）的空正文文档不再被加入待处理队列
        when(docNodeMapper.selectList(any())).thenReturn(List.of(node));
        when(pgVectorStoreService.countTotalChunks()).thenReturn(7116L);
        when(indexStatusMapper.selectList(any())).thenReturn(List.of(saved));

        boolean submitted = service.syncUnindexedPublishedDocsAsync("应用启动存量检查");
        assertThat(submitted).isFalse();
    }

    /**
     * 验证同模型历史 FAILED 文档在自动存量补齐中被跳过不再无限重试，但切换至新 Embedding 模型后会自动重新补齐。
     */
    @Test
    void shouldSkipSameModelFailedDocsOnAutoSyncButRetryWhenEmbeddingModelChanged() throws Exception {
        long docId = 1003L;
        DocNode node = DocNode.builder()
                .id(docId)
                .nodeType(DocConstants.NODE_TYPE_DOC)
                .title("历史失败笔记")
                .slug("failed-note")
                .visibility(DocConstants.VISIBILITY_PUBLIC)
                .isPublished(true)
                .deletedTs(0L)
                .build();
        AiModelConfig oldModel = AiModelConfig.builder()
                .id(2003L)
                .modelType(AiConstants.MODEL_TYPE_EMBEDDING)
                .modelName("qwen3-embedding-0.6b")
                .dimensions(1024)
                .enabled(true)
                .isDefault(true)
                .build();
        AiDocIndexStatus failedStatus = AiDocIndexStatus.builder()
                .docId(docId)
                .embeddingModelId(2003L)
                .indexStatus(AiConstants.INDEX_STATUS_FAILED)
                .errorMessage("upstream 400")
                .build();

        when(pgVectorStoreService.isReady()).thenReturn(true);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(node));
        when(pgVectorStoreService.countTotalChunks()).thenReturn(7116L);
        when(indexStatusMapper.selectList(any())).thenReturn(List.of(failedStatus));
        when(modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING)).thenReturn(oldModel);

        AiKnowledgeIndexService service = new AiKnowledgeIndexService(
                docNodeMapper, docContentMapper, indexStatusMapper, modelConfigService,
                clientFactory, new MarkdownSemanticChunker(), pgVectorStoreService,
                aiUsageService, Runnable::run
        );

        boolean sameModelSubmitted = service.syncUnindexedPublishedDocsAsync("应用启动存量检查");
        assertThat(sameModelSubmitted).isFalse();
        verifyNoInteractions(clientFactory);

        // 切换为新的 Embedding 模型后，历史失败文档应自动进入补齐任务
        AiModelConfig newModel = AiModelConfig.builder()
                .id(2004L)
                .modelType(AiConstants.MODEL_TYPE_EMBEDDING)
                .modelName("bge-m3")
                .dimensions(3)
                .enabled(true)
                .isDefault(true)
                .build();
        DocContent content = DocContent.builder()
                .docId(docId)
                .publishedContent("## 正文\n\n切换模型后恢复索引。")
                .build();
        when(modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING)).thenReturn(newModel);
        when(docNodeMapper.selectById(docId)).thenReturn(node);
        when(docContentMapper.selectById(docId)).thenReturn(content);
        when(indexStatusMapper.selectById(docId)).thenReturn(failedStatus);
        when(modelConfigService.decryptApiKey(newModel)).thenReturn("sk-new");
        when(clientFactory.embed(eq(newModel), eq("sk-new"), anyList()))
                .thenReturn(new AiEmbeddingResult(List.of(new float[]{0.2f, 0.3f, 0.4f}), 8, 8, 3));

        boolean newModelSubmitted = service.syncUnindexedPublishedDocsAsync("Embedding 模型配置变更");
        assertThat(newModelSubmitted).isTrue();
        verify(pgVectorStoreService).replaceDocChunks(
                eq(docId), eq("failed-note"), eq("历史失败笔记"), eq("PUBLIC"),
                eq(2004L), eq(3), anyList(), anyList()
        );
    }

    /**
     * 验证当 {@code zhige.ai.pgvector.auto-sync-on-startup=false} 时，启动运行器跳过自动补齐扫描。
     */
    @Test
    void shouldSkipStartupBackfillWhenAutoSyncOnStartupDisabled() {
        AiKnowledgeIndexService mockIndexService = mock(AiKnowledgeIndexService.class);
        ZhigeProperties props = new ZhigeProperties();
        props.getAi().getPgvector().setAutoSyncOnStartup(false);

        AiKnowledgeIndexBootstrapRunner runner = new AiKnowledgeIndexBootstrapRunner(mockIndexService, props);
        runner.run(new DefaultApplicationArguments());

        verifyNoInteractions(mockIndexService);
    }
}
