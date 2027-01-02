package com.zhige.module.user.vo;

import com.zhige.module.user.entity.SysUser;
import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "用户个人资料响应视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserProfileVO {

    /**
     * 用户 ID（雪花主键序列化为字符串）。
     */
    @Schema(description = "用户 ID（雪花主键序列化为字符串）", example = "1880000000000000001")
    private String id;

    /**
     * 登录用户名。
     */
    @Schema(description = "登录用户名", example = "admin")
    private String username;

    /**
     * 绑定邮箱地址。
     */
    @Schema(description = "绑定邮箱地址", example = "owner@example.com")
    private String email;

    /**
     * 展示昵称。
     */
    @Schema(description = "展示昵称", example = "知阁站长")
    private String nickname;

    /**
     * 头像图片访问地址。
     */
    @Schema(description = "头像图片访问地址", example = "/api/v1/files/avatar.png")
    private String avatarUrl;

    /**
     * 个人简介。
     */
    @Schema(description = "个人简介", example = "记录技术沉淀与工程实践")
    private String bio;

    /**
     * 用户角色标识。
     */
    @Schema(description = "用户角色标识", example = "ADMIN")
    private String role;

    /**
     * 账号状态编码（如 1 表示正常启用）。
     */
    @Schema(description = "账号状态编码（如 1 表示正常启用）", example = "1")
    private Integer status;

    /**
     * 是否需要首次登录后强制修改默认凭据。
     */
    @Schema(description = "是否需要首次登录后强制修改默认凭据", example = "false")
    private boolean mustChangeCredentials;

    /**
     * 账号创建时间。
     */
    @Schema(description = "账号创建时间", example = "2026-01-15T10:30:00")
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
