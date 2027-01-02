package com.zhige.module.doc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 更新目录节点属性请求 DTO。
 */
@Schema(description = "更新目录节点属性请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateDocNodeRequest {

    /**
     * 节点新标题。
     */
    @Schema(description = "节点新标题（不超过 128 个字符）", example = "深入理解 JVM", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "标题不能为空")
    @Size(max = 128, message = "标题不能超过 128 个字符")
    private String title;

    /**
     * 新的路径标识（slug），为空时保留原值。
     */
    @Schema(description = "新的路径标识（slug，为空时保留原值，不超过 64 个字符）", example = "deep-dive-jvm", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 64, message = "slug 不能超过 64 个字符")
    private String slug;

    /**
     * 外链节点的跳转地址（仅 LINK 类型生效）。
     */
    @Schema(description = "外链节点跳转地址（仅 LINK 类型生效，不超过 512 个字符）", example = "https://example.com", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 512, message = "外链地址不能超过 512 个字符")
    private String externalUrl;

    /**
     * 可见性设置（PUBLIC 或 PRIVATE，为空时保留原值）。
     */
    @Schema(description = "可见性设置（PUBLIC 或 PRIVATE，为空时保留原值）", example = "PUBLIC", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String visibility;

    /**
     * 文章分类名称（仅 DOC 类型且不为 null 时更新）。
     */
    @Schema(description = "文章分类名称（仅 DOC 类型且不为 null 时更新，不超过 64 个字符）", example = "Java", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 64, message = "文章分类不能超过 64 个字符")
    private String category;

    /**
     * 文章标签列表（仅 DOC 类型且不为 null 时更新）。
     */
    @Schema(description = "文章标签列表（仅 DOC 类型且不为 null 时更新）", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private List<String> tags;
}
