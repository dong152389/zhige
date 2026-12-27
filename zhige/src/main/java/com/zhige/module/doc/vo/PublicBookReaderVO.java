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
public class PublicBookReaderVO {

    private PublicBookInfoVO book;
    private String firstDocSlug;
    @Builder.Default
    private List<PublicDocTreeNodeVO> tree = new ArrayList<>();
}
