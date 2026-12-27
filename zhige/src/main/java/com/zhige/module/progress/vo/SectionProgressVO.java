package com.zhige.module.progress.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 顶层栏目阅读进度视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SectionProgressVO {

    private String sectionId;
    private String sectionTitle;
    private String firstDocSlug;
    private int readCount;
    private int totalCount;
    private int percent;
}
