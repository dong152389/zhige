package com.zhige.module.search.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.search.model.SearchDocIndex;
import com.zhige.module.search.vo.SearchHitVO;
import com.zhige.module.search.vo.SearchResultVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
@ConditionalOnProperty(prefix = "zhige.search", name = "provider", havingValue = "meilisearch")
public class MeilisearchSearchService implements SearchService {

    public static final String PLAZA_FILTER = "visibility = \"PUBLIC\" AND showInPlaza = true AND auditStatus = \"NORMAL\"";
    private static final List<String> FILTERABLE_ATTRIBUTES = List.of("bookId", "visibility", "showInPlaza", "auditStatus");
    private static final List<String> SEARCHABLE_ATTRIBUTES = List.of("title", "plainText", "bookName");
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private final RestClient restClient;
    private final String indexName;
    private final AtomicBoolean indexConfigured = new AtomicBoolean(false);

    @Autowired
    public MeilisearchSearchService(ZhigeProperties properties) {
        ZhigeProperties.Search.Meilisearch cfg = properties.getSearch().getMeilisearch();
        String baseUrl = StrUtil.removeSuffix(StrUtil.blankToDefault(cfg.getUrl(), "http://127.0.0.1:7700").trim(), "/");
        this.indexName = StrUtil.blankToDefault(cfg.getIndexName(), "zhige_docs").trim();

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));

        RestClient.Builder builder = RestClient.builder()
                .requestFactory(requestFactory)
                .baseUrl(baseUrl);
        if (StrUtil.isNotBlank(cfg.getApiKey())) {
            builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + cfg.getApiKey().trim());
        }
        this.restClient = builder.build();
    }

    public MeilisearchSearchService(RestClient restClient, String indexName) {
        this.restClient = restClient;
        this.indexName = StrUtil.blankToDefault(indexName, "zhige_docs").trim();
    }

    @Override
    public void upsertDoc(SearchDocIndex doc) {
        if (doc == null || StrUtil.isBlank(doc.getDocId())) {
            return;
        }
        ensureIndexSettings();
        String payload = JSON_MAPPER.writeValueAsString(List.of(doc));
        restClient.post()
                .uri("/indexes/{indexName}/documents?primaryKey=docId", indexName)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity();
    }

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

    @Override
    public void deleteDocsByBook(Long bookId) {
        if (bookId == null) {
            return;
        }
        ensureIndexSettings();
        Map<String, Object> body = Map.of("filter", bookFilter(bookId));
        restClient.post()
                .uri("/indexes/{indexName}/documents/delete", indexName)
                .contentType(MediaType.APPLICATION_JSON)
                .body(JSON_MAPPER.writeValueAsString(body))
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    public SearchResultVO searchPlaza(String query, int page, int size) {
        return executeSearch(query, PLAZA_FILTER, page, size);
    }

    @Override
    public SearchResultVO searchBook(Long bookId, String query, int page, int size) {
        if (bookId == null) {
            throw new IllegalArgumentException("bookId must not be null for in-book search");
        }
        return executeSearch(query, bookFilter(bookId), page, size);
    }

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
                        .bookId(item.path("bookId").asString(""))
                        .ownerUsername(item.path("ownerUsername").asString(""))
                        .bookSlug(item.path("bookSlug").asString(""))
                        .bookName(item.path("bookName").asString(""))
                        .docSlug(item.path("docSlug").asString(""))
                        .title(item.path("title").asString(""))
                        .snippet(MarkdownPlainTextExtractor.extractSnippet(plainText, trimmedQuery))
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
            log.debug("Configured Meilisearch index settings for '{}'", indexName);
        }
    }

    private String bookFilter(Long bookId) {
        return "bookId = \"" + bookId + "\"";
    }

    private LocalDateTime toLocalDateTime(long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneId.systemDefault());
    }
}
