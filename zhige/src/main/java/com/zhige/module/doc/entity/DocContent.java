package com.zhige.module.doc.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 文档正文内容实体（对应表 `doc_content`），与目录元数据表冷热分离存储。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("doc_content")
public class DocContent {

    /**
     * 关联的文档节点主键 ID（手动输入，与 `doc_node.id` 一致）。
     */
    @TableId(value = "doc_id", type = IdType.INPUT)
    private Long docId;

    /**
     * 当前编辑态草稿 Markdown 正文。
     */
    @TableField("draft_content")
    private String draftContent;

    /**
     * 已正式发布的 Markdown 正文快照。
     */
    @TableField("published_content")
    private String publishedContent;

    /**
     * 已发布正文提取的 TOC 大纲 JSON 序列化文本。
     */
    @TableField("published_toc_json")
    private String publishedTocJson;

    /**
     * 正文记录最近更新时间。
     */
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
