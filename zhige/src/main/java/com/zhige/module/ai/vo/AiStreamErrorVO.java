package com.zhige.module.ai.vo;

/**
 * SSE 异常事件载荷。
 *
 * @param code    业务错误码
 * @param message 中文错误提示信息
 */
public record AiStreamErrorVO(
        Integer code,
        String message
) {
}
