package com.zhige.module.doc.vo;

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
public class DocPublishVO {

    private String id;
    private int versionNo;
    private int wordCount;
    private LocalDateTime lastPublishedAt;
    private List<TocItemVO> publishedToc;
}
