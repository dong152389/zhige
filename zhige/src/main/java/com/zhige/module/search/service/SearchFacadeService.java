package com.zhige.module.search.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.module.search.vo.SearchResultVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 检索门面服务，统一规范化分页参数与空白关键词短路逻辑并委托给底层检索实现。
 */
@Service
@RequiredArgsConstructor
public class SearchFacadeService {

    private final SearchService searchService;

    /**
     * 校验分页参数与关键词后执行文档检索。
     *
     * @param query          检索关键词
     * @param includePrivate 是否允许检索私密文档
     * @param page           页码（从 1 开始，最小修正为 1）
     * @param size           每页条数（限制在 {@code [1, 50]} 区间）
     * @return 检索结果分页视图对象
     */
    public SearchResultVO search(String query, boolean includePrivate, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        if (StrUtil.isBlank(query)) {
            return SearchResultVO.empty("", safePage, safeSize);
        }
        return searchService.search(query.trim(), includePrivate, safePage, safeSize);
    }
}
