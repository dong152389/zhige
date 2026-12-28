package com.zhige.module.file.client.ftp;

import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.ftp.FtpMode;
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
 * FTP 服务器文件存储客户端的配置类。
 */
@Data
public class FtpFileClientConfig implements FileClientConfig {

    /**
     * FTP 服务端存储基础目录路径。
     */
    @NotBlank(message = "FTP 基础路径不能为空")
    private String basePath;

    /**
     * 自定义访问域名（可选；留空时默认生成站内相对路径 {@code /api/files/{configId}/get/{path}}）。
     */
    private String domain = "";

    /**
     * FTP 服务器主机地址。
     */
    @NotBlank(message = "FTP 主机地址不能为空")
    private String host;

    /**
     * FTP 服务器端口号（通常为 21）。
     */
    @NotNull(message = "FTP 端口不能为空")
    @Min(value = 1, message = "FTP 端口号需在 1 到 65535 之间")
    @Max(value = 65535, message = "FTP 端口号需在 1 到 65535 之间")
    private Integer port = 21;

    /**
     * FTP 登录用户名。
     */
    @NotBlank(message = "FTP 用户名不能为空")
    private String username;

    /**
     * FTP 登录密码。
     */
    @NotBlank(message = "FTP 密码不能为空")
    private String password;

    /**
     * FTP 连接模式，可选值对应 {@link FtpMode}（{@code Passive} 或 {@code Active}）。
     */
    @NotBlank(message = "FTP 连接模式不能为空")
    private String mode = FtpMode.Passive.name();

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

    /**
     * 校验 FTP 连接模式必须为 {@code Active} 或 {@code Passive}。
     *
     * @return 模式合法时返回 {@code true}
     */
    @JsonIgnore
    @AssertTrue(message = "FTP 连接模式仅支持 Active 或 Passive")
    public boolean isModeValid() {
        if (StrUtil.isBlank(mode)) {
            return false;
        }
        try {
            FtpMode.valueOf(mode.trim());
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
