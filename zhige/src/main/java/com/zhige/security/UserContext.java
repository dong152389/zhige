package com.zhige.security;

import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;

public final class UserContext {

    private static final ThreadLocal<UserPrincipal> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(UserPrincipal principal) {
        if (principal == null) {
            HOLDER.remove();
        } else {
            HOLDER.set(principal);
        }
    }

    public static UserPrincipal get() {
        return HOLDER.get();
    }

    public static Long getUserId() {
        UserPrincipal principal = HOLDER.get();
        return principal == null ? null : principal.userId();
    }

    public static UserPrincipal requireUser() {
        UserPrincipal principal = HOLDER.get();
        if (principal == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return principal;
    }

    public static Long requireUserId() {
        return requireUser().userId();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
