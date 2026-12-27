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
        return new Result<>(ErrorCodeConstants.OK.getCode(), ErrorCodeConstants.OK.getMsg(), data, System.currentTimeMillis());
    }

    /**
     * 根据错误码对象构建失败响应。
     *
     * @param errorCode 业务错误码对象
     * @param <T>       响应载荷类型
     * @return 失败响应对象
     */
    public static <T> Result<T> fail(ErrorCode errorCode) {
        return new Result<>(errorCode.getCode(), errorCode.getMsg(), null, System.currentTimeMillis());
    }

    /**
     * 根据错误码对象及附加数据构建失败响应。
     *
     * @param errorCode 业务错误码对象
     * @param data      附加错误上下文数据
     * @param <T>       响应载荷类型
     * @return 失败响应对象
     */
    public static <T> Result<T> fail(ErrorCode errorCode, T data) {
        return new Result<>(errorCode.getCode(), errorCode.getMsg(), data, System.currentTimeMillis());
    }
}
