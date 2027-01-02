package com.zhige.module.doc.vo;

import com.zhige.module.doc.entity.DocVersion;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 文档历史版本详情视图对象，包含完整快照正文内容。
 */
@Schema(description = "文档历史版本详情视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocVersionDetailVO {

    /**
     * 历史版本主键 ID（字符串序列化）。
     */
    @Schema(description = "历史版本主键 ID（字符串序列化）", example = "1880000000000000501")
    private String id;

    /**
     * 所属文档节点 ID（字符串序列化）。
     */
    @Schema(description = "所属文档节点 ID（字符串序列化）", example = "1880000000000000201")
    private String docId;

    /**
     * 版本号。
     */
    @Schema(description = "版本号", example = "3")
    private int versionNo;

    /**
     * 发布时刻的文档标题快照。
     */
    @Schema(description = "发布时刻的文档标题快照", example = "Spring Boot 4 升级实践")
    private String title;

    /**
     * 发布时刻的 Markdown 正文快照。
     */
    @Schema(description = "发布时刻的 Markdown 正文快照", example = "## 升级要点\n\n使用 spring-boot-starter-webmvc...")
    private String content;

    /**
     * 发布变更备注。
     */
    @Schema(description = "发布变更备注", example = "补充 Jackson 3 差异说明")
    private String changeLog;

    /**
     * 发布操作人用户 ID（字符串序列化）。
     */
    @Schema(description = "发布操作人用户 ID（字符串序列化）", example = "1880000000000000001")
    private String creatorId;

    /**
     * 版本快照创建时间。
     */
    @Schema(description = "版本快照创建时间", example = "2026-01-15T10:30:00")
    private LocalDateTime createdAt;

    /**
     * 将历史版本实体转换为包含正文的详情视图对象。
     *
     * @param version 文档历史版本实体
     * @return 历史版本详情视图对象
     */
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
