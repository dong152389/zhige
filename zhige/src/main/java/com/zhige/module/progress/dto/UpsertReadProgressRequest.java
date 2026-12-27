package com.zhige.module.progress.dto;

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
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpsertReadProgressRequest {

    @NotNull(message = "阅读进度不能为空")
    @Min(value = 0, message = "阅读进度不能小于 0")
    @Max(value = 100, message = "阅读进度不能大于 100")
    private Integer progressPercent;

    @Size(max = 128, message = "章节锚点 ID 不能超过 128 个字符")
    private String lastHeadingId;
}
