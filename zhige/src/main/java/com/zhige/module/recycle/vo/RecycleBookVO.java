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
public class RecycleBookVO {

    private String id;
    private String slug;
    private String name;
    private String description;
    private String visibility;
    private LocalDateTime deletedAt;
    private LocalDateTime expiresAt;
}
