package com.zhige.module.ai.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.config.ZhigeProperties;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 基于 Tavily REST API（{@code POST /search}）的实时联网搜索服务。
 * <p>
 * 读取 {@code zhige.ai.tavily.*} 配置并通过 Bearer Token 鉴权执行实时网页检索，
 * 为知阁笔记问答补充互联网最新资料与延伸背景；发生超时或网络异常时优雅降级，不阻断主回答流程。
 */
@Slf4j
@Service
public class TavilyWebSearchService {

    private static final String DEFAULT_BASE_URL = "https://api.tavily.com";
    private static final int MIN_MAX_RESULTS = 1;
    private static final int MAX_MAX_RESULTS = 10;
    private static final int MIN_TIMEOUT_SECONDS = 3;
    private static final int MAX_TIMEOUT_SECONDS = 60;
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private final ZhigeProperties zhigeProperties;
    private final HttpClient httpClient;

    /**
     * 构造 Tavily 联网搜索服务并初始化复用的 JDK HTTP 客户端。
     *
     * @param zhigeProperties 知阁全局配置属性
     */
    public TavilyWebSearchService(ZhigeProperties zhigeProperties) {
        this.zhigeProperties = zhigeProperties;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * 启动后输出 Tavily 联网搜索配置就绪状态日志（不打印真实密钥），便于核验自定义中转地址。
     */
    @PostConstruct
    public void logStartupStatus() {
        ZhigeProperties.Ai.Tavily cfg = getConfig();
        boolean enabled = cfg != null && cfg.isEnabled();
        boolean hasKey = cfg != null && StrUtil.isNotBlank(cfg.getApiKey());
        String endpoint = buildSearchEndpoint(cfg == null ? null : cfg.getBaseUrl());
        log.info("Tavily 联网搜索初始化完成：enabled={}, hasApiKey={}, ready={}, endpoint={}",
                enabled, hasKey, isReady(), endpoint);
    }

    /**
     * 判断 Tavily 联网搜索是否已启用并具备可用配置。
     * <p>
     * 使用官方默认地址（{@code https://api.tavily.com}）时要求配置非空 {@code apiKey}；
     * 若显式配置了第三方/自建兼容中转 {@code baseUrl}，则即使中转端免 Key 鉴权也视为就绪。
     *
     * @return 可执行联网检索时返回 {@code true}
     */
    public boolean isReady() {
        ZhigeProperties.Ai.Tavily cfg = getConfig();
        if (cfg == null || !cfg.isEnabled()) {
            return false;
        }
        return StrUtil.isNotBlank(cfg.getApiKey()) || isCustomBaseUrl(cfg.getBaseUrl());
    }

    /**
     * 执行一次 Tavily 实时联网搜索并返回结构化网页片段结果。
     *
     * @param query      搜索关键词或自然语言问题
     * @param maxResults 可选返回条数上限（为空时取配置文件默认值）
     * @return 联网搜索结果（未配置或请求异常时返回带错误原因的降级结果）
     */
    public WebSearchResult search(String query, Integer maxResults) {
        String trimmedQuery = StrUtil.trimToEmpty(query);
        if (trimmedQuery.isEmpty()) {
            return WebSearchResult.degraded("联网搜索查询词为空");
        }
        ZhigeProperties.Ai.Tavily cfg = getConfig();
        if (!isReady() || cfg == null) {
            return WebSearchResult.degraded("尚未配置 Tavily API Key 或自定义联网接口地址，暂无法执行联网搜索");
        }

        int effectiveMax = clamp(
                maxResults == null ? cfg.getMaxResults() : maxResults,
                MIN_MAX_RESULTS,
                MAX_MAX_RESULTS
        );
        int timeoutSeconds = clamp(cfg.getTimeoutSeconds(), MIN_TIMEOUT_SECONDS, MAX_TIMEOUT_SECONDS);
        String searchDepth = "advanced".equalsIgnoreCase(StrUtil.trimToEmpty(cfg.getSearchDepth()))
                ? "advanced"
                : "basic";

        String endpoint = buildSearchEndpoint(cfg.getBaseUrl());
        String apiKey = StrUtil.trimToEmpty(cfg.getApiKey());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("query", trimmedQuery);
        payload.put("search_depth", searchDepth);
        payload.put("topic", "general");
        payload.put("max_results", effectiveMax);
        payload.put("include_answer", cfg.isIncludeAnswer());
        payload.put("include_raw_content", false);
        payload.put("include_images", false);

        try {
            String requestBody = JSON_MAPPER.writeValueAsString(payload);
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8));
            if (!apiKey.isEmpty()) {
                reqBuilder.header("Authorization", "Bearer " + apiKey);
            }
            HttpRequest request = reqBuilder.build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                String preview = StrUtil.maxLength(StrUtil.nullToEmpty(response.body()).replace('\n', ' '), 180);
                log.warn("Tavily 联网搜索响应异常：status={}, endpoint={}, query={}, body={}",
                        status, endpoint, trimmedQuery, preview);
                return WebSearchResult.degraded("Tavily 联网搜索返回 HTTP " + status + "（" + endpoint + "）");
            }

            WebSearchResult parsed = parseResponse(response.body());
            log.info("Tavily 联网搜索完成：endpoint={}, query={}, hits={}",
                    endpoint, StrUtil.maxLength(trimmedQuery, 60), parsed.items().size());
            return parsed;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("Tavily 联网搜索线程被中断：query={}", trimmedQuery);
            return WebSearchResult.degraded("联网搜索已中止");
        } catch (Exception ex) {
            log.warn("Tavily 联网搜索请求失败：query={}, err={}", trimmedQuery, ex.getMessage());
            return WebSearchResult.degraded("联网搜索连接失败：" + StrUtil.maxLength(StrUtil.nullToEmpty(ex.getMessage()), 120));
        }
    }

    /**
     * 解析 Tavily {@code /search} 返回的 JSON 载荷，过滤非法链接并提取标题、摘要与相关度得分。
     *
     * @param body 响应体 JSON 字符串
     * @return 结构化联网检索结果
     */
    private WebSearchResult parseResponse(String body) {
        if (StrUtil.isBlank(body)) {
            return WebSearchResult.success(List.of(), null);
        }
        try {
            JsonNode root = JSON_MAPPER.readTree(body);
            String answer = root.hasNonNull("answer") ? StrUtil.trimToNull(root.get("answer").asString()) : null;
            List<WebSearchItem> items = new ArrayList<>();
            JsonNode resultsNode = root.get("results");
            if (resultsNode != null && resultsNode.isArray()) {
                for (JsonNode itemNode : resultsNode) {
                    String url = itemNode.hasNonNull("url") ? StrUtil.trimToEmpty(itemNode.get("url").asString()) : "";
                    if (!isSafeHttpUrl(url)) {
                        continue;
                    }
                    String title = itemNode.hasNonNull("title")
                            ? StrUtil.trimToEmpty(itemNode.get("title").asString())
                            : "";
                    if (title.isEmpty()) {
                        title = extractHostFallback(url);
                    }
                    String content = itemNode.hasNonNull("content")
                            ? StrUtil.trimToEmpty(itemNode.get("content").asString())
                            : "";
                    String publishedDate = itemNode.hasNonNull("published_date")
                            ? StrUtil.trimToNull(itemNode.get("published_date").asString())
                            : null;
                    double score = itemNode.hasNonNull("score") ? itemNode.get("score").asDouble(0.0) : 0.0;
                    items.add(new WebSearchItem(title, url, content, score, publishedDate));
                }
            }
            return WebSearchResult.success(items, answer);
        } catch (Exception ex) {
            log.warn("解析 Tavily 联网搜索响应 JSON 失败：{}", ex.getMessage());
            return WebSearchResult.degraded("解析联网搜索结果失败");
        }
    }

    /**
     * 规范化拼接 Tavily {@code /search} 接口地址，容忍配置项带或不带尾斜杠及 {@code /search} 后缀。
     *
     * @param configuredBaseUrl 配置的基础 URL
     * @return 完整请求地址
     */
    private String buildSearchEndpoint(String configuredBaseUrl) {
        String base = StrUtil.blankToDefault(StrUtil.trimToEmpty(configuredBaseUrl), DEFAULT_BASE_URL);
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.endsWith("/search")) {
            return base;
        }
        return base + "/search";
    }

    /**
     * 判断当前是否配置了非官方默认的自定义 Tavily 兼容代理地址。
     *
     * @param configuredBaseUrl 配置的基础地址
     * @return 为非空自定义地址时返回 {@code true}
     */
    private boolean isCustomBaseUrl(String configuredBaseUrl) {
        String base = StrUtil.trimToEmpty(configuredBaseUrl);
        if (base.isEmpty()) {
            return false;
        }
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return !DEFAULT_BASE_URL.equalsIgnoreCase(base)
                && !(DEFAULT_BASE_URL + "/search").equalsIgnoreCase(base);
    }

    /**
     * 获取 Tavily 配置节点对象。
     *
     * @return Tavily 配置或 {@code null}
     */
    private ZhigeProperties.Ai.Tavily getConfig() {
        return zhigeProperties == null || zhigeProperties.getAi() == null
                ? null
                : zhigeProperties.getAi().getTavily();
    }

    /**
     * 校验外链协议是否为安全的 {@code http://} 或 {@code https://}。
     *
     * @param url 待校验链接
     * @return 合法安全链接返回 {@code true}
     */
    private boolean isSafeHttpUrl(String url) {
        if (StrUtil.isBlank(url)) {
            return false;
        }
        String lower = url.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("https://") || lower.startsWith("http://");
    }

    /**
     * 当网页结果缺少标题时提取域名作为兜底显示名。
     *
     * @param url 合法 HTTP/HTTPS 链接
     * @return 域名或原始链接
     */
    private String extractHostFallback(String url) {
        try {
            String host = URI.create(url).getHost();
            return StrUtil.isNotBlank(host) ? host : url;
        } catch (Exception ignored) {
            return url;
        }
    }

    /**
     * 将整数限制在闭区间内。
     *
     * @param value 待裁剪值
     * @param min   下界
     * @param max   上界
     * @return 合法区间内整数
     */
    private int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    /**
     * 单条 Tavily 联网检索命中结果。
     *
     * @param title         网页标题
     * @param url           网页链接
     * @param content       提取的文本摘要片段
     * @param score         相关性得分（0~1）
     * @param publishedDate 可选发布时间文本
     */
    public record WebSearchItem(
            String title,
            String url,
            String content,
            double score,
            String publishedDate
    ) {
    }

    /**
     * Tavily 联网搜索返回封装。
     *
     * @param items        命中网页列表
     * @param answer       可选聚合摘要
     * @param degraded     是否发生配置缺失或调用异常降级
     * @param errorMessage 降级原因中文说明
     */
    public record WebSearchResult(
            List<WebSearchItem> items,
            String answer,
            boolean degraded,
            String errorMessage
    ) {
        /**
         * 构造成功的联网搜索结果。
         *
         * @param items  命中条目
         * @param answer 可选聚合摘要
         * @return 成功结果对象
         */
        public static WebSearchResult success(List<WebSearchItem> items, String answer) {
            return new WebSearchResult(items == null ? List.of() : List.copyOf(items), answer, false, null);
        }

        /**
         * 构造降级的联网搜索结果。
         *
         * @param reason 降级原因说明
         * @return 降级结果对象
         */
        public static WebSearchResult degraded(String reason) {
            return new WebSearchResult(List.of(), null, true, reason);
        }
    }
}
