package com.zhige.module.doc.service;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocTaxonomyUtilsTest {

    @Test
    void normalizeCategoryTrimsDefaultsAndValidatesLength() {
        assertThat(DocTaxonomyUtils.normalizeCategory(null)).isEmpty();
        assertThat(DocTaxonomyUtils.normalizeCategory("   ")).isEmpty();
        assertThat(DocTaxonomyUtils.normalizeCategory("  后端架构  ")).isEqualTo("后端架构");

        String maxAllowed = "a".repeat(DocTaxonomyUtils.MAX_CATEGORY_LENGTH);
        assertThat(DocTaxonomyUtils.normalizeCategory(maxAllowed)).isEqualTo(maxAllowed);

        String tooLong = "a".repeat(DocTaxonomyUtils.MAX_CATEGORY_LENGTH + 1);
        assertThatThrownBy(() -> DocTaxonomyUtils.normalizeCategory(tooLong))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.DOC_CATEGORY_TOO_LONG);
    }

    @Test
    void parseTagsSplitsTrimsDropsBlanksAndReturnsImmutableList() {
        assertThat(DocTaxonomyUtils.parseTags(null)).isEmpty();
        assertThat(DocTaxonomyUtils.parseTags("")).isEmpty();
        assertThat(DocTaxonomyUtils.parseTags(" , , ")).isEmpty();

        List<String> parsed = DocTaxonomyUtils.parseTags(" Java , , Spring Boot ,效率工具, ");
        assertThat(parsed).containsExactly("Java", "Spring Boot", "效率工具");
        assertThatThrownBy(() -> parsed.add("extra"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void serializeTagsStripsCommasDedupsCaseInsensitivelyAndPreservesFirstCasing() {
        assertThat(DocTaxonomyUtils.serializeTags(null)).isEmpty();
        assertThat(DocTaxonomyUtils.serializeTags(List.of())).isEmpty();

        String serialized = DocTaxonomyUtils.serializeTags(Arrays.asList(
                null,
                "   ",
                " ,， ",
                " Spring, Boot ",
                "java，",
                "JAVA",
                "spring boot",
                "效率工具"
        ));
        assertThat(serialized).isEqualTo("Spring Boot,java,效率工具");
    }

    @Test
    void serializeTagsEnforcesMax10UniqueTagsAndMax24CharsPerTag() {
        List<String> tenUniqueWithDup = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            tenUniqueWithDup.add("tag" + i);
        }
        tenUniqueWithDup.add("TAG1");
        assertThat(DocTaxonomyUtils.serializeTags(tenUniqueWithDup))
                .isEqualTo("tag1,tag2,tag3,tag4,tag5,tag6,tag7,tag8,tag9,tag10");

        List<String> elevenUnique = new ArrayList<>(tenUniqueWithDup);
        elevenUnique.add("tag11");
        assertThatThrownBy(() -> DocTaxonomyUtils.serializeTags(elevenUnique))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("10")
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.DOC_TAG_COUNT_EXCEEDED);

        String maxLenTag = "x".repeat(DocTaxonomyUtils.MAX_TAG_LENGTH);
        assertThat(DocTaxonomyUtils.serializeTags(List.of(maxLenTag))).isEqualTo(maxLenTag);

        String overLenTag = "x".repeat(DocTaxonomyUtils.MAX_TAG_LENGTH + 1);
        assertThatThrownBy(() -> DocTaxonomyUtils.serializeTags(List.of(overLenTag)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("24")
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.DOC_TAG_TOO_LONG);
    }

    @Test
    void hasTagPerformsExactCaseInsensitiveMatch() {
        String stored = "Java,Spring Boot,效率工具";
        assertThat(DocTaxonomyUtils.hasTag(stored, "java")).isTrue();
        assertThat(DocTaxonomyUtils.hasTag(stored, "  SPRING BOOT  ")).isTrue();
        assertThat(DocTaxonomyUtils.hasTag(stored, "效率工具")).isTrue();
        assertThat(DocTaxonomyUtils.hasTag(stored, "JavaScript")).isFalse();
        assertThat(DocTaxonomyUtils.hasTag(stored, "Spring")).isFalse();
        assertThat(DocTaxonomyUtils.hasTag(stored, "   ")).isFalse();
        assertThat(DocTaxonomyUtils.hasTag("", "java")).isFalse();
    }
}
