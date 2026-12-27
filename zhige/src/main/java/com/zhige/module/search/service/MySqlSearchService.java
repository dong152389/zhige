package com.zhige.module.search.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.common.util.SqlLikeUtils;
import com.zhige.module.search.mapper.SearchMapper;
import com.zhige.module.search.model.SearchDocIndex;
import com.zhige.module.search.model.SearchDocRow;
import com.zhige.module.search.vo.SearchHitVO;
import com.zhige.module.search.vo.SearchResultVO;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "zhige.search", name = "provider", havingValue = "mysql", matchIfMissing = true)
public class MySqlSearchService implements SearchService {

    private final SearchMapper searchMapper;

    @Override
    public void upsertDoc(SearchDocIndex doc) {
        // No-op in MySQL fallback mode; reads query authoritative relational tables directly.
    }

    @Override
    public void deleteDoc(Long docId) {
        // No-op in MySQL fallback mode.
    }

    @Override
    public void deleteDocsByBook(Long bookId) {
        // No-op in MySQL fallback mode.
    }

    @Override
    public SearchResultVO searchPlaza(String query, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        String trimmedQuery = StrUtil.trimToEmpty(query);
        if (trimmedQuery.isEmpty()) {
            return SearchResultVO.empty("", safePage, safeSize);
        }

        Page<SearchDocRow> resultPage = searchMapper.searchPlazaDocs(
                new Page<>(safePage, safeSize),
                SqlLikeUtils.escape(trimmedQuery)
        );
        return toResultVO(trimmedQuery, safePage, safeSize, resultPage);
    }

    @Override
    public SearchResultVO searchBook(Long bookId, String query, int page, int size) {
        if (bookId == null) {
            throw new IllegalArgumentException("bookId must not be null for in-book search");
        }
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        String trimmedQuery = StrUtil.trimToEmpty(query);
        if (trimmedQuery.isEmpty()) {
            return SearchResultVO.empty("", safePage, safeSize);
        }

        Page<SearchDocRow> resultPage = searchMapper.searchBookDocs(
                new Page<>(safePage, safeSize),
                bookId,
                SqlLikeUtils.escape(trimmedQuery)
        );
        return toResultVO(trimmedQuery, safePage, safeSize, resultPage);
    }

    private SearchResultVO toResultVO(String query, int page, int size, Page<SearchDocRow> resultPage) {
        List<SearchDocRow> rows = resultPage.getRecords();
        if (CollUtil.isEmpty(rows)) {
            return SearchResultVO.builder()
                    .query(query)
                    .total(resultPage.getTotal())
                    .page(page)
                    .size(size)
                    .hits(List.of())
                    .build();
        }

        List<SearchHitVO> hits = rows.stream()
                .map(row -> {
                    String plainText = MarkdownPlainTextExtractor.toPlainText(row.getPublishedContent());
                    return SearchHitVO.builder()
                            .docId(row.getDocId() == null ? "" : String.valueOf(row.getDocId()))
                            .bookId(row.getBookId() == null ? "" : String.valueOf(row.getBookId()))
                            .ownerUsername(StrUtil.nullToEmpty(row.getOwnerUsername()))
                            .bookSlug(StrUtil.nullToEmpty(row.getBookSlug()))
                            .bookName(StrUtil.nullToEmpty(row.getBookName()))
                            .docSlug(StrUtil.nullToEmpty(row.getDocSlug()))
                            .title(StrUtil.nullToEmpty(row.getTitle()))
                            .snippet(MarkdownPlainTextExtractor.extractSnippet(plainText, query))
                            .updatedAt(row.getUpdatedAt())
                            .build();
                })
                .toList();

        return SearchResultVO.builder()
                .query(query)
                .total(resultPage.getTotal())
                .page(page)
                .size(size)
                .hits(hits)
                .build();
    }
}
