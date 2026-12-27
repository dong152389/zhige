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

@RestController
@RequestMapping("/api/progress")
@RequiredArgsConstructor
public class ReadProgressController {

    private final ReadProgressService readProgressService;

    @RequireAuth
    @PutMapping("/{docId}")
    public Result<ReadProgressItemVO> upsertProgress(
            @PathVariable Long docId,
            @Valid @RequestBody UpsertReadProgressRequest request
    ) {
        return Result.ok(readProgressService.upsertProgress(UserContext.requireUserId(), docId, request));
    }

    @RequireAuth
    @GetMapping("/summary")
    public Result<ReadProgressSummaryVO> getSummary() {
        return Result.ok(readProgressService.getSummary(UserContext.requireUserId()));
    }
}
