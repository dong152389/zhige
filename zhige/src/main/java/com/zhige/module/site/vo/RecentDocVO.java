package com.zhige.module.site.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 首页最新文章列表项视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecentDocVO {

    private String id;
    private String slug;
    private String title;
    private String excerpt;
    private String visibility;
    private String category;
    private List<String> tags;
    private List<String> parentPath;
    private int wordCount;
    private LocalDateTime lastPublishedAt;
    private LocalDateTime updatedAt;
}
