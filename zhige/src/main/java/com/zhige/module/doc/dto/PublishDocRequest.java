package com.zhige.module.doc.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PublishDocRequest {

    @Size(max = 256, message = "发布备注不能超过 256 个字符")
    private String changeLog;

    private String visibility;
}
