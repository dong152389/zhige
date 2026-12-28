package com.zhige.module.file.client.db;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.zhige.module.file.client.FileClientConfig;
import com.zhige.module.file.client.FilePathUtils;
import jakarta.validation.constraints.AssertTrue;
import lombok.Data;

/**
 * 数据库文件存储客户端的配置类。
 * <p>
 * 文件二进制内容将直接持久化到 {@code sys_file_content} 表，适合轻量级部署或零外部依赖场景。
 */
@Data
public class DbFileClientConfig implements FileClientConfig {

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
