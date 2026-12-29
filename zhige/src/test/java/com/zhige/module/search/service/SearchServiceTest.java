package com.zhige.module.search.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.event.NoteDeletedEvent;
import com.zhige.module.doc.event.NotePublishedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.search.mapper.SearchMapper;
import com.zhige.module.search.model.SearchDocIndex;
import com.zhige.module.search.model.SearchDocRow;
import com.zhige.module.search.vo.SearchResultVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
class SearchServiceTest {

    @Mock
    private SearchMapper searchMapper;
    @Mock
    private SearchService searchService;
    @Mock
    private DocNodeMapper docNodeMapper;
    @Mock
    private DocContentMapper docContentMapper;

    @Test
    void meilisearchEnforcesPublicFilterForAnonymousAndIncludesPrivateForOwner() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://meili.local");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        MeilisearchSearchService service = new MeilisearchSearchService(builder.build(), "zhige_docs");

        String searchResp = """
                {
                  "estimatedTotalHits": 1,
                  "hits": [
                    {
                      "docId": "42",
                      "docSlug": "spring-4",
                      "title": "Spring Boot 4 指南",
                      "plainText": "这是一篇关于 Spring Boot 4 和 Java 25 的实战笔记。",
                      "visibility": "PUBLIC",
                      "updatedAtTs": 1760000000000
                    }
                  ]
                }
                """;

        server.expect(requestTo("http://meili.local/indexes/zhige_docs/settings"))
                .andExpect(method(HttpMethod.PATCH))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://meili.local/indexes/zhige_docs/search"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("visibility = \\\"PUBLIC\\\" AND isPublished = true")))
                .andRespond(withSuccess(searchResp, MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://meili.local/indexes/zhige_docs/search"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("\"filter\":\"isPublished = true\"")))
                .andRespond(withSuccess(searchResp, MediaType.APPLICATION_JSON));

        SearchResultVO anonResult = service.search("Spring Boot", false, 1, 10);
        assertThat(anonResult.getTotal()).isEqualTo(1L);
        assertThat(anonResult.getHits()).hasSize(1);
        assertThat(anonResult.getHits().getFirst().getSlug()).isEqualTo("spring-4");
        assertThat(anonResult.getHits().getFirst().getVisibility()).isEqualTo("PUBLIC");
        assertThat(anonResult.getHits().getFirst().getSnippet()).contains("Spring Boot 4").doesNotContain("<mark>");

        service.search("Spring Boot", true, 1, 10);
        server.verify();
    }

    @Test
    void mysqlSearchPassesIncludePrivateFlagAndProducesPlainTextSnippet() {
        MySqlSearchService mySqlSearchService = new MySqlSearchService(searchMapper);
        Page<SearchDocRow> page = new Page<>(1, 10);
        page.setTotal(1L);
        page.setRecords(List.of(SearchDocRow.builder()
                .docId(7L)
                .docSlug("hello-world")
                .title("Hello World")
                .visibility("PRIVATE")
                .publishedContent("# Hello\n\n**Spring** _Boot_ 4 notes")
                .updatedAt(LocalDateTime.of(2026, 12, 1, 9, 0))
                .build()));
        when(searchMapper.searchDocs(any(), eq("Spring"), eq(true))).thenReturn(page);

        SearchResultVO res = mySqlSearchService.search("Spring", true, 1, 10);

        assertThat(res.getTotal()).isEqualTo(1L);
        assertThat(res.getHits().getFirst().getDocId()).isEqualTo("7");
        assertThat(res.getHits().getFirst().getVisibility()).isEqualTo("PRIVATE");
        assertThat(res.getHits().getFirst().getSnippet()).contains("Spring Boot 4").doesNotContain("**");
    }

    @Test
    void syncListenerUpsertsPublishedDocAndDeletesRemovedDoc() {
        SearchIndexSyncListener listener = new SearchIndexSyncListener(searchService, docNodeMapper, docContentMapper);
        DocNode node = DocNode.builder()
                .id(88L).slug("redis-guide").title("Redis 缓存").visibility("PRIVATE")
                .nodeType(DocConstants.NODE_TYPE_DOC).isPublished(true).deletedTs(0L).build();
        DocContent content = DocContent.builder().docId(88L).publishedContent("## 缓存策略\n使用 Redis").build();
        when(docNodeMapper.selectById(88L)).thenReturn(node);
        when(docContentMapper.selectById(88L)).thenReturn(content);

        listener.onNotePublished(new NotePublishedEvent(88L));

        ArgumentCaptor<SearchDocIndex> captor = ArgumentCaptor.forClass(SearchDocIndex.class);
        verify(searchService).upsertDoc(captor.capture());
        assertThat(captor.getValue().getDocId()).isEqualTo("88");
        assertThat(captor.getValue().getDocSlug()).isEqualTo("redis-guide");
        assertThat(captor.getValue().getVisibility()).isEqualTo("PRIVATE");
        assertThat(captor.getValue().isPublished()).isTrue();
        assertThat(captor.getValue().getPlainText()).contains("缓存策略");

        listener.onNoteDeleted(new NoteDeletedEvent(88L));
        verify(searchService).deleteDoc(88L);
    }

    @Test
    void searchDocIndexSerializesIsPublishedWithExactFieldName() {
        JsonMapper jsonMapper = JsonMapper.builder().build();
        SearchDocIndex doc = SearchDocIndex.builder()
                .docId("1001")
                .title("测试文档")
                .visibility("PUBLIC")
                .isPublished(true)
                .build();

        String json = jsonMapper.writeValueAsString(doc);

        assertThat(json).contains("\"isPublished\":true");
        assertThat(json).doesNotContain("\"published\"");
        SearchDocIndex parsed = jsonMapper.readValue("{\"docId\":\"1001\",\"isPublished\":true,\"updatedAtTs\":0}", SearchDocIndex.class);
        assertThat(parsed.isPublished()).isTrue();
    }

    @Test
    void meilisearchDetectsEmptyOrMissingIndexAndUploadsBatchWithIsPublished() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://meili.local");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        MeilisearchSearchService service = new MeilisearchSearchService(builder.build(), "zhige_docs");

        server.expect(requestTo("http://meili.local/indexes/zhige_docs/stats"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON).body("{\"code\":\"index_not_found\"}"));
        assertThat(service.isIndexEmpty()).isTrue();
        server.verify();
        server.reset();

        server.expect(requestTo("http://meili.local/indexes/zhige_docs/settings"))
                .andExpect(method(HttpMethod.PATCH))
                .andRespond(withSuccess("{\"taskUid\":1}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://meili.local/indexes/zhige_docs/documents?primaryKey=docId"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("\"isPublished\":true")))
                .andExpect(content().string(not(containsString("\"published\":"))))
                .andRespond(withSuccess("{\"taskUid\":2}", MediaType.APPLICATION_JSON));

        service.upsertDocs(List.of(
                SearchDocIndex.builder().docId("1").title("第一篇").isPublished(true).visibility("PUBLIC").build(),
                SearchDocIndex.builder().docId(null).title("无效记录").isPublished(true).build()
        ));
        server.verify();
    }

    @Test
    void bootstrapRunnerBackfillsPublishedDocsOnlyWhenIndexIsEmpty() {
        MeilisearchSearchService meiliService = Mockito.mock(MeilisearchSearchService.class);
        SearchIndexBootstrapRunner runner = new SearchIndexBootstrapRunner(meiliService, docNodeMapper, docContentMapper);

        when(meiliService.isIndexEmpty()).thenReturn(false);
        runner.run(null);
        verifyNoInteractions(docNodeMapper, docContentMapper);

        Mockito.reset(meiliService);
        when(meiliService.isIndexEmpty()).thenReturn(true);
        List<DocNode> nodes = List.of(
                DocNode.builder().id(1L).slug("public-doc").title("公开文章").visibility("PUBLIC")
                        .nodeType(DocConstants.NODE_TYPE_DOC).isPublished(true).deletedTs(0L)
                        .lastPublishedAt(LocalDateTime.of(2026, 12, 1, 10, 0)).build(),
                DocNode.builder().id(2L).slug("private-doc").title("私密文章").visibility("PRIVATE")
                        .nodeType(DocConstants.NODE_TYPE_DOC).isPublished(true).deletedTs(0L)
                        .lastPublishedAt(LocalDateTime.of(2026, 12, 2, 10, 0)).build(),
                DocNode.builder().id(3L).slug("missing-content").title("缺失正文").visibility("PUBLIC")
                        .nodeType(DocConstants.NODE_TYPE_DOC).isPublished(true).deletedTs(0L).build()
        );
        List<DocContent> contents = List.of(
                DocContent.builder().docId(1L).publishedContent("# Spring Boot 4 实战").build(),
                DocContent.builder().docId(2L).publishedContent("内部私有笔记").build()
        );
        when(docNodeMapper.selectList(any())).thenReturn(nodes);
        when(docContentMapper.selectList(any())).thenReturn(contents);

        runner.run(null);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SearchDocIndex>> captor = ArgumentCaptor.forClass(List.class);
        verify(meiliService).upsertDocs(captor.capture());
        List<SearchDocIndex> submitted = captor.getValue();
        assertThat(submitted).hasSize(2);
        assertThat(submitted).extracting(SearchDocIndex::getDocId).containsExactly("1", "2");
        assertThat(submitted.get(0).isPublished()).isTrue();
        assertThat(submitted.get(0).getPlainText()).contains("Spring Boot 4 实战");
        assertThat(submitted.get(1).getVisibility()).isEqualTo("PRIVATE");
    }
}
