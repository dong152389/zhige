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

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("doc_content")
public class DocContent {

    @TableId(value = "doc_id", type = IdType.INPUT)
    private Long docId;

    @TableField("book_id")
    private Long bookId;

    @TableField("draft_content")
    private String draftContent;

    @TableField("published_content")
    private String publishedContent;

    @TableField("published_toc_json")
    private String publishedTocJson;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
