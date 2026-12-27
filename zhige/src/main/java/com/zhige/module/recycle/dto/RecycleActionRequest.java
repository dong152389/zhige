package com.zhige.module.recycle.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 回收站恢复或操作请求 DTO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RecycleActionRequest {

    @NotBlank(message = "条目 ID 不能为空")
    private String itemId;
}
