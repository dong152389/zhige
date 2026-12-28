package com.zhige.module.auth.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.auth.dto.LoginRequest;
import com.zhige.module.auth.dto.LogoutRequest;
import com.zhige.module.auth.dto.RefreshRequest;
import com.zhige.module.auth.vo.AuthTokenVO;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import com.zhige.module.user.vo.UserProfileVO;
import com.zhige.security.BanService;
import com.zhige.security.JwtTokenService;
import com.zhige.security.RateLimitService;
import com.zhige.security.RefreshTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Locale;

/**
 * 认证授权核心业务服务。
 * <p>
 * 负责登录限流与密码校验、账号封禁检测、JWT 访问令牌签发以及 Redis 刷新令牌轮换与吊销。
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper sysUserMapper;
    private final JwtTokenService jwtTokenService;
    private final RefreshTokenService refreshTokenService;
    private final BanService banService;
    private final RateLimitService rateLimitService;

    /**
     * 校验账号密码并签发双令牌凭证。
     *
     * @param request  登录请求参数
     * @param clientIp 客户端 IP 地址，用于防爆破限流
     * @return 新签发的访问令牌、刷新令牌及用户信息
     * @throws BizException 当触发限流、账号或密码错误或账号被封禁时抛出
     */
    public AuthTokenVO login(LoginRequest request, String clientIp) {
        String account = StrUtil.trim(request.getAccount());
        String accountLower = account.toLowerCase(Locale.ROOT);
        rateLimitService.checkAndConsume("auth:login:ip:" + clientIp, 20, 60);
        rateLimitService.checkAndConsume("auth:login:account:" + accountLower, 10, 60);

        SysUser user = sysUserMapper.selectOne(new LambdaQueryWrapperX<SysUser>()
                .eq(SysUser::getUsername, account)
                .or()
                .eq(SysUser::getEmail, accountLower)
                .last("LIMIT 1"));
        if (user == null || !BCrypt.checkpw(request.getPassword(), user.getPasswordHash())) {
            throw new BizException(ErrorCodeConstants.LOGIN_CREDENTIALS_INVALID);
        }
        assertNotBanned(user);
        return issueTokens(user);
    }

    /**
     * 校验刷新令牌并执行令牌轮换，返回新的访问令牌与刷新令牌。
     *
     * @param request 刷新令牌请求参数
     * @return 轮换后的新令牌凭证及用户信息
     * @throws BizException 当刷新令牌无效、用户不存在或账号已被封禁时抛出
     */
    public AuthTokenVO refresh(RefreshRequest request) {
        String oldToken = StrUtil.trim(request.getRefreshToken());
        Long userId = refreshTokenService.getUserId(oldToken);
        if (userId == null) {
            throw new BizException(ErrorCodeConstants.REFRESH_TOKEN_INVALID);
        }

        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            refreshTokenService.revoke(oldToken);
            throw new BizException(ErrorCodeConstants.REFRESH_TOKEN_INVALID);
        }
        if (isUserBanned(user)) {
            refreshTokenService.revokeAllForUser(user.getId());
            throw new BizException(ErrorCodeConstants.ACCOUNT_BANNED);
        }

        String newRefreshToken = refreshTokenService.rotate(oldToken, user.getId());
        String accessToken = jwtTokenService.createAccessToken(
                user.getId(),
                user.getUsername(),
                user.getRole(),
                Boolean.TRUE.equals(user.getMustChangeCredentials()));
        return AuthTokenVO.builder()
                .accessToken(accessToken)
                .refreshToken(newRefreshToken)
                .expiresIn(jwtTokenService.getAccessTokenExpiresInSeconds())
                .user(UserProfileVO.fromEntity(user))
                .build();
    }

    /**
     * 吊销请求中携带的刷新令牌以完成注销。
     *
     * @param request 可选的注销请求参数，为空或未携带令牌时直接忽略
     */
    public void logout(LogoutRequest request) {
        if (request != null && StrUtil.isNotBlank(request.getRefreshToken())) {
            refreshTokenService.revoke(request.getRefreshToken());
        }
    }

    /**
     * 为指定用户签发新的访问令牌与刷新令牌对。
     *
     * @param user 目标用户实体
     * @return 封装后的双令牌响应对象
     */
    private AuthTokenVO issueTokens(SysUser user) {
        String accessToken = jwtTokenService.createAccessToken(
                user.getId(),
                user.getUsername(),
                user.getRole(),
                Boolean.TRUE.equals(user.getMustChangeCredentials()));
        String refreshToken = refreshTokenService.issue(user.getId());
        return AuthTokenVO.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .expiresIn(jwtTokenService.getAccessTokenExpiresInSeconds())
                .user(UserProfileVO.fromEntity(user))
                .build();
    }

    /**
     * 断言目标用户未处于禁用或封禁状态。
     *
     * @param user 待校验的用户实体
     * @throws BizException 当用户状态异常或存在于封禁名单时抛出
     */
    private void assertNotBanned(SysUser user) {
        if (isUserBanned(user)) {
            throw new BizException(ErrorCodeConstants.ACCOUNT_BANNED);
        }
    }

    /**
     * 判断用户是否被数据库禁用或存在于 Redis 封禁名单中。
     *
     * @param user 待检查的用户实体
     * @return 若用户已被封禁返回 {@code true}，否则返回 {@code false}
     */
    private boolean isUserBanned(SysUser user) {
        return !Integer.valueOf(1).equals(user.getStatus()) || banService.isBanned(user.getId());
    }
}
