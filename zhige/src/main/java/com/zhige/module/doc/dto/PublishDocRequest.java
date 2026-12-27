package com.zhige.module.doc.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 文档发布请求 DTO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PublishDocRequest {

    /**
     * 本次发布的版本变更备注。
     */
    @Size(max = 256, message = "发布备注不能超过 256 个字符")
    private String changeLog;

    /**
     * 发布时指定的文档可见性（PUBLIC 或 PRIVATE，为空时保留当前设置）。
     */
    private String visibility;

    /**
     * 发布时同步更新的文章分类（为 null 时保留当前值）。
     */
    @Size(max = 64, message = "文章分类不能超过 64 个字符")
    private String category;

    /**
     * 发布时同步更新的文章标签列表（为 null 时保留当前值）。
     */
    private List<String> tags;
}
