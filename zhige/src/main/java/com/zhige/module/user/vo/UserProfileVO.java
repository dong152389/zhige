package com.zhige.module.user.vo;

import com.zhige.module.user.entity.SysUser;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 对外返回的用户个人资料视图对象。
 * <p>
 * 雪花主键序列化为字符串，且不包含密码哈希等敏感字段。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserProfileVO {

    private String id;
    private String username;
    private String email;
    private String nickname;
    private String avatarUrl;
    private String bio;
    private String role;
    private Integer status;
    private boolean mustChangeCredentials;
    private LocalDateTime createdAt;

    /**
     * 将用户持久化实体转换为脱敏后的资料视图对象。
     *
     * @param user 用户持久化实体
     * @return 脱敏后的用户资料视图对象
     */
    public static UserProfileVO fromEntity(SysUser user) {
        return UserProfileVO.builder()
                .id(user.getId() == null ? null : String.valueOf(user.getId()))
                .username(user.getUsername())
                .email(user.getEmail())
                .nickname(user.getNickname())
                .avatarUrl(user.getAvatarUrl() == null ? "" : user.getAvatarUrl())
                .bio(user.getBio() == null ? "" : user.getBio())
                .role(user.getRole())
                .status(user.getStatus())
                .mustChangeCredentials(Boolean.TRUE.equals(user.getMustChangeCredentials()))
                .createdAt(user.getCreatedAt())
                .build();
    }
}
