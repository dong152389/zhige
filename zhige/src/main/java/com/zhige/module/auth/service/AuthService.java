package com.zhige.module.auth.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.admin.service.SysConfigService;
import com.zhige.module.auth.dto.LoginRequest;
import com.zhige.module.auth.dto.LogoutRequest;
import com.zhige.module.auth.dto.RefreshRequest;
import com.zhige.module.auth.dto.RegisterRequest;
import com.zhige.module.auth.dto.SendCodeRequest;
import com.zhige.module.auth.vo.AuthTokenVO;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import com.zhige.module.user.vo.UserProfileVO;
import com.zhige.security.BanService;
import com.zhige.security.JwtTokenService;
import com.zhige.security.RateLimitService;
import com.zhige.security.RefreshTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper sysUserMapper;
    private final SysConfigService sysConfigService;
    private final EmailCodeService emailCodeService;
    private final JwtTokenService jwtTokenService;
    private final RefreshTokenService refreshTokenService;
    private final BanService banService;
    private final RateLimitService rateLimitService;

    public void sendCode(SendCodeRequest request, String clientIp) {
        assertRegistrationEnabled();
        String email = normalizeEmail(request.getEmail());
        rateLimitService.checkAndConsume("auth:send_code:ip:" + clientIp, 10, 60);
        rateLimitService.checkAndConsume("auth:send_code:email:" + email, 1, 60);

        Long existingCount = sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getEmail, email));
        if (existingCount != null && existingCount > 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该邮箱已被注册");
        }

        emailCodeService.generateAndSend(email);
    }

    @Transactional(rollbackFor = Exception.class)
    public AuthTokenVO register(RegisterRequest request) {
        assertRegistrationEnabled();

        String username = StrUtil.trim(request.getUsername());
        String email = normalizeEmail(request.getEmail());

        Long usernameCount = sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username));
        if (usernameCount != null && usernameCount > 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "用户名已被占用");
        }

        Long emailCount = sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getEmail, email));
        if (emailCount != null && emailCount > 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该邮箱已被注册");
        }

        emailCodeService.verifyAndConsume(email, request.getCode());

        SysUser user = SysUser.builder()
                .username(username)
                .email(email)
                .passwordHash(BCrypt.hashpw(request.getPassword()))
                .nickname(StrUtil.blankToDefault(StrUtil.trim(request.getNickname()), username))
                .avatarUrl("")
                .bio("")
                .role("USER")
                .status(1)
                .build();
        try {
            sysUserMapper.insert(user);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "用户名或邮箱已被注册");
        }

        return issueTokens(user);
    }

    public AuthTokenVO login(LoginRequest request, String clientIp) {
        String account = StrUtil.trim(request.getAccount());
        String accountLower = account.toLowerCase(Locale.ROOT);
        rateLimitService.checkAndConsume("auth:login:ip:" + clientIp, 20, 60);
        rateLimitService.checkAndConsume("auth:login:account:" + accountLower, 10, 60);

        SysUser user = sysUserMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, account)
                .or()
                .eq(SysUser::getEmail, accountLower)
                .last("LIMIT 1"));
        if (user == null || !BCrypt.checkpw(request.getPassword(), user.getPasswordHash())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "账号或密码错误");
        }
        assertNotBanned(user);
        return issueTokens(user);
    }

    public AuthTokenVO refresh(RefreshRequest request) {
        String oldToken = StrUtil.trim(request.getRefreshToken());
        Long userId = refreshTokenService.getUserId(oldToken);
        if (userId == null) {
            throw new BizException(ErrorCode.REFRESH_TOKEN_INVALID);
        }

        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            refreshTokenService.revoke(oldToken);
            throw new BizException(ErrorCode.REFRESH_TOKEN_INVALID);
        }
        if (isUserBanned(user)) {
            refreshTokenService.revokeAllForUser(user.getId());
            throw new BizException(ErrorCode.FORBIDDEN, "账号已被封禁");
        }

        String newRefreshToken = refreshTokenService.rotate(oldToken, user.getId());
        String accessToken = jwtTokenService.createAccessToken(user.getId(), user.getUsername(), user.getRole());
        return AuthTokenVO.builder()
                .accessToken(accessToken)
                .refreshToken(newRefreshToken)
                .expiresIn(jwtTokenService.getAccessTokenExpiresInSeconds())
                .user(UserProfileVO.fromEntity(user))
                .build();
    }

    public void logout(LogoutRequest request) {
        if (request != null && StrUtil.isNotBlank(request.getRefreshToken())) {
            refreshTokenService.revoke(request.getRefreshToken());
        }
    }

    private AuthTokenVO issueTokens(SysUser user) {
        String accessToken = jwtTokenService.createAccessToken(user.getId(), user.getUsername(), user.getRole());
        String refreshToken = refreshTokenService.issue(user.getId());
        return AuthTokenVO.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .expiresIn(jwtTokenService.getAccessTokenExpiresInSeconds())
                .user(UserProfileVO.fromEntity(user))
                .build();
    }

    private void assertRegistrationEnabled() {
        if (!sysConfigService.isRegistrationEnabled()) {
            throw new BizException(ErrorCode.REGISTRATION_DISABLED, "管理员已关闭新用户注册");
        }
    }

    private void assertNotBanned(SysUser user) {
        if (isUserBanned(user)) {
            throw new BizException(ErrorCode.FORBIDDEN, "账号已被封禁");
        }
    }

    private boolean isUserBanned(SysUser user) {
        return !Integer.valueOf(1).equals(user.getStatus()) || banService.isBanned(user.getId());
    }

    private String normalizeEmail(String email) {
        return StrUtil.trim(email).toLowerCase(Locale.ROOT);
    }
}
