package com.zhige.module.user.vo;

import cn.hutool.core.util.StrUtil;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.user.entity.SysUser;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicUserProfileVO {

    private String id;
    private String username;
    private String nickname;
    private String avatarUrl;
    private String bio;
    private LocalDateTime createdAt;
    private long publicBookCount;
    private List<PublicBookSummary> books;

    public static PublicUserProfileVO fromEntity(SysUser user) {
        return fromEntity(user, List.of());
    }

    public static PublicUserProfileVO fromEntity(SysUser user, List<PublicBookSummary> books) {
        List<PublicBookSummary> safeBooks = books == null ? List.of() : books;
        return PublicUserProfileVO.builder()
                .id(user.getId() == null ? null : String.valueOf(user.getId()))
                .username(user.getUsername())
                .nickname(user.getNickname())
                .avatarUrl(user.getAvatarUrl() == null ? "" : user.getAvatarUrl())
                .bio(user.getBio() == null ? "" : user.getBio())
                .createdAt(user.getCreatedAt())
                .publicBookCount(safeBooks.size())
                .books(safeBooks)
                .build();
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PublicBookSummary {

        private String id;
        private String slug;
        private String name;
        private String description;
        private String coverUrl;
        private String category;
        private int likeCount;
        private int starCount;
        private LocalDateTime updatedAt;

        public static PublicBookSummary fromEntity(KbBook book) {
            return PublicBookSummary.builder()
                    .id(book.getId() == null ? null : String.valueOf(book.getId()))
                    .slug(book.getSlug())
                    .name(book.getName())
                    .description(StrUtil.nullToEmpty(book.getDescription()))
                    .coverUrl(StrUtil.nullToEmpty(book.getCoverUrl()))
                    .category(book.getCategory())
                    .likeCount(book.getLikeCount() == null ? 0 : book.getLikeCount())
                    .starCount(book.getStarCount() == null ? 0 : book.getStarCount())
                    .updatedAt(book.getUpdatedAt())
                    .build();
        }
    }
}
