package com.zhige.module.recycle.controller;

import com.zhige.common.api.Result;
import com.zhige.module.recycle.dto.RecycleActionRequest;
import com.zhige.module.recycle.service.RecycleService;
import com.zhige.module.recycle.vo.RecycleBinVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAuth;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recycle")
@RequireAuth
@RequiredArgsConstructor
public class RecycleController {

    private final RecycleService recycleService;

    @GetMapping
    public Result<RecycleBinVO> getRecycleBin() {
        return Result.ok(recycleService.getRecycleBin(UserContext.requireUserId()));
    }

    @PostMapping("/restore")
    public Result<Void> restore(@Valid @RequestBody RecycleActionRequest request) {
        recycleService.restore(UserContext.requireUserId(), request);
        return Result.ok();
    }

    @DeleteMapping("/purge")
    public Result<Void> purge(
            @RequestParam String itemType,
            @RequestParam String itemId
    ) {
        recycleService.purge(UserContext.requireUserId(), itemType, itemId);
        return Result.ok();
    }
}
