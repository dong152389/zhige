package com.zhige.module.doc.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SaveDraftRequest {

    @Size(max = 128, message = "标题不能超过 128 个字符")
    private String title;

    private String content;

    private String visibility;
}
