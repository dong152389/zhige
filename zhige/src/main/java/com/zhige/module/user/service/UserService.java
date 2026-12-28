package com.zhige.module.user.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.auth.vo.AuthTokenVO;
import com.zhige.module.user.dto.ChangePasswordRequest;
import com.zhige.module.user.dto.InitialCredentialsRequest;
import com.zhige.module.user.dto.UpdateProfileRequest;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import com.zhige.module.user.vo.UserProfileVO;
import com.zhige.security.JwtTokenService;
import com.zhige.security.RefreshTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * 用户资料与密码管理核心业务服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private static final String DEFAULT_ADMIN_USERNAME = "admin";
    private static final String DEFAULT_ADMIN_EMAIL = "admin@zhige.local";

    private final SysUserMapper sysUserMapper;
    private final RefreshTokenService refreshTokenService;
    private final JwtTokenService jwtTokenService;

    /**
     * 查询指定用户的个人资料视图对象。
     *
     * @param userId 目标用户 ID
     * @return 用户资料视图对象
     * @throws BizException 当用户不存在时抛出
     */
    public UserProfileVO getCurrentUserProfile(Long userId) {
        SysUser user = requireUser(userId);
        return UserProfileVO.fromEntity(user);
    }

    /**
     * 更新指定用户的昵称、个人简介与头像地址。
     *
     * @param userId  目标用户 ID
     * @param request 资料更新请求参数
     * @return 更新后的用户资料视图对象
     * @throws BizException 当用户不存在、昵称为空或头像地址协议非法时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public UserProfileVO updateProfile(Long userId, UpdateProfileRequest request) {
        SysUser user = requireUser(userId);

        String nickname = StrUtil.trim(request.getNickname());
        if (StrUtil.isBlank(nickname)) {
            throw new BizException(ErrorCodeConstants.USER_NICKNAME_REQUIRED);
        }
        String bio = request.getBio() == null ? user.getBio() : StrUtil.trim(request.getBio());
        String avatarUrl = user.getAvatarUrl();
        if (request.getAvatarUrl() != null) {
            avatarUrl = validateSafeAvatarUrl(StrUtil.trim(request.getAvatarUrl()));
        }

        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setNickname(nickname);
        update.setBio(bio == null ? "" : bio);
        update.setAvatarUrl(avatarUrl == null ? "" : avatarUrl);
        sysUserMapper.updateById(update);

        user.setNickname(update.getNickname());
        user.setBio(update.getBio());
        user.setAvatarUrl(update.getAvatarUrl());
        return UserProfileVO.fromEntity(user);
    }

    /**
     * 校验原密码并更新为新密码哈希，随后吊销该用户的全部刷新令牌。
     *
     * @param userId  目标用户 ID
     * @param request 修改密码请求参数
     * @throws BizException 当用户不存在或原密码不匹配时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(Long userId, ChangePasswordRequest request) {
        SysUser user = requireUser(userId);
        if (!BCrypt.checkpw(request.getOldPassword(), user.getPasswordHash())) {
            throw new BizException(ErrorCodeConstants.USER_OLD_PASSWORD_INCORRECT);
        }

        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setPasswordHash(BCrypt.hashpw(request.getNewPassword()));
        sysUserMapper.updateById(update);

        refreshTokenService.revokeAllForUser(userId);
    }

    /**
     * 完成首次登录后的强制安全凭证修改（一次性修改用户名、邮箱与密码），并签发新的双令牌会话。
     *
     * @param userId  当前登录用户 ID
     * @param request 首次凭证修改请求参数
     * @return 更新凭证后重新签发的双令牌与最新用户资料
     * @throws BizException 当用户不存在、已完成初始化、当前密码错误、仍使用默认凭证、新旧密码相同或账号/邮箱冲突时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public AuthTokenVO completeInitialCredentials(Long userId, InitialCredentialsRequest request) {
        SysUser user = requireUser(userId);
        if (!Boolean.TRUE.equals(user.getMustChangeCredentials())) {
            throw new BizException(ErrorCodeConstants.USER_INITIAL_SETUP_ALREADY_DONE);
        }
        if (!BCrypt.checkpw(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new BizException(ErrorCodeConstants.USER_OLD_PASSWORD_INCORRECT);
        }

        String newUsername = StrUtil.trim(request.getUsername());
        String newEmail = StrUtil.trim(request.getEmail()).toLowerCase(Locale.ROOT);
        String newPassword = request.getNewPassword();

        if (DEFAULT_ADMIN_USERNAME.equalsIgnoreCase(newUsername)
                || newUsername.equalsIgnoreCase(user.getUsername())) {
            throw new BizException(ErrorCodeConstants.USER_USERNAME_MUST_CHANGE);
        }
        if (DEFAULT_ADMIN_EMAIL.equalsIgnoreCase(newEmail)
                || newEmail.equalsIgnoreCase(user.getEmail())) {
            throw new BizException(ErrorCodeConstants.USER_EMAIL_MUST_CHANGE);
        }
        if (BCrypt.checkpw(newPassword, user.getPasswordHash())) {
            throw new BizException(ErrorCodeConstants.USER_NEW_PASSWORD_SAME_AS_OLD);
        }

        Long usernameCount = sysUserMapper.selectCount(new LambdaQueryWrapperX<SysUser>()
                .eq(SysUser::getUsername, newUsername)
                .ne(SysUser::getId, userId));
        if (usernameCount != null && usernameCount > 0) {
            throw new BizException(ErrorCodeConstants.USER_USERNAME_EXISTS);
        }

        Long emailCount = sysUserMapper.selectCount(new LambdaQueryWrapperX<SysUser>()
                .eq(SysUser::getEmail, newEmail)
                .ne(SysUser::getId, userId));
        if (emailCount != null && emailCount > 0) {
            throw new BizException(ErrorCodeConstants.USER_EMAIL_EXISTS);
        }

        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setUsername(newUsername);
        update.setEmail(newEmail);
        update.setPasswordHash(BCrypt.hashpw(newPassword));
        update.setMustChangeCredentials(false);
        sysUserMapper.updateById(update);

        user.setUsername(newUsername);
        user.setEmail(newEmail);
        user.setPasswordHash(update.getPasswordHash());
        user.setMustChangeCredentials(false);

        refreshTokenService.revokeAllForUser(userId);
        String accessToken = jwtTokenService.createAccessToken(user.getId(), user.getUsername(), user.getRole(), false);
        String refreshToken = refreshTokenService.issue(user.getId());
        log.info("管理员完成首次安全凭证初始化：userId={}, newUsername={}, newEmail={}",
                user.getId(), newUsername, newEmail);

        return AuthTokenVO.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .expiresIn(jwtTokenService.getAccessTokenExpiresInSeconds())
                .user(UserProfileVO.fromEntity(user))
                .build();
    }

    /**
     * 根据 ID 查询用户实体，若不存在则抛出业务异常。
     *
     * @param userId 目标用户 ID
     * @return 查询到的用户实体
     * @throws BizException 当用户不存在时抛出
     */
    private SysUser requireUser(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCodeConstants.USER_NOT_FOUND);
        }
        return user;
    }

    /**
     * 校验头像地址仅允许安全的相对路径或 HTTP/HTTPS 协议地址。
     *
     * @param url 待校验的头像 URL
     * @return 合法的头像地址（空串原样返回）
     * @throws BizException 当 URL 格式或协议不安全时抛出
     */
    private String validateSafeAvatarUrl(String url) {
        if (StrUtil.isBlank(url)) {
            return "";
        }
        String lower = url.toLowerCase(Locale.ROOT);
        boolean safe = (url.startsWith("/") && !url.startsWith("//"))
                || lower.startsWith("https://")
                || lower.startsWith("http://");
        if (!safe) {
            throw new BizException(ErrorCodeConstants.USER_AVATAR_URL_INVALID);
        }
        return url;
    }
}
