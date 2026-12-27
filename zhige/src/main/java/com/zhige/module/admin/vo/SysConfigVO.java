package com.zhige.module.admin.vo;

import com.zhige.module.admin.entity.SysConfig;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SysConfigVO {

    private String configKey;
    private String configValue;
    private String description;
    private LocalDateTime updatedAt;

    public static SysConfigVO fromEntity(SysConfig entity) {
        return SysConfigVO.builder()
                .configKey(entity.getConfigKey())
                .configValue(entity.getConfigValue())
                .description(entity.getDescription() == null ? "" : entity.getDescription())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
