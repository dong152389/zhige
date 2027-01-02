package com.zhige.module.ai.vector;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PostgreSQL 向量分块入库文本清洗与严格截断单元测试。
 */
class PgVectorStoreSanitizeTest {

    /**
     * 验证超长章节面包屑与锚点 ID 被严格截断至列上限以内（不会像 Hutool maxLength 额外追加省略号导致越界）。
     */
    @Test
    void sanitizePgTextStrictlyCapsLengthWithoutOverflow() {
        String longHeadingPath = "2020年下半年 > " + "八、某文件系统采用索引节点管理".repeat(60);
        String longHeadingId = "heading-slug-".repeat(20);

        String safePath = PgVectorStoreService.sanitizePgText(longHeadingPath, 512);
        String safeId = PgVectorStoreService.sanitizePgText(longHeadingId, 128);

        assertThat(safePath.length()).isEqualTo(512);
        assertThat(safeId.length()).isEqualTo(128);
    }

    /**
     * 验证 PostgreSQL 禁止的 NUL 字节（\u0000）会被安全清除，且不限长列保留完整正文。
     */
    @Test
    void sanitizePgTextStripsNulBytesAndPreservesUnlimitedContent() {
        String raw = "正文开头\u0000中间内容\u0000结尾";
        assertThat(PgVectorStoreService.sanitizePgText(raw, 0)).isEqualTo("正文开头中间内容结尾");
        assertThat(PgVectorStoreService.sanitizePgText(null, 128)).isEmpty();
    }
}
