package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * SSE 文本/思考增量事件载荷。
 *
 * @param delta 本次增量输出片段
 */
@Schema(description = "SSE 文本或思考过程增量事件载荷")
public record AiStreamDeltaVO(
        @Schema(description = "本次增量输出片段", example = "根据站内笔记，")
        String delta
) {
}
