package com.zhige.common.api;

import lombok.Data;

/**
 * 业务错误码对象。
 * <p>
 * 封装业务状态码与对应的错误提示信息，所有具体错误码统一定义在 {@link ErrorCodeConstants} 中。
 */
@Data
public class ErrorCode {

    /**
     * 错误码
     */
    private final Integer code;
    /**
     * 错误提示
     */
    private final String msg;

    /**
     * 构造业务错误码对象。
     *
     * @param code    错误码
     * @param message 错误提示信息
     */
    public ErrorCode(Integer code, String message) {
        this.code = code;
        this.msg = message;
    }
}
