package com.zhige.module.recycle.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleNodeVO {

    private String id;
    private String bookId;
    private String bookName;
    private String nodeType;
    private String title;
    private String slug;
    private int childCount;
    private LocalDateTime deletedAt;
    private LocalDateTime expiresAt;
}
