package com.zhige.module.ai.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.ai.constant.AiConstants;
import com.zhige.module.ai.entity.AiModelConfig;
import com.zhige.module.ai.model.AiEmbeddingResult;
import com.zhige.module.ai.model.AiRerankItem;
import com.zhige.module.ai.model.AiRerankResult;
import com.zhige.module.ai.vo.AiRemoteModelItemVO;
import com.zhige.module.ai.vo.AiRemoteModelsFetchVO;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import io.agentscope.extensions.model.openai.compat.deepseek.DeepSeekFormatter;
import io.agentscope.extensions.model.openai.compat.glm.GLMFormatter;
import io.agentscope.extensions.model.openai.compat.kimi.KimiFormatter;
import io.agentscope.extensions.model.openai.compat.minimax.MiniMaxFormatter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * AI 模型客户端工厂，负责动态构建 AgentScope {@link OpenAIChatModel}
 * 并封装 OpenAI 兼容的 Embedding（内置 RPM 平滑节流与 HTTP 429 指数退避重试）与 Rerank HTTP 调用。
 */
@Slf4j
@Component
public class AiModelClientFactory {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final Pattern VERSION_SUFFIX_PATTERN = Pattern.compile(".*/v\\d+$");
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(60);
    private static final Duration RERANK_TIMEOUT = Duration.ofSeconds(20);
    private static final Duration FETCH_MODELS_TIMEOUT = Duration.ofSeconds(20);
    private static final int DEFAULT_MAX_429_RETRIES = 4;
    private static final long DEFAULT_BASE_429_BACKOFF_MS = 8_000L;
    private static final long MAX_429_BACKOFF_MS = 65_000L;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .build();
    private final AiSettingsService settingsService;
    private final AiEmbeddingPacer embeddingPacer;
    private final int max429Retries;
    private final long base429BackoffMs;

    /**
     * 无参默认构造器（便于独立单元测试直接实例化）。
     */
    public AiModelClientFactory() {
        this(null, new AiEmbeddingPacer(), DEFAULT_MAX_429_RETRIES, DEFAULT_BASE_429_BACKOFF_MS);
    }

    /**
     * Spring 依赖注入构造器，接入动态策略配置与全局 Embedding RPM 节流器。
     *
     * @param settingsService AI 全局策略配置服务
     * @param embeddingPacer  Embedding 速率平滑节流器
     */
    @Autowired
    public AiModelClientFactory(AiSettingsService settingsService, AiEmbeddingPacer embeddingPacer) {
        this(settingsService, embeddingPacer, DEFAULT_MAX_429_RETRIES, DEFAULT_BASE_429_BACKOFF_MS);
    }

    /**
     * 支持自定义 429 重试次数与基础退避时长的内部构造器（供单元测试快速验证重试行为）。
     *
     * @param settingsService  可选 AI 全局策略服务
     * @param embeddingPacer   Embedding 速率节流器
     * @param max429Retries    HTTP 429 最大重试次数
     * @param base429BackoffMs HTTP 429 首次基础退避毫秒数
     */
    AiModelClientFactory(
            AiSettingsService settingsService,
            AiEmbeddingPacer embeddingPacer,
            int max429Retries,
            long base429BackoffMs
    ) {
        this.settingsService = settingsService;
        this.embeddingPacer = embeddingPacer == null ? new AiEmbeddingPacer() : embeddingPacer;
        this.max429Retries = Math.max(0, max429Retries);
        this.base429BackoffMs = Math.max(10L, base429BackoffMs);
    }

    /**
     * 基于模型配置与解密后的 API Key 动态构建 AgentScope {@link OpenAIChatModel} 实例。
     *
     * @param config          模型配置实体
     * @param decryptedApiKey 解密后的明文 API Key（本地模型可为空）
     * @param stream          是否启用流式输出
     * @return 构建完成的 OpenAIChatModel 实例
     */
    public OpenAIChatModel createChatModel(AiModelConfig config, String decryptedApiKey, boolean stream) {
        if (config == null) {
            throw new BizException(ErrorCodeConstants.AI_CHAT_MODEL_NOT_CONFIGURED);
        }
        String normalizedBase = normalizeBaseUrl(config.getBaseUrl());
        String effectiveApiKey = StrUtil.blankToDefault(StrUtil.trim(decryptedApiKey), "sk-local-none");
        GenerateOptions.Builder optionsBuilder = GenerateOptions.builder()
                .stream(stream);
        if (config.getTemperature() != null) {
            optionsBuilder.temperature(config.getTemperature().doubleValue());
        }
        if (config.getMaxTokens() != null && config.getMaxTokens() > 0) {
            optionsBuilder.maxTokens(config.getMaxTokens());
        }

        OpenAIChatModel.Builder builder = OpenAIChatModel.builder()
                .apiKey(effectiveApiKey)
                .baseUrl(normalizedBase)
                .modelName(config.getModelName().trim())
                .stream(stream)
                .generateOptions(optionsBuilder.build());

        if (isDeepSeek(config)) {
            builder.formatter(new DeepSeekFormatter());
        } else if (isGlm(config)) {
            builder.formatter(new GLMFormatter());
        } else if (isKimi(config)) {
            builder.formatter(new KimiFormatter());
        } else if (isMiniMax(config)) {
            builder.formatter(new MiniMaxFormatter());
        }
        return builder.build();
    }

    /**
     * 调用 OpenAI 兼容的 {@code /embeddings} 接口批量生成文本向量。
     *
     * @param config          Embedding 模型配置
     * @param decryptedApiKey 解密后的 API Key
     * @param inputs          待向量化的文本列表
     * @return 向量结果与 Token 消耗统计
     * @throws BizException 当接口地址无效、网络失败或响应格式非法时抛出
     */
    public AiEmbeddingResult embed(AiModelConfig config, String decryptedApiKey, List<String> inputs) {
        if (config == null) {
            throw new BizException(ErrorCodeConstants.AI_EMBEDDING_MODEL_NOT_CONFIGURED);
        }
        if (CollUtil.isEmpty(inputs)) {
            return new AiEmbeddingResult(List.of(), 0, 0, 0);
        }
        String endpoint = buildApiEndpoint(config.getBaseUrl(), "/embeddings");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.getModelName().trim());
        body.put("input", inputs);
        boolean sentDimensions = config.getDimensions() != null && config.getDimensions() > 0;
        if (sentDimensions) {
            body.put("dimensions", config.getDimensions());
        }

        String pacerKey = resolveEmbeddingPacerKey(config);
        int effectiveRpm = resolveEffectiveEmbeddingRpm();
        String responseText = sendEmbeddingWithRateLimitAndRetry(
                endpoint, decryptedApiKey, body, config.getModelName(), pacerKey, effectiveRpm, sentDimensions);
        try {
            JsonNode root = JSON_MAPPER.readTree(responseText);
            JsonNode dataArray = root.get("data");
            if (dataArray == null || !dataArray.isArray() || dataArray.isEmpty()) {
                throw new IllegalStateException("响应缺少有效的 data 向量数组");
            }
            List<IndexedVector> indexedVectors = new ArrayList<>(dataArray.size());
            int fallbackIdx = 0;
            for (JsonNode item : dataArray) {
                int idx = item.has("index") ? item.get("index").asInt(fallbackIdx) : fallbackIdx;
                JsonNode embNode = item.get("embedding");
                if (embNode == null || !embNode.isArray() || embNode.isEmpty()) {
                    throw new IllegalStateException("向量条目缺少有效的 embedding 数组");
                }
                float[] vector = new float[embNode.size()];
                for (int i = 0; i < embNode.size(); i++) {
                    vector[i] = (float) embNode.get(i).asDouble();
                }
                indexedVectors.add(new IndexedVector(idx, vector));
                fallbackIdx++;
            }
            indexedVectors.sort(Comparator.comparingInt(IndexedVector::index));
            List<float[]> vectors = new ArrayList<>(indexedVectors.size());
            for (IndexedVector iv : indexedVectors) {
                vectors.add(iv.vector());
            }
            int dimensions = vectors.isEmpty() ? 0 : vectors.getFirst().length;

            int promptTokens = 0;
            int totalTokens = 0;
            JsonNode usageNode = root.get("usage");
            if (usageNode != null && usageNode.isObject()) {
                promptTokens = usageNode.path("prompt_tokens").asInt(0);
                totalTokens = usageNode.path("total_tokens").asInt(promptTokens);
            }
            return new AiEmbeddingResult(vectors, promptTokens, totalTokens, dimensions);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("解析 Embedding 响应失败：model={}, err={}", config.getModelName(), ex.getMessage());
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_TEST_FAILED, "解析向量响应失败：" + ex.getMessage()));
        }
    }

    /**
     * 调用 OpenAI/SiliconFlow/Jina 兼容的 {@code /rerank} 接口对候选文本片段重排。
     * <p>
     * 若接口失败、超时或格式不兼容，则优雅降级返回 {@code degraded=true}，绝不中断主问答链路。
     *
     * @param config          Rerank 模型配置
     * @param decryptedApiKey 解密后的 API Key
     * @param query           用户检索词
     * @param documents       待重排候选文档文本列表
     * @param topN            期望返回的前 N 条结果
     * @return 重排结果（或优雅降级标识）
     */
    public AiRerankResult rerank(
            AiModelConfig config,
            String decryptedApiKey,
            String query,
            List<String> documents,
            int topN
    ) {
        if (config == null || StrUtil.isBlank(query) || CollUtil.isEmpty(documents)) {
            return new AiRerankResult(List.of(), 0, 0, true);
        }
        try {
            String endpoint = buildApiEndpoint(config.getBaseUrl(), "/rerank");
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", config.getModelName().trim());
            body.put("query", query);
            body.put("documents", documents);
            body.put("top_n", Math.min(Math.max(topN, 1), documents.size()));

            String responseText = postJson(endpoint, decryptedApiKey, body, RERANK_TIMEOUT);
            JsonNode root = JSON_MAPPER.readTree(responseText);
            JsonNode resultsNode = root.get("results");
            if (resultsNode == null || !resultsNode.isArray()) {
                JsonNode outputNode = root.get("output");
                if (outputNode != null) {
                    resultsNode = outputNode.get("results");
                }
            }
            if (resultsNode == null || !resultsNode.isArray()) {
                log.warn("Rerank 接口响应缺少 results 字段，已优雅降级：model={}", config.getModelName());
                return new AiRerankResult(List.of(), 0, 0, true);
            }

            List<AiRerankItem> items = new ArrayList<>(resultsNode.size());
            for (JsonNode item : resultsNode) {
                int index = item.path("index").asInt(-1);
                if (index < 0 || index >= documents.size()) {
                    continue;
                }
                double score = item.has("relevance_score")
                        ? item.get("relevance_score").asDouble(0.0)
                        : item.path("score").asDouble(0.0);
                items.add(new AiRerankItem(index, score));
            }
            items.sort(Comparator.comparingDouble(AiRerankItem::score).reversed());

            int promptTokens = 0;
            int totalTokens = 0;
            JsonNode usageNode = root.path("meta").path("tokens");
            if (!usageNode.isObject()) {
                usageNode = root.path("usage");
            }
            if (usageNode.isObject()) {
                promptTokens = usageNode.path("input_tokens").asInt(usageNode.path("prompt_tokens").asInt(0));
                totalTokens = usageNode.path("total_tokens").asInt(promptTokens);
            }
            return new AiRerankResult(items, promptTokens, totalTokens, false);
        } catch (Exception ex) {
            log.warn("调用 Rerank 重排接口失败，已优雅降级保留原 RRF 排序：model={}, err={}",
                    config.getModelName(), ex.getMessage());
            return new AiRerankResult(List.of(), 0, 0, true);
        }
    }

    /**
     * 拉取上游 OpenAI 兼容接口（或 Ollama 本地服务）的可用模型列表。
     * <p>
     * 优先请求标准 {@code GET {baseUrl}/models}（自动补齐 {@code /v1} 前缀）；若返回 404 或属于 Ollama
     * 供应商，则自动回退尝试 Ollama {@code /api/tags} 端点，并对返回模型自动推断用途与推理能力。
     *
     * @param baseUrl         上游接口根地址
     * @param decryptedApiKey 明文 API Key（本地模型可为空）
     * @param provider        供应商标识（用于辅助判断是否回退 Ollama 端点）
     * @return 拉取结果（包含命中端点、耗时及去重排序后的模型列表）
     * @throws BizException 当上游接口返回错误、超时或响应格式不合法时抛出
     */
    public AiRemoteModelsFetchVO fetchRemoteModels(String baseUrl, String decryptedApiKey, String provider) {
        long startMs = System.currentTimeMillis();
        String endpoint = buildApiEndpoint(baseUrl, "/models");
        RawHttpResult raw = getRaw(endpoint, decryptedApiKey, FETCH_MODELS_TIMEOUT);

        // 兼容未开启 /v1/models 的 Ollama 实例，自动回退尝试 /api/tags
        if (raw.statusCode() == 404 && isOllamaCandidate(baseUrl, provider)) {
            String fallbackEndpoint = stripVersionSuffix(normalizeBaseUrl(baseUrl)) + "/api/tags";
            RawHttpResult fallbackRaw = getRaw(fallbackEndpoint, decryptedApiKey, FETCH_MODELS_TIMEOUT);
            if (fallbackRaw.statusCode() >= 200 && fallbackRaw.statusCode() < 300) {
                endpoint = fallbackEndpoint;
                raw = fallbackRaw;
            }
        }

        int status = raw.statusCode();
        if (status < 200 || status >= 300) {
            String detail = extractUpstreamErrorMessage(raw.body());
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_TEST_FAILED,
                    "拉取模型列表失败（HTTP " + status + "）：" + detail));
        }

        List<AiRemoteModelItemVO> models = parseRemoteModelsResponse(raw.body());
        long latencyMs = System.currentTimeMillis() - startMs;
        log.info("拉取上游模型列表成功：endpoint={}, count={}, latencyMs={}", endpoint, models.size(), latencyMs);
        return AiRemoteModelsFetchVO.builder()
                .endpoint(endpoint)
                .latencyMs(latencyMs)
                .models(models)
                .build();
    }

    /**
     * 解析上游 {@code /models} 或 Ollama {@code /api/tags} JSON 响应为去重排序后的模型列表。
     *
     * @param responseText 上游响应体 JSON 字符串
     * @return 可用模型元数据列表
     * @throws BizException 当 JSON 非法或无法识别模型数组结构时抛出
     */
    public List<AiRemoteModelItemVO> parseRemoteModelsResponse(String responseText) {
        try {
            JsonNode root = JSON_MAPPER.readTree(StrUtil.nullToEmpty(responseText));
            JsonNode arrayNode = null;
            if (root.isArray()) {
                arrayNode = root;
            } else if (root.has("data") && root.get("data").isArray()) {
                arrayNode = root.get("data");
            } else if (root.has("models") && root.get("models").isArray()) {
                arrayNode = root.get("models");
            }
            if (arrayNode == null) {
                throw new IllegalStateException("响应缺少 data 或 models 模型数组");
            }

            Map<String, AiRemoteModelItemVO> deduplicated = new LinkedHashMap<>();
            for (JsonNode item : arrayNode) {
                String modelId = extractModelId(item);
                if (StrUtil.isBlank(modelId) || deduplicated.containsKey(modelId)) {
                    continue;
                }
                String ownedBy = "";
                if (item.isObject()) {
                    ownedBy = StrUtil.trimToEmpty(item.path("owned_by").asString(""));
                    if (ownedBy.isEmpty()) {
                        ownedBy = StrUtil.trimToEmpty(item.path("details").path("family").asString(""));
                    }
                }
                String suggestedType = inferModelType(modelId);
                boolean suggestedReasoning = AiConstants.MODEL_TYPE_CHAT.equals(suggestedType)
                        && inferSupportsReasoning(modelId);
                deduplicated.put(modelId, AiRemoteModelItemVO.builder()
                        .id(modelId)
                        .ownedBy(ownedBy)
                        .suggestedType(suggestedType)
                        .suggestedReasoning(suggestedReasoning)
                        .build());
            }

            List<AiRemoteModelItemVO> result = new ArrayList<>(deduplicated.values());
            result.sort(Comparator.comparing(AiRemoteModelItemVO::getId, String.CASE_INSENSITIVE_ORDER));
            return result;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("解析上游模型列表响应失败：err={}", ex.getMessage());
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_TEST_FAILED, "解析上游模型列表失败：" + ex.getMessage()));
        }
    }

    /**
     * 基于模型标识名称智能推断模型用途（CHAT / EMBEDDING / RERANK）。
     *
     * @param modelId 模型标识名称
     * @return 推断出的用途枚举名
     */
    public String inferModelType(String modelId) {
        String lower = StrUtil.nullToEmpty(modelId).toLowerCase();
        if (lower.contains("rerank") || lower.contains("bge-reranker") || lower.contains("cohere-rerank")) {
            return AiConstants.MODEL_TYPE_RERANK;
        }
        if (lower.contains("embedding")
                || lower.contains("embed")
                || lower.contains("bge-m3")
                || lower.contains("bge-large")
                || lower.contains("bge-base")
                || lower.contains("bge-small")
                || lower.contains("m3e-")
                || lower.contains("gte-large")
                || lower.contains("gte-base")) {
            return AiConstants.MODEL_TYPE_EMBEDDING;
        }
        return AiConstants.MODEL_TYPE_CHAT;
    }

    /**
     * 基于模型标识名称智能推断是否属于支持思考过程输出的推理模型。
     *
     * @param modelId 模型标识名称
     * @return 属于常见推理模型系列时返回 {@code true}
     */
    public boolean inferSupportsReasoning(String modelId) {
        String lower = StrUtil.nullToEmpty(modelId).toLowerCase();
        return lower.contains("deepseek-r1")
                || lower.contains("reasoner")
                || lower.contains("thinking")
                || lower.contains("qwq")
                || lower.contains("qvq")
                || lower.contains("glm-z1")
                || lower.equals("o1")
                || lower.startsWith("o1-")
                || lower.contains("/o1")
                || lower.equals("o3")
                || lower.startsWith("o3-")
                || lower.contains("/o3")
                || lower.startsWith("o4-")
                || lower.contains("/o4-");
    }

    /**
     * 规范化 OpenAI 兼容根地址（去除末尾斜杠）。
     *
     * @param baseUrl 原始接口根地址
     * @return 规范化后的根地址
     */
    public String normalizeBaseUrl(String baseUrl) {
        String trimmed = StrUtil.trimToEmpty(baseUrl);
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        if (StrUtil.isBlank(trimmed)) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_PARAM_INVALID, "模型接口地址不能为空"));
        }
        return trimmed;
    }

    /**
     * 拼接具体 OpenAI 兼容端点路径（如 {@code /embeddings}、{@code /rerank}），避免重复追加 {@code /v1}。
     *
     * @param baseUrl 原始接口根地址
     * @param suffix  端点相对路径（以 {@code /} 开头）
     * @return 完整请求 URL
     */
    public String buildApiEndpoint(String baseUrl, String suffix) {
        String base = normalizeBaseUrl(baseUrl);
        if (!VERSION_SUFFIX_PATTERN.matcher(base).matches()) {
            base = base + "/v1";
        }
        return base + suffix;
    }

    /**
     * 执行带 RPM 节流、HTTP 429 指数退避重试及 {@code dimensions} 不兼容自动降级的 Embedding HTTP 调用。
     *
     * @param endpoint       完整 Embedding 接口 URL
     * @param apiKey         明文 API Key
     * @param body           请求体 Map（降级重试时可能移除 {@code dimensions}）
     * @param modelName      模型名称（用于日志）
     * @param pacerKey       限流器隔离键
     * @param effectiveRpm   当前生效的 RPM 上限
     * @param sentDimensions 初始请求是否携带 {@code dimensions}
     * @return 成功响应正文
     */
    private String sendEmbeddingWithRateLimitAndRetry(
            String endpoint,
            String apiKey,
            Map<String, Object> body,
            String modelName,
            String pacerKey,
            int effectiveRpm,
            boolean sentDimensions
    ) {
        boolean hasDimensions = sentDimensions;
        int rateLimitRetryCount = 0;

        while (true) {
            try {
                embeddingPacer.acquire(pacerKey, effectiveRpm);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new BizException(ErrorCodeConstants.withMsg(
                        ErrorCodeConstants.AI_MODEL_TEST_FAILED, "向量请求等待节流许可时被中断"));
            }

            RawHttpResult raw = postJsonRaw(endpoint, apiKey, body, REQUEST_TIMEOUT);
            int status = raw.statusCode();
            if (status >= 200 && status < 300) {
                return raw.body();
            }

            // 部分 OpenAI 兼容向量模型（如 BAAI/bge-m3、Ollama、text-embedding-ada-002）不支持 dimensions 入参，自动去除后重试
            if (hasDimensions && (status == 400 || status == 422)) {
                log.warn("Embedding 接口拒绝 dimensions 参数（HTTP {}），自动去除 dimensions 后重试：model={}",
                        status, modelName);
                body.remove("dimensions");
                hasDimensions = false;
                continue;
            }

            // 命中上游 RPM/TPM 限流（HTTP 429）时优先遵循 Retry-After，否则按指数退避冷却并重试
            if (status == 429 && rateLimitRetryCount < max429Retries) {
                rateLimitRetryCount++;
                long waitMs = computeRateLimitBackoffMs(raw.retryAfterHeader(), rateLimitRetryCount);
                embeddingPacer.penalize(pacerKey, waitMs);
                log.warn("Embedding 接口触发限流（HTTP 429），将在 {} ms 后执行第 {}/{} 次退避重试：model={}",
                        waitMs, rateLimitRetryCount, max429Retries, modelName);
                try {
                    Thread.sleep(waitMs);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new BizException(ErrorCodeConstants.withMsg(
                            ErrorCodeConstants.AI_MODEL_TEST_FAILED, "向量请求在限流退避等待期间被中断"));
                }
                continue;
            }

            String errSnippet = StrUtil.maxLength(StrUtil.nullToEmpty(raw.body()), 300);
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_TEST_FAILED,
                    "上游模型接口返回 HTTP " + status + "：" + errSnippet));
        }
    }

    /**
     * 解析当前生效的 Embedding RPM 限流配置。
     *
     * @return RPM 上限值
     */
    private int resolveEffectiveEmbeddingRpm() {
        if (settingsService == null) {
            return AiConstants.DEFAULT_EMBEDDING_RPM;
        }
        try {
            Integer configured = settingsService.getSettings().getEmbeddingRpm();
            return configured == null || configured <= 0 ? AiConstants.DEFAULT_EMBEDDING_RPM : configured;
        } catch (Exception ex) {
            log.debug("读取 Embedding RPM 配置失败，回退默认值：{}", ex.getMessage());
            return AiConstants.DEFAULT_EMBEDDING_RPM;
        }
    }

    /**
     * 构造 Embedding 节流器隔离键（优先使用配置 ID，其次使用接口地址与模型名组合）。
     *
     * @param config 模型配置实体
     * @return 限流隔离键
     */
    private String resolveEmbeddingPacerKey(AiModelConfig config) {
        if (config.getId() != null) {
            return "emb-" + config.getId();
        }
        return StrUtil.nullToEmpty(config.getBaseUrl()) + "|" + StrUtil.nullToEmpty(config.getModelName());
    }

    /**
     * 计算 HTTP 429 退避等待时长（优先读取上游 {@code Retry-After} 秒数，否则使用指数退避）。
     *
     * @param retryAfterHeader 上游响应的 Retry-After 头
     * @param attempt          当前重试次数（从 1 开始）
     * @return 建议等待毫秒数
     */
    private long computeRateLimitBackoffMs(String retryAfterHeader, int attempt) {
        if (StrUtil.isNotBlank(retryAfterHeader)) {
            try {
                long seconds = Long.parseLong(retryAfterHeader.trim());
                if (seconds > 0L) {
                    return Math.min(Math.max(seconds * 1000L, base429BackoffMs), MAX_429_BACKOFF_MS);
                }
            } catch (NumberFormatException ignored) {
                // 非纯秒数格式时回退指数退避
            }
        }
        long multiplier = 1L << Math.min(attempt - 1, 4);
        return Math.min(base429BackoffMs * multiplier, MAX_429_BACKOFF_MS);
    }

    /**
     * 发送 HTTP GET 请求并返回原始状态码与响应正文。
     *
     * @param url     完整请求地址
     * @param apiKey  明文 API Key（为空时不附带 Authorization 头）
     * @param timeout 请求超时时长
     * @return 原始 HTTP 响应包装结果
     * @throws BizException 发生网络异常或线程中断时抛出
     */
    private RawHttpResult getRaw(String url, String apiKey, Duration timeout) {
        try {
            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(timeout)
                    .header("Accept", "application/json")
                    .GET();
            if (StrUtil.isNotBlank(apiKey)) {
                requestBuilder.header("Authorization", "Bearer " + apiKey.trim());
            }
            HttpResponse<String> response = httpClient.send(
                    requestBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            Optional<String> retryAfter = response.headers().firstValue("Retry-After");
            return new RawHttpResult(response.statusCode(), response.body(), retryAfter.orElse(null));
        } catch (BizException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_TEST_FAILED, "拉取模型列表时请求被中断"));
        } catch (Exception ex) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_TEST_FAILED, "请求上游模型列表失败：" + ex.getMessage()));
        }
    }

    /**
     * 从上游模型条目 JSON 节点中提取模型 ID。
     *
     * @param item 单个模型 JSON 节点
     * @return 模型 ID 字符串
     */
    private String extractModelId(JsonNode item) {
        if (item == null || item.isNull()) {
            return "";
        }
        if (item.isTextual()) {
            return StrUtil.trimToEmpty(item.asString(""));
        }
        if (!item.isObject()) {
            return "";
        }
        String id = StrUtil.trimToEmpty(item.path("id").asString(""));
        if (!id.isEmpty()) {
            return id;
        }
        String model = StrUtil.trimToEmpty(item.path("model").asString(""));
        if (!model.isEmpty()) {
            return model;
        }
        return StrUtil.trimToEmpty(item.path("name").asString(""));
    }

    /**
     * 提取上游非 2xx 响应体中的可读错误详情。
     *
     * @param rawBody 上游原始响应体
     * @return 截断后的可读错误说明
     */
    private String extractUpstreamErrorMessage(String rawBody) {
        String text = StrUtil.trimToEmpty(rawBody);
        if (text.isEmpty()) {
            return "上游未返回错误详情";
        }
        try {
            JsonNode root = JSON_MAPPER.readTree(text);
            String msg = root.path("error").path("message").asString("");
            if (StrUtil.isBlank(msg)) {
                msg = root.path("message").asString("");
            }
            if (StrUtil.isNotBlank(msg)) {
                return StrUtil.maxLength(msg.trim(), 240);
            }
        } catch (Exception ignored) {
            // 非 JSON 响应直接截取原文
        }
        return StrUtil.maxLength(text, 240);
    }

    /**
     * 判断当前目标是否可能是 Ollama 服务（用于 /v1/models 404 时自动尝试 /api/tags）。
     *
     * @param baseUrl  接口根地址
     * @param provider 供应商标识
     * @return 可能是 Ollama 时返回 {@code true}
     */
    private boolean isOllamaCandidate(String baseUrl, String provider) {
        String p = StrUtil.nullToEmpty(provider).toLowerCase();
        String u = StrUtil.nullToEmpty(baseUrl).toLowerCase();
        return p.contains("ollama") || u.contains(":11434");
    }

    /**
     * 去除接口地址末尾的版本后缀（如 {@code /v1}），用于拼接非版本化管理端点。
     *
     * @param normalizedBaseUrl 已去除末尾斜杠的基础地址
     * @return 去除 {@code /vN} 后的根地址
     */
    private String stripVersionSuffix(String normalizedBaseUrl) {
        if (VERSION_SUFFIX_PATTERN.matcher(normalizedBaseUrl).matches()) {
            int idx = normalizedBaseUrl.lastIndexOf('/');
            if (idx > 0) {
                return normalizedBaseUrl.substring(0, idx);
            }
        }
        return normalizedBaseUrl;
    }

    /**
     * 发送 JSON POST 请求并返回响应正文。
     *
     * @param url     完整请求地址
     * @param apiKey  明文 API Key（为空时不附带 Authorization 头）
     * @param body    请求体对象
     * @param timeout 请求超时时长
     * @return 响应正文字符串
     * @throws BizException 当 HTTP 状态非 2xx 或发生网络异常时抛出
     */
    private String postJson(String url, String apiKey, Map<String, Object> body, Duration timeout) {
        RawHttpResult raw = postJsonRaw(url, apiKey, body, timeout);
        int status = raw.statusCode();
        if (status < 200 || status >= 300) {
            String errSnippet = StrUtil.maxLength(StrUtil.nullToEmpty(raw.body()), 300);
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_TEST_FAILED,
                    "上游模型接口返回 HTTP " + status + "：" + errSnippet));
        }
        return raw.body();
    }

    /**
     * 发送 JSON POST 请求并返回原始状态码、{@code Retry-After} 头及正文文本。
     *
     * @param url     完整请求地址
     * @param apiKey  明文 API Key（为空时不附带 Authorization 头）
     * @param body    请求体对象
     * @param timeout 请求超时时长
     * @return 原始 HTTP 响应包装结果
     * @throws BizException 发生网络异常或线程中断时抛出
     */
    private RawHttpResult postJsonRaw(String url, String apiKey, Map<String, Object> body, Duration timeout) {
        try {
            String jsonBody = JSON_MAPPER.writeValueAsString(body);
            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
            if (StrUtil.isNotBlank(apiKey)) {
                requestBuilder.header("Authorization", "Bearer " + apiKey.trim());
            }
            HttpResponse<String> response = httpClient.send(
                    requestBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            Optional<String> retryAfter = response.headers().firstValue("Retry-After");
            return new RawHttpResult(response.statusCode(), response.body(), retryAfter.orElse(null));
        } catch (BizException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_TEST_FAILED, "调用模型接口被中断"));
        } catch (Exception ex) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_TEST_FAILED, "调用模型接口失败：" + ex.getMessage()));
        }
    }

    /**
     * 原始 HTTP 响应轻量包装记录，用于保留状态码与限流重试响应头。
     *
     * @param statusCode       HTTP 状态码
     * @param body             响应体文本
     * @param retryAfterHeader 可选的 {@code Retry-After} 响应头
     */
    private record RawHttpResult(int statusCode, String body, String retryAfterHeader) {
    }

    /**
     * 判断当前模型配置是否属于 DeepSeek 系列，以决定是否启用 {@link DeepSeekFormatter}。
     *
     * @param config 模型配置实体
     * @return 属于 DeepSeek 时返回 {@code true}
     */
    private boolean isDeepSeek(AiModelConfig config) {
        String provider = StrUtil.nullToEmpty(config.getProvider()).toLowerCase();
        String modelName = StrUtil.nullToEmpty(config.getModelName()).toLowerCase();
        return provider.contains("deepseek") || modelName.startsWith("deepseek");
    }

    /**
     * 判断当前模型配置是否属于智谱 GLM 系列，以决定是否启用 {@link GLMFormatter}。
     *
     * @param config 模型配置实体
     * @return 属于 GLM 时返回 {@code true}
     */
    private boolean isGlm(AiModelConfig config) {
        String provider = StrUtil.nullToEmpty(config.getProvider()).toLowerCase();
        String modelName = StrUtil.nullToEmpty(config.getModelName()).toLowerCase();
        return provider.contains("zhipu") || provider.contains("glm") || modelName.startsWith("glm");
    }

    /**
     * 判断当前模型配置是否属于月之暗面 Kimi 系列，以决定是否启用 {@link KimiFormatter}。
     *
     * @param config 模型配置实体
     * @return 属于 Kimi 时返回 {@code true}
     */
    private boolean isKimi(AiModelConfig config) {
        String provider = StrUtil.nullToEmpty(config.getProvider()).toLowerCase();
        String modelName = StrUtil.nullToEmpty(config.getModelName()).toLowerCase();
        return provider.contains("kimi") || provider.contains("moonshot") || modelName.startsWith("kimi");
    }

    /**
     * 判断当前模型配置是否属于 MiniMax 系列，以决定是否启用 {@link MiniMaxFormatter}。
     *
     * @param config 模型配置实体
     * @return 属于 MiniMax 时返回 {@code true}
     */
    private boolean isMiniMax(AiModelConfig config) {
        String provider = StrUtil.nullToEmpty(config.getProvider()).toLowerCase();
        String modelName = StrUtil.nullToEmpty(config.getModelName()).toLowerCase();
        return provider.contains("minimax") || modelName.startsWith("minimax");
    }

    /**
     * 带下标的向量临时包装记录，用于保持批量返回顺序稳定。
     *
     * @param index  输入顺序下标
     * @param vector 向量数组
     */
    private record IndexedVector(int index, float[] vector) {
    }
}
