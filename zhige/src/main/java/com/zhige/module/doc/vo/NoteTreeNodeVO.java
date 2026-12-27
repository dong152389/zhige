package com.zhige.module.doc.vo;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.service.DocTaxonomyUtils;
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
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NoteTreeNodeVO {

    /**
     * 节点 ID（字符串序列化）。
     */
    private String id;

    /**
     * 父节点 ID（顶层节点为 {@code "0"}）。
     */
    private String parentId;

    /**
     * 节点类型（DOC、GROUP 或 LINK）。
     */
    private String nodeType;

    /**
     * 节点路径标识（slug）。
     */
    private String slug;

    /**
     * 节点显示标题。
     */
    private String title;

    /**
     * 外链节点跳转地址（仅 LINK 类型有值）。
     */
    private String externalUrl;

    /**
     * 节点可见性（PUBLIC 或 PRIVATE）。
     */
    private String visibility;

    /**
     * 文章分类名称。
     */
    private String category;

    /**
     * 文章标签列表。
     */
    @Builder.Default
    private List<String> tags = new ArrayList<>();

    /**
     * 同级节点排序序号。
     */
    private int sortOrder;

    /**
     * 节点层级深度（1-4）。
     */
    private int depth;

    /**
     * 是否已发布。
     */
    @JsonProperty("isPublished")
    private boolean isPublished;

    /**
     * 是否存在尚未发布的草稿改动。
     */
    private boolean hasUnpublishedChanges;

    /**
     * 当前最新已发布版本号。
     */
    private int currentVersionNo;

    /**
     * 文档字数统计。
     */
    private int wordCount;

    /**
     * 对当前访问者是否可读（用于区分纯目录占位节点与可打开正文节点）。
     */
    private boolean readable;

    /**
     * 最近一次发布时间。
     */
    private LocalDateTime lastPublishedAt;

    /**
     * 节点记录最近更新时间。
     */
    private LocalDateTime updatedAt;

    /**
     * 子节点列表。
     */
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
