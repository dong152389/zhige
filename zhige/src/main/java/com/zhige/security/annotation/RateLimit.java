package com.zhige.security.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口访问频率限流注解。
 * <p>
 * 标注于控制器方法上，由 {@code AuthInterceptor} 按客户端 IP 和时间窗口执行 Redis 限流校验。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RateLimit {

    /**
     * 限流业务键前缀；留空时默认使用“HTTP 方法:请求路径”。
     *
     * @return 限流键前缀
     */
    String key() default "";

    /**
     * 单个时间窗口内允许的最大请求次数。
     *
     * @return 最大请求数
     */
    int maxRequests() default 10;

    /**
     * 限流统计时间窗口长度（单位：秒）。
     *
     * @return 窗口秒数
     */
    int windowSeconds() default 60;
}
