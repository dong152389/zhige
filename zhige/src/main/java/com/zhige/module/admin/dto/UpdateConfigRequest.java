package com.zhige.module.admin.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateConfigRequest {

    @NotEmpty(message = "配置列表不能为空")
    @Valid
    private List<ConfigItem> configs;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ConfigItem {

        @NotBlank(message = "configKey 不能为空")
        @Size(max = 64, message = "configKey 长度不能超过64个字符")
        private String configKey;

        @NotNull(message = "configValue 不能为空")
        @Size(max = 512, message = "configValue 长度不能超过512个字符")
        private String configValue;
    }
}
