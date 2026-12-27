package com.zhige.module.kb.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InteractionStatusVO {

    private boolean liked;
    private boolean starred;
    private int likeCount;
    private int starCount;
}
