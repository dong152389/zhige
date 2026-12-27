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
     * 使用错误码及其提示信息构造业务异常。
     *
     * @param errorCode 业务错误码对象
     */
    public BizException(ErrorCode errorCode) {
        super(errorCode.getMsg());
        this.errorCode = errorCode;
        this.data = null;
    }

    /**
     * 使用错误码及其提示信息并附带附加数据构造业务异常。
     *
     * @param errorCode 业务错误码对象
     * @param data      随错误响应返回的附加数据
     */
    public BizException(ErrorCode errorCode, Object data) {
        super(errorCode.getMsg());
        this.errorCode = errorCode;
        this.data = data;
    }
}
