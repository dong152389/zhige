package com.zhige.module.progress.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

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
