package com.zhige.module.recycle.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 回收站条目展示视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleNodeVO {

    private String id;
    private String nodeType;
    private String title;
    private String slug;
    private String visibility;
    private int childCount;
    private LocalDateTime deletedAt;
    private LocalDateTime expiresAt;
}
