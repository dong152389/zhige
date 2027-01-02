package com.zhige.module.doc.vo;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.service.DocTaxonomyUtils;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 左侧目录树节点视图对象，支持递归嵌套子节点。
 */
@Schema(description = "左侧目录树节点视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NoteTreeNodeVO {

    /**
     * 节点 ID（字符串序列化）。
     */
    @Schema(description = "节点 ID（字符串序列化）", example = "1880000000000000201")
    private String id;

    /**
     * 父节点 ID（顶层节点为 {@code "0"}）。
     */
    @Schema(description = "父节点 ID（顶层节点为 0）", example = "0")
    private String parentId;

    /**
     * 节点类型（DOC、GROUP 或 LINK）。
     */
    @Schema(description = "节点类型（DOC、GROUP 或 LINK）", example = "DOC")
    private String nodeType;

    /**
     * 节点路径标识（slug）。
     */
    @Schema(description = "节点路径标识（slug）", example = "spring-boot-4-guide")
    private String slug;

    /**
     * 节点显示标题。
     */
    @Schema(description = "节点显示标题", example = "Spring Boot 4 升级实践")
    private String title;

    /**
     * 外链节点跳转地址（仅 LINK 类型有值）。
     */
    @Schema(description = "外链节点跳转地址（仅 LINK 类型有值）", example = "https://example.com")
    private String externalUrl;

    /**
     * 节点可见性（PUBLIC 或 PRIVATE）。
     */
    @Schema(description = "节点可见性（PUBLIC 或 PRIVATE）", example = "PUBLIC")
    private String visibility;

    /**
     * 文章分类名称。
     */
    @Schema(description = "文章分类名称", example = "后端开发")
    private String category;

    /**
     * 文章标签列表。
     */
    @Schema(description = "文章标签列表")
    @Builder.Default
    private List<String> tags = new ArrayList<>();

    /**
     * 同级节点排序序号。
     */
    @Schema(description = "同级节点排序序号", example = "10")
    private int sortOrder;

    /**
     * 节点层级深度（1-4）。
     */
    @Schema(description = "节点层级深度（1-4）", example = "1")
    private int depth;

    /**
     * 是否已发布。
     */
    @Schema(description = "是否已发布", example = "true")
    @JsonProperty("isPublished")
    private boolean isPublished;

    /**
     * 是否存在尚未发布的草稿改动。
     */
    @Schema(description = "是否存在尚未发布的草稿改动", example = "false")
    private boolean hasUnpublishedChanges;

    /**
     * 当前最新已发布版本号。
     */
    @Schema(description = "当前最新已发布版本号", example = "3")
    private int currentVersionNo;

    /**
     * 文档字数统计。
     */
    @Schema(description = "文档字数统计", example = "2350")
    private int wordCount;

    /**
     * 对当前访问者是否可读（用于区分纯目录占位节点与可打开正文节点）。
     */
    @Schema(description = "对当前访问者是否可读（用于区分纯目录占位节点与可打开正文节点）", example = "true")
    private boolean readable;

    /**
     * 最近一次发布时间。
     */
    @Schema(description = "最近一次发布时间", example = "2026-01-15T10:30:00")
    private LocalDateTime lastPublishedAt;

    /**
     * 节点记录最近更新时间。
     */
    @Schema(description = "节点记录最近更新时间", example = "2026-01-15T10:35:00")
    private LocalDateTime updatedAt;

    /**
     * 子节点列表。
     */
    @Schema(description = "子节点列表")
    @Builder.Default
    private List<NoteTreeNodeVO> children = new ArrayList<>();

    /**
     * 将目录节点实体转换为树节点视图对象。
     *
     * @param node     目录节点实体
     * @param readable 当前访问者是否可直接阅读该节点
     * @return 目录树节点视图对象
     */
    public static NoteTreeNodeVO fromEntity(DocNode node, boolean readable) {
        String visibility = node.getVisibility() == null ? DocConstants.VISIBILITY_PUBLIC : node.getVisibility();
        return NoteTreeNodeVO.builder()
                .id(node.getId() == null ? null : String.valueOf(node.getId()))
                .parentId(node.getParentId() == null ? "0" : String.valueOf(node.getParentId()))
                .nodeType(node.getNodeType())
                .slug(node.getSlug())
                .title(node.getTitle())
                .externalUrl(node.getExternalUrl())
                .visibility(visibility)
                .category(StrUtil.trimToEmpty(node.getCategory()))
                .tags(new ArrayList<>(DocTaxonomyUtils.parseTags(node.getTags())))
                .sortOrder(node.getSortOrder() == null ? 0 : node.getSortOrder())
                .depth(node.getDepth() == null ? 1 : node.getDepth())
                .isPublished(Boolean.TRUE.equals(node.getIsPublished()))
                .hasUnpublishedChanges(Boolean.TRUE.equals(node.getHasUnpublishedChanges()))
                .currentVersionNo(node.getCurrentVersionNo() == null ? 0 : node.getCurrentVersionNo())
                .wordCount(node.getWordCount() == null ? 0 : node.getWordCount())
                .readable(readable)
                .lastPublishedAt(node.getLastPublishedAt())
                .updatedAt(node.getUpdatedAt())
                .children(new ArrayList<>())
                .build();
    }
}
