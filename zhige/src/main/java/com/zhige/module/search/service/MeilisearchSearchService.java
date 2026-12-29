package com.zhige.module.search.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.search.model.SearchDocIndex;
import com.zhige.module.search.vo.SearchHitVO;
import com.zhige.module.search.vo.SearchResultVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 基于 Meilisearch HTTP API 的全文检索实现，当 {@code zhige.search.provider=meilisearch} 时启用。
 */
@Slf4j
@Service
@ConditionalOnProperty(prefix = "zhige.search", name = "provider", havingValue = "meilisearch")
public class MeilisearchSearchService implements SearchService {

    /** 未登录访客强制注入的公开文档过滤表达式。 */
    public static final String PUBLIC_FILTER = "visibility = \"PUBLIC\" AND isPublished = true";
    /** 登录态站长检索使用的已发布文档过滤表达式。 */
    public static final String AUTHENTICATED_FILTER = "isPublished = true";

    private static final List<String> FILTERABLE_ATTRIBUTES = List.of("visibility", "isPublished");
    private static final List<String> SEARCHABLE_ATTRIBUTES = List.of("title", "plainText");
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private final RestClient restClient;
    private final String indexName;
    private final AtomicBoolean indexConfigured = new AtomicBoolean(false);

    /**
     * 根据系统配置初始化 Meilisearch {@link RestClient} 与索引名称。
     *
     * @param properties 知阁全局配置属性
     */
    @Autowired
    public MeilisearchSearchService(ZhigeProperties properties) {
        ZhigeProperties.Search.Meilisearch cfg = properties.getSearch().getMeilisearch();
        String baseUrl = StrUtil.removeSuffix(StrUtil.blankToDefault(cfg.getUrl(), "http://127.0.0.1:7700").trim(), "/");
        this.indexName = StrUtil.blankToDefault(cfg.getIndexName(), "zhige_docs").trim();

        // JDK 原生 HttpClient 支持 PATCH 方法（SimpleClientHttpRequestFactory 底层 HttpURLConnection 不支持 PATCH）
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(3))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(5));

        RestClient.Builder builder = RestClient.builder()
                .requestFactory(requestFactory)
                .baseUrl(baseUrl);
        if (StrUtil.isNotBlank(cfg.getApiKey())) {
            builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + cfg.getApiKey().trim());
        }
        this.restClient = builder.build();
    }

    /**
     * 供测试注入自定义 {@link RestClient} 的构造方法。
     *
     * @param restClient HTTP 客户端实例
     * @param indexName  Meilisearch 索引名称
     */
    public MeilisearchSearchService(RestClient restClient, String indexName) {
        this.restClient = restClient;
        this.indexName = StrUtil.blankToDefault(indexName, "zhige_docs").trim();
    }

    /**
     * 新增或更新单篇文档在 Meilisearch 中的索引记录。
     *
     * @param doc 文档索引模型；为空或缺少 {@code docId} 时直接忽略
     */
    @Override
    public void upsertDoc(SearchDocIndex doc) {
        if (doc == null) {
            return;
        }
        upsertDocs(List.of(doc));
    }

    /**
     * 批量新增或更新文档在 Meilisearch 中的索引记录，用于存量索引初始化或批量同步。
     *
     * @param docs 文档索引模型列表；为空或无有效 {@code docId} 时直接忽略
     */
    public void upsertDocs(List<SearchDocIndex> docs) {
        if (docs == null || docs.isEmpty()) {
            return;
        }
        List<SearchDocIndex> validDocs = docs.stream()
                .filter(doc -> doc != null && StrUtil.isNotBlank(doc.getDocId()))
                .toList();
        if (validDocs.isEmpty()) {
            return;
        }
        ensureIndexSettings();
        restClient.post()
                .uri("/indexes/{indexName}/documents?primaryKey=docId", indexName)
                .contentType(MediaType.APPLICATION_JSON)
                .body(JSON_MAPPER.writeValueAsString(validDocs))
                .retrieve()
                .toBodilessEntity();
    }

    /**
     * 判断 Meilisearch 当前索引是否为空或尚未创建，用于启动时决定是否执行存量文档初始化同步。
     *
     * @return 索引不存在或文档数为 {@code 0} 时返回 {@code true}
     * @throws HttpStatusCodeException 非 404 的 HTTP 响应异常
     */
    public boolean isIndexEmpty() {
        try {
            String responseJson = restClient.get()
                    .uri("/indexes/{indexName}/stats", indexName)
                    .retrieve()
                    .body(String.class);
            if (StrUtil.isBlank(responseJson)) {
                return true;
            }
            return JSON_MAPPER.readTree(responseJson).path("numberOfDocuments").asLong(0L) == 0L;
        } catch (HttpStatusCodeException ex) {
            if (ex.getStatusCode().value() == 404) {
                return true;
            }
            throw ex;
        }
    }

    /**
     * 从 Meilisearch 索引中删除指定文档记录。
     *
     * @param docId 文档节点 ID；为空时直接忽略
     */
    @Override
    public void deleteDoc(Long docId) {
        if (docId == null) {
            return;
        }
        ensureIndexSettings();
        restClient.delete()
                .uri("/indexes/{indexName}/documents/{docId}", indexName, String.valueOf(docId))
                .retrieve()
                .toBodilessEntity();
    }

    /**
     * 执行 Meilisearch 检索并根据登录态强制注入公开或登录可见性过滤表达式。
     *
     * @param query          检索关键词
     * @param includePrivate 是否允许检索私密文档
     * @param page           页码（从 1 开始）
     * @param size           每页条数
     * @return 检索结果分页视图对象
     */
    @Override
    public SearchResultVO search(String query, boolean includePrivate, int page, int size) {
        String filter = includePrivate ? AUTHENTICATED_FILTER : PUBLIC_FILTER;
        return executeSearch(query, filter, page, size);
    }

    /**
     * 向 Meilisearch 发送检索请求并将返回 JSON 映射为标准视图对象。
     *
     * @param query  检索关键词
     * @param filter Meilisearch 过滤表达式
     * @param page   页码
     * @param size   每页条数
     * @return 检索结果分页视图对象
     */
    private SearchResultVO executeSearch(String query, String filter, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        int offset = (safePage - 1) * safeSize;
        String trimmedQuery = StrUtil.trimToEmpty(query);
        if (trimmedQuery.isEmpty()) {
            return SearchResultVO.empty("", safePage, safeSize);
        }

        ensureIndexSettings();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("q", trimmedQuery);
        body.put("filter", filter);
        body.put("offset", offset);
        body.put("limit", safeSize);

        String responseJson = restClient.post()
                .uri("/indexes/{indexName}/search", indexName)
                .contentType(MediaType.APPLICATION_JSON)
                .body(JSON_MAPPER.writeValueAsString(body))
                .retrieve()
                .body(String.class);

        if (StrUtil.isBlank(responseJson)) {
            return SearchResultVO.empty(trimmedQuery, safePage, safeSize);
        }

        JsonNode root = JSON_MAPPER.readTree(responseJson);
        long total = root.has("estimatedTotalHits")
                ? root.path("estimatedTotalHits").asLong(0L)
                : root.path("totalHits").asLong(0L);

        List<SearchHitVO> hits = new ArrayList<>();
        JsonNode hitsNode = root.path("hits");
        if (hitsNode.isArray()) {
            for (JsonNode item : hitsNode) {
                String plainText = item.path("plainText").asString("");
                long updatedAtTs = item.path("updatedAtTs").asLong(0L);
                hits.add(SearchHitVO.builder()
                        .docId(item.path("docId").asString(""))
                        .slug(item.path("docSlug").asString(""))
                        .title(item.path("title").asString(""))
                        .snippet(MarkdownPlainTextExtractor.extractSnippet(plainText, trimmedQuery))
                        .visibility(StrUtil.blankToDefault(
                                item.path("visibility").asString(""),
                                DocConstants.VISIBILITY_PUBLIC
                        ))
                        .updatedAt(updatedAtTs > 0L ? toLocalDateTime(updatedAtTs) : null)
                        .build());
            }
        }

        return SearchResultVO.builder()
                .query(trimmedQuery)
                .total(total)
                .page(safePage)
                .size(safeSize)
                .hits(hits)
                .build();
    }

    /**
     * 幂等初始化 Meilisearch 索引的可过滤字段与可检索字段配置。
     */
    private void ensureIndexSettings() {
        if (indexConfigured.get()) {
            return;
        }
        synchronized (this) {
            if (indexConfigured.get()) {
                return;
            }
            Map<String, Object> settings = new LinkedHashMap<>();
            settings.put("filterableAttributes", FILTERABLE_ATTRIBUTES);
            settings.put("searchableAttributes", SEARCHABLE_ATTRIBUTES);
            restClient.patch()
                    .uri("/indexes/{indexName}/settings", indexName)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(JSON_MAPPER.writeValueAsString(settings))
                    .retrieve()
                    .toBodilessEntity();
            indexConfigured.set(true);
            log.debug("已完成 Meilisearch 索引 '{}' 的配置初始化", indexName);
        }
    }

    /**
     * 将毫秒级时间戳转换为系统默认时区的 {@link LocalDateTime}。
     *
     * @param epochMillis 毫秒级 Unix 时间戳
     * @return 对应的本地日期时间对象
     */
    private LocalDateTime toLocalDateTime(long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneId.systemDefault());
    }
}
