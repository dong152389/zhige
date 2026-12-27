package com.zhige.module.site.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShowcaseDocVO {

    private String id;
    private String slug;
    private String title;
    private String excerpt;
    private String category;
    private String subGroupId;
    private String subGroupTitle;
    private int wordCount;
    private LocalDateTime lastPublishedAt;
}
