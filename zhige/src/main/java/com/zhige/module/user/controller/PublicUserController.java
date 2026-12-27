package com.zhige.module.user.controller;

import com.zhige.common.api.Result;
import com.zhige.module.user.service.UserService;
import com.zhige.module.user.vo.PublicUserProfileVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/users")
@RequiredArgsConstructor
public class PublicUserController {

    private final UserService userService;

    @GetMapping("/{username}")
    public Result<PublicUserProfileVO> getPublicProfile(@PathVariable String username) {
        return Result.ok(userService.getPublicProfile(username));
    }
}
