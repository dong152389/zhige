package com.zhige.module.search.controller;

import com.zhige.common.api.Result;
import com.zhige.module.kb.constant.KbConstants;
import com.zhige.module.search.service.SearchFacadeService;
import com.zhige.module.search.vo.SearchResultVO;
import com.zhige.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
public class SearchController {

    private final SearchFacadeService searchFacadeService;

    @GetMapping("/plaza")
    public Result<SearchResultVO> searchPlaza(
            @RequestParam(name = "q", defaultValue = "") String query,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return Result.ok(searchFacadeService.searchPlaza(query, page, size));
    }

    @GetMapping("/books/{bookId}")
    public Result<SearchResultVO> searchBook(
            @PathVariable Long bookId,
            @RequestParam(name = "q", defaultValue = "") String query,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestHeader(value = KbConstants.BOOK_ACCESS_TOKEN_HEADER, required = false) String bookAccessToken
    ) {
        return Result.ok(searchFacadeService.searchBook(
                bookId,
                UserContext.getUserId(),
                bookAccessToken,
                query,
                page,
                size
        ));
    }
}
