package com.zhige.module.search.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MarkdownPlainTextExtractorTest {

    @Test
    void stripsMarkdownSyntaxAndCollapsesWhitespace() {
        String markdown = """
                # Spring Boot 4 实战

                ::: tip 提示
                请先查看 [官方文档](https://spring.io/projects/spring-boot) 了解变化。
                :::

                ![架构图](https://cdn.example.com/arch.png)

                这里有 **粗体**、*斜体*、`snake_case_flag` 和 ~~删除线~~。

                ```java{1,3-5}
                var client = RestClient.create();
                ```

                > 引用说明
                - [x] 任务一
                """;

        String plain = MarkdownPlainTextExtractor.toPlainText(markdown);

        assertThat(plain)
                .contains("Spring Boot 4 实战")
                .contains("官方文档")
                .contains("粗体")
                .contains("斜体")
                .contains("snake_case_flag")
                .contains("删除线")
                .contains("var client = RestClient.create();")
                .contains("引用说明")
                .contains("任务一")
                .doesNotContain("https://spring.io")
                .doesNotContain("arch.png")
                .doesNotContain("```")
                .doesNotContain(":::")
                .doesNotContain("**")
                .doesNotContain("~~")
                .doesNotContain("\n");
    }

    @Test
    void extractsCenteredSnippetWithoutHtmlTags() {
        String prefix = "A ".repeat(80);
        String suffix = " Z".repeat(80);
        String text = prefix + "Meilisearch security isolation keeps private docs safe" + suffix;

        String snippet = MarkdownPlainTextExtractor.extractSnippet(text, "isolation", 100);

        assertThat(snippet)
                .startsWith("...")
                .endsWith("...")
                .contains("isolation")
                .doesNotContain("<")
                .doesNotContain(">");
        assertThat(snippet.length()).isLessThanOrEqualTo(110);
    }

    @Test
    void stripsRawHtmlButKeepsTextContent() {
        String markdown = """
                <figure>
                  <img src="https://cdn.example.com/arch.png" alt="架构图" />
                  <figcaption>MySQL 架构图</figcaption>
                </figure>

                <font color="red">重点内容</font>与<span class="orange">高亮文本</span>

                <ul><li>条目一</li><li>条目二</li></ul>
                """;

        String plain = MarkdownPlainTextExtractor.toPlainText(markdown);

        assertThat(plain)
                .contains("MySQL 架构图")
                .contains("重点内容")
                .contains("高亮文本")
                .contains("条目一")
                .contains("条目二")
                .doesNotContain("<")
                .doesNotContain(">")
                .doesNotContain("figcaption")
                .doesNotContain("arch.png");
    }

    @Test
    void extractsCardListNamesAndDescriptions() {
        String markdown = """
                ::: cardList
                ```yaml
                - name: 麋鹿鲁哟
                  desc: 大道至简，知易行难
                  avatar: https://example.com/a.png # 可选
                  link: https://example.com/ # 可选
                  bgColor: '#CBEAFA' # 可选
                ```
                :::
                """;

        String plain = MarkdownPlainTextExtractor.toPlainText(markdown);

        assertThat(plain)
                .contains("麋鹿鲁哟")
                .contains("大道至简，知易行难")
                .doesNotContain("cardList")
                .doesNotContain("bgColor")
                .doesNotContain("```");
    }

    @Test
    void extractsCardImgListNamesDescriptionsAndAuthors() {
        String markdown = """
                ::: cardImgList
                ```yaml
                - img: https://example.com/cover.jpg
                  link: https://example.com/ # 可选
                  name: 标题
                  desc: 描述内容描述内容 # 可选
                  author: Evan Xu # 可选
                  avatar: https://example.com/avatar.jpg
                ```
                :::
                """;

        String plain = MarkdownPlainTextExtractor.toPlainText(markdown);

        assertThat(plain)
                .contains("标题")
                .contains("描述内容描述内容")
                .contains("Evan Xu")
                .doesNotContain("cardImgList")
                .doesNotContain("cover.jpg")
                .doesNotContain("avatar.jpg");
    }

    @Test
    void stripsLayoutContainerMarkersAndKeepsText() {
        String markdown = """
                ::: center
                居中内容
                :::

                ::: right
                —— 署名
                :::
                """;

        String plain = MarkdownPlainTextExtractor.toPlainText(markdown);

        assertThat(plain)
                .contains("居中内容")
                .contains("—— 署名")
                .doesNotContain("center")
                .doesNotContain("right")
                .doesNotContain(":::");
    }

    @Test
    void handlesBlankAndShortInputsGracefully() {
        assertThat(MarkdownPlainTextExtractor.toPlainText(null)).isEmpty();
        assertThat(MarkdownPlainTextExtractor.toPlainText("   ")).isEmpty();
        assertThat(MarkdownPlainTextExtractor.extractSnippet("", "q")).isEmpty();
        assertThat(MarkdownPlainTextExtractor.extractSnippet("短文本内容", "内容")).isEqualTo("短文本内容");
    }
}
