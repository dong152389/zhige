package com.zhige.module.doc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 创建目录节点请求 DTO。
 */
@Schema(description = "创建目录节点请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateDocNodeRequest {

    /**
     * 父节点 ID（字符串形式，为空或 0 时挂载在根目录）。
     */
    @Schema(description = "父节点 ID（为空或 0 时挂载在根目录）", example = "0", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String parentId;

    /**
     * 节点类型（DOC、GROUP 或 LINK）。
     */
    @Schema(description = "节点类型（DOC 文档、GROUP 分组或 LINK 外链）", example = "DOC", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "节点类型不能为空")
    private String nodeType;

    /**
     * 节点显示标题。
     */
    @Schema(description = "节点显示标题（不超过 128 个字符）", example = "快速开始", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "标题不能为空")
    @Size(max = 128, message = "标题不能超过 128 个字符")
    private String title;

    /**
     * 可选的自定义路径标识（slug），留空时自动生成。
     */
    @Schema(description = "自定义路径标识（slug，留空时自动生成，不超过 64 个字符）", example = "quick-start", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 64, message = "slug 不能超过 64 个字符")
    private String slug;

    /**
     * 外链节点的跳转地址（仅 LINK 类型必填）。
     */
    @Schema(description = "外链节点跳转地址（仅 LINK 类型使用，不超过 512 个字符）", example = "https://example.com", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 512, message = "外链地址不能超过 512 个字符")
    private String externalUrl;

    /**
     * 可见性设置（PUBLIC 或 PRIVATE）。
     */
    @Schema(description = "可见性设置（PUBLIC 公开或 PRIVATE 私密）", example = "PUBLIC", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String visibility;

    /**
     * 文章分类名称（仅 DOC 类型生效）。
     */
    @Schema(description = "文章分类名称（仅 DOC 类型生效，不超过 64 个字符）", example = "架构设计", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 64, message = "文章分类不能超过 64 个字符")
    private String category;

    /**
     * 文章标签列表（仅 DOC 类型生效）。
     */
    @Schema(description = "文章标签列表（仅 DOC 类型生效）", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private List<String> tags;
}
