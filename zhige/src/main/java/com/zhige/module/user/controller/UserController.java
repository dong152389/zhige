package com.zhige.module.user.controller;

import com.zhige.common.api.Result;
import com.zhige.module.auth.vo.AuthTokenVO;
import com.zhige.module.user.dto.ChangePasswordRequest;
import com.zhige.module.user.dto.InitialCredentialsRequest;
import com.zhige.module.user.dto.UpdateProfileRequest;
import com.zhige.module.user.service.UserService;
import com.zhige.module.user.vo.UserProfileVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.AllowPendingCredentialsChange;
import com.zhige.security.annotation.RequireAuth;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 当前登录用户资料管理接口控制器。
 * <p>
 * 提供个人信息查询、基础资料更新及登录密码修改能力。
 */
@Tag(name = "用户资料", description = "当前登录用户资料查询、更新与密码管理接口")
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /**
     * 获取当前登录用户的个人资料。
     *
     * @return 当前用户资料视图对象
     */
    @Operation(summary = "获取当前用户资料")
    @RequireAuth
    @AllowPendingCredentialsChange
    @GetMapping("/me")
    public Result<UserProfileVO> getMe() {
        return Result.ok(userService.getCurrentUserProfile(UserContext.requireUserId()));
    }

    /**
     * 完成首次登录后的强制账号、邮箱与密码修改，并签发全新双令牌会话。
     *
     * @param request 首次安全凭证修改请求参数
     * @return 更新后的双令牌与用户资料视图对象
     */
    @Operation(summary = "首次登录修改初始凭证")
    @RequireAuth
    @AllowPendingCredentialsChange
    @PutMapping("/me/initial-credentials")
    public Result<AuthTokenVO> completeInitialCredentials(@Valid @RequestBody InitialCredentialsRequest request) {
        return Result.ok(userService.completeInitialCredentials(UserContext.requireUserId(), request));
    }

    /**
     * 更新当前登录用户的昵称、简介或头像地址。
     *
     * @param request 用户资料更新请求参数
     * @return 更新后的用户资料视图对象
     */
    @Operation(summary = "更新当前用户资料")
    @RequireAuth
    @PutMapping("/me")
    public Result<UserProfileVO> updateMe(@Valid @RequestBody UpdateProfileRequest request) {
        return Result.ok(userService.updateProfile(UserContext.requireUserId(), request));
    }

    /**
     * 修改当前登录用户的密码，并吊销其全部现有刷新令牌。
     *
     * @param request 修改密码请求参数
     * @return 空成功响应
     */
    @Operation(summary = "修改当前用户密码")
    @RequireAuth
    @PutMapping("/me/password")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(UserContext.requireUserId(), request);
        return Result.ok();
    }
}
