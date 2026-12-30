package com.zhige.security;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;

/**
 * 基于 {@link ThreadLocal} 的当前请求用户上下文工具类。
 * <p>
 * 由 {@link AuthInterceptor} 在请求进入时写入并在请求结束时清理。
 */
public final class UserContext {

    private static final ThreadLocal<UserPrincipal> HOLDER = new ThreadLocal<>();

    /**
     * 私有构造方法，防止上下文工具类被实例化。
     */
    private UserContext() {
    }

    /**
     * 绑定当前线程的用户身份主体；传入 {@code null} 时等效于清理上下文。
     *
     * @param principal 当前请求已认证的用户主体
     */
    public static void set(UserPrincipal principal) {
        if (principal == null) {
            HOLDER.remove();
        } else {
            HOLDER.set(principal);
        }
    }

    /**
     * 获取当前线程绑定的用户身份主体。
     *
     * @return 当前用户主体；未登录时返回 {@code null}
     */
    public static UserPrincipal get() {
        return HOLDER.get();
    }

    /**
     * 获取当前登录用户的 ID。
     *
     * @return 当前用户 ID；未登录时返回 {@code null}
     */
    public static Long getUserId() {
        UserPrincipal principal = HOLDER.get();
        return principal == null ? null : principal.userId();
    }

    /**
     * 判断当前线程绑定的登录用户是否具备管理员角色。
     *
     * @return 当前已登录且角色为 {@code ADMIN} 时返回 {@code true}，否则返回 {@code false}
     */
    public static boolean isAdmin() {
        UserPrincipal principal = HOLDER.get();
        return principal != null && principal.isAdmin();
    }

    /**
     * 获取当前已登录的用户主体，未登录时直接抛出未授权异常。
     *
     * @return 当前已认证用户主体
     * @throws BizException 当当前线程不存在已认证用户时抛出
     */
    public static UserPrincipal requireUser() {
        UserPrincipal principal = HOLDER.get();
        if (principal == null) {
            throw new BizException(ErrorCodeConstants.UNAUTHORIZED);
        }
        return principal;
    }

    /**
     * 获取当前已登录用户的 ID，未登录时直接抛出未授权异常。
     *
     * @return 当前已认证用户 ID
     * @throws BizException 当当前线程不存在已认证用户时抛出
     */
    public static Long requireUserId() {
        return requireUser().userId();
    }

    /**
     * 清理当前线程的用户身份上下文，防止线程池复用造成数据泄露。
     */
    public static void clear() {
        HOLDER.remove();
    }
}
