package com.zhige.module.kb.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateBookRequest {

    @NotBlank(message = "知识库名称不能为空")
    @Size(max = 100, message = "知识库名称最多 100 个字符")
    private String name;

    @NotBlank(message = "知识库路径标识不能为空")
    @Pattern(regexp = "^[a-zA-Z0-9_-]{2,64}$", message = "路径标识需为 2-64 位字母、数字、短横线或下划线")
    private String slug;

    @Size(max = 500, message = "知识库简介最多 500 个字符")
    private String description;

    @Size(max = 512, message = "封面地址最多 512 个字符")
    private String coverUrl;

    @Size(max = 32, message = "分类格式不合法")
    private String category;

    @NotBlank(message = "可见性不能为空")
    private String visibility;

    private Boolean showInPlaza;

    @Size(max = 32, message = "访问密码长度不能超过 32 位")
    private String accessPassword;
}
