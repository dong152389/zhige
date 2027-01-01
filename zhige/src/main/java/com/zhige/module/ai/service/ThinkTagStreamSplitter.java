package com.zhige.module.ai.service;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * 面向流式文本增量的 {@code <think>...</think>} 思考标签状态机分流器。
 * <p>
 * 兼容 DeepSeek 第三方网关、Qwen3、QwQ、Ollama 等将推理内容以内联 {@code <think>} 标签
 * 混排在普通 {@code delta.content} 中的模型，支持标签被任意拆包截断的边界场景，
 * 实时将思考片段路由至 {@code reasoning} 通道、正文片段路由至 {@code delta} 通道，
 * 对普通文本保持零额外缓冲延迟。
 */
public final class ThinkTagStreamSplitter {

    private static final String OPEN_TAG = "<think>";
    private static final String CLOSE_TAG = "</think>";

    private final StringBuilder pending = new StringBuilder();
    private boolean insideThink;

    /**
     * 喂入一段原始文本增量并立即触发已确定的思考或正文回调。
     *
     * @param chunk             本次到达的文本增量
     * @param reasoningConsumer 思考增量消费者
     * @param textConsumer      正文增量消费者
     */
    public void feed(String chunk, Consumer<String> reasoningConsumer, Consumer<String> textConsumer) {
        if (chunk == null || chunk.isEmpty()) {
            return;
        }
        pending.append(chunk);
        drain(false, reasoningConsumer, textConsumer);
    }

    /**
     * 流结束时冲刷残留缓冲区中的未闭合内容，确保不丢失任何字符。
     *
     * @param reasoningConsumer 思考增量消费者
     * @param textConsumer      正文增量消费者
     */
    public void flush(Consumer<String> reasoningConsumer, Consumer<String> textConsumer) {
        drain(true, reasoningConsumer, textConsumer);
    }

    /**
     * 在当前状态机下尽量消费缓冲区内容；流未结束时仅保留可能构成标签前缀的末尾残片。
     *
     * @param isFinal           是否处于流末尾冲刷阶段
     * @param reasoningConsumer 思考增量消费者
     * @param textConsumer      正文增量消费者
     */
    private void drain(boolean isFinal, Consumer<String> reasoningConsumer, Consumer<String> textConsumer) {
        while (pending.length() > 0) {
            String buf = pending.toString();
            String lower = buf.toLowerCase(Locale.ROOT);
            String targetTag = insideThink ? CLOSE_TAG : OPEN_TAG;

            int tagIdx = lower.indexOf(targetTag);
            if (tagIdx >= 0) {
                if (tagIdx > 0) {
                    emit(buf.substring(0, tagIdx), reasoningConsumer, textConsumer);
                }
                pending.delete(0, tagIdx + targetTag.length());
                insideThink = !insideThink;
                continue;
            }

            if (isFinal) {
                emit(buf, reasoningConsumer, textConsumer);
                pending.setLength(0);
                return;
            }

            int holdLen = trailingPrefixMatchLength(lower, targetTag);
            int safeEmitLen = buf.length() - holdLen;
            if (safeEmitLen > 0) {
                emit(buf.substring(0, safeEmitLen), reasoningConsumer, textConsumer);
                pending.delete(0, safeEmitLen);
            }
            return;
        }
    }

    /**
     * 按当前是否处于思考标签内部，将文本发送至对应通道。
     *
     * @param text              待输出文本片段
     * @param reasoningConsumer 思考通道回调
     * @param textConsumer      正文通道回调
     */
    private void emit(String text, Consumer<String> reasoningConsumer, Consumer<String> textConsumer) {
        if (text == null || text.isEmpty()) {
            return;
        }
        if (insideThink) {
            reasoningConsumer.accept(text);
        } else {
            textConsumer.accept(text);
        }
    }

    /**
     * 计算缓冲区末尾与目标标签前缀的最长重叠长度（用于跨分片标签拼接）。
     *
     * @param lowerBuf 已转小写的当前缓冲区字符串
     * @param tag      目标标签（小写）
     * @return 需要暂留等待下一分片的尾部字符长度
     */
    private int trailingPrefixMatchLength(String lowerBuf, String tag) {
        int maxPossible = Math.min(lowerBuf.length(), tag.length() - 1);
        for (int len = maxPossible; len >= 1; len--) {
            if (lowerBuf.endsWith(tag.substring(0, len))) {
                return len;
            }
        }
        return 0;
    }
}
