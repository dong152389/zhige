package com.zhige.module.file.client.sftp;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.zhige.module.file.client.FileClientConfig;
import com.zhige.module.file.client.FilePathUtils;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * SFTP 服务器文件存储客户端的配置类。
 */
@Data
public class SftpFileClientConfig implements FileClientConfig {

    /**
     * SFTP 服务端存储基础目录路径。
     */
    @NotBlank(message = "SFTP 基础路径不能为空")
    private String basePath;

    /**
     * 自定义访问域名（可选；留空时默认生成站内相对路径 {@code /api/files/{configId}/get/{path}}）。
     */
    private String domain = "";

    /**
     * SFTP 服务器主机地址。
     */
    @NotBlank(message = "SFTP 主机地址不能为空")
    private String host;

    /**
     * SFTP 服务器端口号（通常为 22）。
     */
    @NotNull(message = "SFTP 端口不能为空")
    @Min(value = 1, message = "SFTP 端口号需在 1 到 65535 之间")
    @Max(value = 65535, message = "SFTP 端口号需在 1 到 65535 之间")
    private Integer port = 22;

    /**
     * SFTP 登录用户名。
     */
    @NotBlank(message = "SFTP 用户名不能为空")
    private String username;

    /**
     * SFTP 登录密码。
     */
    @NotBlank(message = "SFTP 密码不能为空")
    private String password;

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
