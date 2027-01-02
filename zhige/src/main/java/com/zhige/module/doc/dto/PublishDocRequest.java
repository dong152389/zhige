package com.zhige.module.doc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 文档发布请求 DTO。
 */
@Schema(description = "文档发布请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PublishDocRequest {

    /**
     * 本次发布的版本变更备注。
     */
    @Schema(description = "本次发布的版本变更备注（不超过 256 个字符）", example = "补充并发场景示例与流程图", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 256, message = "发布备注不能超过 256 个字符")
    private String changeLog;

    /**
     * 发布时指定的文档可见性（PUBLIC 或 PRIVATE，为空时保留当前设置）。
     */
    @Schema(description = "发布时指定的文档可见性（PUBLIC 或 PRIVATE，为空时保留当前设置）", example = "PUBLIC", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String visibility;

    /**
     * 发布时同步更新的文章分类（为 null 时保留当前值）。
     */
    @Schema(description = "发布时同步更新的文章分类（为 null 时保留当前值，不超过 64 个字符）", example = "后端开发", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 64, message = "文章分类不能超过 64 个字符")
    private String category;

    /**
     * 发布时同步更新的文章标签列表（为 null 时保留当前值）。
     */
    @Schema(description = "发布时同步更新的文章标签列表（为 null 时保留当前值）", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private List<String> tags;
}
