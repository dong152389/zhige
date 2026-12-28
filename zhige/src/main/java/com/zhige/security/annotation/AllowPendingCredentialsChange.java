package com.zhige.security.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记在管理员尚未完成首次默认账号、邮箱与密码修改前仍允许调用的认证接口。
 * <p>
 * 仅应用于查询当前用户资料、提交首次安全凭证修改及退出登录等必要接口，其余受保护接口均会被拦截拒绝。
 */
@Documented
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface AllowPendingCredentialsChange {
}
