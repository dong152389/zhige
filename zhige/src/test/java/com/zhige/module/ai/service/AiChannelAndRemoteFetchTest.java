package com.zhige.module.ai.service;

import com.sun.net.httpserver.HttpServer;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.ai.dto.AiChannelModelItemRequest;
import com.zhige.module.ai.dto.AiChannelSaveRequest;
import com.zhige.module.ai.dto.AiFetchRemoteModelsRequest;
import com.zhige.module.ai.entity.AiModelConfig;
import com.zhige.module.ai.mapper.AiModelConfigMapper;
import com.zhige.module.ai.vo.AiChannelVO;
import com.zhige.module.ai.vo.AiRemoteModelItemVO;
import com.zhige.module.ai.vo.AiRemoteModelsFetchVO;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.site.mapper.SysConfigMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AI 上游模型拉取解析与 New-API 风格渠道聚合/保存逻辑单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AiChannelAndRemoteFetchTest {

    @Mock
    private AiModelConfigMapper aiModelConfigMapper;

    @Mock
    private SysConfigMapper sysConfigMapper;

    @Mock
    private AiUsageService aiUsageService;

    @Mock
    private AfterCommitExecutor afterCommitExecutor;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private AiModelClientFactory clientFactory;
    private AiSecretCryptoService cryptoService;
    private AiModelCatalogService modelCatalogService;
    private AiModelConfigService modelConfigService;

    /**
     * 初始化测试依赖实例。
     */
    @BeforeEach
    void setUp() {
        ZhigeProperties props = new ZhigeProperties();
        props.getAi().setEncryptSecret("zhige-channel-unit-test-secret-2026");
        cryptoService = new AiSecretCryptoService(props);
        clientFactory = new AiModelClientFactory();
        modelCatalogService = new AiModelCatalogService(props, (org.springframework.data.redis.core.StringRedisTemplate) null);
        modelConfigService = new AiModelConfigService(
                aiModelConfigMapper,
                sysConfigMapper,
                cryptoService,
                clientFactory,
                modelCatalogService,
                aiUsageService,
                afterCommitExecutor,
                eventPublisher
        );
    }

    /**
     * 验证标准 OpenAI 兼容 /v1/models 响应拉取、Bearer 鉴权头透传以及用途/推理智能推断。
     */
    @Test
    void fetchRemoteModelsParsesOpenAiAndInfersTypes() throws Exception {
        AtomicReference<String> authHeader = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/models", exchange -> {
            authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            String payload = """
                    {
                      "object": "list",
                      "data": [
                        {"id": "qwen3-reranker-0.6b", "owned_by": "qwen"},
                        {"id": "qwen3-embedding-0.6b", "owned_by": "qwen"},
                        {"id": "deepseek-r1", "owned_by": "deepseek"},
                        {"id": "gpt-4o-mini", "owned_by": "openai"},
                        {"id": "gpt-4o-mini", "owned_by": "openai"}
                      ]
                    }
                    """;
            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            AiRemoteModelsFetchVO result = clientFactory.fetchRemoteModels(
                    "http://127.0.0.1:" + port + "/v1",
                    "sk-test-token-1234",
                    "custom"
            );

            assertThat(authHeader.get()).isEqualTo("Bearer sk-test-token-1234");
            assertThat(result.getEndpoint()).isEqualTo("http://127.0.0.1:" + port + "/v1/models");
            assertThat(result.getModels()).hasSize(4);

            AiRemoteModelItemVO deepseek = findModel(result.getModels(), "deepseek-r1");
            assertThat(deepseek.getSuggestedType()).isEqualTo("CHAT");
            assertThat(deepseek.isSuggestedReasoning()).isTrue();

            AiRemoteModelItemVO emb = findModel(result.getModels(), "qwen3-embedding-0.6b");
            assertThat(emb.getSuggestedType()).isEqualTo("EMBEDDING");
            assertThat(emb.isSuggestedReasoning()).isFalse();

            AiRemoteModelItemVO rerank = findModel(result.getModels(), "qwen3-reranker-0.6b");
            assertThat(rerank.getSuggestedType()).isEqualTo("RERANK");
            assertThat(rerank.isSuggestedReasoning()).isFalse();
        } finally {
            server.stop(0);
        }
    }

    /**
     * 验证 Ollama 实例在 /v1/models 返回 404 时自动回退至 /api/tags 并正确解析模型列表。
     */
    @Test
    void fetchRemoteModelsFallsBackToOllamaTagsEndpoint() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/models", exchange -> {
            byte[] bytes = "{\"error\":{\"message\":\"not found\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(404, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.createContext("/api/tags", exchange -> {
            String payload = """
                    {
                      "models": [
                        {"name": "bge-m3:latest", "details": {"family": "bert"}},
                        {"name": "qwq:32b", "details": {"family": "qwen2"}}
                      ]
                    }
                    """;
            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            AiRemoteModelsFetchVO result = clientFactory.fetchRemoteModels(
                    "http://127.0.0.1:" + port + "/v1",
                    "",
                    "ollama"
            );

            assertThat(result.getEndpoint()).isEqualTo("http://127.0.0.1:" + port + "/api/tags");
            assertThat(result.getModels()).hasSize(2);
            assertThat(findModel(result.getModels(), "bge-m3:latest").getSuggestedType()).isEqualTo("EMBEDDING");
            assertThat(findModel(result.getModels(), "qwq:32b").isSuggestedReasoning()).isTrue();
        } finally {
            server.stop(0);
        }
    }

    /**
     * 验证拉取远程模型在编辑态未重新输入密钥时，可自动通过 sourceModelId 解密复用已存储密钥。
     */
    @Test
    void fetchRemoteModelsReusesStoredEncryptedKeyBySourceModelId() throws Exception {
        AtomicReference<String> receivedAuth = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/models", exchange -> {
            receivedAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = "{\"data\":[{\"id\":\"qwen-plus\"}]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            String encrypted = cryptoService.encrypt("sk-stored-secret-9999");
            when(aiModelConfigMapper.selectById(101L)).thenReturn(AiModelConfig.builder()
                    .id(101L)
                    .apiKeyEncrypted(encrypted)
                    .build());

            AiRemoteModelsFetchVO result = modelConfigService.fetchRemoteModels(AiFetchRemoteModelsRequest.builder()
                    .provider("custom")
                    .baseUrl("http://127.0.0.1:" + port + "/v1")
                    .apiKey("")
                    .sourceModelId(101L)
                    .build());

            assertThat(receivedAuth.get()).isEqualTo("Bearer sk-stored-secret-9999");
            assertThat(result.getModels()).extracting(AiRemoteModelItemVO::getId).containsExactly("qwen-plus");
        } finally {
            server.stop(0);
        }
    }

    /**
     * 验证 listChannels 会自动把同供应商、同 Base URL、同密钥的存量模型聚合成单一渠道。
     */
    @Test
    void listChannelsGroupsExistingModelsByConnection() {
        String encKey = cryptoService.encrypt("sk-eastfond-secret");
        LocalDateTime now = LocalDateTime.now();
        AiModelConfig emb = AiModelConfig.builder()
                .id(1L)
                .name("new-api")
                .modelType("EMBEDDING")
                .provider("custom")
                .baseUrl("https://api.eastfond.com/v1/")
                .apiKeyEncrypted(encKey)
                .apiKeyMasked("sk-****cret")
                .modelName("qwen3-embedding-0.6b")
                .enabled(true)
                .isDefault(true)
                .createdAt(now.minusMinutes(2))
                .updatedAt(now)
                .build();
        AiModelConfig rerank = AiModelConfig.builder()
                .id(2L)
                .name("new-api")
                .modelType("RERANK")
                .provider("custom")
                .baseUrl("https://api.eastfond.com/v1")
                .apiKeyEncrypted(encKey)
                .apiKeyMasked("sk-****cret")
                .modelName("qwen3-reranker-0.6b")
                .enabled(true)
                .isDefault(true)
                .createdAt(now.minusMinutes(1))
                .updatedAt(now)
                .build();
        AiModelConfig localChat = AiModelConfig.builder()
                .id(3L)
                .name("Qwen 4")
                .modelType("CHAT")
                .provider("custom")
                .baseUrl("http://127.0.0.1:8080/v1")
                .apiKeyEncrypted("")
                .apiKeyMasked("")
                .modelName("qwen4-35b")
                .enabled(true)
                .isDefault(true)
                .createdAt(now.minusMinutes(3))
                .updatedAt(now)
                .build();

        when(aiModelConfigMapper.selectList(any())).thenReturn(List.of(localChat, emb, rerank));
        when(sysConfigMapper.selectList(any())).thenReturn(List.of());

        List<AiChannelVO> channels = modelConfigService.listChannels();
        assertThat(channels).hasSize(2);

        AiChannelVO newApiChannel = channels.stream()
                .filter(c -> c.getBaseUrl().equals("https://api.eastfond.com/v1"))
                .findFirst()
                .orElseThrow();
        assertThat(newApiChannel.getName()).isEqualTo("new-api");
        assertThat(newApiChannel.getModelCount()).isEqualTo(2);
        assertThat(newApiChannel.getEmbeddingCount()).isEqualTo(1);
        assertThat(newApiChannel.getRerankCount()).isEqualTo(1);
    }

    /**
     * 验证同一渠道内出现重复（用途 + 模型标识）时被校验拦截并抛出业务异常。
     */
    @Test
    void saveChannelRejectsDuplicateModelInSameChannel() {
        AiChannelSaveRequest req = AiChannelSaveRequest.builder()
                .name("重复渠道")
                .provider("custom")
                .baseUrl("https://api.example.com/v1")
                .enabled(true)
                .models(List.of(
                        AiChannelModelItemRequest.builder().modelName("gpt-4o-mini").modelType("CHAT").enabled(true).build(),
                        AiChannelModelItemRequest.builder().modelName("gpt-4o-mini").modelType("CHAT").enabled(true).build()
                ))
                .build();

        assertThatThrownBy(() -> modelConfigService.saveChannel(req))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("重复模型");
    }

    /**
     * 验证编辑渠道时留空密钥自动继承原渠道密文，并同步完成保留模型更新、新增模型写入与移除模型删除。
     */
    @Test
    void saveChannelPreservesKeyAndSyncsUpdateInsertDelete() {
        String existingEnc = cryptoService.encrypt("sk-original-123456");
        AiModelConfig existing1 = AiModelConfig.builder()
                .id(10L)
                .name("old-chat")
                .modelType("CHAT")
                .provider("custom")
                .baseUrl("https://api.eastfond.com/v1")
                .apiKeyEncrypted(existingEnc)
                .apiKeyMasked("sk-****3456")
                .modelName("qwen-plus")
                .enabled(true)
                .isDefault(false)
                .build();
        AiModelConfig existingRemoved = AiModelConfig.builder()
                .id(11L)
                .name("to-remove")
                .modelType("RERANK")
                .provider("custom")
                .baseUrl("https://api.eastfond.com/v1")
                .apiKeyEncrypted(existingEnc)
                .apiKeyMasked("sk-****3456")
                .modelName("old-rerank")
                .enabled(true)
                .isDefault(false)
                .build();

        when(aiModelConfigMapper.selectList(any())).thenReturn(List.of(existing1, existingRemoved));
        doAnswer(inv -> {
            AiModelConfig inserted = inv.getArgument(0);
            inserted.setId(12L);
            return 1;
        }).when(aiModelConfigMapper).insert(any(AiModelConfig.class));
        when(aiModelConfigMapper.selectCount(any())).thenReturn(1L);

        AiChannelSaveRequest req = AiChannelSaveRequest.builder()
                .originalModelIds(List.of(10L, 11L))
                .name("new-api")
                .provider("custom")
                .baseUrl("https://api.eastfond.com/v1")
                .apiKey("")
                .enabled(true)
                .remark("主力中转")
                .models(List.of(
                        AiChannelModelItemRequest.builder()
                                .id(10L)
                                .name("Qwen Plus")
                                .modelName("qwen-plus")
                                .modelType("CHAT")
                                .enabled(true)
                                .build(),
                        AiChannelModelItemRequest.builder()
                                .name("Qwen Embedding")
                                .modelName("qwen3-embedding-0.6b")
                                .modelType("EMBEDDING")
                                .enabled(true)
                                .build()
                ))
                .build();

        modelConfigService.saveChannel(req);

        ArgumentCaptor<AiModelConfig> insertCaptor = ArgumentCaptor.forClass(AiModelConfig.class);
        verify(aiModelConfigMapper).insert(insertCaptor.capture());
        assertThat(insertCaptor.getValue().getApiKeyEncrypted()).isEqualTo(existingEnc);
        assertThat(insertCaptor.getValue().getModelName()).isEqualTo("qwen3-embedding-0.6b");
        verify(aiModelConfigMapper).deleteById(11L);
    }

    /**
     * 按模型 ID 查找拉取结果中的对应条目。
     *
     * @param list 拉取模型列表
     * @param id   目标模型 ID
     * @return 命中的模型视图对象
     */
    private AiRemoteModelItemVO findModel(List<AiRemoteModelItemVO> list, String id) {
        return list.stream()
                .filter(item -> id.equals(item.getId()))
                .findFirst()
                .orElseThrow();
    }
}
