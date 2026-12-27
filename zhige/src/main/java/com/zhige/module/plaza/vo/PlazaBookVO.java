package com.zhige.module.plaza.vo;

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
public class PlazaBookVO {

    private String id;
    private String slug;
    private String name;
    private String description;
    private String coverUrl;
    private String category;
    @JsonProperty("isFeatured")
    private boolean isFeatured;
    private int likeCount;
    private int starCount;
    private long viewCount;
    private long docCount;
    private boolean liked;
    private boolean starred;
    private String ownerUsername;
    private String ownerNickname;
    private String ownerAvatarUrl;
    private LocalDateTime updatedAt;

    public static PlazaBookVO fromEntity(
            KbBook book,
            SysUser owner,
            long docCount,
            boolean liked,
            boolean starred
    ) {
        return PlazaBookVO.builder()
                .id(book.getId() == null ? null : String.valueOf(book.getId()))
                .slug(book.getSlug())
                .name(book.getName())
                .description(StrUtil.nullToEmpty(book.getDescription()))
                .coverUrl(StrUtil.nullToEmpty(book.getCoverUrl()))
                .category(book.getCategory())
                .isFeatured(Boolean.TRUE.equals(book.getIsFeatured()))
                .likeCount(book.getLikeCount() == null ? 0 : Math.max(0, book.getLikeCount()))
                .starCount(book.getStarCount() == null ? 0 : Math.max(0, book.getStarCount()))
                .viewCount(book.getViewCount() == null ? 0L : Math.max(0L, book.getViewCount()))
                .docCount(docCount)
                .liked(liked)
                .starred(starred)
                .ownerUsername(owner == null ? "" : StrUtil.nullToEmpty(owner.getUsername()))
                .ownerNickname(owner == null ? "" : StrUtil.nullToEmpty(owner.getNickname()))
                .ownerAvatarUrl(owner == null ? "" : StrUtil.nullToEmpty(owner.getAvatarUrl()))
                .updatedAt(book.getUpdatedAt())
                .build();
    }
}
