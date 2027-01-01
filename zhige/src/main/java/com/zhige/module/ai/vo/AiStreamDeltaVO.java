package com.zhige.module.ai.vo;

/**
 * SSE 文本/思考增量事件载荷。
 *
 * @param delta 本次增量输出片段
 */
public record AiStreamDeltaVO(String delta) {
}
