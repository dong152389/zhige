package com.zhige.module.doc.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PublishDocRequest {

    @Size(max = 256, message = "发布备注不能超过 256 个字符")
    private String changeLog;

    private String visibility;

    @Size(max = 64, message = "文章分类不能超过 64 个字符")
    private String category;

    private List<String> tags;
}
