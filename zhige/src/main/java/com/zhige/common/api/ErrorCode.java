package com.zhige.common.api;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 全站统一业务错误码枚举。
 * <p>
 * 定义业务状态码、默认提示信息以及对应的 HTTP 响应状态码。
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    OK(0, "ok", HttpStatus.OK),
    BAD_REQUEST(40001, "参数校验失败或非法操作", HttpStatus.BAD_REQUEST),
    UNAUTHORIZED(40101, "未登录或访问令牌已过期", HttpStatus.UNAUTHORIZED),
    REFRESH_TOKEN_INVALID(40102, "刷新令牌无效或已失效", HttpStatus.UNAUTHORIZED),
    FORBIDDEN(40301, "无操作权限或账号已被封禁", HttpStatus.FORBIDDEN),
    BOOK_PASSWORD_REQUIRED(40302, "BOOK_PASSWORD_REQUIRED", HttpStatus.FORBIDDEN),
    REGISTRATION_DISABLED(40303, "REGISTRATION_DISABLED", HttpStatus.FORBIDDEN),
    NOT_FOUND(40401, "资源不存在或已下架", HttpStatus.NOT_FOUND),
    TOO_MANY_REQUESTS(42901, "请求过于频繁，请稍后再试", HttpStatus.TOO_MANY_REQUESTS),
    INTERNAL_ERROR(50000, "系统内部错误", HttpStatus.INTERNAL_SERVER_ERROR);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;
}
