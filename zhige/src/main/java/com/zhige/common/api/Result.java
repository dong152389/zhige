package com.zhige.common.api;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 统一 REST API 响应包装类。
 *
 * @param <T> 业务响应载荷类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Result<T> {

    private int code;
    private String message;
    private T data;
    private long timestamp;

    /**
     * 构建不携带数据的成功响应。
     *
     * @param <T> 响应载荷类型
     * @return 成功响应对象
     */
    public static <T> Result<T> ok() {
        return ok(null);
    }

    /**
     * 构建携带业务数据的成功响应。
     *
     * @param data 业务响应数据
     * @param <T>  响应载荷类型
     * @return 成功响应对象
     */
    public static <T> Result<T> ok(T data) {
        return new Result<>(ErrorCode.OK.getCode(), ErrorCode.OK.getMessage(), data, System.currentTimeMillis());
    }

    /**
     * 根据错误码构建默认消息的失败响应。
     *
     * @param errorCode 业务错误码枚举
     * @param <T>       响应载荷类型
     * @return 失败响应对象
     */
    public static <T> Result<T> fail(ErrorCode errorCode) {
        return fail(errorCode, errorCode.getMessage(), null);
    }

    /**
     * 根据错误码和自定义提示构建失败响应。
     *
     * @param errorCode 业务错误码枚举
     * @param message   自定义错误提示信息
     * @param <T>       响应载荷类型
     * @return 失败响应对象
     */
    public static <T> Result<T> fail(ErrorCode errorCode, String message) {
        return fail(errorCode, message, null);
    }

    /**
     * 根据错误码、自定义提示及附加数据构建失败响应。
     *
     * @param errorCode 业务错误码枚举
     * @param message   自定义错误提示信息
     * @param data      附加错误上下文数据
     * @param <T>       响应载荷类型
     * @return 失败响应对象
     */
    public static <T> Result<T> fail(ErrorCode errorCode, String message, T data) {
        return new Result<>(errorCode.getCode(), message, data, System.currentTimeMillis());
    }

    /**
     * 根据数值状态码和提示信息构建失败响应。
     *
     * @param code    业务状态码
     * @param message 错误提示信息
     * @param <T>     响应载荷类型
     * @return 失败响应对象
     */
    public static <T> Result<T> fail(int code, String message) {
        return new Result<>(code, message, null, System.currentTimeMillis());
    }
}
