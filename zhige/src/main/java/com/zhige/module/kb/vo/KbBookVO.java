package com.zhige.module.kb.vo;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.user.entity.SysUser;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KbBookVO {

    private String id;
    private String ownerId;
    private String ownerUsername;
    private String ownerNickname;
    private String slug;
    private String name;
    private String description;
    private String coverUrl;
    private String category;
    private String visibility;
    private boolean showInPlaza;
    private boolean hasAccessPassword;
    @JsonProperty("isFeatured")
    private boolean isFeatured;
    private String auditStatus;
    private int likeCount;
    private int starCount;
    private long viewCount;
    private long docCount;
    private boolean liked;
    private boolean starred;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static KbBookVO fromEntity(
            KbBook book,
            SysUser owner,
            long docCount,
            boolean liked,
            boolean starred
    ) {
        return KbBookVO.builder()
                .id(book.getId() == null ? null : String.valueOf(book.getId()))
                .ownerId(book.getOwnerId() == null ? null : String.valueOf(book.getOwnerId()))
                .ownerUsername(owner == null ? "" : StrUtil.nullToEmpty(owner.getUsername()))
                .ownerNickname(owner == null ? "" : StrUtil.nullToEmpty(owner.getNickname()))
                .slug(book.getSlug())
                .name(book.getName())
                .description(StrUtil.nullToEmpty(book.getDescription()))
                .coverUrl(StrUtil.nullToEmpty(book.getCoverUrl()))
                .category(book.getCategory())
                .visibility(book.getVisibility())
                .showInPlaza(Boolean.TRUE.equals(book.getShowInPlaza()))
                .hasAccessPassword(StrUtil.isNotBlank(book.getAccessPasswordHash()))
                .isFeatured(Boolean.TRUE.equals(book.getIsFeatured()))
                .auditStatus(book.getAuditStatus())
                .likeCount(book.getLikeCount() == null ? 0 : book.getLikeCount())
                .starCount(book.getStarCount() == null ? 0 : book.getStarCount())
                .viewCount(book.getViewCount() == null ? 0L : book.getViewCount())
                .docCount(docCount)
                .liked(liked)
                .starred(starred)
                .createdAt(book.getCreatedAt())
                .updatedAt(book.getUpdatedAt())
                .build();
    }
}
