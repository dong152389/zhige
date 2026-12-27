package com.zhige.module.progress.controller;

import com.zhige.common.api.Result;
import com.zhige.module.progress.dto.UpsertReadProgressRequest;
import com.zhige.module.progress.service.ReadProgressService;
import com.zhige.module.progress.vo.ReadProgressItemVO;
import com.zhige.module.progress.vo.ReadProgressSummaryVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAuth;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 阅读进度接口控制器，负责上报用户单篇文档阅读进度与查询阅读统计摘要。
 */
@RestController
@RequestMapping("/api/progress")
@RequiredArgsConstructor
public class ReadProgressController {

    private final ReadProgressService readProgressService;

    /**
     * 新增或更新当前登录用户对指定文档的阅读进度记录。
     *
     * @param docId   文档节点 ID
     * @param request 阅读进度上报请求体
     * @return 更新后的单篇阅读进度明细
     */
    @RequireAuth
    @PutMapping("/{docId}")
    public Result<ReadProgressItemVO> upsertProgress(
            @PathVariable Long docId,
            @Valid @RequestBody UpsertReadProgressRequest request
    ) {
        return Result.ok(readProgressService.upsertProgress(UserContext.requireUserId(), docId, request));
    }

    /**
     * 获取当前登录用户的全局阅读进度摘要、最近阅读及顶层栏目进度。
     *
     * @return 阅读进度统计摘要视图对象
     */
    @RequireAuth
    @GetMapping("/summary")
    public Result<ReadProgressSummaryVO> getSummary() {
        return Result.ok(readProgressService.getSummary(UserContext.requireUserId()));
    }
}
