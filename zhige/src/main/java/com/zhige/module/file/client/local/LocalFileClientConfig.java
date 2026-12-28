package com.zhige.module.file.client.local;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.zhige.module.file.client.FileClientConfig;
import com.zhige.module.file.client.FilePathUtils;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 本地磁盘文件存储客户端的配置类。
 */
@Data
public class LocalFileClientConfig implements FileClientConfig {

    /**
     * 本地磁盘存储根目录（支持相对路径如 {@code ./uploads} 或绝对路径如 {@code /data/uploads}）。
     */
    @NotBlank(message = "本地存储基础路径不能为空")
    private String basePath;

    /**
     * 自定义访问域名（可选；留空时默认生成站内相对路径 {@code /api/files/{configId}/get/{path}}）。
     */
    private String domain = "";

    /**
     * 校验自定义域名格式：允许留空，非空时必须为合法的 {@code http://} 或 {@code https://} URL。
     *
     * @return 格式合法时返回 {@code true}
     */
    @JsonIgnore
    @AssertTrue(message = "自定义域名必须为合法的 http:// 或 https:// 地址")
    public boolean isDomainValid() {
        return FilePathUtils.isOptionalHttpUrlValid(domain);
    }
}
