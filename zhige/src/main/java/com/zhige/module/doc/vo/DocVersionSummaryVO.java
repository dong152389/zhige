package com.zhige.module.doc.vo;

import com.zhige.module.doc.entity.DocVersion;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 文档历史版本摘要视图对象，用于版本列表展示（不含正文大字段）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocVersionSummaryVO {

    /**
     * 历史版本主键 ID（字符串序列化）。
     */
    private String id;

    /**
     * 所属文档节点 ID（字符串序列化）。
     */
    private String docId;

    /**
     * 版本号。
     */
    private int versionNo;

    /**
     * 发布时刻的文档标题快照。
     */
    private String title;

    /**
     * 发布变更备注。
     */
    private String changeLog;

    /**
     * 发布操作人用户 ID（字符串序列化）。
     */
    private String creatorId;

    /**
     * 版本快照创建时间。
     */
    private LocalDateTime createdAt;

    /**
     * 将历史版本实体转换为摘要视图对象。
     *
     * @param version 文档历史版本实体
     * @return 历史版本摘要视图对象
     */
    public static DocVersionSummaryVO fromEntity(DocVersion version) {
        return DocVersionSummaryVO.builder()
                .id(version.getId() == null ? null : String.valueOf(version.getId()))
                .docId(version.getDocId() == null ? null : String.valueOf(version.getDocId()))
                .versionNo(version.getVersionNo() == null ? 0 : version.getVersionNo())
                .title(version.getTitle())
                .changeLog(version.getChangeLog() == null ? "" : version.getChangeLog())
                .creatorId(version.getCreatorId() == null ? null : String.valueOf(version.getCreatorId()))
                .createdAt(version.getCreatedAt())
                .build();
    }
}
