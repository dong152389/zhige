package com.zhige.module.doc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 保存文档草稿请求 DTO。
 */
@Schema(description = "保存文档草稿请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SaveDraftRequest {

    /**
     * 文档标题（为空时不更新标题）。
     */
    @Schema(description = "文档标题（为空时不更新标题，不超过 128 个字符）", example = "Spring Boot 4 升级笔记", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 128, message = "标题不能超过 128 个字符")
    private String title;

    /**
     * 文档草稿 Markdown 正文内容。
     */
    @Schema(description = "文档草稿 Markdown 正文内容", example = "## 概览\n\n这里是正文内容。", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String content;

    /**
     * 文档可见性（PUBLIC 或 PRIVATE，为空时不更新）。
     */
    @Schema(description = "文档可见性（PUBLIC 或 PRIVATE，为空时不更新）", example = "PUBLIC", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String visibility;

    /**
     * 文章分类名称（为 null 时不更新）。
     */
    @Schema(description = "文章分类名称（为 null 时不更新，不超过 64 个字符）", example = "后端开发", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 64, message = "文章分类不能超过 64 个字符")
    private String category;

    /**
     * 文章标签列表（为 null 时不更新）。
     */
    @Schema(description = "文章标签列表（为 null 时不更新）", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private List<String> tags;
}
