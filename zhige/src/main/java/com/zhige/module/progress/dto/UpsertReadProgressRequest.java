package com.zhige.module.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 上报或更新文档阅读进度的请求 DTO。
 */
@Schema(description = "上报或更新文档阅读进度请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpsertReadProgressRequest {

    /**
     * 阅读进度百分比（0-100）。
     */
    @Schema(description = "阅读进度百分比（0-100）", example = "65", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "阅读进度不能为空")
    @Min(value = 0, message = "阅读进度不能小于 0")
    @Max(value = 100, message = "阅读进度不能大于 100")
    private Integer progressPercent;

    /**
     * 最近阅读停留的章节锚点 ID。
     */
    @Schema(description = "最近阅读停留的章节锚点 ID（不超过 128 个字符）", example = "heading-architecture", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 128, message = "章节锚点 ID 不能超过 128 个字符")
    private String lastHeadingId;
}
