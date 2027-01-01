package com.zhige.module.ai.tool;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.zhige.module.ai.constant.AiConstants;
import com.zhige.module.ai.service.TavilyWebSearchService;
import com.zhige.module.ai.vo.AiCitationVO;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 面向 AgentScope {@code ReActAgent} 的请求级 Tavily 实时联网搜索工具集。
 * <p>
 * 同时适用于单篇文章问答（DOC）与全部知识库问答（ALL），用于在笔记内容存在覆盖局限、
 * 缺少最新动态或需要外部官方文档/背景补充时实时联网检索，并自动收集去重后的网页引用来源。
 */
@Slf4j
public class WebSearchAgentToolkit {

    private static final int MAX_WEB_SNIPPET_CHARS = 700;

    private final TavilyWebSearchService tavilyWebSearchService;
    private final List<AiCitationVO> webCitations = Collections.synchronizedList(new ArrayList<>());
    private final Set<String> seenUrls = ConcurrentHashMap.newKeySet();

    /**
     * 构造请求级联网搜索工具集实例。
     *
     * @param tavilyWebSearchService Tavily 联网搜索服务
     */
    public WebSearchAgentToolkit(TavilyWebSearchService tavilyWebSearchService) {
        this.tavilyWebSearchService = tavilyWebSearchService;
    }

    /**
     * 获取本轮对话中通过联网搜索收集的网页引用来源快照。
     *
     * @return 网页引用来源视图对象列表
     */
    public List<AiCitationVO> getCollectedCitations() {
        synchronized (webCitations) {
            return new ArrayList<>(webCitations);
        }
    }

    /**
     * 通过 Tavily 实时检索互联网公开网页资料并记录网页引用来源。
     *
     * @param query      检索关键词或自然语言查询短语
     * @param maxResults 期望返回的网页结果数量（1-8）
     * @return 供 Agent 阅读与引用的格式化联网检索结果文本
     */
    @Tool(
            name = AiConstants.TOOL_WEB_SEARCH,
            description = "通过 Tavily 实时联网搜索互联网最新公开资料。当站内笔记或当前文章存在局限、信息不完整、涉及最新技术版本/官方文档/对比选型或扩展背景知识时，主动调用此工具补充信息。",
            readOnly = true
    )
    public String searchWeb(
            @ToolParam(name = "query", description = "简洁精准的联网搜索查询词（中文或英文均可）") String query,
            @ToolParam(name = "maxResults", description = "期望返回的网页结果条数（1-8）", required = false) Integer maxResults
    ) {
        String trimmedQuery = StrUtil.trimToEmpty(query);
        if (trimmedQuery.isEmpty()) {
            return "联网搜索查询词为空，请提供有效的关键词。";
        }
        Integer safeLimit = maxResults == null ? null : Math.min(Math.max(maxResults, 1), 8);
        TavilyWebSearchService.WebSearchResult result = tavilyWebSearchService.search(trimmedQuery, safeLimit);
        if (result.degraded()) {
            log.warn("Agent 联网搜索降级：query={}, reason={}", trimmedQuery, result.errorMessage());
            return "[联网搜索暂不可用：" + StrUtil.blankToDefault(result.errorMessage(), "服务暂不可用") + "] 请基于已有笔记与通用知识审慎作答。";
        }
        if (CollUtil.isEmpty(result.items())) {
            return "联网搜索未找到与「" + trimmedQuery + "」直接相关的公开网页结果。";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Tavily 联网搜索共命中 ").append(result.items().size()).append(" 条公开网页资料：\n\n");
        if (StrUtil.isNotBlank(result.answer())) {
            sb.append("【联网综合摘要】\n").append(result.answer().trim()).append("\n\n");
        }
        for (int i = 0; i < result.items().size(); i++) {
            TavilyWebSearchService.WebSearchItem item = result.items().get(i);
            addWebCitation(item);
            sb.append("[").append(i + 1).append("] ").append(item.title())
                    .append("\n链接：").append(item.url());
            if (StrUtil.isNotBlank(item.publishedDate())) {
                sb.append("\n发布时间：").append(item.publishedDate());
            }
            if (StrUtil.isNotBlank(item.content())) {
                sb.append("\n摘要：").append(StrUtil.maxLength(item.content().trim(), MAX_WEB_SNIPPET_CHARS));
            }
            sb.append("\n\n");
        }
        return sb.toString();
    }

    /**
     * 将单条 Tavily 命中结果去重后记录为 {@code WEB} 类型引用来源。
     *
     * @param item Tavily 搜索结果项
     */
    private void addWebCitation(TavilyWebSearchService.WebSearchItem item) {
        if (item == null || StrUtil.isBlank(item.url())) {
            return;
        }
        String normalizedUrl = item.url().trim();
        if (seenUrls.add(normalizedUrl)) {
            webCitations.add(AiCitationVO.builder()
                    .sourceType(AiConstants.CITATION_SOURCE_WEB)
                    .docTitle(StrUtil.blankToDefault(item.title(), normalizedUrl))
                    .url(normalizedUrl)
                    .snippet(StrUtil.maxLength(StrUtil.nullToEmpty(item.content()).replace('\n', ' ').trim(), 220))
                    .score(Math.round(item.score() * 10000.0) / 10000.0)
                    .build());
        }
    }
}
