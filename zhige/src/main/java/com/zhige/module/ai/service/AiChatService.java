package com.zhige.module.ai.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.ai.constant.AiConstants;
import com.zhige.module.ai.dto.AiChatStreamRequest;
import com.zhige.module.ai.dto.AiSettingsDTO;
import com.zhige.module.ai.dto.CreateAiSessionRequest;
import com.zhige.module.ai.entity.AiMessage;
import com.zhige.module.ai.entity.AiModelConfig;
import com.zhige.module.ai.entity.AiSession;
import com.zhige.module.ai.enums.AiModelType;
import com.zhige.module.ai.enums.AiScene;
import com.zhige.module.ai.enums.AiScopeType;
import com.zhige.module.ai.mapper.AiMessageMapper;
import com.zhige.module.ai.mapper.AiSessionMapper;
import com.zhige.module.ai.model.AiEmbeddingResult;
import com.zhige.module.ai.model.AiRerankItem;
import com.zhige.module.ai.model.AiRerankResult;
import com.zhige.module.ai.model.VectorSearchHit;
import com.zhige.module.ai.tool.KnowledgeAgentToolkit;
import com.zhige.module.ai.tool.WebSearchAgentToolkit;
import com.zhige.module.ai.vector.PgVectorStoreService;
import com.zhige.module.ai.vo.AiChatModelOptionVO;
import com.zhige.module.ai.vo.AiCitationVO;
import com.zhige.module.ai.vo.AiPortalMetaVO;
import com.zhige.module.ai.vo.AiSessionVO;
import com.zhige.module.ai.vo.AiStreamDeltaVO;
import com.zhige.module.ai.vo.AiStreamDoneVO;
import com.zhige.module.ai.vo.AiStreamErrorVO;
import com.zhige.module.ai.vo.AiToolStepVO;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.search.service.SearchService;
import com.zhige.module.search.vo.SearchHitVO;
import com.zhige.module.search.vo.SearchResultVO;
import com.zhige.security.UserPrincipal;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentResultEvent;
import io.agentscope.core.event.ModelCallEndEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ThinkingBlockDeltaEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ThinkingBlock;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.ChatUsage;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * AI 知识库问答编排核心服务。
 * <p>
 * 支持单篇文章上下文直喂/长文切片检索（DOC 模式）与基于 AgentScope 2.0.5 {@link ReActAgent}
 * 的多步工具调用全库检索（ALL 模式），通过 {@link SseEmitter} 实时推送思考过程、正文增量、
 * 工具调用步骤与引用来源，并在客户端断连时优雅取消订阅并持久化已生成部分。
 */
@Slf4j
@Service
public class AiChatService {

    private static final long SSE_TIMEOUT_MS = 180_000L;
    private static final long SSE_HEARTBEAT_INTERVAL_SECONDS = 10L;
    private static final MediaType TEXT_PLAIN_UTF8 = new MediaType("text", "plain", StandardCharsets.UTF_8);
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private final AiSettingsService settingsService;
    private final AiRateLimitService rateLimitService;
    private final AiModelConfigService modelConfigService;
    private final AiModelClientFactory clientFactory;
    private final AiSessionService sessionService;
    private final AiSessionMapper sessionMapper;
    private final AiMessageMapper messageMapper;
    private final AiUsageService aiUsageService;
    private final PgVectorStoreService pgVectorStoreService;
    private final AiKnowledgeIndexService knowledgeIndexService;
    private final TavilyWebSearchService tavilyWebSearchService;
    private final SearchService searchService;
    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final Executor aiChatExecutor;
    private final ExecutorService webPrefetchExecutor = Executors.newVirtualThreadPerTaskExecutor();
    private final ScheduledExecutorService sseHeartbeatScheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "ai-sse-heartbeat");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * 构造 AI 问答编排服务。
     *
     * @param settingsService       全局策略配置服务
     * @param rateLimitService      提问限流服务
     * @param modelConfigService    模型配置服务
     * @param clientFactory         模型客户端工厂
     * @param sessionService        会话管理服务
     * @param sessionMapper         会话 Mapper
     * @param messageMapper         消息 Mapper
     * @param aiUsageService        用量日志服务
     * @param pgVectorStoreService   PostgreSQL 向量库服务
     * @param knowledgeIndexService  知识库向量索引服务
     * @param tavilyWebSearchService Tavily 联网搜索服务
     * @param searchService          关键词检索降级服务
     * @param docNodeMapper          文档节点 Mapper
     * @param docContentMapper       文档正文 Mapper
     * @param aiChatExecutor         流式对话独立线程池
     */
    public AiChatService(
            AiSettingsService settingsService,
            AiRateLimitService rateLimitService,
            AiModelConfigService modelConfigService,
            AiModelClientFactory clientFactory,
            AiSessionService sessionService,
            AiSessionMapper sessionMapper,
            AiMessageMapper messageMapper,
            AiUsageService aiUsageService,
            PgVectorStoreService pgVectorStoreService,
            AiKnowledgeIndexService knowledgeIndexService,
            TavilyWebSearchService tavilyWebSearchService,
            SearchService searchService,
            DocNodeMapper docNodeMapper,
            DocContentMapper docContentMapper,
            @Qualifier("aiChatExecutor") Executor aiChatExecutor
    ) {
        this.settingsService = settingsService;
        this.rateLimitService = rateLimitService;
        this.modelConfigService = modelConfigService;
        this.clientFactory = clientFactory;
        this.sessionService = sessionService;
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.aiUsageService = aiUsageService;
        this.pgVectorStoreService = pgVectorStoreService;
        this.knowledgeIndexService = knowledgeIndexService;
        this.tavilyWebSearchService = tavilyWebSearchService;
        this.searchService = searchService;
        this.docNodeMapper = docNodeMapper;
        this.docContentMapper = docContentMapper;
        this.aiChatExecutor = aiChatExecutor;
    }

    /**
     * 应用关闭时释放 SSE 心跳调度器与联网预检索虚拟线程执行器。
     */
    @PreDestroy
    public void shutdownHeartbeatScheduler() {
        sseHeartbeatScheduler.shutdownNow();
        webPrefetchExecutor.shutdownNow();
    }

    /**
     * 获取门户端 AI 问答元信息与可用对话模型列表。
     *
     * @return 门户元信息视图对象
     */
    public AiPortalMetaVO getPortalMeta() {
        AiSettingsDTO settings = settingsService.getSettings();
        List<AiChatModelOptionVO> chatModels = modelConfigService.listEnabledChatModelOptions();
        AiModelConfig defaultChat = modelConfigService.findDefaultEnabledModel(AiModelType.CHAT);
        AiModelConfig defaultEmbedding = modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING);
        return AiPortalMetaVO.builder()
                .enabled(settings.isEnabled())
                .pgVectorReady(pgVectorStoreService.isReady())
                .webSearchReady(tavilyWebSearchService.isReady())
                .hasDefaultChatModel(defaultChat != null)
                .hasDefaultEmbeddingModel(defaultEmbedding != null)
                .defaultChatModelId(defaultChat == null ? null : String.valueOf(defaultChat.getId()))
                .chatModels(chatModels)
                .build();
    }

    /**
     * 校验请求与配额后建立 SSE 连接，异步驱动 AgentScope 执行分层问答并流式输出事件。
     *
     * @param principal 当前已登录用户主体
     * @param request   流式问答请求载荷
     * @return 已绑定的 {@link SseEmitter} 流对象
     */
    public SseEmitter streamChat(UserPrincipal principal, AiChatStreamRequest request) {
        AiSettingsDTO settings = settingsService.getSettings();
        if (!settings.isEnabled()) {
            throw new BizException(ErrorCodeConstants.AI_DISABLED);
        }
        String userText = StrUtil.trimToEmpty(request.getMessage());
        if (userText.isEmpty() || userText.length() > AiConstants.MAX_USER_MESSAGE_LENGTH) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_CHAT_REQUEST_INVALID, "提问内容需在 1 到 4000 个字符之间"));
        }
        rateLimitService.checkAndConsume(principal);

        boolean allowPrivate = principal.isAdmin();
        AiSession session = resolveOrCreateSession(principal, request, userText);
        Long modelId = sessionService.parseOptionalId(request.getModelConfigId(), "模型配置 ID 格式不正确");
        if (modelId == null) {
            modelId = session.getModelConfigId();
        }
        AiModelConfig chatModelConfig = modelConfigService.resolveChatModel(modelId);
        boolean webSearchReady = tavilyWebSearchService.isReady();
        boolean isDocScope = AiConstants.SCOPE_DOC.equals(session.getScopeType());

        // 在进入异步线程前完成单篇文章可见性校验，确保无权访问时直接返回 HTTP 403 JSON 错误
        DocNode scopedDoc = null;
        if (isDocScope) {
            if (session.getDocId() == null) {
                throw new BizException(ErrorCodeConstants.AI_CHAT_REQUEST_INVALID);
            }
            scopedDoc = sessionService.requireAccessibleDoc(session.getDocId(), allowPrivate);
        }

        // 处理重新生成逻辑或持久化新的用户消息
        RegeneratePreparation prep = prepareUserMessageAndHistory(
                principal.userId(), session, request.getRegenerateMessageId(), userText);
        AiMessage userMessage = prep.userMessage();
        List<AiMessage> historyMessages = prep.historyMessages();

        // 若为新对话首次提问，自动以提问摘要更新会话标题
        if ("新对话".equals(session.getTitle())) {
            String autoTitle = StrUtil.maxLength(userText.replace('\n', ' ').trim(), 40);
            AiSession titlePatch = new AiSession();
            titlePatch.setId(session.getId());
            titlePatch.setTitle(autoTitle);
            titlePatch.setLastMessageAt(LocalDateTime.now());
            sessionMapper.updateById(titlePatch);
            session.setTitle(autoTitle);
        } else {
            AiSession timePatch = new AiSession();
            timePatch.setId(session.getId());
            timePatch.setLastMessageAt(LocalDateTime.now());
            sessionMapper.updateById(timePatch);
        }

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        StreamExecutionContext ctx = new StreamExecutionContext(
                emitter, principal.userId(), allowPrivate, session, userMessage,
                chatModelConfig, webSearchReady, scopedDoc, historyMessages, settings);

        emitter.onCompletion(() -> {
            ctx.clientDisconnected.set(true);
            ctx.cancelHeartbeat();
            ctx.disposeSubscription();
        });
        emitter.onTimeout(() -> {
            ctx.clientDisconnected.set(true);
            ctx.cancelHeartbeat();
            ctx.disposeSubscription();
            ctx.finishAndPersist(AiConstants.MSG_STATUS_STOPPED, false);
        });
        emitter.onError(ex -> {
            ctx.clientDisconnected.set(true);
            ctx.cancelHeartbeat();
            ctx.disposeSubscription();
            ctx.finishAndPersist(AiConstants.MSG_STATUS_STOPPED, false);
        });

        try {
            aiChatExecutor.execute(() -> executeStreamingChat(ctx));
        } catch (RuntimeException ex) {
            log.warn("AI 对话线程池繁忙，拒绝新流式任务：{}", ex.getMessage());
            sendEventQuietly(ctx, "error", new AiStreamErrorVO(
                    ErrorCodeConstants.TOO_MANY_REQUESTS.getCode(), "当前 AI 问答并发较高，请稍后重试"));
            completeQuietly(emitter);
        }
        return emitter;
    }

    /**
     * 在独立线程中执行会话事件推送、查询改写、主动向量预检索、AgentScope 流式推理及结果落库。
     *
     * @param ctx 流式执行上下文
     */
    private void executeStreamingChat(StreamExecutionContext ctx) {
        // 立即发送首帧注释与会话元数据，促使容器与反向代理立刻刷出响应头并开启流式通道
        sendCommentQuietly(ctx, "stream-open");
        sendEventQuietly(ctx, "session", sessionService.toSessionVO(ctx.session));
        startHeartbeat(ctx);

        String decryptedKey = modelConfigService.decryptApiKey(ctx.chatModelConfig);
        OpenAIChatModel chatModel = clientFactory.createChatModel(ctx.chatModelConfig, decryptedKey, true);

        ReActAgent agent;
        try {
            if (ctx.scopedDoc != null) {
                agent = buildSingleDocAgent(ctx, chatModel);
            } else {
                agent = buildAllKnowledgeAgent(ctx, chatModel);
            }
        } catch (Exception ex) {
            log.error("构建 AI Agent 失败：sessionId={}, err={}", ctx.session.getId(), ex.getMessage(), ex);
            sendEventQuietly(ctx, "error", new AiStreamErrorVO(
                    ErrorCodeConstants.INTERNAL_ERROR.getCode(), "初始化 AI 助手失败：" + StrUtil.nullToEmpty(ex.getMessage())));
            ctx.cancelHeartbeat();
            ctx.finishAndPersist(AiConstants.MSG_STATUS_FAILED, false);
            completeQuietly(ctx.emitter);
            return;
        }

        List<Msg> inputMsgs = buildAgentMessages(ctx.historyMessages, ctx.userMessage.getContent());
        Disposable disposable = agent.streamEvents(inputMsgs).subscribe(
                event -> handleAgentEvent(ctx, event),
                error -> {
                    ctx.cancelHeartbeat();
                    flushThinkSplitter(ctx);
                    if (ctx.clientDisconnected.get()) {
                        ctx.finishAndPersist(AiConstants.MSG_STATUS_STOPPED, false);
                    } else {
                        log.warn("AI 流式生成异常：sessionId={}, model={}, err={}",
                                ctx.session.getId(), ctx.chatModelConfig.getModelName(), error.getMessage());
                        sendEventQuietly(ctx, "error", new AiStreamErrorVO(
                                ErrorCodeConstants.INTERNAL_ERROR.getCode(),
                                "AI 生成异常：" + StrUtil.maxLength(StrUtil.blankToDefault(error.getMessage(), "未知错误"), 200)));
                        ctx.finishAndPersist(AiConstants.MSG_STATUS_FAILED, false);
                    }
                    completeQuietly(ctx.emitter);
                },
                () -> {
                    ctx.cancelHeartbeat();
                    flushThinkSplitter(ctx);
                    String status = ctx.clientDisconnected.get()
                            ? AiConstants.MSG_STATUS_STOPPED
                            : AiConstants.MSG_STATUS_COMPLETED;
                    if (!ctx.clientDisconnected.get() && ctx.contentBuffer.length() == 0) {
                        String fallback = "已完成检索分析，但模型未生成正文回答（可能达到最大推理步数）。请尝试更具体地描述问题。";
                        ctx.contentBuffer.append(fallback);
                        sendEventQuietly(ctx, "delta", new AiStreamDeltaVO(fallback));
                    }
                    ctx.finishAndPersist(status, !ctx.clientDisconnected.get());
                    completeQuietly(ctx.emitter);
                }
        );
        ctx.subscriptionRef.set(disposable);
        if (ctx.clientDisconnected.get()) {
            ctx.cancelHeartbeat();
            ctx.disposeSubscription();
            ctx.finishAndPersist(AiConstants.MSG_STATUS_STOPPED, false);
        }
    }

    /**
     * 构建单篇文章（DOC）模式下的 AgentScope {@link ReActAgent}。
     * <p>
     * 短文直喂全文；超长文在 PG 就绪时先执行当前文档范围混合检索，未就绪时截取前阈值字符并标注。
     *
     * @param ctx       流式执行上下文
     * @param chatModel 已构建的 Chat 模型
     * @return 单篇问答 ReActAgent
     */
    private ReActAgent buildSingleDocAgent(StreamExecutionContext ctx, OpenAIChatModel chatModel) {
        DocNode doc = ctx.scopedDoc;
        DocContent content = docContentMapper.selectById(doc.getId());
        String rawText = "";
        if (content != null) {
            rawText = Boolean.TRUE.equals(doc.getIsPublished())
                    ? StrUtil.nullToEmpty(content.getPublishedContent())
                    : StrUtil.nullToEmpty(content.getDraftContent());
        }
        int limit = ctx.settings.getDirectDocMaxChars();
        boolean truncatedOrRag = false;
        String contextText = rawText;

        if (rawText.length() > limit) {
            truncatedOrRag = true;
            AiModelConfig embModel = modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING);
            if (pgVectorStoreService.isReady() && embModel != null && Boolean.TRUE.equals(doc.getIsPublished())) {
                String docRagStepId = "doc-rag-" + UUID.randomUUID().toString().substring(0, 8);
                emitOrUpdateStep(ctx, docRagStepId, AiConstants.TOOL_SEARCH_KB, "正在定位本文相关章节",
                        null, AiConstants.STEP_STATUS_RUNNING);
                try {
                    String embKey = modelConfigService.decryptApiKey(embModel);
                    AiEmbeddingResult embRes = clientFactory.embed(embModel, embKey, List.of(ctx.userMessage.getContent()));
                    aiUsageService.recordUsage(ctx.userId, AiScene.QUERY_EMBEDDING, embModel.getId(),
                            embModel.getModelName(), embRes.promptTokens(), 0, embRes.totalTokens());
                    if (!embRes.vectors().isEmpty()) {
                        List<VectorSearchHit> hits = pgVectorStoreService.hybridSearch(
                                ctx.userMessage.getContent(),
                                embRes.vectors().getFirst(),
                                embRes.dimensions(),
                                ctx.allowPrivate,
                                doc.getId(),
                                ctx.settings.getTopK(),
                                ctx.settings.getMinSimilarity()
                        );
                        if (!hits.isEmpty()) {
                            StringBuilder snippetBuilder = new StringBuilder();
                            for (VectorSearchHit hit : hits) {
                                snippetBuilder.append("【章节：").append(StrUtil.blankToDefault(hit.headingPath(), doc.getTitle()))
                                        .append("】\n").append(hit.content()).append("\n\n");
                                ctx.directCitations.add(AiCitationVO.builder()
                                        .sourceType(AiConstants.CITATION_SOURCE_NOTE)
                                        .docId(String.valueOf(doc.getId()))
                                        .docSlug(StrUtil.nullToEmpty(doc.getSlug()))
                                        .docTitle(StrUtil.nullToEmpty(doc.getTitle()))
                                        .headingId(StrUtil.emptyToNull(hit.headingId()))
                                        .headingPath(StrUtil.emptyToNull(hit.headingPath()))
                                        .snippet(StrUtil.maxLength(hit.content().replace('\n', ' ').trim(), 220))
                                        .score(Math.round(hit.vectorScore() * 10000.0) / 10000.0)
                                        .build());
                            }
                            contextText = snippetBuilder.toString();
                            emitOrUpdateStep(ctx, docRagStepId, AiConstants.TOOL_SEARCH_KB, "正在定位本文相关章节",
                                    "向量检索命中 " + hits.size() + " 个相关章节片段", AiConstants.STEP_STATUS_DONE);
                        } else {
                            if (pgVectorStoreService.countDocChunks(doc.getId()) == 0L) {
                                knowledgeIndexService.syncUnindexedPublishedDocsAsync("长文档问答发现缺少向量分块");
                            }
                            contextText = rawText.substring(0, limit);
                            emitOrUpdateStep(ctx, docRagStepId, AiConstants.TOOL_SEARCH_KB, "正在定位本文相关章节",
                                    "未命中高相关片段，已截取前 " + limit + " 字符", AiConstants.STEP_STATUS_DONE);
                        }
                    } else {
                        contextText = rawText.substring(0, limit);
                    }
                } catch (Exception ex) {
                    log.warn("长文章内部分段检索失败，已降级截断前 {} 字符：docId={}, err={}", limit, doc.getId(), ex.getMessage());
                    contextText = rawText.substring(0, limit);
                    emitOrUpdateStep(ctx, docRagStepId, AiConstants.TOOL_SEARCH_KB, "正在定位本文相关章节",
                            "检索降级，已截取前 " + limit + " 字符", AiConstants.STEP_STATUS_ERROR);
                }
            } else {
                contextText = rawText.substring(0, limit);
            }
        }

        if (ctx.directCitations.isEmpty()) {
            ctx.directCitations.add(AiCitationVO.builder()
                    .sourceType(AiConstants.CITATION_SOURCE_NOTE)
                    .docId(String.valueOf(doc.getId()))
                    .docSlug(StrUtil.nullToEmpty(doc.getSlug()))
                    .docTitle(StrUtil.nullToEmpty(doc.getTitle()))
                    .snippet(StrUtil.maxLength(rawText.replace('\n', ' ').trim(), 220))
                    .build());
        }

        Toolkit toolkit = new Toolkit();
        int maxIters = 1;
        String preWebContext = "";
        if (ctx.webSearchReady) {
            WebSearchAgentToolkit webTools = new WebSearchAgentToolkit(tavilyWebSearchService);
            ctx.webSearchToolkit = webTools;
            toolkit.registerTool(webTools);
            maxIters = Math.min(Math.max(ctx.settings.getMaxAgentSteps(), 2), 3);
            if (!isPureArticleSummaryPrompt(ctx.userMessage.getContent())) {
                preWebContext = prefetchWebContext(ctx, buildDocWebSearchQuery(doc.getTitle(), ctx.userMessage.getContent()));
            }
        }

        String sysPrompt = AiPromptBuilder.buildSingleDocSystemPrompt(
                doc.getTitle(), doc.getSlug(), ctx.webSearchReady,
                ctx.settings.getExtraSystemPrompt(), truncatedOrRag, contextText, preWebContext);
        return ReActAgent.builder()
                .name("zhige-doc-assistant")
                .sysPrompt(sysPrompt)
                .model(chatModel)
                .toolkit(toolkit)
                .maxIters(maxIters)
                .build();
    }

    /**
     * 构建全部知识库（ALL）模式下的 AgentScope {@link ReActAgent}，
     * 先执行主动向量混合预检索（保障向量库被稳定利用且无工具调用能力的模型也能精准参考知识库），
     * 同时挂载只读知识库工具集供 Agent 按需多步深入检索。
     *
     * @param ctx       流式执行上下文
     * @param chatModel 已构建的 Chat 模型
     * @return 全库问答 ReActAgent
     */
    private ReActAgent buildAllKnowledgeAgent(StreamExecutionContext ctx, OpenAIChatModel chatModel) {
        if (ctx.settings.isEnableQueryRewrite() && !ctx.historyMessages.isEmpty()) {
            String rewriteStepId = "query-rewrite-" + UUID.randomUUID().toString().substring(0, 8);
            emitOrUpdateStep(ctx, rewriteStepId, "query_rewrite", "正在理解多轮上下文",
                    null, AiConstants.STEP_STATUS_RUNNING);
            String rewritten = rewriteFollowUpQuery(ctx, chatModel);
            if (StrUtil.isNotBlank(rewritten)) {
                ctx.rewrittenHint = rewritten;
                emitOrUpdateStep(ctx, rewriteStepId, "query_rewrite", "正在理解多轮上下文",
                        "检索语义：" + StrUtil.maxLength(rewritten, 60), AiConstants.STEP_STATUS_DONE);
            } else {
                emitOrUpdateStep(ctx, rewriteStepId, "query_rewrite", "正在理解多轮上下文",
                        "沿用当前提问进行检索", AiConstants.STEP_STATUS_DONE);
            }
        }

        String effectiveQuery = StrUtil.isNotBlank(ctx.rewrittenHint)
                ? ctx.rewrittenHint
                : ctx.userMessage.getContent();

        String preRetrievedContext;
        String preWebContext = "";
        if (ctx.webSearchReady) {
            // 在 JDK 25 虚拟线程中并发执行 Tavily 联网预检索，同时在当前线程执行站内知识库检索，避免线程池饥饿死锁
            CompletableFuture<String> webFuture = CompletableFuture.supplyAsync(
                    () -> prefetchWebContext(ctx, effectiveQuery), webPrefetchExecutor);
            preRetrievedContext = prefetchKnowledgeContext(ctx, effectiveQuery);
            preWebContext = joinQuietly(webFuture);
        } else {
            preRetrievedContext = prefetchKnowledgeContext(ctx, effectiveQuery);
        }

        KnowledgeAgentToolkit knowledgeTools = new KnowledgeAgentToolkit(
                ctx.userId,
                ctx.allowPrivate,
                ctx.settings,
                pgVectorStoreService,
                modelConfigService,
                clientFactory,
                aiUsageService,
                searchService,
                docNodeMapper,
                docContentMapper,
                () -> knowledgeIndexService.syncUnindexedPublishedDocsAsync("Agent 工具检索发现空向量库")
        );
        ctx.knowledgeToolkit = knowledgeTools;

        Toolkit toolkit = new Toolkit();
        toolkit.registerTool(knowledgeTools);
        if (ctx.webSearchReady) {
            WebSearchAgentToolkit webTools = new WebSearchAgentToolkit(tavilyWebSearchService);
            ctx.webSearchToolkit = webTools;
            toolkit.registerTool(webTools);
        }

        String sysPrompt = AiPromptBuilder.buildAllKnowledgeSystemPrompt(
                ctx.webSearchReady, ctx.settings.getExtraSystemPrompt(),
                pgVectorStoreService.isReady(), preRetrievedContext, preWebContext);
        if (StrUtil.isNotBlank(ctx.rewrittenHint)) {
            sysPrompt = sysPrompt + "\n【指代消解参考检索词】\n用户当前追问的独立语义可参考：“" + ctx.rewrittenHint + "”。\n";
        }
        return ReActAgent.builder()
                .name("zhige-kb-assistant")
                .sysPrompt(sysPrompt)
                .model(chatModel)
                .toolkit(toolkit)
                .maxIters(ctx.settings.getMaxAgentSteps())
                .build();
    }

    /**
     * 全库问答前置主动知识库检索：优先走 PostgreSQL pgvector 混合检索 + 可选 Rerank，
     * 空库时自动触发后台补齐并优雅降级为站内关键词检索，保证每次全库问答都稳定命中知识库上下文。
     *
     * @param ctx   流式执行上下文
     * @param query 待检索问题文本
     * @return 格式化后的参考片段文本；未命中时返回空字符串
     */
    private String prefetchKnowledgeContext(StreamExecutionContext ctx, String query) {
        String trimmedQuery = StrUtil.trimToEmpty(query);
        if (trimmedQuery.isEmpty()) {
            return "";
        }
        String stepId = "prefetch-" + UUID.randomUUID().toString().substring(0, 8);
        AiModelConfig embeddingModel = modelConfigService.findDefaultEnabledModel(AiModelType.EMBEDDING);
        boolean pgReady = pgVectorStoreService.isReady();

        if (pgReady && embeddingModel != null) {
            emitOrUpdateStep(ctx, stepId, AiConstants.TOOL_SEARCH_KB, "正在向量检索知识库",
                    null, AiConstants.STEP_STATUS_RUNNING);
            long totalChunks = pgVectorStoreService.countTotalChunks();
            if (totalChunks == 0L) {
                log.info("全库问答发现向量库分块数为 0，触发后台自动补齐并降级关键词检索：query={}", trimmedQuery);
                knowledgeIndexService.syncUnindexedPublishedDocsAsync("全库问答发现空向量库");
                return runPrefetchKeywordFallback(ctx, stepId, trimmedQuery,
                        "向量库正在后台构建索引，本次先使用关键词检索");
            }
            try {
                String embApiKey = modelConfigService.decryptApiKey(embeddingModel);
                AiEmbeddingResult embResult = clientFactory.embed(embeddingModel, embApiKey, List.of(trimmedQuery));
                aiUsageService.recordUsage(ctx.userId, AiScene.QUERY_EMBEDDING, embeddingModel.getId(),
                        embeddingModel.getModelName(), embResult.promptTokens(), 0, embResult.totalTokens());
                if (!embResult.vectors().isEmpty() && embResult.dimensions() > 0) {
                    AiModelConfig rerankModel = modelConfigService.findDefaultEnabledModel(AiModelType.RERANK);
                    int topK = ctx.settings.getTopK();
                    int recallK = rerankModel != null ? Math.min(topK * 3, 24) : topK;
                    List<VectorSearchHit> hits = pgVectorStoreService.hybridSearch(
                            trimmedQuery,
                            embResult.vectors().getFirst(),
                            embResult.dimensions(),
                            ctx.allowPrivate,
                            null,
                            recallK,
                            ctx.settings.getMinSimilarity()
                    );
                    if (!hits.isEmpty()) {
                        if (rerankModel != null && hits.size() > 1) {
                            hits = rerankPrefetchHits(ctx, rerankModel, trimmedQuery, hits, topK);
                        } else if (hits.size() > topK) {
                            hits = hits.subList(0, topK);
                        }
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < hits.size(); i++) {
                            VectorSearchHit hit = hits.get(i);
                            ctx.directCitations.add(AiCitationVO.builder()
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
                                    .append(StrUtil.maxLength(hit.content().trim(), 650)).append("\n\n");
                        }
                        emitOrUpdateStep(ctx, stepId, AiConstants.TOOL_SEARCH_KB, "正在向量检索知识库",
                                "向量库命中 " + hits.size() + " 个相关片段", AiConstants.STEP_STATUS_DONE);
                        return sb.toString();
                    }
                    return runPrefetchKeywordFallback(ctx, stepId, trimmedQuery,
                            "向量未达阈值，已降级关键词补充召回");
                }
            } catch (Exception ex) {
                log.warn("全库问答主动向量预检索异常，自动降级为关键词检索：query={}, err={}", trimmedQuery, ex.getMessage());
                return runPrefetchKeywordFallback(ctx, stepId, trimmedQuery,
                        "向量检索异常，已自动降级为关键词检索");
            }
        }

        emitOrUpdateStep(ctx, stepId, AiConstants.TOOL_SEARCH_KB, "正在检索知识库",
                null, AiConstants.STEP_STATUS_RUNNING);
        String reason = !pgReady ? "向量库未就绪，已使用站内关键词检索" : "未配置向量模型，已使用站内关键词检索";
        return runPrefetchKeywordFallback(ctx, stepId, trimmedQuery, reason);
    }

    /**
     * 对预检索命中的向量片段执行可选 Rerank 重排，失败时保留原始 RRF 顺序。
     *
     * @param ctx         流式执行上下文
     * @param rerankModel 重排模型配置
     * @param query       检索词
     * @param hits        候选向量片段
     * @param topK        重排后保留数量
     * @return 重排或降级后的片段列表
     */
    private List<VectorSearchHit> rerankPrefetchHits(
            StreamExecutionContext ctx,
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
        aiUsageService.recordUsage(ctx.userId, AiScene.RERANK, rerankModel.getId(),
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
     * 预检索降级调用站内关键词检索服务并更新实时步骤摘要。
     *
     * @param ctx    流式执行上下文
     * @param stepId 步骤唯一标识
     * @param query  检索词
     * @param reason 降级说明
     * @return 格式化的参考片段文本
     */
    private String runPrefetchKeywordFallback(
            StreamExecutionContext ctx,
            String stepId,
            String query,
            String reason
    ) {
        try {
            SearchResultVO fallback = searchService.search(query, ctx.allowPrivate, 1, ctx.settings.getTopK());
            if (fallback == null || CollUtil.isEmpty(fallback.getHits())) {
                emitOrUpdateStep(ctx, stepId, AiConstants.TOOL_SEARCH_KB, "正在检索知识库",
                        reason + "（暂未直接命中，将由助手按需展开检索）", AiConstants.STEP_STATUS_DONE);
                return "";
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < fallback.getHits().size(); i++) {
                SearchHitVO hit = fallback.getHits().get(i);
                ctx.directCitations.add(AiCitationVO.builder()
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
            emitOrUpdateStep(ctx, stepId, AiConstants.TOOL_SEARCH_KB, "正在检索知识库",
                    reason + "，命中 " + fallback.getHits().size() + " 篇笔记", AiConstants.STEP_STATUS_DONE);
            return sb.toString();
        } catch (Exception ex) {
            log.warn("站内关键词降级预检索失败：query={}, err={}", query, ex.getMessage());
            emitOrUpdateStep(ctx, stepId, AiConstants.TOOL_SEARCH_KB, "正在检索知识库",
                    "预检索降级失败，交由助手继续推理", AiConstants.STEP_STATUS_ERROR);
            return "";
        }
    }

    /**
     * 安全等待并行预检索任务完成，单个分支异常时降级为空字符串而不阻断整体问答。
     *
     * @param future 异步检索 Future
     * @return 检索结果文本或空字符串
     */
    private String joinQuietly(CompletableFuture<String> future) {
        try {
            String value = future.join();
            return value == null ? "" : value;
        } catch (Exception ex) {
            log.warn("并行预检索子任务执行异常，已降级忽略：{}", ex.getMessage());
            return "";
        }
    }

    /**
     * 判断当前单篇模式提问是否属于“仅总结/梳理本文自身”的纯内联阅读请求，此类请求跳过自动联网预检索以节省额度与耗时。
     *
     * @param userQuestion 用户提问原文
     * @return 属于纯本文摘要/结构梳理请求时返回 {@code true}
     */
    private boolean isPureArticleSummaryPrompt(String userQuestion) {
        String q = StrUtil.trimToEmpty(userQuestion);
        if (q.isEmpty()) {
            return true;
        }
        return q.contains("阅读导读摘要")
                || q.equals("总结本文核心要点与关键结论")
                || q.equals("梳理本文的知识脉络与重点概念")
                || q.startsWith("请帮我提炼这篇文章最值得记住的");
    }

    /**
     * 结合当前文章标题与用户提问构造简洁有效的 Tavily 联网查询词（自动剥离划词 Markdown 引用前缀并控制长度）。
     *
     * @param docTitle     当前文章标题
     * @param userQuestion 用户提问原文
     * @return 适配搜索引擎的查询词
     */
    private String buildDocWebSearchQuery(String docTitle, String userQuestion) {
        String cleanedQuestion = StrUtil.trimToEmpty(userQuestion)
                .replaceAll("(?m)^>\\s?", "")
                .replaceAll("\\s+", " ")
                .trim();
        String title = StrUtil.trimToEmpty(docTitle);
        if (cleanedQuestion.length() >= 24 || title.isEmpty() || cleanedQuestion.contains(title)) {
            return StrUtil.maxLength(cleanedQuestion, 180);
        }
        return StrUtil.maxLength(title + " " + cleanedQuestion, 180);
    }

    /**
     * 通过 Tavily 实时联网预检索外部参考资料，实时推送步骤状态并将命中网页记录至引用来源。
     *
     * @param ctx   流式执行上下文
     * @param query 待检索查询词
     * @return 格式化的联网参考片段文本；未命中或降级时返回空字符串
     */
    private String prefetchWebContext(StreamExecutionContext ctx, String query) {
        String trimmedQuery = StrUtil.trimToEmpty(query);
        if (trimmedQuery.isEmpty() || !tavilyWebSearchService.isReady()) {
            return "";
        }
        String stepId = "web-prefetch-" + UUID.randomUUID().toString().substring(0, 8);
        emitOrUpdateStep(ctx, stepId, AiConstants.TOOL_WEB_SEARCH, "正在联网搜索补充资料",
                null, AiConstants.STEP_STATUS_RUNNING);

        TavilyWebSearchService.WebSearchResult result = tavilyWebSearchService.search(trimmedQuery, null);
        if (result.degraded()) {
            emitOrUpdateStep(ctx, stepId, AiConstants.TOOL_WEB_SEARCH, "正在联网搜索补充资料",
                    StrUtil.blankToDefault(result.errorMessage(), "联网搜索暂不可用"), AiConstants.STEP_STATUS_ERROR);
            return "";
        }
        if (CollUtil.isEmpty(result.items())) {
            emitOrUpdateStep(ctx, stepId, AiConstants.TOOL_WEB_SEARCH, "正在联网搜索补充资料",
                    "未检索到高相关网页", AiConstants.STEP_STATUS_DONE);
            return "";
        }

        StringBuilder sb = new StringBuilder();
        if (StrUtil.isNotBlank(result.answer())) {
            sb.append("【联网综合摘要】\n").append(result.answer().trim()).append("\n\n");
        }
        for (int i = 0; i < result.items().size(); i++) {
            TavilyWebSearchService.WebSearchItem item = result.items().get(i);
            ctx.directCitations.add(AiCitationVO.builder()
                    .sourceType(AiConstants.CITATION_SOURCE_WEB)
                    .docTitle(StrUtil.blankToDefault(item.title(), item.url()))
                    .url(item.url())
                    .snippet(StrUtil.maxLength(StrUtil.nullToEmpty(item.content()).replace('\n', ' ').trim(), 220))
                    .score(Math.round(item.score() * 10000.0) / 10000.0)
                    .build());
            sb.append("[").append(i + 1).append("] ").append(item.title())
                    .append("\n链接：").append(item.url());
            if (StrUtil.isNotBlank(item.publishedDate())) {
                sb.append("\n发布时间：").append(item.publishedDate());
            }
            if (StrUtil.isNotBlank(item.content())) {
                sb.append("\n摘要：").append(StrUtil.maxLength(item.content().trim(), 650));
            }
            sb.append("\n\n");
        }
        emitOrUpdateStep(ctx, stepId, AiConstants.TOOL_WEB_SEARCH, "正在联网搜索补充资料",
                "联网命中 " + result.items().size() + " 条参考网页", AiConstants.STEP_STATUS_DONE);
        return sb.toString();
    }

    /**
     * 多轮追问场景下的轻量指代消解改写，失败时静默回退不影响主流程。
     *
     * @param ctx       流式执行上下文
     * @param chatModel 对话模型实例
     * @return 改写后的独立查询词；无需改写或失败时返回空字符串
     */
    private String rewriteFollowUpQuery(StreamExecutionContext ctx, OpenAIChatModel chatModel) {
        try {
            StringBuilder historyBuf = new StringBuilder();
            int start = Math.max(0, ctx.historyMessages.size() - 4);
            for (int i = start; i < ctx.historyMessages.size(); i++) {
                AiMessage msg = ctx.historyMessages.get(i);
                String roleLabel = AiConstants.ROLE_USER.equals(msg.getRole()) ? "用户" : "助手";
                historyBuf.append(roleLabel).append("：")
                        .append(StrUtil.maxLength(StrUtil.nullToEmpty(msg.getContent()), 200)).append('\n');
            }
            String rewritePrompt = "请结合以下历史对话，将用户的最新追问改写为一个语义完整、独立可用于知识库检索的简短中文查询词。"
                    + "仅输出改写后的查询词本身，不要解释或添加引号。\n\n历史对话：\n"
                    + historyBuf + "\n最新追问：" + ctx.userMessage.getContent();

            Msg msg = Msg.builder().role(MsgRole.USER).textContent(rewritePrompt).build();
            GenerateOptions opts = GenerateOptions.builder()
                    .maxTokens(128)
                    .temperature(0.0)
                    .stream(false)
                    .build();
            List<ChatResponse> resps = chatModel.stream(List.of(msg), List.of(), opts)
                    .collectList()
                    .block(Duration.ofSeconds(15));
            StringBuilder out = new StringBuilder();
            int pTokens = 0;
            int cTokens = 0;
            int tTokens = 0;
            if (resps != null) {
                for (ChatResponse resp : resps) {
                    if (resp == null) {
                        continue;
                    }
                    if (resp.getContent() != null) {
                        for (var block : resp.getContent()) {
                            if (block instanceof TextBlock tb && tb.getText() != null) {
                                out.append(tb.getText());
                            }
                        }
                    }
                    if (resp.getUsage() != null) {
                        pTokens = Math.max(pTokens, resp.getUsage().getInputTokens());
                        cTokens = Math.max(cTokens, resp.getUsage().getOutputTokens());
                        tTokens = Math.max(tTokens, resp.getUsage().getTotalTokens());
                    }
                }
            }
            aiUsageService.recordUsage(ctx.userId, AiScene.REWRITE, ctx.chatModelConfig.getId(),
                    ctx.chatModelConfig.getModelName(), pTokens, cTokens, tTokens);
            return StrUtil.maxLength(out.toString().trim(), 200);
        } catch (Exception ex) {
            log.warn("多轮追问指代消解改写失败，已忽略并沿用原问题：{}", ex.getMessage());
            return "";
        }
    }

    /**
     * 处理 AgentScope {@link AgentEvent} 事件流并映射为知阁标准 SSE 事件。
     *
     * @param ctx   流式执行上下文
     * @param event Agent 事件对象
     */
    private void handleAgentEvent(StreamExecutionContext ctx, AgentEvent event) {
        if (event == null) {
            return;
        }
        if (event instanceof ThinkingBlockDeltaEvent thinking) {
            String delta = thinking.getDelta();
            if (StrUtil.isNotEmpty(delta)) {
                emitReasoningDelta(ctx, delta);
            }
        } else if (event instanceof TextBlockDeltaEvent text) {
            String delta = text.getDelta();
            if (StrUtil.isNotEmpty(delta)) {
                ctx.thinkSplitter.feed(
                        delta,
                        reasoningPart -> emitReasoningDelta(ctx, reasoningPart),
                        textPart -> emitContentDelta(ctx, textPart)
                );
            }
        } else if (event instanceof ToolCallStartEvent toolStart) {
            String toolName = StrUtil.nullToEmpty(toolStart.getToolCallName());
            String stepId = StrUtil.blankToDefault(toolStart.getToolCallId(),
                    toolName + "-" + UUID.randomUUID().toString().substring(0, 8));
            emitOrUpdateStep(ctx, stepId, toolName, friendlyToolLabel(toolName),
                    null, AiConstants.STEP_STATUS_RUNNING);
        } else if (event instanceof ToolResultEndEvent toolEnd) {
            String toolName = StrUtil.nullToEmpty(toolEnd.getToolCallName());
            String key = StrUtil.blankToDefault(toolEnd.getToolCallId(), toolName);
            boolean ok = toolEnd.getState() == null || toolEnd.getState() == ToolResultState.SUCCESS;
            String finalStatus = ok ? AiConstants.STEP_STATUS_DONE : AiConstants.STEP_STATUS_ERROR;
            String summary = ok ? friendlyToolDoneSummary(toolName) : "执行异常";
            emitOrUpdateStep(ctx, key, toolName, friendlyToolLabel(toolName), summary, finalStatus);
        } else if (event instanceof ModelCallEndEvent modelEnd) {
            ChatUsage usage = modelEnd.getUsage();
            if (usage != null) {
                ctx.promptTokens.addAndGet(Math.max(0, usage.getInputTokens()));
                ctx.completionTokens.addAndGet(Math.max(0, usage.getOutputTokens()));
                int tot = usage.getTotalTokens() > 0
                        ? usage.getTotalTokens()
                        : (usage.getInputTokens() + usage.getOutputTokens());
                ctx.totalTokens.addAndGet(Math.max(0, tot));
            }
        } else if (event instanceof AgentResultEvent resultEvent && ctx.contentBuffer.length() == 0) {
            // 兜底处理：当上游兼容网关未按 chunk 返回而直接输出最终结果时，提取其中的思考与正文块补发
            Msg finalMsg = resultEvent.getResult();
            if (finalMsg != null && finalMsg.getContent() != null) {
                for (ContentBlock block : finalMsg.getContent()) {
                    if (block instanceof ThinkingBlock tb && StrUtil.isNotEmpty(tb.getThinking())
                            && ctx.reasoningBuffer.length() == 0) {
                        emitReasoningDelta(ctx, tb.getThinking());
                    } else if (block instanceof TextBlock tb && StrUtil.isNotEmpty(tb.getText())) {
                        ctx.thinkSplitter.feed(
                                tb.getText(),
                                reasoningPart -> emitReasoningDelta(ctx, reasoningPart),
                                textPart -> emitContentDelta(ctx, textPart)
                        );
                    }
                }
            }
        }
    }

    /**
     * 向客户端推送思考增量并累加至上下文缓冲。
     *
     * @param ctx   流式执行上下文
     * @param delta 思考文本增量
     */
    private void emitReasoningDelta(StreamExecutionContext ctx, String delta) {
        if (StrUtil.isEmpty(delta)) {
            return;
        }
        ctx.reasoningBuffer.append(delta);
        sendEventQuietly(ctx, "reasoning", new AiStreamDeltaVO(delta));
    }

    /**
     * 向客户端推送正文增量并累加至上下文缓冲。
     *
     * @param ctx   流式执行上下文
     * @param delta 正文文本增量
     */
    private void emitContentDelta(StreamExecutionContext ctx, String delta) {
        if (StrUtil.isEmpty(delta)) {
            return;
        }
        ctx.contentBuffer.append(delta);
        sendEventQuietly(ctx, "delta", new AiStreamDeltaVO(delta));
    }

    /**
     * 冲刷思考标签状态机残留缓冲区，避免末尾短字符滞留。
     *
     * @param ctx 流式执行上下文
     */
    private void flushThinkSplitter(StreamExecutionContext ctx) {
        ctx.thinkSplitter.flush(
                reasoningPart -> emitReasoningDelta(ctx, reasoningPart),
                textPart -> emitContentDelta(ctx, textPart)
        );
    }

    /**
     * 查找或新建本轮问答关联的会话。
     *
     * @param principal 当前用户
     * @param request   请求载荷
     * @param userText  提问文本
     * @return 会话实体
     */
    private AiSession resolveOrCreateSession(UserPrincipal principal, AiChatStreamRequest request, String userText) {
        Long sessionId = sessionService.parseOptionalId(request.getSessionId(), "会话 ID 格式不正确");
        if (sessionId != null) {
            return sessionService.requireOwnedSession(principal.userId(), sessionId);
        }
        AiScopeType scopeType = AiScopeType.parseOrDefault(request.getScopeType());
        if (scopeType == null) {
            throw new BizException(ErrorCodeConstants.AI_CHAT_REQUEST_INVALID);
        }
        CreateAiSessionRequest createReq = CreateAiSessionRequest.builder()
                .title(StrUtil.maxLength(userText.replace('\n', ' ').trim(), 40))
                .scopeType(scopeType.name())
                .docId(request.getDocId())
                .modelConfigId(request.getModelConfigId())
                .strictKbOnly(false)
                .build();
        AiSessionVO created = sessionService.createSession(principal, createReq);
        return sessionService.requireOwnedSession(principal.userId(), Long.parseLong(created.getId()));
    }

    /**
     * 准备本轮用户消息与裁剪后的历史消息上下文（支持重新生成已有助手回答）。
     *
     * @param userId              当前用户 ID
     * @param session             目标会话
     * @param regenerateMessageId 可选待重新生成消息 ID
     * @param userText            提问文本
     * @return 准备结果（当前用户消息实体与前置历史消息列表）
     */
    private RegeneratePreparation prepareUserMessageAndHistory(
            Long userId,
            AiSession session,
            String regenerateMessageId,
            String userText
    ) {
        List<AiMessage> allMessages = messageMapper.selectList(new LambdaQueryWrapperX<AiMessage>()
                .eq(AiMessage::getSessionId, session.getId())
                .eq(AiMessage::getUserId, userId)
                .orderByAsc(AiMessage::getCreatedAt)
                .orderByAsc(AiMessage::getId));
        if (allMessages == null) {
            allMessages = List.of();
        }

        Long regenId = sessionService.parseOptionalId(regenerateMessageId, "重新生成消息 ID 格式不正确");
        if (regenId != null) {
            int targetIdx = -1;
            for (int i = 0; i < allMessages.size(); i++) {
                if (regenId.equals(allMessages.get(i).getId())) {
                    targetIdx = i;
                    break;
                }
            }
            if (targetIdx >= 0) {
                AiMessage target = allMessages.get(targetIdx);
                if (AiConstants.ROLE_ASSISTANT.equals(target.getRole())) {
                    messageMapper.deleteById(target.getId());
                    int prevUserIdx = targetIdx - 1;
                    if (prevUserIdx >= 0 && AiConstants.ROLE_USER.equals(allMessages.get(prevUserIdx).getRole())) {
                        return new RegeneratePreparation(
                                allMessages.get(prevUserIdx),
                                trimHistory(allMessages.subList(0, prevUserIdx)));
                    }
                } else if (AiConstants.ROLE_USER.equals(target.getRole())) {
                    return new RegeneratePreparation(
                            target,
                            trimHistory(allMessages.subList(0, targetIdx)));
                }
            }
        }

        AiMessage userMsg = AiMessage.builder()
                .sessionId(session.getId())
                .userId(userId)
                .role(AiConstants.ROLE_USER)
                .content(userText)
                .modelName("")
                .promptTokens(0)
                .completionTokens(0)
                .totalTokens(0)
                .status(AiConstants.MSG_STATUS_COMPLETED)
                .createdAt(LocalDateTime.now())
                .build();
        messageMapper.insert(userMsg);
        return new RegeneratePreparation(userMsg, trimHistory(allMessages));
    }

    /**
     * 仅保留最近若干条历史消息用于模型上下文窗口控制。
     *
     * @param messages 完整历史消息列表
     * @return 裁剪后的历史消息副本
     */
    private List<AiMessage> trimHistory(List<AiMessage> messages) {
        if (CollUtil.isEmpty(messages)) {
            return List.of();
        }
        int from = Math.max(0, messages.size() - AiConstants.MAX_HISTORY_MESSAGES);
        return new ArrayList<>(messages.subList(from, messages.size()));
    }

    /**
     * 将数据库历史消息与本轮提问组装为 AgentScope {@link Msg} 列表。
     *
     * @param history     历史消息
     * @param currentText 本轮提问文本
     * @return AgentScope 消息列表
     */
    private List<Msg> buildAgentMessages(List<AiMessage> history, String currentText) {
        List<Msg> msgs = new ArrayList<>();
        if (CollUtil.isNotEmpty(history)) {
            for (AiMessage item : history) {
                if (item == null || StrUtil.isBlank(item.getContent())) {
                    continue;
                }
                MsgRole role = AiConstants.ROLE_USER.equals(item.getRole()) ? MsgRole.USER : MsgRole.ASSISTANT;
                msgs.add(Msg.builder().role(role).textContent(item.getContent()).build());
            }
        }
        msgs.add(Msg.builder().role(MsgRole.USER).textContent(currentText).build());
        return msgs;
    }

    /**
     * 按步骤唯一标识新建或原地更新一条步骤状态并实时推送 {@code step} SSE 事件。
     *
     * @param ctx      流式上下文
     * @param stepId   步骤唯一标识
     * @param toolName 工具名
     * @param label    中文展示标签
     * @param summary  执行摘要
     * @param status   步骤状态
     */
    private void emitOrUpdateStep(
            StreamExecutionContext ctx,
            String stepId,
            String toolName,
            String label,
            String summary,
            String status
    ) {
        String key = StrUtil.blankToDefault(stepId, toolName);
        AiToolStepVO existing = ctx.activeSteps.get(key);
        if (existing != null) {
            existing.setLabel(StrUtil.blankToDefault(label, existing.getLabel()));
            existing.setSummary(summary);
            existing.setStatus(status);
            if (!AiConstants.STEP_STATUS_RUNNING.equals(status)) {
                ctx.activeSteps.remove(key);
            }
            sendEventQuietly(ctx, "step", existing);
            return;
        }
        AiToolStepVO step = AiToolStepVO.builder()
                .stepId(key)
                .toolName(toolName)
                .label(label)
                .summary(summary)
                .status(status)
                .build();
        if (AiConstants.STEP_STATUS_RUNNING.equals(status)) {
            ctx.activeSteps.put(key, step);
        }
        ctx.toolSteps.add(step);
        sendEventQuietly(ctx, "step", step);
    }

    /**
     * 启动定时 SSE 心跳注释帧，防止长时间思考或检索期间被代理/浏览器误判超时断连。
     *
     * @param ctx 流式上下文
     */
    private void startHeartbeat(StreamExecutionContext ctx) {
        ScheduledFuture<?> future = sseHeartbeatScheduler.scheduleAtFixedRate(
                () -> sendCommentQuietly(ctx, "keepalive"),
                SSE_HEARTBEAT_INTERVAL_SECONDS,
                SSE_HEARTBEAT_INTERVAL_SECONDS,
                TimeUnit.SECONDS
        );
        ctx.heartbeatRef.set(future);
        if (ctx.clientDisconnected.get()) {
            ctx.cancelHeartbeat();
        }
    }

    /**
     * 安全发送一条 SSE 注释帧（不触发前端业务事件，仅用于保活与冲刷缓冲）。
     *
     * @param ctx     流式上下文
     * @param comment 注释内容
     */
    private void sendCommentQuietly(StreamExecutionContext ctx, String comment) {
        if (ctx.clientDisconnected.get()) {
            return;
        }
        try {
            synchronized (ctx.emitterLock) {
                if (!ctx.clientDisconnected.get()) {
                    ctx.emitter.send(SseEmitter.event().comment(comment));
                }
            }
        } catch (Exception ex) {
            ctx.clientDisconnected.set(true);
            ctx.cancelHeartbeat();
            ctx.disposeSubscription();
            log.debug("SSE 心跳发送失败，客户端已断开：{}", ex.getMessage());
        }
    }

    /**
     * 将内部工具英文名映射为面向用户的中文友好步骤提示。
     *
     * @param toolName 工具名称
     * @return 中文标签
     */
    private String friendlyToolLabel(String toolName) {
        return switch (StrUtil.nullToEmpty(toolName)) {
            case AiConstants.TOOL_SEARCH_KB -> "正在检索知识库";
            case AiConstants.TOOL_GET_NOTE -> "正在阅读笔记";
            case AiConstants.TOOL_LIST_NOTES -> "正在浏览笔记目录";
            case AiConstants.TOOL_WEB_SEARCH -> "正在联网搜索";
            default -> "正在执行工具：" + toolName;
        };
    }

    /**
     * 将内部工具英文名映射为工具执行成功时的中文摘要文案。
     *
     * @param toolName 工具名称
     * @return 完成摘要
     */
    private String friendlyToolDoneSummary(String toolName) {
        return switch (StrUtil.nullToEmpty(toolName)) {
            case AiConstants.TOOL_WEB_SEARCH -> "已完成联网检索";
            case AiConstants.TOOL_GET_NOTE -> "已读取笔记正文";
            case AiConstants.TOOL_LIST_NOTES -> "已获取笔记目录";
            default -> "已完成知识库检索";
        };
    }

    /**
     * 安全发送一条 UTF-8 编码的 SSE 事件，发生网络异常或已断连时标记断连并取消上游订阅。
     *
     * @param ctx       流式上下文
     * @param eventName SSE 事件名
     * @param data      待序列化为 JSON 的事件载荷
     */
    private void sendEventQuietly(StreamExecutionContext ctx, String eventName, Object data) {
        if (ctx.clientDisconnected.get()) {
            return;
        }
        try {
            String json = JSON_MAPPER.writeValueAsString(data);
            synchronized (ctx.emitterLock) {
                if (!ctx.clientDisconnected.get()) {
                    ctx.emitter.send(SseEmitter.event().name(eventName).data(json, TEXT_PLAIN_UTF8));
                }
            }
        } catch (Exception ex) {
            ctx.clientDisconnected.set(true);
            ctx.cancelHeartbeat();
            ctx.disposeSubscription();
            log.debug("SSE 客户端连接已中断（event={}）：{}", eventName, ex.getMessage());
        }
    }

    /**
     * 安静关闭 SSE 响应流。
     *
     * @param emitter SSE 发射器
     */
    private void completeQuietly(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (Exception ignored) {
            // 连接已关闭时忽略
        }
    }

    /**
     * 安全将对象序列化为 JSON 字符串。
     *
     * @param value 待序列化对象
     * @return JSON 字符串
     */
    private static String toJsonQuietly(Object value) {
        try {
            return JSON_MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            return "[]";
        }
    }

    /**
     * 用户消息与历史裁剪结果包装。
     *
     * @param userMessage     本轮用户消息实体
     * @param historyMessages 前置历史消息列表
     */
    private record RegeneratePreparation(AiMessage userMessage, List<AiMessage> historyMessages) {
    }

    /**
     * 单次 SSE 流式问答执行上下文，确保消息与用量日志仅持久化一次。
     */
    private final class StreamExecutionContext {
        private final SseEmitter emitter;
        private final Object emitterLock = new Object();
        private final Long userId;
        private final boolean allowPrivate;
        private final AiSession session;
        private final AiMessage userMessage;
        private final AiModelConfig chatModelConfig;
        private final boolean webSearchReady;
        private final DocNode scopedDoc;
        private final List<AiMessage> historyMessages;
        private final AiSettingsDTO settings;

        private final StringBuffer contentBuffer = new StringBuffer();
        private final StringBuffer reasoningBuffer = new StringBuffer();
        private final ThinkTagStreamSplitter thinkSplitter = new ThinkTagStreamSplitter();
        private final List<AiCitationVO> directCitations = Collections.synchronizedList(new ArrayList<>());
        private final List<AiToolStepVO> toolSteps = Collections.synchronizedList(new ArrayList<>());
        private final Map<String, AiToolStepVO> activeSteps = new ConcurrentHashMap<>();
        private final AtomicInteger promptTokens = new AtomicInteger(0);
        private final AtomicInteger completionTokens = new AtomicInteger(0);
        private final AtomicInteger totalTokens = new AtomicInteger(0);
        private final AtomicBoolean clientDisconnected = new AtomicBoolean(false);
        private final AtomicBoolean persisted = new AtomicBoolean(false);
        private final AtomicReference<Disposable> subscriptionRef = new AtomicReference<>();
        private final AtomicReference<ScheduledFuture<?>> heartbeatRef = new AtomicReference<>();

        private volatile KnowledgeAgentToolkit knowledgeToolkit;
        private volatile WebSearchAgentToolkit webSearchToolkit;
        private volatile String rewrittenHint;

        /**
         * 构造流式执行上下文。
         */
        private StreamExecutionContext(
                SseEmitter emitter,
                Long userId,
                boolean allowPrivate,
                AiSession session,
                AiMessage userMessage,
                AiModelConfig chatModelConfig,
                boolean webSearchReady,
                DocNode scopedDoc,
                List<AiMessage> historyMessages,
                AiSettingsDTO settings
        ) {
            this.emitter = emitter;
            this.userId = userId;
            this.allowPrivate = allowPrivate;
            this.session = session;
            this.userMessage = userMessage;
            this.chatModelConfig = chatModelConfig;
            this.webSearchReady = webSearchReady;
            this.scopedDoc = scopedDoc;
            this.historyMessages = historyMessages;
            this.settings = settings;
        }

        /**
         * 取消上游 Reactor 流订阅，避免客户端断开后继续浪费模型 Token。
         */
        private void disposeSubscription() {
            Disposable disposable = subscriptionRef.getAndSet(null);
            if (disposable != null && !disposable.isDisposed()) {
                disposable.dispose();
            }
        }

        /**
         * 取消当前会话的定时 SSE 心跳任务。
         */
        private void cancelHeartbeat() {
            ScheduledFuture<?> future = heartbeatRef.getAndSet(null);
            if (future != null && !future.isDone()) {
                future.cancel(false);
            }
        }

        /**
         * 合并预检索、知识库工具与联网搜索工具收集的引用来源并去重（站内笔记按文档去重，网页按链接去重且最多保留 5 条）。
         *
         * @return 去重后的最终引用列表
         */
        private List<AiCitationVO> mergeFinalCitations() {
            Map<String, AiCitationVO> merged = new LinkedHashMap<>();
            AtomicInteger webCount = new AtomicInteger(0);
            synchronized (directCitations) {
                for (AiCitationVO item : directCitations) {
                    putCitationIfAbsent(merged, item, webCount);
                }
            }
            if (knowledgeToolkit != null) {
                for (AiCitationVO item : knowledgeToolkit.getCollectedCitations()) {
                    putCitationIfAbsent(merged, item, webCount);
                }
            }
            if (webSearchToolkit != null) {
                for (AiCitationVO item : webSearchToolkit.getCollectedCitations()) {
                    putCitationIfAbsent(merged, item, webCount);
                }
            }
            return new ArrayList<>(merged.values());
        }

        /**
         * 将单条引用按来源类型去重加入有序映射：
         * 站内笔记按文档 ID 去重（保留相关性最高或带有效章节锚点的条目）；
         * 联网网页按规范化 URL 去重，单条回答最多保留 5 条网页引用保持展示简洁。
         *
         * @param target   目标有序映射
         * @param item     待加入引用
         * @param webCount 当前已收纳的网页引用计数器
         */
        private void putCitationIfAbsent(Map<String, AiCitationVO> target, AiCitationVO item, AtomicInteger webCount) {
            if (item == null) {
                return;
            }
            boolean isWeb = AiConstants.CITATION_SOURCE_WEB.equalsIgnoreCase(item.getSourceType())
                    || (StrUtil.isBlank(item.getDocId()) && StrUtil.isNotBlank(item.getUrl()));
            if (isWeb) {
                if (StrUtil.isBlank(item.getUrl())) {
                    return;
                }
                String urlKey = "WEB:" + item.getUrl().trim();
                if (!target.containsKey(urlKey)) {
                    if (webCount.get() >= 5) {
                        return;
                    }
                    item.setSourceType(AiConstants.CITATION_SOURCE_WEB);
                    target.put(urlKey, item);
                    webCount.incrementAndGet();
                }
                return;
            }
            if (StrUtil.isBlank(item.getDocId())) {
                return;
            }
            item.setSourceType(AiConstants.CITATION_SOURCE_NOTE);
            String dedupKey = "NOTE:" + item.getDocId().trim();
            AiCitationVO existing = target.get(dedupKey);
            if (existing == null) {
                target.put(dedupKey, item);
                return;
            }
            double existingScore = existing.getScore() == null ? -1.0 : existing.getScore();
            double nextScore = item.getScore() == null ? -1.0 : item.getScore();
            if (nextScore > existingScore
                    || (nextScore == existingScore && StrUtil.isBlank(existing.getHeadingId()) && StrUtil.isNotBlank(item.getHeadingId()))) {
                target.put(dedupKey, item);
            }
        }

        /**
         * 幂等持久化助手回复、引用来源、工具步骤与 Token 用量，并按需发送 {@code citations} 与 {@code done} 事件。
         *
         * @param status    最终消息状态
         * @param emitFinal 是否向客户端推送结束事件
         */
        private void finishAndPersist(String status, boolean emitFinal) {
            if (!persisted.compareAndSet(false, true)) {
                return;
            }
            cancelHeartbeat();
            List<AiCitationVO> finalCitations = mergeFinalCitations();
            int pTokens = promptTokens.get();
            int cTokens = completionTokens.get();
            int tTokens = totalTokens.get() > 0 ? totalTokens.get() : (pTokens + cTokens);

            String assistantContent = contentBuffer.toString();
            String reasoningContent = reasoningBuffer.length() == 0 ? null : reasoningBuffer.toString();

            AiMessage assistantMsg = AiMessage.builder()
                    .sessionId(session.getId())
                    .userId(userId)
                    .role(AiConstants.ROLE_ASSISTANT)
                    .content(assistantContent)
                    .reasoningContent(reasoningContent)
                    .citationsJson(toJsonQuietly(finalCitations))
                    .toolStepsJson(toJsonQuietly(new ArrayList<>(toolSteps)))
                    .modelConfigId(chatModelConfig.getId())
                    .modelName(chatModelConfig.getModelName())
                    .promptTokens(pTokens)
                    .completionTokens(cTokens)
                    .totalTokens(tTokens)
                    .status(status)
                    .createdAt(LocalDateTime.now())
                    .build();
            try {
                messageMapper.insert(assistantMsg);
                AiSession patch = new AiSession();
                patch.setId(session.getId());
                patch.setLastMessageAt(LocalDateTime.now());
                sessionMapper.updateById(patch);
            } catch (Exception ex) {
                log.error("持久化 AI 助手消息失败：sessionId={}, err={}", session.getId(), ex.getMessage());
            }

            if (pTokens > 0 || cTokens > 0 || tTokens > 0) {
                aiUsageService.recordUsage(userId, AiScene.CHAT, chatModelConfig.getId(),
                        chatModelConfig.getModelName(), pTokens, cTokens, tTokens);
            }

            if (emitFinal) {
                sendEventQuietly(this, "citations", finalCitations);
                sendEventQuietly(this, "done", new AiStreamDoneVO(
                        String.valueOf(session.getId()),
                        String.valueOf(userMessage.getId()),
                        assistantMsg.getId() == null ? "" : String.valueOf(assistantMsg.getId()),
                        chatModelConfig.getModelName(),
                        pTokens,
                        cTokens,
                        tTokens,
                        AiConstants.MSG_STATUS_STOPPED.equals(status)
                                ? AiConstants.MSG_STATUS_STOPPED
                                : AiConstants.MSG_STATUS_COMPLETED
                ));
            }
        }
    }
}
