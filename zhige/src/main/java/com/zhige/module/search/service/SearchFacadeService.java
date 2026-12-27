package com.zhige.module.search.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.service.KbAccessService;
import com.zhige.module.search.vo.SearchResultVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SearchFacadeService {

    private final SearchService searchService;
    private final KbAccessService kbAccessService;

    public SearchResultVO searchPlaza(String query, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        if (StrUtil.isBlank(query)) {
            return SearchResultVO.empty("", safePage, safeSize);
        }
        return searchService.searchPlaza(query.trim(), safePage, safeSize);
    }

    public SearchResultVO searchBook(
            Long bookId,
            Long currentUserId,
            String bookAccessToken,
            String query,
            int page,
            int size
    ) {
        KbBook book = kbAccessService.requireActiveBook(bookId);
        // Strict permission isolation: verify read access BEFORE invoking SearchService.
        kbAccessService.assertCanRead(currentUserId, book, bookAccessToken);

        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        if (StrUtil.isBlank(query)) {
            return SearchResultVO.empty("", safePage, safeSize);
        }
        return searchService.searchBook(bookId, query.trim(), safePage, safeSize);
    }
}
