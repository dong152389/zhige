package com.zhige.module.progress.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 单篇文档阅读进度视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadProgressItemVO {

    private String docId;
    private String slug;
    private String title;
    private String sectionTitle;
    private int progressPercent;
    private String lastHeadingId;
    private int readCount;
    private LocalDateTime lastReadAt;
}
