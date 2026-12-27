package com.zhige.module.doc.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 创建目录节点请求 DTO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateDocNodeRequest {

    /**
     * 父节点 ID（字符串形式，为空或 0 时挂载在根目录）。
     */
    private String parentId;

    /**
     * 节点类型（DOC、GROUP 或 LINK）。
     */
    @NotBlank(message = "节点类型不能为空")
    private String nodeType;

    /**
     * 节点显示标题。
     */
    @NotBlank(message = "标题不能为空")
    @Size(max = 128, message = "标题不能超过 128 个字符")
    private String title;

    /**
     * 可选的自定义路径标识（slug），留空时自动生成。
     */
    @Size(max = 64, message = "slug 不能超过 64 个字符")
    private String slug;

    /**
     * 外链节点的跳转地址（仅 LINK 类型必填）。
     */
    @Size(max = 512, message = "外链地址不能超过 512 个字符")
    private String externalUrl;

    /**
     * 可见性设置（PUBLIC 或 PRIVATE）。
     */
    private String visibility;

    /**
     * 文章分类名称（仅 DOC 类型生效）。
     */
    @Size(max = 64, message = "文章分类不能超过 64 个字符")
    private String category;

    /**
     * 文章标签列表（仅 DOC 类型生效）。
     */
    private List<String> tags;
}
