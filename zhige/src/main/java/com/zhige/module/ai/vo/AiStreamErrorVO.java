package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * SSE 异常事件载荷。
 *
 * @param code    业务错误码
 * @param message 中文错误提示信息
 */
@Schema(description = "SSE 异常事件载荷")
public record AiStreamErrorVO(
        @Schema(description = "业务错误码", example = "42900")
        Integer code,
        @Schema(description = "中文错误提示信息", example = "当前提问过于频繁，请稍后再试")
        String message
) {
}
