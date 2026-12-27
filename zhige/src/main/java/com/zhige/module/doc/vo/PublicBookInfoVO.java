package com.zhige.module.doc.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicBookInfoVO {

    private String id;
    private String slug;
    private String name;
    private String description;
    private String coverUrl;
    private String category;
    private String visibility;
    private int likeCount;
    private int starCount;
    private long viewCount;
    private long docCount;
    private boolean liked;
    private boolean starred;
    @JsonProperty("isOwner")
    private boolean isOwner;
    private String ownerUsername;
    private String ownerNickname;
    private String ownerAvatarUrl;
    private LocalDateTime updatedAt;
}
