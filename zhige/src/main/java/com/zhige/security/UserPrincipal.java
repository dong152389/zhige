package com.zhige.security;

/**
 * 已认证用户的轻量级身份主体记录。
 *
 * @param userId                用户主键 ID
 * @param username              登录用户名
 * @param role                  用户角色标识
 * @param mustChangeCredentials 是否仍需完成首次默认账号、邮箱与密码修改
 */
public record UserPrincipal(Long userId, String username, String role, boolean mustChangeCredentials) {

    /**
     * 构造默认已完成初始化的用户身份主体。
     *
     * @param userId   用户主键 ID
     * @param username 登录用户名
     * @param role     用户角色标识
     */
    public UserPrincipal(Long userId, String username, String role) {
        this(userId, username, role, false);
    }

    /**
     * 判断当前用户是否具备管理员角色。
     *
     * @return 若角色为 {@code ADMIN} 则返回 {@code true}，否则返回 {@code false}
     */
    public boolean isAdmin() {
        return "ADMIN".equals(role);
    }
}
