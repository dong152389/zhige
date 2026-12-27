package com.zhige.module.doc.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SaveDraftRequest {

    @Size(max = 128, message = "标题不能超过 128 个字符")
    private String title;

    private String content;

    private String visibility;

    @Size(max = 64, message = "文章分类不能超过 64 个字符")
    private String category;

    private List<String> tags;
}
