package com.zhige.module.doc.vo;

import cn.hutool.core.util.StrUtil;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.user.entity.SysUser;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookPasswordTeaserVO {

    private String bookId;
    private String slug;
    private String name;
    private String description;
    private String coverUrl;
    private String category;
    private String ownerUsername;
    private String ownerNickname;
    private String ownerAvatarUrl;

    public static BookPasswordTeaserVO of(KbBook book, SysUser owner) {
        return BookPasswordTeaserVO.builder()
                .bookId(book.getId() == null ? null : String.valueOf(book.getId()))
                .slug(book.getSlug())
                .name(book.getName())
                .description(StrUtil.nullToEmpty(book.getDescription()))
                .coverUrl(StrUtil.nullToEmpty(book.getCoverUrl()))
                .category(book.getCategory())
                .ownerUsername(owner == null ? "" : StrUtil.nullToEmpty(owner.getUsername()))
                .ownerNickname(owner == null ? "" : StrUtil.nullToEmpty(owner.getNickname()))
                .ownerAvatarUrl(owner == null ? "" : StrUtil.nullToEmpty(owner.getAvatarUrl()))
                .build();
    }
}
