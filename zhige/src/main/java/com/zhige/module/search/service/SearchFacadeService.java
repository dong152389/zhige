package com.zhige.module.search.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.module.search.vo.SearchResultVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SearchFacadeService {

    private final SearchService searchService;

    public SearchResultVO search(String query, boolean includePrivate, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        if (StrUtil.isBlank(query)) {
            return SearchResultVO.empty("", safePage, safeSize);
        }
        return searchService.search(query.trim(), includePrivate, safePage, safeSize);
    }
}
