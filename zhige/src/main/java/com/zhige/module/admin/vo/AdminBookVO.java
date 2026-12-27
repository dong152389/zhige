package com.zhige.module.admin.vo;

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
public class AdminBookVO {

    private String id;
    private String slug;
    private String name;
    private String description;
    private String category;
    private String visibility;
    private boolean showInPlaza;
    @JsonProperty("isFeatured")
    private boolean isFeatured;
    private String auditStatus;
    private int likeCount;
    private int starCount;
    private long viewCount;
    private String ownerId;
    private String ownerUsername;
    private String ownerNickname;
    private LocalDateTime updatedAt;

    public static AdminBookVO fromEntity(KbBook book, SysUser owner) {
        return AdminBookVO.builder()
                .id(book.getId() == null ? null : String.valueOf(book.getId()))
                .slug(book.getSlug())
                .name(book.getName())
                .description(StrUtil.nullToEmpty(book.getDescription()))
                .category(book.getCategory())
                .visibility(book.getVisibility())
                .showInPlaza(Boolean.TRUE.equals(book.getShowInPlaza()))
                .isFeatured(Boolean.TRUE.equals(book.getIsFeatured()))
                .auditStatus(book.getAuditStatus())
                .likeCount(book.getLikeCount() == null ? 0 : Math.max(0, book.getLikeCount()))
                .starCount(book.getStarCount() == null ? 0 : Math.max(0, book.getStarCount()))
                .viewCount(book.getViewCount() == null ? 0L : Math.max(0L, book.getViewCount()))
                .ownerId(book.getOwnerId() == null ? null : String.valueOf(book.getOwnerId()))
                .ownerUsername(owner == null ? "" : StrUtil.nullToEmpty(owner.getUsername()))
                .ownerNickname(owner == null ? "" : StrUtil.nullToEmpty(owner.getNickname()))
                .updatedAt(book.getUpdatedAt())
                .build();
    }
}
