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
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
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
}
