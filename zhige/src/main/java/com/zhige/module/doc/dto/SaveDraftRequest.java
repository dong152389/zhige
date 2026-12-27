package com.zhige.module.doc.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SaveDraftRequest {

    @Size(max = 128, message = "文档标题不能超过 128 个字符")
    private String title;

    @NotNull(message = "文档内容不能为空")
    private String content;
}
