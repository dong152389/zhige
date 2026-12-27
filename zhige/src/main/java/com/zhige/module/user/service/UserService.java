package com.zhige.module.user.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.user.dto.ChangePasswordRequest;
import com.zhige.module.user.dto.UpdateProfileRequest;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import com.zhige.module.user.vo.UserProfileVO;
import com.zhige.security.RefreshTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class UserService {

    private final SysUserMapper sysUserMapper;
    private final RefreshTokenService refreshTokenService;

    public UserProfileVO getCurrentUserProfile(Long userId) {
        SysUser user = requireUser(userId);
        return UserProfileVO.fromEntity(user);
    }

    @Transactional(rollbackFor = Exception.class)
    public UserProfileVO updateProfile(Long userId, UpdateProfileRequest request) {
        SysUser user = requireUser(userId);

        String nickname = StrUtil.trim(request.getNickname());
        if (StrUtil.isBlank(nickname)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "昵称不能为空");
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

    @Transactional(rollbackFor = Exception.class)
    public void changePassword(Long userId, ChangePasswordRequest request) {
        SysUser user = requireUser(userId);
        if (!BCrypt.checkpw(request.getOldPassword(), user.getPasswordHash())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "原密码不正确");
        }

        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setPasswordHash(BCrypt.hashpw(request.getNewPassword()));
        sysUserMapper.updateById(update);

        refreshTokenService.revokeAllForUser(userId);
    }

    private SysUser requireUser(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        return user;
    }

    private String validateSafeAvatarUrl(String url) {
        if (StrUtil.isBlank(url)) {
            return "";
        }
        String lower = url.toLowerCase(Locale.ROOT);
        boolean safe = (url.startsWith("/") && !url.startsWith("//"))
                || lower.startsWith("https://")
                || lower.startsWith("http://");
        if (!safe) {
            throw new BizException(ErrorCode.BAD_REQUEST, "头像地址格式不合法");
        }
        return url;
    }
}
