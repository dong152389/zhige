package com.zhige.common.exception;

import com.zhige.common.api.ErrorCode;
import lombok.Getter;

/**
 * 统一业务运行时异常。
 * <p>
 * 携带 {@link ErrorCode} 及可选附加数据，由 {@link GlobalExceptionHandler} 统一转换为标准 JSON 响应。
 */
@Getter
public class BizException extends RuntimeException {

    private final ErrorCode errorCode;
    private final Object data;

    /**
     * 使用错误码默认消息构造业务异常。
     *
     * @param errorCode 业务错误码枚举
     */
    public BizException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
        this.data = null;
    }

    /**
     * 使用错误码和自定义消息构造业务异常。
     *
     * @param errorCode 业务错误码枚举
     * @param message   自定义错误提示信息
     */
    public BizException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
        this.data = null;
    }

    /**
     * 使用错误码、自定义消息及附加数据构造业务异常。
     *
     * @param errorCode 业务错误码枚举
     * @param message   自定义错误提示信息
     * @param data      随错误响应返回的附加数据
     */
    public BizException(ErrorCode errorCode, String message, Object data) {
        super(message);
        this.errorCode = errorCode;
        this.data = data;
    }
}
