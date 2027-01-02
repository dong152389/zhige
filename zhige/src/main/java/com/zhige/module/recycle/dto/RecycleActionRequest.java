package com.zhige.module.recycle.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 回收站恢复或操作请求 DTO。
 */
@Schema(description = "回收站恢复或操作请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RecycleActionRequest {

    /**
     * 回收站目标条目节点 ID（字符串序列化）。
     */
    @Schema(description = "回收站目标条目节点 ID（字符串序列化）", example = "1880000000000000201", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "条目 ID 不能为空")
    private String itemId;
}
