package com.zhige.module.doc.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocBreadcrumbVO {

    private String title;
    private String slug;
    private boolean readable;
}
