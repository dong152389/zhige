package com.zhige.module.search.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 写入外部搜索引擎（如 Meilisearch）的文档索引数据模型。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchDocIndex {

    private String docId;
    private String docSlug;
    private String title;
    private String plainText;
    private String visibility;

    /**
     * 是否已发布（与 Meilisearch 过滤器字段 {@code isPublished} 严格对齐，禁用 Lombok 默认访问器避免被重命名为 published）。
     */
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private boolean isPublished;

    private long updatedAtTs;

    /**
     * 获取发布状态，序列化字段名固定为 {@code isPublished}。
     *
     * @return 是否已发布
     */
    @JsonProperty("isPublished")
    public boolean isPublished() {
        return isPublished;
    }

    /**
     * 设置发布状态，反序列化字段名固定为 {@code isPublished}。
     *
     * @param isPublished 是否已发布
     */
    @JsonProperty("isPublished")
    public void setPublished(boolean isPublished) {
        this.isPublished = isPublished;
    }
}
