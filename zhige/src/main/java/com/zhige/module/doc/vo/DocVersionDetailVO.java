package com.zhige.module.doc.vo;

import com.zhige.module.doc.entity.DocVersion;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocVersionDetailVO {

    private String id;
    private String docId;
    private int versionNo;
    private String title;
    private String content;
    private String changeLog;
    private String creatorId;
    private LocalDateTime createdAt;

    public static DocVersionDetailVO fromEntity(DocVersion version) {
        return DocVersionDetailVO.builder()
                .id(version.getId() == null ? null : String.valueOf(version.getId()))
                .docId(version.getDocId() == null ? null : String.valueOf(version.getDocId()))
                .versionNo(version.getVersionNo() == null ? 0 : version.getVersionNo())
                .title(version.getTitle())
                .content(version.getContent() == null ? "" : version.getContent())
                .changeLog(version.getChangeLog() == null ? "" : version.getChangeLog())
                .creatorId(version.getCreatorId() == null ? null : String.valueOf(version.getCreatorId()))
                .createdAt(version.getCreatedAt())
                .build();
    }
}
