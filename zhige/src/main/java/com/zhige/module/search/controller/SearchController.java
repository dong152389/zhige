package com.zhige.module.search.controller;

import com.zhige.common.api.Result;
import com.zhige.module.search.service.SearchFacadeService;
import com.zhige.module.search.vo.SearchResultVO;
import com.zhige.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
public class SearchController {

    private final SearchFacadeService searchFacadeService;

    @GetMapping
    public Result<SearchResultVO> search(
            @RequestParam(name = "q", defaultValue = "") String query,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        boolean includePrivate = UserContext.getUserId() != null;
        return Result.ok(searchFacadeService.search(query, includePrivate, page, size));
    }
}
