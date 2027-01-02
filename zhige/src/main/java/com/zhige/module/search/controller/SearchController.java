package com.zhige.module.search.controller;

import com.zhige.common.api.Result;
import com.zhige.module.search.service.SearchFacadeService;
import com.zhige.module.search.vo.SearchResultVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAuth;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 全文检索接口控制器（强制登录后访问，禁止未登录查询标题与摘要片段）。
 */
@Tag(name = "全文检索", description = "站内已发布文档全文检索接口")
@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
public class SearchController {

    private final SearchFacadeService searchFacadeService;

    /**
     * 按关键词分页检索已发布文档（需登录后访问）。
     *
     * @param query 检索关键词
     * @param page  页码（从 1 开始）
     * @param size  每页条数
     * @return 检索结果分页视图对象
     */
    @Operation(summary = "按关键词分页检索文档")
    @RequireAuth
    @GetMapping
    public Result<SearchResultVO> search(
            @Parameter(description = "检索关键词", example = "Spring Boot")
            @RequestParam(name = "q", defaultValue = "") String query,
            @Parameter(description = "页码（从 1 开始），默认 1", example = "1")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页条数，默认 10", example = "10")
            @RequestParam(defaultValue = "10") int size
    ) {
        boolean includePrivate = UserContext.isAdmin();
        return Result.ok(searchFacadeService.search(query, includePrivate, page, size));
    }
}
