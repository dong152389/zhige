package com.zhige.module.file.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 新增或更新文件存储配置的请求参数对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileConfigSaveRequest {

    /**
     * 存储配置名称（如「默认本地存储」「阿里云 OSS 生产桶」）。
     */
    @NotBlank(message = "配置名称不能为空")
    @Size(max = 64, message = "配置名称最多 64 个字符")
    private String name;

    /**
     * 存储器类型编码（1=DB, 10=LOCAL, 11=FTP, 12=SFTP, 20=S3；新建时必填，更新时保持原类型不变）。
     */
    private Integer storage;

    /**
     * 备注说明。
     */
    @Size(max = 256, message = "备注最多 256 个字符")
    private String remark;

    /**
     * 对应存储器类型的具体配置键值映射。
     */
    @NotNull(message = "存储器配置参数不能为空")
    private Map<String, Object> config;
}
