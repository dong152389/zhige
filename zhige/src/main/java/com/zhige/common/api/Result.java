package com.zhige.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 统一 REST API 响应包装类。
 *
 * @param <T> 业务响应载荷类型
 */
@Schema(description = "统一 REST API 响应包装类")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Result<T> {

    /**
     * 业务状态码（0 表示成功，非 0 表示失败）。
     */
    @Schema(description = "业务状态码（0 表示成功，非 0 表示失败）", example = "0")
    private int code;

    /**
     * 响应提示消息。
     */
    @Schema(description = "响应提示消息", example = "操作成功")
    private String message;

    /**
     * 业务响应载荷数据。
     */
    @Schema(description = "业务响应载荷数据（失败或无返回值时可能为 null）")
    private T data;

    /**
     * 服务端响应时间戳（Unix 毫秒）。
     */
    @Schema(description = "服务端响应时间戳（Unix 毫秒）", example = "1736937000000")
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
