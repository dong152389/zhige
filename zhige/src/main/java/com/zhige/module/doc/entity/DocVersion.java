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
@TableName("doc_version")
public class DocVersion {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    @TableField("doc_id")
    private Long docId;

    @TableField("book_id")
    private Long bookId;

    @TableField("version_no")
    private Integer versionNo;

    private String title;

    private String content;

    @TableField("change_log")
    private String changeLog;

    @TableField("creator_id")
    private Long creatorId;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
