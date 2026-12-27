package com.zhige.module.admin.controller;

import com.zhige.common.api.PageVO;
import com.zhige.common.api.Result;
import com.zhige.module.admin.dto.UpdateBookGovernanceRequest;
import com.zhige.module.admin.dto.UpdateConfigRequest;
import com.zhige.module.admin.dto.UpdateUserStatusRequest;
import com.zhige.module.admin.service.AdminService;
import com.zhige.module.admin.service.SysConfigService;
import com.zhige.module.admin.vo.AdminBookVO;
import com.zhige.module.admin.vo.AdminUserVO;
import com.zhige.module.admin.vo.SysConfigVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAdmin;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
@RequireAdmin
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final SysConfigService sysConfigService;

    @GetMapping("/users")
    public Result<PageVO<AdminUserVO>> listUsers(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status) {
        return Result.ok(adminService.listUsers(page, size, keyword, status));
    }

    @PutMapping("/users/{userId}/status")
    public Result<Void> updateUserStatus(
            @PathVariable Long userId,
            @Valid @RequestBody UpdateUserStatusRequest request) {
        adminService.updateUserStatus(UserContext.requireUserId(), userId, request.getStatus());
        return Result.ok();
    }

    @GetMapping("/config")
    public Result<List<SysConfigVO>> getConfig() {
        return Result.ok(sysConfigService.listAll());
    }

    @PutMapping("/config")
    public Result<List<SysConfigVO>> updateConfig(@Valid @RequestBody UpdateConfigRequest request) {
        return Result.ok(sysConfigService.updateConfigs(request));
    }

    @GetMapping("/books")
    public Result<PageVO<AdminBookVO>> listBooks(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String auditStatus,
            @RequestParam(required = false) String visibility
    ) {
        return Result.ok(adminService.listBooks(page, size, keyword, auditStatus, visibility));
    }

    @PutMapping("/books/{bookId}/governance")
    public Result<AdminBookVO> updateBookGovernance(
            @PathVariable Long bookId,
            @Valid @RequestBody UpdateBookGovernanceRequest request
    ) {
        return Result.ok(adminService.updateBookGovernance(bookId, request));
    }
}
