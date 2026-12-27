package com.zhige.module.user.vo;

import com.zhige.module.user.entity.SysUser;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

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
    private LocalDateTime createdAt;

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
                .createdAt(user.getCreatedAt())
                .build();
    }
}
