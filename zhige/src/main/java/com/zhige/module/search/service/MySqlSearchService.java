package com.zhige.module.search.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.common.util.SqlLikeUtils;
import com.zhige.module.doc.constant.DocConstants;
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
    public SearchResultVO search(String query, boolean includePrivate, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        String trimmedQuery = StrUtil.trimToEmpty(query);
        if (trimmedQuery.isEmpty()) {
            return SearchResultVO.empty("", safePage, safeSize);
        }

        Page<SearchDocRow> resultPage = searchMapper.searchDocs(
                new Page<>(safePage, safeSize),
                SqlLikeUtils.escape(trimmedQuery),
                includePrivate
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
                            .slug(StrUtil.nullToEmpty(row.getDocSlug()))
                            .title(StrUtil.nullToEmpty(row.getTitle()))
                            .snippet(MarkdownPlainTextExtractor.extractSnippet(plainText, query))
                            .visibility(StrUtil.blankToDefault(row.getVisibility(), DocConstants.VISIBILITY_PUBLIC))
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
