package com.zhige.module.ai.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.ai.constant.AiConstants;
import com.zhige.module.ai.dto.AiChannelDeleteRequest;
import com.zhige.module.ai.dto.AiChannelModelItemRequest;
import com.zhige.module.ai.dto.AiChannelSaveRequest;
import com.zhige.module.ai.dto.AiChannelToggleRequest;
import com.zhige.module.ai.dto.AiFetchRemoteModelsRequest;
import com.zhige.module.ai.dto.AiModelConfigSaveRequest;
import com.zhige.module.ai.entity.AiModelConfig;
import com.zhige.module.ai.enums.AiModelType;
import com.zhige.module.ai.enums.AiScene;
import com.zhige.module.ai.event.AiEmbeddingModelReadyEvent;
import com.zhige.module.ai.mapper.AiModelConfigMapper;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.ai.model.AiEmbeddingResult;
import com.zhige.module.ai.model.AiRerankResult;
import com.zhige.module.ai.vo.AiChannelVO;
import com.zhige.module.ai.vo.AiChatModelOptionVO;
import com.zhige.module.ai.vo.AiModelCatalogItemVO;
import com.zhige.module.ai.vo.AiModelConfigVO;
import com.zhige.module.ai.vo.AiModelTestResultVO;
import com.zhige.module.ai.vo.AiRemoteModelItemVO;
import com.zhige.module.ai.vo.AiRemoteModelsFetchVO;
import com.zhige.module.site.entity.SysConfig;
import com.zhige.module.site.mapper.SysConfigMapper;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.ChatUsage;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * AI 模型配置管理服务。
 * <p>
 * 负责多用途模型（CHAT / EMBEDDING / RERANK）的增删改查、默认主模型切换、
 * API Key 加密存储/脱敏输出以及管理后台一键连通性测试。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiModelConfigService {

    private static final int DEFAULT_MAX_TOKENS = 4096;
    private static final BigDecimal DEFAULT_TEMPERATURE = new BigDecimal("0.30");
    private static final String CHANNEL_META_PREFIX = "ai.channel.";
    private static final String MODEL_META_PREFIX = "ai.model.meta.";
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private final AiModelConfigMapper aiModelConfigMapper;
    private final SysConfigMapper sysConfigMapper;
    private final AiSecretCryptoService cryptoService;
    private final AiModelClientFactory clientFactory;
    private final AiModelCatalogService modelCatalogService;
    private final AiUsageService aiUsageService;
    private final AfterCommitExecutor afterCommitExecutor;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 查询全部模型配置列表（按类型、默认标识与创建时间排序），API Key 均脱敏返回。
     *
     * @return 脱敏后的模型配置视图对象列表
     */
    public List<AiModelConfigVO> listAllModels() {
        List<AiModelConfig> configs = aiModelConfigMapper.selectList(new LambdaQueryWrapperX<AiModelConfig>()
                .orderByAsc(AiModelConfig::getModelType)
                .orderByDesc(AiModelConfig::getIsDefault)
                .orderByDesc(AiModelConfig::getEnabled)
                .orderByAsc(AiModelConfig::getCreatedAt));
        if (CollUtil.isEmpty(configs)) {
            return List.of();
        }
        Map<Long, Integer> contextWindowMap = loadAllModelContextWindows();
        return configs.stream().map(cfg -> toVO(cfg, contextWindowMap.get(cfg.getId()))).toList();
    }

    /**
     * 查询门户端所有已启用的对话模型下拉选项。
     *
     * @return 可选对话模型列表（默认模型排在首位）
     */
    public List<AiChatModelOptionVO> listEnabledChatModelOptions() {
        List<AiModelConfig> configs = aiModelConfigMapper.selectList(new LambdaQueryWrapperX<AiModelConfig>()
                .eq(AiModelConfig::getModelType, AiConstants.MODEL_TYPE_CHAT)
                .eq(AiModelConfig::getEnabled, true)
                .orderByDesc(AiModelConfig::getIsDefault)
                .orderByAsc(AiModelConfig::getCreatedAt));
        if (CollUtil.isEmpty(configs)) {
            return List.of();
        }
        return configs.stream()
                .map(cfg -> AiChatModelOptionVO.builder()
                        .id(String.valueOf(cfg.getId()))
                        .name(cfg.getName())
                        .provider(cfg.getProvider())
                        .modelName(cfg.getModelName())
                        .supportsReasoning(Boolean.TRUE.equals(cfg.getSupportsReasoning()))
                        .isDefault(Boolean.TRUE.equals(cfg.getIsDefault()))
                        .build())
                .toList();
    }

    /**
     * 新增模型配置并加密持久化 API Key。
     *
     * @param request 模型配置创建请求
     * @return 创建后的脱敏模型配置视图对象
     */
    @Transactional(rollbackFor = Exception.class)
    public AiModelConfigVO createModel(AiModelConfigSaveRequest request) {
        AiModelType modelType = validateAndParseModelType(request.getModelType());
        String baseUrl = validateBaseUrl(request.getBaseUrl());
        String rawApiKey = StrUtil.trimToEmpty(request.getApiKey());
        boolean enabled = Boolean.TRUE.equals(request.getEnabled());

        long sameTypeCount = aiModelConfigMapper.selectCount(new LambdaQueryWrapperX<AiModelConfig>()
                .eq(AiModelConfig::getModelType, modelType.name()));
        boolean shouldBeDefault = Boolean.TRUE.equals(request.getIsDefault()) || (enabled && sameTypeCount == 0);
        if (shouldBeDefault) {
            clearDefaultFlag(modelType.name());
        }

        String modelName = request.getModelName().trim();
        String provider = request.getProvider().trim();
        AiModelCatalogItemVO catalogHit = modelType == AiModelType.CHAT
                ? lookupCatalogQuietly(modelName, provider)
                : null;
        Integer resolvedMaxTokens = resolveEffectiveMaxTokens(modelType, request.getMaxTokens(), catalogHit);
        Integer resolvedContextWindow = resolveEffectiveContextWindow(modelType, request.getContextWindow(), catalogHit);
        boolean supportsReasoning = modelType == AiModelType.CHAT
                && (Boolean.TRUE.equals(request.getSupportsReasoning())
                || (request.getSupportsReasoning() == null && catalogHit != null && Boolean.TRUE.equals(catalogHit.getSupportsReasoning())));

        AiModelConfig entity = AiModelConfig.builder()
                .name(request.getName().trim())
                .modelType(modelType.name())
                .provider(provider)
                .baseUrl(baseUrl)
                .apiKeyEncrypted(rawApiKey.isEmpty() ? "" : cryptoService.encrypt(rawApiKey))
                .apiKeyMasked(rawApiKey.isEmpty() ? "" : cryptoService.mask(rawApiKey))
                .modelName(modelName)
                .dimensions(modelType == AiModelType.EMBEDDING ? request.getEmbeddingDimensions() : null)
                .maxTokens(resolvedMaxTokens)
                .temperature(request.getTemperature() == null ? DEFAULT_TEMPERATURE : request.getTemperature())
                .supportsReasoning(supportsReasoning)
                .enabled(enabled)
                .isDefault(shouldBeDefault && enabled)
                .remark(StrUtil.trimToEmpty(request.getRemark()))
                .build();
        aiModelConfigMapper.insert(entity);
        saveModelContextWindow(entity.getId(), resolvedContextWindow);
        log.info("新增 AI 模型配置：id={}, type={}, name={}, model={}",
                entity.getId(), entity.getModelType(), entity.getName(), entity.getModelName());
        if (modelType == AiModelType.EMBEDDING && enabled) {
            publishEmbeddingReadyAfterCommit(entity.getId(), "新增并启用向量模型");
        }
        return toVO(entity, resolvedContextWindow);
    }

    /**
     * 更新指定模型配置；请求中 {@code apiKey} 为空时保留原有加密密钥。
     *
     * @param id      模型配置 ID
     * @param request 模型配置更新请求
     * @return 更新后的脱敏模型配置视图对象
     */
    @Transactional(rollbackFor = Exception.class)
    public AiModelConfigVO updateModel(Long id, AiModelConfigSaveRequest request) {
        AiModelConfig existing = requireById(id);
        AiModelType modelType = validateAndParseModelType(request.getModelType());
        String baseUrl = validateBaseUrl(request.getBaseUrl());
        boolean enabled = Boolean.TRUE.equals(request.getEnabled());

        String encryptedKey = existing.getApiKeyEncrypted();
        String maskedKey = existing.getApiKeyMasked();
        if (StrUtil.isNotBlank(request.getApiKey())) {
            String rawApiKey = request.getApiKey().trim();
            encryptedKey = cryptoService.encrypt(rawApiKey);
            maskedKey = cryptoService.mask(rawApiKey);
        }

        boolean nextDefault = existing.getIsDefault() != null && existing.getIsDefault();
        if (request.getIsDefault() != null) {
            nextDefault = request.getIsDefault();
        }
        if (!enabled) {
            nextDefault = false;
        }
        if (nextDefault) {
            clearDefaultFlag(modelType.name());
        }

        String modelName = request.getModelName().trim();
        String provider = request.getProvider().trim();
        AiModelCatalogItemVO catalogHit = modelType == AiModelType.CHAT
                ? lookupCatalogQuietly(modelName, provider)
                : null;
        Integer resolvedContextWindow = modelType == AiModelType.CHAT
                ? (request.getContextWindow() != null ? request.getContextWindow() : loadModelContextWindow(id))
                : null;

        AiModelConfig updated = AiModelConfig.builder()
                .id(existing.getId())
                .name(request.getName().trim())
                .modelType(modelType.name())
                .provider(provider)
                .baseUrl(baseUrl)
                .apiKeyEncrypted(StrUtil.nullToEmpty(encryptedKey))
                .apiKeyMasked(StrUtil.nullToEmpty(maskedKey))
                .modelName(modelName)
                .dimensions(modelType == AiModelType.EMBEDDING ? request.getEmbeddingDimensions() : null)
                .maxTokens(resolveEffectiveMaxTokens(modelType, request.getMaxTokens(), catalogHit))
                .temperature(request.getTemperature() == null ? DEFAULT_TEMPERATURE : request.getTemperature())
                .supportsReasoning(modelType == AiModelType.CHAT && Boolean.TRUE.equals(request.getSupportsReasoning()))
                .enabled(enabled)
                .isDefault(nextDefault)
                .remark(StrUtil.trimToEmpty(request.getRemark()))
                .build();
        aiModelConfigMapper.updateById(updated);
        saveModelContextWindow(id, resolvedContextWindow);
        log.info("更新 AI 模型配置：id={}, type={}, name={}, enabled={}",
                id, modelType.name(), updated.getName(), enabled);
        if (modelType == AiModelType.EMBEDDING && enabled) {
            publishEmbeddingReadyAfterCommit(id, "更新并启用向量模型");
        }
        return toVO(requireById(id), resolvedContextWindow);
    }

    /**
     * 将指定模型设为同类型默认主模型（要求该模型处于启用状态）。
     *
     * @param id 目标模型配置 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void setDefaultModel(Long id) {
        AiModelConfig target = requireById(id);
        if (!Boolean.TRUE.equals(target.getEnabled())) {
            throw new BizException(ErrorCodeConstants.AI_MODEL_DISABLED);
        }
        clearDefaultFlag(target.getModelType());
        AiModelConfig patch = new AiModelConfig();
        patch.setId(id);
        patch.setIsDefault(true);
        aiModelConfigMapper.updateById(patch);
        log.info("已切换默认 AI 模型：id={}, type={}, name={}", id, target.getModelType(), target.getName());
        if (AiConstants.MODEL_TYPE_EMBEDDING.equals(target.getModelType())) {
            publishEmbeddingReadyAfterCommit(id, "切换默认向量模型");
        }
    }

    /**
     * 删除指定模型配置。
     *
     * @param id 待删除模型配置 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteModel(Long id) {
        AiModelConfig existing = requireById(id);
        aiModelConfigMapper.deleteById(id);
        deleteModelContextWindow(id);
        log.info("已删除 AI 模型配置：id={}, type={}, name={}", id, existing.getModelType(), existing.getName());
    }

    /**
     * 执行指定模型的网络连通性与凭据可用性测试。
     * <p>
     * 对 Embedding 模型测试成功后，若配置未填写向量维度，将自动回填检测到的真实维度。
     *
     * @param id     模型配置 ID
     * @param userId 执行测试的管理员 ID
     * @return 连通性测试结果视图对象
     */
    public AiModelTestResultVO testModel(Long id, Long userId) {
        AiModelConfig config = requireById(id);
        String apiKey = decryptApiKey(config);
        long startMs = System.currentTimeMillis();
        try {
            AiModelType modelType = validateAndParseModelType(config.getModelType());
            return switch (modelType) {
                case CHAT -> testChatModel(config, apiKey, userId, startMs);
                case EMBEDDING -> testEmbeddingModel(config, apiKey, userId, startMs);
                case RERANK -> testRerankModel(config, apiKey, userId, startMs);
            };
        } catch (BizException ex) {
            long latency = System.currentTimeMillis() - startMs;
            log.warn("AI 模型连通性测试失败：id={}, model={}, err={}", id, config.getModelName(), ex.getMessage());
            return AiModelTestResultVO.builder()
                    .success(false)
                    .latencyMs(latency)
                    .message(ex.getErrorCode().getMsg())
                    .build();
        } catch (Exception ex) {
            long latency = System.currentTimeMillis() - startMs;
            log.warn("AI 模型连通性测试异常：id={}, model={}, err={}", id, config.getModelName(), ex.getMessage());
            return AiModelTestResultVO.builder()
                    .success(false)
                    .latencyMs(latency)
                    .message("测试失败：" + StrUtil.maxLength(StrUtil.blankToDefault(ex.getMessage(), "未知错误"), 240))
                    .build();
        }
    }

    /**
     * 查找指定用途的默认启用模型配置（内部调用）。
     *
     * @param type 模型用途枚举
     * @return 可用模型实体；不存在时返回 {@code null}
     */
    public AiModelConfig findDefaultEnabledModel(AiModelType type) {
        if (type == null) {
            return null;
        }
        AiModelConfig defaultCfg = aiModelConfigMapper.selectOne(new LambdaQueryWrapperX<AiModelConfig>()
                .eq(AiModelConfig::getModelType, type.name())
                .eq(AiModelConfig::getEnabled, true)
                .eq(AiModelConfig::getIsDefault, true)
                .last("LIMIT 1"));
        if (defaultCfg != null) {
            return defaultCfg;
        }
        return aiModelConfigMapper.selectOne(new LambdaQueryWrapperX<AiModelConfig>()
                .eq(AiModelConfig::getModelType, type.name())
                .eq(AiModelConfig::getEnabled, true)
                .orderByAsc(AiModelConfig::getCreatedAt)
                .last("LIMIT 1"));
    }

    /**
     * 解析对话请求使用的 Chat 模型配置；指定 ID 时校验启用状态，未指定时回退默认模型。
     *
     * @param modelConfigId 可选模型配置 ID
     * @return 可用的 Chat 模型实体
     * @throws BizException 未配置模型或所选模型已禁用时抛出
     */
    public AiModelConfig resolveChatModel(Long modelConfigId) {
        if (modelConfigId != null) {
            AiModelConfig selected = aiModelConfigMapper.selectById(modelConfigId);
            if (selected == null || !AiConstants.MODEL_TYPE_CHAT.equals(selected.getModelType())) {
                throw new BizException(ErrorCodeConstants.AI_MODEL_NOT_FOUND);
            }
            if (!Boolean.TRUE.equals(selected.getEnabled())) {
                throw new BizException(ErrorCodeConstants.AI_MODEL_DISABLED);
            }
            return selected;
        }
        AiModelConfig defaultChat = findDefaultEnabledModel(AiModelType.CHAT);
        if (defaultChat == null) {
            throw new BizException(ErrorCodeConstants.AI_CHAT_MODEL_NOT_CONFIGURED);
        }
        return defaultChat;
    }

    /**
     * 解密模型配置中存储的 API Key，仅限后端内部调用。
     *
     * @param config 模型配置实体
     * @return 明文 API Key（未配置时返回空字符串）
     */
    public String decryptApiKey(AiModelConfig config) {
        if (config == null || StrUtil.isBlank(config.getApiKeyEncrypted())) {
            return "";
        }
        return cryptoService.decrypt(config.getApiKeyEncrypted());
    }

    /**
     * 强制按 ID 加载模型配置，不存在时抛出业务异常。
     *
     * @param id 模型配置 ID
     * @return 模型配置实体
     */
    public AiModelConfig requireById(Long id) {
        if (id == null) {
            throw new BizException(ErrorCodeConstants.AI_MODEL_NOT_FOUND);
        }
        AiModelConfig entity = aiModelConfigMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCodeConstants.AI_MODEL_NOT_FOUND);
        }
        return entity;
    }

    /**
     * 测试对话模型连通性（发送极短 ping 指令）。
     *
     * @param config  模型配置
     * @param apiKey  解密密钥
     * @param userId  管理员 ID
     * @param startMs 起始毫秒时间戳
     * @return 测试结果
     */
    private AiModelTestResultVO testChatModel(AiModelConfig config, String apiKey, Long userId, long startMs) {
        OpenAIChatModel chatModel = clientFactory.createChatModel(config, apiKey, false);
        Msg pingMsg = Msg.builder()
                .role(MsgRole.USER)
                .textContent("ping，请仅回复 ok")
                .build();
        GenerateOptions options = GenerateOptions.builder()
                .maxTokens(32)
                .temperature(0.0)
                .stream(false)
                .build();
        List<ChatResponse> responses = chatModel.stream(List.of(pingMsg), List.of(), options)
                .collectList()
                .block(Duration.ofSeconds(30));

        StringBuilder reply = new StringBuilder();
        int promptTokens = 0;
        int completionTokens = 0;
        int totalTokens = 0;
        if (responses != null) {
            for (ChatResponse resp : responses) {
                if (resp == null) {
                    continue;
                }
                if (resp.getContent() != null) {
                    for (var block : resp.getContent()) {
                        if (block instanceof io.agentscope.core.message.TextBlock textBlock && textBlock.getText() != null) {
                            reply.append(textBlock.getText());
                        }
                    }
                }
                ChatUsage usage = resp.getUsage();
                if (usage != null) {
                    promptTokens = Math.max(promptTokens, usage.getInputTokens());
                    completionTokens = Math.max(completionTokens, usage.getOutputTokens());
                    totalTokens = Math.max(totalTokens, usage.getTotalTokens());
                }
            }
        }
        aiUsageService.recordUsage(userId, AiScene.TEST, config.getId(), config.getModelName(),
                promptTokens, completionTokens, totalTokens);
        long latency = System.currentTimeMillis() - startMs;
        String preview = StrUtil.maxLength(reply.toString().trim(), 120);
        return AiModelTestResultVO.builder()
                .success(true)
                .latencyMs(latency)
                .message("对话模型连通成功")
                .replyPreview(preview)
                .build();
    }

    /**
     * 测试向量嵌入模型连通性，并在配置未指定维度时自动回填检测到的实际维度。
     *
     * @param config  模型配置
     * @param apiKey  解密密钥
     * @param userId  管理员 ID
     * @param startMs 起始毫秒时间戳
     * @return 测试结果
     */
    private AiModelTestResultVO testEmbeddingModel(AiModelConfig config, String apiKey, Long userId, long startMs) {
        AiEmbeddingResult result = clientFactory.embed(config, apiKey, List.of("知阁 AI 知识库连通性测试"));
        aiUsageService.recordUsage(userId, AiScene.TEST, config.getId(), config.getModelName(),
                result.promptTokens(), 0, result.totalTokens());
        int actualDim = result.dimensions();
        if (actualDim > 0 && (config.getDimensions() == null || config.getDimensions() <= 0)) {
            AiModelConfig patch = new AiModelConfig();
            patch.setId(config.getId());
            patch.setDimensions(actualDim);
            aiModelConfigMapper.updateById(patch);
            log.info("已自动回填 Embedding 模型维度：id={}, model={}, dim={}",
                    config.getId(), config.getModelName(), actualDim);
        }
        long latency = System.currentTimeMillis() - startMs;
        if (Boolean.TRUE.equals(config.getEnabled())) {
            eventPublisher.publishEvent(new AiEmbeddingModelReadyEvent(config.getId(), "向量模型连通性测试通过"));
        }
        return AiModelTestResultVO.builder()
                .success(true)
                .latencyMs(latency)
                .message("向量模型连通成功，实际返回维度：" + actualDim)
                .dimensions(actualDim)
                .build();
    }

    /**
     * 测试语义重排模型连通性。
     *
     * @param config  模型配置
     * @param apiKey  解密密钥
     * @param userId  管理员 ID
     * @param startMs 起始毫秒时间戳
     * @return 测试结果
     */
    private AiModelTestResultVO testRerankModel(AiModelConfig config, String apiKey, Long userId, long startMs) {
        AiRerankResult result = clientFactory.rerank(
                config,
                apiKey,
                "Spring Boot",
                List.of("Spring Boot 4 模块化 Starter 升级指南", "红烧肉做法"),
                2
        );
        aiUsageService.recordUsage(userId, AiScene.TEST, config.getId(), config.getModelName(),
                result.promptTokens(), 0, result.totalTokens());
        long latency = System.currentTimeMillis() - startMs;
        if (result.degraded() || result.items().isEmpty()) {
            return AiModelTestResultVO.builder()
                    .success(false)
                    .latencyMs(latency)
                    .message("重排接口调用失败或返回格式不兼容，请检查接口地址与模型名称")
                    .build();
        }
        return AiModelTestResultVO.builder()
                .success(true)
                .latencyMs(latency)
                .message("重排模型连通成功，命中结果数：" + result.items().size())
                .build();
    }

    /**
     * 在事务提交后发布向量模型就绪事件，触发后台异步补齐未写入向量库的已发布文档。
     *
     * @param modelId 向量模型配置 ID
     * @param reason  触发原因描述
     */
    private void publishEmbeddingReadyAfterCommit(Long modelId, String reason) {
        afterCommitExecutor.execute(() -> eventPublisher.publishEvent(new AiEmbeddingModelReadyEvent(modelId, reason)));
    }

    /**
     * 取消同一模型类型下所有配置的默认标识。
     *
     * @param modelType 模型用途类型名称
     */
    private void clearDefaultFlag(String modelType) {
        List<AiModelConfig> defaults = aiModelConfigMapper.selectList(new LambdaQueryWrapperX<AiModelConfig>()
                .eq(AiModelConfig::getModelType, modelType)
                .eq(AiModelConfig::getIsDefault, true));
        if (CollUtil.isEmpty(defaults)) {
            return;
        }
        for (AiModelConfig item : defaults) {
            AiModelConfig patch = new AiModelConfig();
            patch.setId(item.getId());
            patch.setIsDefault(false);
            aiModelConfigMapper.updateById(patch);
        }
    }

    /**
     * 校验并解析模型用途枚举。
     *
     * @param raw 原始类型字符串
     * @return 合法模型用途枚举
     */
    private AiModelType validateAndParseModelType(String raw) {
        AiModelType type = AiModelType.parse(raw);
        if (type == null) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_PARAM_INVALID, "模型用途仅支持 CHAT / EMBEDDING / RERANK"));
        }
        return type;
    }

    /**
     * 校验并规范化模型服务根地址，仅允许 http/https 协议。
     *
     * @param rawBaseUrl 原始根地址
     * @return 去除末尾斜杠后的合法地址
     */
    private String validateBaseUrl(String rawBaseUrl) {
        String normalized = clientFactory.normalizeBaseUrl(rawBaseUrl);
        try {
            URI uri = URI.create(normalized);
            String scheme = uri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                throw new BizException(ErrorCodeConstants.withMsg(
                        ErrorCodeConstants.AI_MODEL_PARAM_INVALID, "接口地址仅支持 http:// 或 https://"));
            }
            if (StrUtil.isBlank(uri.getHost())) {
                throw new BizException(ErrorCodeConstants.withMsg(
                        ErrorCodeConstants.AI_MODEL_PARAM_INVALID, "接口地址缺少有效主机名"));
            }
            return normalized;
        } catch (IllegalArgumentException ex) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_PARAM_INVALID, "接口地址格式不合法"));
        }
    }

    /**
     * 拉取指定接口地址与凭据对应的上游可用模型列表。
     * <p>
     * 当请求未携带明文 {@code apiKey} 但提供了 {@code sourceModelId} 时，自动解密并复用该既有模型配置的密钥。
     *
     * @param request 上游模型拉取请求
     * @return 上游模型拉取结果（包含命中端点、延迟与推断后的模型列表）
     */
    public AiRemoteModelsFetchVO fetchRemoteModels(AiFetchRemoteModelsRequest request) {
        String baseUrl = validateBaseUrl(request.getBaseUrl());
        String effectiveApiKey = StrUtil.trimToEmpty(request.getApiKey());
        if (effectiveApiKey.isEmpty() && request.getSourceModelId() != null) {
            AiModelConfig source = aiModelConfigMapper.selectById(request.getSourceModelId());
            if (source != null) {
                effectiveApiKey = decryptApiKey(source);
            }
        }
        String provider = StrUtil.blankToDefault(StrUtil.trim(request.getProvider()), "custom");
        AiRemoteModelsFetchVO fetched = clientFactory.fetchRemoteModels(baseUrl, effectiveApiKey, provider);
        enrichRemoteModelsWithCatalog(fetched.getModels(), provider);
        return fetched;
    }

    /**
     * 将全部 AI 模型配置按「供应商 + 接口根地址 + 密钥」聚合为 New-API 风格渠道列表返回。
     *
     * @return 聚合后的渠道视图对象列表（已启用渠道优先）
     */
    public List<AiChannelVO> listChannels() {
        List<AiModelConfig> configs = aiModelConfigMapper.selectList(new LambdaQueryWrapperX<AiModelConfig>()
                .orderByAsc(AiModelConfig::getCreatedAt)
                .orderByAsc(AiModelConfig::getId));
        if (CollUtil.isEmpty(configs)) {
            return List.of();
        }

        Map<String, ChannelMeta> metaMap = loadAllChannelMeta();
        Map<Long, Integer> contextWindowMap = loadAllModelContextWindows();
        Map<String, List<AiModelConfig>> grouped = new LinkedHashMap<>();
        for (AiModelConfig cfg : configs) {
            String key = buildChannelKey(cfg.getProvider(), safeNormalizeBaseUrl(cfg.getBaseUrl()), cfg.getApiKeyEncrypted());
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(cfg);
        }

        List<AiChannelVO> channels = new ArrayList<>(grouped.size());
        for (Map.Entry<String, List<AiModelConfig>> entry : grouped.entrySet()) {
            channels.add(buildChannelVO(entry.getKey(), entry.getValue(), metaMap.get(entry.getKey()), contextWindowMap));
        }

        channels.sort(Comparator
                .comparing(AiChannelVO::isEnabled).reversed()
                .thenComparing(AiChannelVO::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())));
        return channels;
    }

    /**
     * 原子新增或更新 AI 渠道及其挂载的全部模型配置。
     * <p>
     * 编辑渠道时保留既有模型主键以维持历史会话与用量记录关联；新增与移除的模型在同一事务中同步落库，
     * 并在事务提交后按需触发向量模型就绪事件。
     *
     * @param request 渠道原子保存请求
     * @return 保存后的最新渠道聚合视图对象
     */
    @Transactional(rollbackFor = Exception.class)
    public AiChannelVO saveChannel(AiChannelSaveRequest request) {
        String channelName = request.getName().trim();
        String provider = request.getProvider().trim();
        String baseUrl = validateBaseUrl(request.getBaseUrl());
        boolean channelEnabled = Boolean.TRUE.equals(request.getEnabled());
        String channelRemark = StrUtil.trimToEmpty(request.getRemark());

        List<AiChannelModelItemRequest> items = request.getModels();
        validateChannelModelItems(items);

        // 解析渠道最终密钥（支持编辑留空继承、主动清空与新密钥覆盖）
        ResolvedChannelSecret secret = resolveChannelSecret(request);
        String newChannelKey = buildChannelKey(provider, baseUrl, secret.encrypted());

        // 加载编辑前的原模型记录映射
        Map<Long, AiModelConfig> existingMap = loadExistingModelMap(request.getOriginalModelIds(), items);
        Set<Long> retainedIds = new HashSet<>();
        Long readyEmbeddingModelId = null;
        Set<String> affectedTypes = new HashSet<>();

        for (AiChannelModelItemRequest item : items) {
            AiModelType modelType = validateAndParseModelType(item.getModelType());
            affectedTypes.add(modelType.name());
            boolean itemEnabled = channelEnabled && !Boolean.FALSE.equals(item.getEnabled());
            boolean itemDefault = itemEnabled && Boolean.TRUE.equals(item.getIsDefault());
            if (itemDefault) {
                clearDefaultFlag(modelType.name());
            }

            String modelName = item.getModelName().trim();
            String displayName = StrUtil.isNotBlank(item.getName())
                    ? StrUtil.maxLength(item.getName().trim(), 64)
                    : StrUtil.maxLength(modelName, 64);
            AiModelCatalogItemVO catalogHit = modelType == AiModelType.CHAT
                    ? lookupCatalogQuietly(modelName, provider)
                    : null;
            Integer resolvedMaxTokens = resolveEffectiveMaxTokens(modelType, item.getMaxTokens(), catalogHit);
            Integer resolvedContextWindow = resolveEffectiveContextWindow(modelType, item.getContextWindow(), catalogHit);
            boolean supportsReasoning = modelType == AiModelType.CHAT
                    && (Boolean.TRUE.equals(item.getSupportsReasoning())
                    || (item.getSupportsReasoning() == null && catalogHit != null && Boolean.TRUE.equals(catalogHit.getSupportsReasoning())));

            AiModelConfig existing = item.getId() == null ? null : existingMap.get(item.getId());
            if (existing != null) {
                retainedIds.add(existing.getId());
                AiModelConfig updated = AiModelConfig.builder()
                        .id(existing.getId())
                        .name(displayName)
                        .modelType(modelType.name())
                        .provider(provider)
                        .baseUrl(baseUrl)
                        .apiKeyEncrypted(secret.encrypted())
                        .apiKeyMasked(secret.masked())
                        .modelName(modelName)
                        .dimensions(modelType == AiModelType.EMBEDDING ? item.getEmbeddingDimensions() : null)
                        .maxTokens(resolvedMaxTokens)
                        .temperature(item.getTemperature() == null ? DEFAULT_TEMPERATURE : item.getTemperature())
                        .supportsReasoning(supportsReasoning)
                        .enabled(itemEnabled)
                        .isDefault(itemDefault)
                        .remark(StrUtil.trimToEmpty(item.getRemark()))
                        .build();
                aiModelConfigMapper.updateById(updated);
                saveModelContextWindow(existing.getId(), resolvedContextWindow);
                if (modelType == AiModelType.EMBEDDING && itemEnabled) {
                    readyEmbeddingModelId = existing.getId();
                }
            } else {
                AiModelConfig created = AiModelConfig.builder()
                        .name(displayName)
                        .modelType(modelType.name())
                        .provider(provider)
                        .baseUrl(baseUrl)
                        .apiKeyEncrypted(secret.encrypted())
                        .apiKeyMasked(secret.masked())
                        .modelName(modelName)
                        .dimensions(modelType == AiModelType.EMBEDDING ? item.getEmbeddingDimensions() : null)
                        .maxTokens(resolvedMaxTokens)
                        .temperature(item.getTemperature() == null ? DEFAULT_TEMPERATURE : item.getTemperature())
                        .supportsReasoning(supportsReasoning)
                        .enabled(itemEnabled)
                        .isDefault(itemDefault)
                        .remark(StrUtil.trimToEmpty(item.getRemark()))
                        .build();
                aiModelConfigMapper.insert(created);
                retainedIds.add(created.getId());
                saveModelContextWindow(created.getId(), resolvedContextWindow);
                if (modelType == AiModelType.EMBEDDING && itemEnabled) {
                    readyEmbeddingModelId = created.getId();
                }
            }
        }

        // 删除编辑过程中从该渠道移除的旧模型
        if (CollUtil.isNotEmpty(request.getOriginalModelIds())) {
            for (Long oldId : request.getOriginalModelIds()) {
                if (oldId != null && !retainedIds.contains(oldId)) {
                    aiModelConfigMapper.deleteById(oldId);
                    deleteModelContextWindow(oldId);
                }
            }
        }

        // 若某用途在全站尚无默认主模型，则自动将本次渠道内该用途的首个已启用模型设为默认
        for (String modelType : affectedTypes) {
            ensureDefaultModelIfMissing(modelType, retainedIds);
        }

        // 保存渠道元数据，并在渠道 Key 变化且旧渠道已无模型时清理旧元数据
        saveChannelMeta(newChannelKey, channelName, channelRemark);
        String oldChannelKey = StrUtil.trimToEmpty(request.getOriginalChannelKey());
        if (!oldChannelKey.isEmpty() && !oldChannelKey.equals(newChannelKey)) {
            cleanupChannelMetaIfUnused(oldChannelKey);
        }

        log.info("保存 AI 渠道配置成功：name={}, provider={}, baseUrl={}, modelCount={}, enabled={}",
                channelName, provider, baseUrl, retainedIds.size(), channelEnabled);
        if (readyEmbeddingModelId != null) {
            publishEmbeddingReadyAfterCommit(readyEmbeddingModelId, "渠道保存并启用向量模型");
        }

        List<AiModelConfig> savedModels = aiModelConfigMapper.selectList(new LambdaQueryWrapperX<AiModelConfig>()
                .in(AiModelConfig::getId, retainedIds));
        return buildChannelVO(newChannelKey, savedModels, new ChannelMeta(channelName, channelRemark), loadAllModelContextWindows());
    }

    /**
     * 批量切换指定渠道下全部模型的启用或禁用状态。
     *
     * @param request 渠道启停请求
     */
    @Transactional(rollbackFor = Exception.class)
    public void toggleChannel(AiChannelToggleRequest request) {
        boolean enabled = Boolean.TRUE.equals(request.getEnabled());
        List<AiModelConfig> targets = aiModelConfigMapper.selectList(new LambdaQueryWrapperX<AiModelConfig>()
                .in(AiModelConfig::getId, request.getModelIds()));
        if (CollUtil.isEmpty(targets)) {
            throw new BizException(ErrorCodeConstants.AI_MODEL_NOT_FOUND);
        }
        Long readyEmbeddingModelId = null;
        for (AiModelConfig item : targets) {
            AiModelConfig patch = new AiModelConfig();
            patch.setId(item.getId());
            patch.setEnabled(enabled);
            if (!enabled) {
                patch.setIsDefault(false);
            }
            aiModelConfigMapper.updateById(patch);
            if (enabled && AiConstants.MODEL_TYPE_EMBEDDING.equals(item.getModelType())) {
                readyEmbeddingModelId = item.getId();
            }
        }
        log.info("批量切换 AI 渠道状态：count={}, enabled={}", targets.size(), enabled);
        if (readyEmbeddingModelId != null) {
            publishEmbeddingReadyAfterCommit(readyEmbeddingModelId, "启用 AI 渠道向量模型");
        }
    }

    /**
     * 批量删除指定渠道及其挂载的全部模型配置，并清理渠道元数据。
     *
     * @param request 渠道删除请求
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteChannel(AiChannelDeleteRequest request) {
        List<AiModelConfig> targets = aiModelConfigMapper.selectList(new LambdaQueryWrapperX<AiModelConfig>()
                .in(AiModelConfig::getId, request.getModelIds()));
        if (CollUtil.isEmpty(targets)) {
            throw new BizException(ErrorCodeConstants.AI_MODEL_NOT_FOUND);
        }
        for (AiModelConfig item : targets) {
            aiModelConfigMapper.deleteById(item.getId());
            deleteModelContextWindow(item.getId());
        }
        String channelKey = StrUtil.trimToEmpty(request.getChannelKey());
        if (!channelKey.isEmpty()) {
            cleanupChannelMetaIfUnused(channelKey);
        }
        log.info("批量删除 AI 渠道模型配置：channelKey={}, deletedCount={}", channelKey, targets.size());
    }

    /**
     * 校验渠道内模型条目参数与同一用途下的模型名唯一性。
     *
     * @param items 待校验的模型条目列表
     */
    private void validateChannelModelItems(List<AiChannelModelItemRequest> items) {
        if (CollUtil.isEmpty(items)) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_MODEL_PARAM_INVALID, "请至少配置一个模型"));
        }
        Set<String> uniqueKeys = new HashSet<>();
        for (AiChannelModelItemRequest item : items) {
            AiModelType type = validateAndParseModelType(item.getModelType());
            String modelName = StrUtil.trimToEmpty(item.getModelName());
            if (modelName.isEmpty()) {
                throw new BizException(ErrorCodeConstants.withMsg(
                        ErrorCodeConstants.AI_MODEL_PARAM_INVALID, "模型标识名称不能为空"));
            }
            String dedupeKey = type.name() + "|" + modelName;
            if (!uniqueKeys.add(dedupeKey)) {
                throw new BizException(ErrorCodeConstants.withMsg(
                        ErrorCodeConstants.AI_MODEL_PARAM_INVALID,
                        "同一渠道内存在重复模型：" + modelName + "（" + type.name() + "）"));
            }
        }
    }

    /**
     * 解析渠道保存时最终应写入的加密与脱敏 API Key。
     *
     * @param request 渠道保存请求
     * @return 加密与脱敏密钥对
     */
    private ResolvedChannelSecret resolveChannelSecret(AiChannelSaveRequest request) {
        if (Boolean.TRUE.equals(request.getClearApiKey())) {
            return new ResolvedChannelSecret("", "");
        }
        String rawApiKey = StrUtil.trimToEmpty(request.getApiKey());
        if (!rawApiKey.isEmpty()) {
            return new ResolvedChannelSecret(cryptoService.encrypt(rawApiKey), cryptoService.mask(rawApiKey));
        }
        if (CollUtil.isNotEmpty(request.getOriginalModelIds())) {
            List<AiModelConfig> originals = aiModelConfigMapper.selectList(new LambdaQueryWrapperX<AiModelConfig>()
                    .in(AiModelConfig::getId, request.getOriginalModelIds()));
            for (AiModelConfig original : originals) {
                if (StrUtil.isNotBlank(original.getApiKeyEncrypted())) {
                    return new ResolvedChannelSecret(
                            StrUtil.nullToEmpty(original.getApiKeyEncrypted()),
                            StrUtil.nullToEmpty(original.getApiKeyMasked()));
                }
            }
        }
        return new ResolvedChannelSecret("", "");
    }

    /**
     * 批量加载编辑渠道涉及的已有模型记录映射。
     *
     * @param originalModelIds 编辑前原模型 ID 列表
     * @param items            本次提交的模型条目列表
     * @return ID 到实体对象的映射
     */
    private Map<Long, AiModelConfig> loadExistingModelMap(
            List<Long> originalModelIds,
            List<AiChannelModelItemRequest> items
    ) {
        Set<Long> queryIds = new HashSet<>();
        if (CollUtil.isNotEmpty(originalModelIds)) {
            queryIds.addAll(originalModelIds);
        }
        for (AiChannelModelItemRequest item : items) {
            if (item.getId() != null) {
                queryIds.add(item.getId());
            }
        }
        queryIds.removeIf(Objects::isNull);
        if (queryIds.isEmpty()) {
            return Map.of();
        }
        List<AiModelConfig> list = aiModelConfigMapper.selectList(new LambdaQueryWrapperX<AiModelConfig>()
                .in(AiModelConfig::getId, queryIds));
        Map<Long, AiModelConfig> map = new HashMap<>(list.size());
        for (AiModelConfig cfg : list) {
            map.put(cfg.getId(), cfg);
        }
        return map;
    }

    /**
     * 当指定模型用途全站尚无默认主模型时，自动将本次渠道内该用途首个已启用模型设为默认主模型。
     *
     * @param modelType    模型用途名称
     * @param candidateIds 本次渠道保存后的模型 ID 集合
     */
    private void ensureDefaultModelIfMissing(String modelType, Set<Long> candidateIds) {
        if (CollUtil.isEmpty(candidateIds)) {
            return;
        }
        long existingDefaultCount = aiModelConfigMapper.selectCount(new LambdaQueryWrapperX<AiModelConfig>()
                .eq(AiModelConfig::getModelType, modelType)
                .eq(AiModelConfig::getEnabled, true)
                .eq(AiModelConfig::getIsDefault, true));
        if (existingDefaultCount > 0) {
            return;
        }
        AiModelConfig firstEnabled = aiModelConfigMapper.selectOne(new LambdaQueryWrapperX<AiModelConfig>()
                .in(AiModelConfig::getId, candidateIds)
                .eq(AiModelConfig::getModelType, modelType)
                .eq(AiModelConfig::getEnabled, true)
                .orderByAsc(AiModelConfig::getCreatedAt)
                .orderByAsc(AiModelConfig::getId)
                .last("LIMIT 1"));
        if (firstEnabled != null) {
            AiModelConfig patch = new AiModelConfig();
            patch.setId(firstEnabled.getId());
            patch.setIsDefault(true);
            aiModelConfigMapper.updateById(patch);
        }
    }

    /**
     * 组装单个渠道的聚合视图对象。
     *
     * @param channelKey       渠道稳定标识键
     * @param group            该渠道下的全部模型实体
     * @param meta             可选渠道元数据（名称与备注）
     * @param contextWindowMap 模型 ID 到上下文窗口长度的映射
     * @return 渠道聚合视图对象
     */
    private AiChannelVO buildChannelVO(
            String channelKey,
            List<AiModelConfig> group,
            ChannelMeta meta,
            Map<Long, Integer> contextWindowMap
    ) {
        List<AiModelConfig> sorted = new ArrayList<>(group);
        sorted.sort(Comparator
                .comparingInt((AiModelConfig cfg) -> modelTypeOrder(cfg.getModelType()))
                .thenComparing(cfg -> !Boolean.TRUE.equals(cfg.getIsDefault()))
                .thenComparing(cfg -> !Boolean.TRUE.equals(cfg.getEnabled()))
                .thenComparing(cfg -> StrUtil.nullToEmpty(cfg.getModelName()), String.CASE_INSENSITIVE_ORDER));

        AiModelConfig first = sorted.getFirst();
        int enabledCount = 0;
        int chatCount = 0;
        int embeddingCount = 0;
        int rerankCount = 0;
        LocalDateTime earliestCreated = null;
        LocalDateTime latestUpdated = null;

        for (AiModelConfig cfg : sorted) {
            if (Boolean.TRUE.equals(cfg.getEnabled())) {
                enabledCount++;
            }
            if (AiConstants.MODEL_TYPE_CHAT.equals(cfg.getModelType())) {
                chatCount++;
            } else if (AiConstants.MODEL_TYPE_EMBEDDING.equals(cfg.getModelType())) {
                embeddingCount++;
            } else if (AiConstants.MODEL_TYPE_RERANK.equals(cfg.getModelType())) {
                rerankCount++;
            }
            if (cfg.getCreatedAt() != null && (earliestCreated == null || cfg.getCreatedAt().isBefore(earliestCreated))) {
                earliestCreated = cfg.getCreatedAt();
            }
            if (cfg.getUpdatedAt() != null && (latestUpdated == null || cfg.getUpdatedAt().isAfter(latestUpdated))) {
                latestUpdated = cfg.getUpdatedAt();
            }
        }

        String resolvedName = resolveChannelDisplayName(sorted, meta);
        String resolvedRemark = meta != null && StrUtil.isNotBlank(meta.remark())
                ? meta.remark()
                : sorted.stream().map(AiModelConfig::getRemark).filter(StrUtil::isNotBlank).findFirst().orElse("");

        return AiChannelVO.builder()
                .channelKey(channelKey)
                .name(resolvedName)
                .provider(StrUtil.blankToDefault(first.getProvider(), "custom"))
                .baseUrl(safeNormalizeBaseUrl(first.getBaseUrl()))
                .apiKeyMasked(StrUtil.nullToEmpty(first.getApiKeyMasked()))
                .hasApiKey(StrUtil.isNotBlank(first.getApiKeyEncrypted()))
                .enabled(enabledCount > 0)
                .remark(resolvedRemark)
                .modelCount(sorted.size())
                .enabledModelCount(enabledCount)
                .chatCount(chatCount)
                .embeddingCount(embeddingCount)
                .rerankCount(rerankCount)
                .models(sorted.stream().map(cfg -> toVO(cfg, contextWindowMap.get(cfg.getId()))).toList())
                .createdAt(earliestCreated)
                .updatedAt(latestUpdated)
                .build();
    }

    /**
     * 推断渠道展示名称：优先使用已保存渠道元数据，否则复用同组一致名称或接口主机名。
     *
     * @param group 渠道内模型实体列表
     * @param meta  可选渠道元数据
     * @return 渠道展示名称
     */
    private String resolveChannelDisplayName(List<AiModelConfig> group, ChannelMeta meta) {
        if (meta != null && StrUtil.isNotBlank(meta.name())) {
            return meta.name();
        }
        Set<String> distinctNames = new HashSet<>();
        for (AiModelConfig cfg : group) {
            if (StrUtil.isNotBlank(cfg.getName())) {
                distinctNames.add(cfg.getName().trim());
            }
        }
        if (distinctNames.size() == 1) {
            return distinctNames.iterator().next();
        }
        AiModelConfig first = group.getFirst();
        try {
            URI uri = URI.create(safeNormalizeBaseUrl(first.getBaseUrl()));
            if (StrUtil.isNotBlank(uri.getHost())) {
                return uri.getPort() > 0 ? uri.getHost() + ":" + uri.getPort() : uri.getHost();
            }
        } catch (Exception ignored) {
            // 地址解析失败时回退首个模型名
        }
        return StrUtil.blankToDefault(first.getName(), StrUtil.blankToDefault(first.getProvider(), "自定义渠道"));
    }

    /**
     * 计算渠道稳定标识键（16 位 SHA-256 十六进制字符串，绝不暴露密钥内容）。
     *
     * @param provider        供应商标识
     * @param normalizedUrl   规范化后的接口根地址
     * @param apiKeyEncrypted 加密后的密钥密文
     * @return 16 位渠道稳定键
     */
    private String buildChannelKey(String provider, String normalizedUrl, String apiKeyEncrypted) {
        String raw = StrUtil.nullToEmpty(provider).trim().toLowerCase()
                + "|" + StrUtil.nullToEmpty(normalizedUrl).trim()
                + "|" + StrUtil.nullToEmpty(apiKeyEncrypted);
        return DigestUtil.sha256Hex(raw).substring(0, 16);
    }

    /**
     * 安全规范化接口地址（去除末尾斜杠，异常时返回原始去空白文本）。
     *
     * @param baseUrl 原始接口地址
     * @return 规范化后的接口地址
     */
    private String safeNormalizeBaseUrl(String baseUrl) {
        String trimmed = StrUtil.trimToEmpty(baseUrl);
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    /**
     * 返回模型用途的展示排序权重（CHAT -> EMBEDDING -> RERANK）。
     *
     * @param modelType 模型用途字符串
     * @return 排序权重
     */
    private int modelTypeOrder(String modelType) {
        if (AiConstants.MODEL_TYPE_CHAT.equals(modelType)) {
            return 0;
        }
        if (AiConstants.MODEL_TYPE_EMBEDDING.equals(modelType)) {
            return 1;
        }
        if (AiConstants.MODEL_TYPE_RERANK.equals(modelType)) {
            return 2;
        }
        return 9;
    }

    /**
     * 批量加载 {@code sys_config} 中存储的 AI 渠道名称与备注元数据。
     *
     * @return 渠道稳定键到元数据的映射
     */
    private Map<String, ChannelMeta> loadAllChannelMeta() {
        if (sysConfigMapper == null) {
            return Map.of();
        }
        List<SysConfig> rows = sysConfigMapper.selectList(new LambdaQueryWrapperX<SysConfig>()
                .likeRight(SysConfig::getConfigKey, CHANNEL_META_PREFIX));
        if (CollUtil.isEmpty(rows)) {
            return Map.of();
        }
        Map<String, ChannelMeta> result = new HashMap<>(rows.size());
        for (SysConfig row : rows) {
            String key = StrUtil.removePrefix(row.getConfigKey(), CHANNEL_META_PREFIX);
            if (StrUtil.isBlank(key) || StrUtil.isBlank(row.getConfigValue())) {
                continue;
            }
            try {
                JsonNode node = JSON_MAPPER.readTree(row.getConfigValue());
                result.put(key, new ChannelMeta(
                        StrUtil.trimToEmpty(node.path("name").asString("")),
                        StrUtil.trimToEmpty(node.path("remark").asString(""))));
            } catch (Exception ex) {
                log.warn("解析 AI 渠道元数据失败：key={}, err={}", row.getConfigKey(), ex.getMessage());
            }
        }
        return result;
    }

    /**
     * 写入或更新 {@code sys_config} 中的渠道元数据。
     *
     * @param channelKey 渠道稳定键
     * @param name       渠道名称
     * @param remark     渠道备注
     */
    private void saveChannelMeta(String channelKey, String name, String remark) {
        if (sysConfigMapper == null || StrUtil.isBlank(channelKey)) {
            return;
        }
        String configKey = CHANNEL_META_PREFIX + channelKey;
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("name", StrUtil.maxLength(StrUtil.trimToEmpty(name), 64));
        payload.put("remark", StrUtil.maxLength(StrUtil.trimToEmpty(remark), 200));
        String jsonValue = JSON_MAPPER.writeValueAsString(payload);
        SysConfig existing = sysConfigMapper.selectById(configKey);
        if (existing == null) {
            SysConfig created = new SysConfig();
            created.setConfigKey(configKey);
            created.setConfigValue(jsonValue);
            created.setDescription("AI 渠道展示元数据");
            sysConfigMapper.insert(created);
        } else {
            existing.setConfigValue(jsonValue);
            sysConfigMapper.updateById(existing);
        }
    }

    /**
     * 若指定渠道稳定键下已不再存在任何模型记录，则清理对应的 {@code sys_config} 渠道元数据。
     *
     * @param channelKey 渠道稳定键
     */
    private void cleanupChannelMetaIfUnused(String channelKey) {
        if (sysConfigMapper == null || StrUtil.isBlank(channelKey)) {
            return;
        }
        List<AiModelConfig> all = aiModelConfigMapper.selectList(new LambdaQueryWrapperX<>());
        boolean stillUsed = all.stream().anyMatch(cfg ->
                channelKey.equals(buildChannelKey(
                        cfg.getProvider(), safeNormalizeBaseUrl(cfg.getBaseUrl()), cfg.getApiKeyEncrypted())));
        if (!stillUsed) {
            sysConfigMapper.deleteById(CHANNEL_META_PREFIX + channelKey);
        }
    }

    /**
     * 渠道密钥解析结果内部记录。
     *
     * @param encrypted 加密后密钥密文
     * @param masked    脱敏后展示密钥
     */
    private record ResolvedChannelSecret(String encrypted, String masked) {
    }

    /**
     * 渠道元数据内部记录。
     *
     * @param name   渠道展示名称
     * @param remark 渠道备注说明
     */
    private record ChannelMeta(String name, String remark) {
    }

    /**
     * 使用本地内存中的 models.dev 模型元数据库为上游拉取的模型列表补齐上下文窗口、最大输出与推理标识。
     *
     * @param models   上游拉取到的模型列表
     * @param provider 渠道供应商标识
     */
    private void enrichRemoteModelsWithCatalog(List<AiRemoteModelItemVO> models, String provider) {
        if (CollUtil.isEmpty(models) || modelCatalogService == null) {
            return;
        }
        for (AiRemoteModelItemVO item : models) {
            AiModelCatalogItemVO hit = lookupCatalogQuietly(item.getId(), provider);
            if (hit == null) {
                continue;
            }
            item.setCatalogMatched(true);
            item.setContextWindow(hit.getContextWindow());
            item.setMaxTokens(hit.getMaxTokens());
            item.setCatalogName(hit.getName());
            if (AiConstants.MODEL_TYPE_CHAT.equals(item.getSuggestedType()) && Boolean.TRUE.equals(hit.getSupportsReasoning())) {
                item.setSuggestedReasoning(true);
            }
        }
    }

    /**
     * 静默从本地模型元数据库缓存查询模型参数（异常或未就绪时返回 {@code null}，绝不阻塞主流程）。
     *
     * @param modelName 模型标识名称
     * @param provider  供应商标识
     * @return 命中的元数据条目，未命中返回 {@code null}
     */
    private AiModelCatalogItemVO lookupCatalogQuietly(String modelName, String provider) {
        if (modelCatalogService == null || StrUtil.isBlank(modelName)) {
            return null;
        }
        try {
            return modelCatalogService.lookup(modelName, provider).orElse(null);
        } catch (Exception ex) {
            log.debug("查询本地模型元数据库缓存异常：model={}, err={}", modelName, ex.getMessage());
            return null;
        }
    }

    /**
     * 解析最终应保存的最大输出 Token 数（用户显式指定优先，其次采用元数据库缓存值，最后兜底默认值）。
     *
     * @param modelType  模型用途
     * @param requested  用户提交值
     * @param catalogHit 元数据库命中条目
     * @return 最终最大输出 Token 数
     */
    private Integer resolveEffectiveMaxTokens(
            AiModelType modelType,
            Integer requested,
            AiModelCatalogItemVO catalogHit
    ) {
        if (requested != null && requested > 0) {
            return requested;
        }
        if (modelType == AiModelType.CHAT && catalogHit != null && catalogHit.getMaxTokens() != null && catalogHit.getMaxTokens() > 0) {
            return catalogHit.getMaxTokens();
        }
        return DEFAULT_MAX_TOKENS;
    }

    /**
     * 解析最终应保存的上下文窗口长度（仅 CHAT 类型有效，用户指定优先，其次采用元数据库缓存值）。
     *
     * @param modelType  模型用途
     * @param requested  用户提交值
     * @param catalogHit 元数据库命中条目
     * @return 最终上下文窗口长度（可为空）
     */
    private Integer resolveEffectiveContextWindow(
            AiModelType modelType,
            Integer requested,
            AiModelCatalogItemVO catalogHit
    ) {
        if (modelType != AiModelType.CHAT) {
            return null;
        }
        if (requested != null && requested > 0) {
            return requested;
        }
        if (catalogHit != null && catalogHit.getContextWindow() != null && catalogHit.getContextWindow() > 0) {
            return catalogHit.getContextWindow();
        }
        return null;
    }

    /**
     * 批量加载 {@code sys_config} 中存储的单模型上下文窗口扩展元数据。
     *
     * @return 模型 ID 到上下文窗口 Token 数的映射
     */
    private Map<Long, Integer> loadAllModelContextWindows() {
        if (sysConfigMapper == null) {
            return Map.of();
        }
        List<SysConfig> rows = sysConfigMapper.selectList(new LambdaQueryWrapperX<SysConfig>()
                .likeRight(SysConfig::getConfigKey, MODEL_META_PREFIX));
        if (CollUtil.isEmpty(rows)) {
            return Map.of();
        }
        Map<Long, Integer> map = new HashMap<>(rows.size());
        for (SysConfig row : rows) {
            String rawId = StrUtil.removePrefix(row.getConfigKey(), MODEL_META_PREFIX);
            if (StrUtil.isBlank(rawId) || StrUtil.isBlank(row.getConfigValue())) {
                continue;
            }
            try {
                Long modelId = Long.parseLong(rawId);
                JsonNode node = JSON_MAPPER.readTree(row.getConfigValue());
                int ctx = node.path("contextWindow").asInt(0);
                if (ctx > 0) {
                    map.put(modelId, ctx);
                }
            } catch (Exception ex) {
                log.debug("解析单模型扩展元数据失败：key={}, err={}", row.getConfigKey(), ex.getMessage());
            }
        }
        return map;
    }

    /**
     * 加载单个模型在 {@code sys_config} 中保存的上下文窗口长度。
     *
     * @param modelId 模型配置 ID
     * @return 上下文窗口长度；未保存时返回 {@code null}
     */
    private Integer loadModelContextWindow(Long modelId) {
        if (sysConfigMapper == null || modelId == null) {
            return null;
        }
        SysConfig row = sysConfigMapper.selectById(MODEL_META_PREFIX + modelId);
        if (row == null || StrUtil.isBlank(row.getConfigValue())) {
            return null;
        }
        try {
            int ctx = JSON_MAPPER.readTree(row.getConfigValue()).path("contextWindow").asInt(0);
            return ctx > 0 ? ctx : null;
        } catch (Exception ex) {
            return null;
        }
    }

    /**
     * 持久化或更新单个模型的上下文窗口长度至 {@code sys_config}（值为空时清理对应键）。
     *
     * @param modelId       模型配置 ID
     * @param contextWindow 上下文窗口长度（可为空）
     */
    private void saveModelContextWindow(Long modelId, Integer contextWindow) {
        if (sysConfigMapper == null || modelId == null) {
            return;
        }
        String key = MODEL_META_PREFIX + modelId;
        if (contextWindow == null || contextWindow <= 0) {
            sysConfigMapper.deleteById(key);
            return;
        }
        String jsonValue = JSON_MAPPER.writeValueAsString(Map.of("contextWindow", contextWindow));
        SysConfig existing = sysConfigMapper.selectById(key);
        if (existing == null) {
            SysConfig created = new SysConfig();
            created.setConfigKey(key);
            created.setConfigValue(jsonValue);
            created.setDescription("AI 模型扩展元数据");
            sysConfigMapper.insert(created);
        } else {
            existing.setConfigValue(jsonValue);
            sysConfigMapper.updateById(existing);
        }
    }

    /**
     * 删除单模型扩展元数据记录。
     *
     * @param modelId 模型配置 ID
     */
    private void deleteModelContextWindow(Long modelId) {
        if (sysConfigMapper == null || modelId == null) {
            return;
        }
        sysConfigMapper.deleteById(MODEL_META_PREFIX + modelId);
    }

    /**
     * 将模型配置实体转换为脱敏视图对象（严禁泄露加密密钥或明文密钥）。
     *
     * @param entity 数据库实体
     * @return 脱敏视图对象
     */
    public AiModelConfigVO toVO(AiModelConfig entity) {
        return toVO(entity, loadModelContextWindow(entity.getId()));
    }

    /**
     * 将模型配置实体转换为脱敏视图对象并回填上下文窗口长度（若未持久化且元数据库缓存命中则自动补全展示）。
     *
     * @param entity              数据库实体
     * @param storedContextWindow 已持久化的上下文窗口长度（可为空）
     * @return 脱敏视图对象
     */
    private AiModelConfigVO toVO(AiModelConfig entity, Integer storedContextWindow) {
        Integer contextWindow = storedContextWindow;
        if (contextWindow == null && AiConstants.MODEL_TYPE_CHAT.equals(entity.getModelType())) {
            AiModelCatalogItemVO hit = lookupCatalogQuietly(entity.getModelName(), entity.getProvider());
            if (hit != null) {
                contextWindow = hit.getContextWindow();
            }
        }
        return AiModelConfigVO.builder()
                .id(String.valueOf(entity.getId()))
                .name(entity.getName())
                .modelType(entity.getModelType())
                .provider(entity.getProvider())
                .baseUrl(entity.getBaseUrl())
                .modelName(entity.getModelName())
                .apiKeyMasked(StrUtil.nullToEmpty(entity.getApiKeyMasked()))
                .hasApiKey(StrUtil.isNotBlank(entity.getApiKeyEncrypted()))
                .enabled(Boolean.TRUE.equals(entity.getEnabled()))
                .isDefault(Boolean.TRUE.equals(entity.getIsDefault()))
                .supportsReasoning(Boolean.TRUE.equals(entity.getSupportsReasoning()))
                .contextWindow(contextWindow)
                .maxTokens(entity.getMaxTokens())
                .temperature(entity.getTemperature())
                .embeddingDimensions(entity.getDimensions())
                .remark(StrUtil.nullToEmpty(entity.getRemark()))
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
