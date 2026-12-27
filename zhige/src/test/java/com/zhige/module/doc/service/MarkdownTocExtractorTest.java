package com.zhige.module.doc.service;

import com.zhige.module.doc.vo.TocItemVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MarkdownTocExtractorTest {

    @Test
    void extractTocParsesH2ToH4AndIgnoresFencedCodeBlocks() {
        String md = """
                # Page Title

                ## Getting Started

                ```markdown
                ## Fake Heading In Backticks
                ### Another Fake
                ```

                ~~~java
                #### Fake In Tilde Fence
                ~~~

                ````md
                ```
                ## Still Inside Outer Fence
                ```
                ````

                ### Install `CLI`
                #### Step **One**
                ##### Too Deep
                ##NoSpaceHeading
                """;

        List<TocItemVO> toc = MarkdownTocExtractor.extractToc(md);

        assertThat(toc).containsExactly(
                TocItemVO.builder().id("getting-started").title("Getting Started").level(2).build(),
                TocItemVO.builder().id("install-cli").title("Install CLI").level(3).build(),
                TocItemVO.builder().id("step-one").title("Step One").level(4).build()
        );
    }

    @Test
    void extractTocDeduplicatesHeadingsWithNumberedSuffixes() {
        String md = """
                ## Setup
                ## Setup
                ## Setup-1
                ## Setup
                """;

        List<TocItemVO> toc = MarkdownTocExtractor.extractToc(md);

        assertThat(toc).extracting(TocItemVO::getId)
                .containsExactly("setup", "setup-1", "setup-1-1", "setup-2");
    }

    @Test
    void extractFirstH1IgnoresCodeBlocks() {
        String md = """
                ```bash
                # comment inside script
                ```
                ## Subtitle
                # 真实标题
                # Second Title
                """;

        assertThat(MarkdownTocExtractor.extractFirstH1(md)).isEqualTo("真实标题");
    }

    @Test
    void countWordsCountsCjkCharactersAndLatinWords() {
        String md = """
                # Spring Boot 4 实战

                欢迎使用 **知阁**，支持 [Markdown](https://example.com/long/url) 与代码：

                ```java
                int answer = 42;
                ```
                """;

        // Spring(1) Boot(2) 4(3) 实(4) 战(5)
        // 欢(6) 迎(7) 使(8) 用(9) 知(10) 阁(11) 支(12) 持(13) Markdown(14) 与(15) 代(16) 码(17)
        // int(18) answer(19) 42(20)
        assertThat(MarkdownTocExtractor.countWords(md)).isEqualTo(20);
        assertThat(MarkdownTocExtractor.countWords("   ")).isZero();
        assertThat(MarkdownTocExtractor.countWords(null)).isZero();
    }

    @Test
    void supportsRawHtmlHeadingsAndStripsHtmlInWordCount() {
        String md = """
                <h1>真实标题</h1>

                <h2>这里以SpringBoot3为例</h2>
                <h3><strong>RBAC</strong></h3>
                <figure><img src="https://cdn.example.com/a.png" alt="架构图" /><figcaption>架构图</figcaption></figure>
                正文<font color="red">红色文字</font>
                """;

        assertThat(MarkdownTocExtractor.extractFirstH1(md)).isEqualTo("真实标题");
        List<TocItemVO> toc = MarkdownTocExtractor.extractToc(md);
        assertThat(toc).extracting(TocItemVO::getTitle)
                .containsExactly("这里以SpringBoot3为例", "RBAC");
        assertThat(toc).extracting(TocItemVO::getLevel).containsExactly(2, 3);
        // 真实标题(4) + 这里以(3) SpringBoot3(1) 为例(2) + RBAC(1) + 架构图(3) + 正文(2) 红色文字(4)
        assertThat(MarkdownTocExtractor.countWords(md)).isEqualTo(20);
    }

    @Test
    void skipsHeadingsInsideCalloutContainers() {
        String md = """
                ## 前置

                ::: warning

                <h2>这里以SpringBoot3为例，SpringBoot2大部分也是通用的</h2>

                :::

                ### 前置条件
                """;

        List<TocItemVO> toc = MarkdownTocExtractor.extractToc(md);
        assertThat(toc).extracting(TocItemVO::getTitle).containsExactly("前置", "前置条件");
    }

    @Test
    void skipsHeadingsInsideLayoutContainers() {
        String md = """
                ## 前文

                ::: center
                ### 居中容器内的标题
                :::

                ::: right
                ## 右对齐容器内的标题
                :::

                ## 后文
                """;

        List<TocItemVO> toc = MarkdownTocExtractor.extractToc(md);
        assertThat(toc).extracting(TocItemVO::getTitle).containsExactly("前文", "后文");
    }

    @Test
    void keepsTocBalancedAfterNestedContainers() {
        String md = """
                ## 前文

                ::: theorem 牛顿第一定律
                假若施加于某物体的外力为零，则该物体的运动速度不变。

                ::: right
                来自 https://zh.wikipedia.org/wiki/x
                :::
                :::

                ## 后文
                """;

        List<TocItemVO> toc = MarkdownTocExtractor.extractToc(md);
        assertThat(toc).extracting(TocItemVO::getTitle).containsExactly("前文", "后文");
    }
}
