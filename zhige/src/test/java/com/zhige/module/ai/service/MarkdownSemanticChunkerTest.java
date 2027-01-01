package com.zhige.module.ai.service;

import com.zhige.module.ai.model.AiDocChunk;
import com.zhige.module.doc.service.MarkdownTocExtractor;
import com.zhige.module.doc.vo.TocItemVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Markdown 标题层级语义切片器单元测试。
 */
class MarkdownSemanticChunkerTest {

    private final MarkdownSemanticChunker chunker = new MarkdownSemanticChunker();

    /**
     * 验证按 H1–H4 标题切片、面包屑路径与章节锚点均与 {@link MarkdownTocExtractor} 保持一致。
     */
    @Test
    void splitsByHeadingsWithBreadcrumbsAndAlignedAnchors() {
        String markdown = """
                # Spring Boot 指南

                引言段落。

                ## 快速开始

                配置步骤如下。

                ```yaml
                ## 这不是标题，位于代码块内
                server:
                  port: 8080
                ```

                ### 环境准备

                安装 JDK 25。

                ## 快速开始

                重复标题用于验证锚点去重。
                """;

        List<TocItemVO> toc = MarkdownTocExtractor.extractToc(markdown);
        List<AiDocChunk> chunks = chunker.chunk("Spring Boot 指南", markdown);

        assertThat(chunks).hasSize(4);
        assertThat(chunks.get(0).headingPath()).isEqualTo("Spring Boot 指南");
        assertThat(chunks.get(0).headingId()).isEmpty();

        assertThat(chunks.get(1).headingPath()).isEqualTo("Spring Boot 指南 > 快速开始");
        assertThat(chunks.get(1).headingId()).isEqualTo(toc.get(0).getId());
        assertThat(chunks.get(1).content()).contains("## 这不是标题，位于代码块内");

        assertThat(chunks.get(2).headingPath()).isEqualTo("Spring Boot 指南 > 快速开始 > 环境准备");
        assertThat(chunks.get(2).headingId()).isEqualTo(toc.get(1).getId());

        assertThat(chunks.get(3).headingPath()).isEqualTo("Spring Boot 指南 > 快速开始");
        assertThat(chunks.get(3).headingId()).isEqualTo(toc.get(2).getId());
        assertThat(chunks.get(3).headingId()).endsWith("-1");
    }

    /**
     * 验证超长章节按句子拆分并在相邻分块之间保留滑动重叠上下文。
     */
    @Test
    void splitsLongSectionWithSlidingOverlap() {
        String sentence = "知阁知识库支持基于 PostgreSQL pgvector 的同库混合检索与 RRF 融合排序能力。";
        StringBuilder body = new StringBuilder("## 核心架构\n\n");
        for (int i = 0; i < 30; i++) {
            body.append(sentence);
        }

        List<AiDocChunk> chunks = chunker.chunk("架构文档", body.toString(), 400, 80);

        assertThat(chunks.size()).isGreaterThan(2);
        assertThat(chunks).allSatisfy(c -> assertThat(c.headingPath()).isEqualTo("架构文档 > 核心架构"));
        // 校验相邻分块间存在重叠尾部内容
        String tail = chunks.get(0).content().substring(chunks.get(0).content().length() - 20);
        assertThat(chunks.get(1).content()).contains(tail);
    }

    /**
     * 验证围栏代码块在未超限两倍阈值时会被完整保留而不被强行截断。
     */
    @Test
    void preservesFencedCodeBlockIntactWhenWithinLimit() {
        StringBuilder code = new StringBuilder("```java\n");
        for (int i = 0; i < 12; i++) {
            code.append("System.out.println(\"line ").append(i).append("\");\n");
        }
        code.append("```");
        String markdown = "## 代码示例\n\n这是一段简短的前置说明文字。\n\n" + code;

        List<AiDocChunk> chunks = chunker.chunk("示例", markdown, 300, 60);

        assertThat(chunks).anySatisfy(c -> {
            assertThat(c.content()).startsWith("```java");
            assertThat(c.content()).endsWith("```");
            assertThat(c.content()).contains("line 0").contains("line 11");
        });
    }
}
