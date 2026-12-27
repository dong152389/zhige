package com.zhige.module.doc.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 保存文档草稿请求 DTO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SaveDraftRequest {

    /**
     * 文档标题（为空时不更新标题）。
     */
    @Size(max = 128, message = "标题不能超过 128 个字符")
    private String title;

    /**
     * 文档草稿 Markdown 正文内容。
     */
    private String content;

    /**
     * 文档可见性（PUBLIC 或 PRIVATE，为空时不更新）。
     */
    private String visibility;

    /**
     * 文章分类名称（为 null 时不更新）。
     */
    @Size(max = 64, message = "文章分类不能超过 64 个字符")
    private String category;

    /**
     * 文章标签列表（为 null 时不更新）。
     */
    private List<String> tags;
}
