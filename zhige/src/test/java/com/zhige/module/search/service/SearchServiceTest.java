package com.zhige.module.search.service;

import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.event.DocDeletedEvent;
import com.zhige.module.doc.event.DocPublishedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.kb.constant.KbConstants;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.mapper.KbBookMapper;
import com.zhige.module.kb.service.KbAccessService;
import com.zhige.module.search.model.SearchDocIndex;
import com.zhige.module.search.vo.SearchResultVO;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
class SearchServiceTest {

    @Mock
    private SearchService searchService;
    @Mock
    private KbAccessService kbAccessService;
    @Mock
    private DocNodeMapper docNodeMapper;
    @Mock
    private DocContentMapper docContentMapper;
    @Mock
    private KbBookMapper kbBookMapper;
    @Mock
    private SysUserMapper sysUserMapper;

    @Test
    void searchFacadeBlocksPrivateAndPasswordBooksBeforeTouchingSearchService() {
        SearchFacadeService facade = new SearchFacadeService(searchService, kbAccessService);

        KbBook privateBook = KbBook.builder().id(10L).visibility(KbConstants.VISIBILITY_PRIVATE).deletedTs(0L).build();
        when(kbAccessService.requireActiveBook(10L)).thenReturn(privateBook);
        doThrow(new BizException(ErrorCode.FORBIDDEN)).when(kbAccessService).assertCanRead(2L, privateBook, null);

        assertThatThrownBy(() -> facade.searchBook(10L, 2L, null, "secret", 1, 10))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        KbBook pwdBook = KbBook.builder().id(20L).visibility(KbConstants.VISIBILITY_PASSWORD).deletedTs(0L).build();
        when(kbAccessService.requireActiveBook(20L)).thenReturn(pwdBook);
        doThrow(new BizException(ErrorCode.BOOK_PASSWORD_REQUIRED)).when(kbAccessService).assertCanRead(null, pwdBook, null);

        assertThatThrownBy(() -> facade.searchBook(20L, null, null, "token", 1, 10))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BOOK_PASSWORD_REQUIRED);

        verifyNoInteractions(searchService);
    }

    @Test
    void searchFacadeAllowsAuthorizedBookSearchAndSkipsBlankQuery() {
        SearchFacadeService facade = new SearchFacadeService(searchService, kbAccessService);
        KbBook pubBook = KbBook.builder().id(30L).visibility(KbConstants.VISIBILITY_PUBLIC).deletedTs(0L).build();
        when(kbAccessService.requireActiveBook(30L)).thenReturn(pubBook);
        doNothing().when(kbAccessService).assertCanRead(null, pubBook, null);

        SearchResultVO blankResult = facade.searchBook(30L, null, null, "   ", 1, 10);
        assertThat(blankResult.getHits()).isEmpty();
        verify(searchService, never()).searchBook(any(), any(), any(Integer.class), any(Integer.class));

        SearchResultVO expected = SearchResultVO.empty("spring", 1, 10);
        when(searchService.searchBook(30L, "spring", 1, 10)).thenReturn(expected);
        assertThat(facade.searchBook(30L, null, null, " spring ", 1, 10)).isSameAs(expected);
    }

    @Test
    void meilisearchEnforcesPlazaFilterAndBookFilterAndConfiguresIndexOnce() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://meili.local:7700");
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        MeilisearchSearchService meili = new MeilisearchSearchService(builder.build(), "zhige_docs");

        // 1. Lazy settings PATCH runs once on first request.
        mockServer.expect(requestTo("http://meili.local:7700/indexes/zhige_docs/settings"))
                .andExpect(method(HttpMethod.PATCH))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("filterableAttributes")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("showInPlaza")))
                .andRespond(withSuccess("{\"taskUid\":1}", MediaType.APPLICATION_JSON));

        // 2. Plaza search MUST force visibility = "PUBLIC" AND showInPlaza = true AND auditStatus = "NORMAL".
        String plazaResponse = """
                {
                  "estimatedTotalHits": 1,
                  "hits": [
                    {
                      "docId": "1001",
                      "bookId": "2001",
                      "ownerUsername": "alice",
                      "bookSlug": "spring-guide",
                      "bookName": "Spring 指南",
                      "docSlug": "intro",
                      "title": "Spring Boot 4 介绍",
                      "plainText": "欢迎阅读 Spring Boot 4 实战指南，本文覆盖 RestClient 与 Jackson 3。",
                      "updatedAtTs": 1766760000000
                    }
                  ]
                }
                """;
        mockServer.expect(requestTo("http://meili.local:7700/indexes/zhige_docs/search"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {
                          "q": "RestClient",
                          "filter": "visibility = \\"PUBLIC\\" AND showInPlaza = true AND auditStatus = \\"NORMAL\\"",
                          "offset": 0,
                          "limit": 10
                        }
                        """))
                .andRespond(withSuccess(plazaResponse, MediaType.APPLICATION_JSON));

        // 3. Second call (book search) skips settings PATCH and enforces bookId = "2001".
        mockServer.expect(requestTo("http://meili.local:7700/indexes/zhige_docs/search"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {
                          "q": "redis",
                          "filter": "bookId = \\"2001\\"",
                          "offset": 10,
                          "limit": 10
                        }
                        """))
                .andRespond(withSuccess("{\"estimatedTotalHits\":0,\"hits\":[]}", MediaType.APPLICATION_JSON));

        SearchResultVO plazaResult = meili.searchPlaza("RestClient", 1, 10);
        assertThat(plazaResult.getTotal()).isEqualTo(1L);
        assertThat(plazaResult.getHits()).hasSize(1);
        assertThat(plazaResult.getHits().getFirst().getDocId()).isEqualTo("1001");
        assertThat(plazaResult.getHits().getFirst().getSnippet()).contains("RestClient").doesNotContain("<");

        SearchResultVO bookResult = meili.searchBook(2001L, "redis", 2, 10);
        assertThat(bookResult.getTotal()).isZero();
        assertThat(bookResult.getHits()).isEmpty();

        mockServer.verify();
    }

    @Test
    void searchIndexSyncListenerIndexesPublishedDocAndSwallowsSearchOutages() {
        SearchIndexSyncListener listener = new SearchIndexSyncListener(
                searchService, docNodeMapper, docContentMapper, kbBookMapper, sysUserMapper
        );
        DocNode node = DocNode.builder()
                .id(101L).bookId(10L).nodeType("DOC").slug("hello").title("Hello")
                .isPublished(true).deletedTs(0L).build();
        KbBook book = KbBook.builder()
                .id(10L).ownerId(1L).slug("book").name("Book")
                .visibility("PUBLIC").showInPlaza(true).auditStatus("NORMAL").deletedTs(0L).build();
        DocContent content = DocContent.builder()
                .docId(101L).bookId(10L).publishedContent("# Hello\n\n**World**!").build();
        SysUser owner = SysUser.builder().id(1L).username("alice").status(1).build();

        when(docNodeMapper.selectById(101L)).thenReturn(node);
        when(kbBookMapper.selectById(10L)).thenReturn(book);
        when(docContentMapper.selectById(101L)).thenReturn(content);
        when(sysUserMapper.selectById(1L)).thenReturn(owner);

        listener.onDocPublished(new DocPublishedEvent(10L, 101L));

        ArgumentCaptor<SearchDocIndex> captor = ArgumentCaptor.forClass(SearchDocIndex.class);
        verify(searchService).upsertDoc(captor.capture());
        assertThat(captor.getValue().getDocId()).isEqualTo("101");
        assertThat(captor.getValue().getPlainText()).isEqualTo("Hello World!");
        assertThat(captor.getValue().isShowInPlaza()).isTrue();

        doThrow(new RuntimeException("Meilisearch down")).when(searchService).deleteDoc(101L);
        // Must not propagate exception to user flow.
        listener.onDocDeleted(new DocDeletedEvent(10L, 101L));
        verify(searchService).deleteDoc(101L);
    }
}
