package com.zhige.module.doc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateDocNodeRequest {

    private String parentId;

    @NotBlank(message = "节点类型不能为空")
    private String nodeType;

    @NotBlank(message = "标题不能为空")
    @Size(max = 128, message = "标题不能超过 128 个字符")
    private String title;

    @Size(max = 64, message = "slug 不能超过 64 个字符")
    private String slug;

    @Size(max = 512, message = "外链地址不能超过 512 个字符")
    private String externalUrl;

    private String visibility;

    @Size(max = 64, message = "文章分类不能超过 64 个字符")
    private String category;

    private List<String> tags;
}
