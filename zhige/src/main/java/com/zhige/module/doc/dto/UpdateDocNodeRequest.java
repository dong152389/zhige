package com.zhige.module.doc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateDocNodeRequest {

    @NotBlank(message = "标题不能为空")
    @Size(max = 128, message = "标题最多 128 个字符")
    private String title;

    @Size(max = 64, message = "路径标识最多 64 个字符")
    private String slug;

    @Size(max = 512, message = "外链地址最多 512 个字符")
    private String externalUrl;
}
