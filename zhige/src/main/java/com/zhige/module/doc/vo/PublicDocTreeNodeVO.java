package com.zhige.module.doc.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicDocTreeNodeVO {

    private String id;
    private String parentId;
    private String nodeType;
    private String slug;
    private String title;
    private String externalUrl;
    private int depth;
    private boolean readable;
    @Builder.Default
    private List<PublicDocTreeNodeVO> children = new ArrayList<>();
}
