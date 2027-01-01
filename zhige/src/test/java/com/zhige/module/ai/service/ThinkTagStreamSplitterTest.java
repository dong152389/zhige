package com.zhige.module.ai.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ThinkTagStreamSplitter} 流式思考标签分流器单元测试。
 */
class ThinkTagStreamSplitterTest {

    /**
     * 验证普通正文增量在不含思考标签时实时直出，不产生额外缓冲延迟。
     */
    @Test
    void shouldPassThroughPlainTextImmediately() {
        ThinkTagStreamSplitter splitter = new ThinkTagStreamSplitter();
        List<String> reasoning = new ArrayList<>();
        List<String> content = new ArrayList<>();

        splitter.feed("你好，", reasoning::add, content::add);
        splitter.feed("这是流式输出。", reasoning::add, content::add);
        splitter.flush(reasoning::add, content::add);

        assertThat(reasoning).isEmpty();
        assertThat(content).containsExactly("你好，", "这是流式输出。");
    }

    /**
     * 验证 {@code <think>} 与 {@code </think>} 被任意跨分片截断时仍可准确拆分思考与正文通道。
     */
    @Test
    void shouldSplitThinkTagAcrossArbitraryChunkBoundaries() {
        ThinkTagStreamSplitter splitter = new ThinkTagStreamSplitter();
        StringBuilder reasoning = new StringBuilder();
        StringBuilder content = new StringBuilder();

        String[] chunks = {
                "<thi", "nk>先分析", "问题", "</th", "ink>最终", "回答内容"
        };
        for (String chunk : chunks) {
            splitter.feed(chunk, reasoning::append, content::append);
        }
        splitter.flush(reasoning::append, content::append);

        assertThat(reasoning.toString()).isEqualTo("先分析问题");
        assertThat(content.toString()).isEqualTo("最终回答内容");
    }

    /**
     * 验证大小写混合标签与流末尾未闭合残片在 {@code flush} 后不会丢失任何字符。
     */
    @Test
    void shouldHandleCaseInsensitiveTagsAndFlushTrailingFragments() {
        ThinkTagStreamSplitter splitter = new ThinkTagStreamSplitter();
        StringBuilder reasoning = new StringBuilder();
        StringBuilder content = new StringBuilder();

        splitter.feed("前言<THINK>推理A</THINK>结论<t", reasoning::append, content::append);
        splitter.flush(reasoning::append, content::append);

        assertThat(reasoning.toString()).isEqualTo("推理A");
        assertThat(content.toString()).isEqualTo("前言结论<t");
    }
}
