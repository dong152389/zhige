package com.zhige.module.plaza.controller;

import com.zhige.common.api.PageVO;
import com.zhige.common.api.Result;
import com.zhige.module.plaza.service.PlazaService;
import com.zhige.module.plaza.vo.PlazaBookVO;
import com.zhige.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/plaza")
@RequiredArgsConstructor
public class PlazaController {

    private final PlazaService plazaService;

    @GetMapping("/books")
    public Result<PageVO<PlazaBookVO>> listBooks(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "12") long size,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "featured") String sort,
            @RequestParam(required = false) String keyword
    ) {
        return Result.ok(plazaService.listBooks(page, size, category, sort, keyword, UserContext.getUserId()));
    }
}
