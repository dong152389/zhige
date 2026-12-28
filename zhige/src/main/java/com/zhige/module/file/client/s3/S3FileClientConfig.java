package com.zhige.module.file.client.s3;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.zhige.module.file.client.FileClientConfig;
import com.zhige.module.file.client.FilePathUtils;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * S3 兼容对象存储客户端的配置类。
 * <p>
 * 支持 MinIO、Silo、阿里云 OSS、腾讯云 COS、七牛云 Kodo、华为云 OBS、火山引擎 TOS 及 AWS S3。
 */
@Data
public class S3FileClientConfig implements FileClientConfig {

    /**
     * 七牛云 S3 端点特征后缀。
     */
    public static final String ENDPOINT_QINIU = "qiniucs.com";

    /**
     * 阿里云 OSS 端点特征后缀。
     */
    public static final String ENDPOINT_ALIYUN = "aliyuncs.com";

    /**
     * 腾讯云 COS 端点特征后缀。
     */
    public static final String ENDPOINT_TENCENT = "myqcloud.com";

    /**
     * 火山云 TOS 端点特征后缀。
     */
    public static final String ENDPOINT_VOLCES = "volces.com";

    /**
     * 节点地址（如 {@code http://127.0.0.1:9000}、{@code oss-cn-hangzhou.aliyuncs.com}）。
     */
    @NotBlank(message = "S3 节点地址（endpoint）不能为空")
    private String endpoint;

    /**
     * 自定义访问域名（可选，支持绑定 CDN 域名；使用七牛云时必填）。
     */
    private String domain = "";

    /**
     * 存储桶（Bucket）名称。
     */
    @NotBlank(message = "存储桶（bucket）不能为空")
    private String bucket;

    /**
     * 访问密钥 Access Key。
     */
    @NotBlank(message = "Access Key 不能为空")
    private String accessKey;

    /**
     * 访问密钥 Access Secret。
     */
    @NotBlank(message = "Access Secret 不能为空")
    private String accessSecret;

    /**
     * 是否启用 Path-Style 访问风格（MinIO / Silo 等自建服务通常需开启）。
     */
    @NotNull(message = "是否启用 Path-Style 访问不能为空")
    private Boolean enablePathStyleAccess = false;

    /**
     * 是否公开访问：开启时返回对象存储直链；关闭时由后端代理读取私有桶，避免文章配图签名过期。
     */
    @NotNull(message = "是否公开访问不能为空")
    private Boolean enablePublicAccess = true;

    /**
     * 区域标识（可选；留空时自动从 endpoint 识别，无法识别时回退为 {@code us-east-1}）。
     */
    private String region = "";

    /**
     * 校验自定义域名：非空时必须为合法的 HTTP(S) URL，且当端点为七牛云时域名不能为空。
     *
     * @return 校验通过返回 {@code true}
     */
    @JsonIgnore
    @AssertTrue(message = "自定义域名格式非法（使用七牛云时必须填写合法的 http:// 或 https:// 域名）")
    public boolean isDomainValid() {
        if (StrUtil.contains(endpoint, ENDPOINT_QINIU) && StrUtil.isBlank(domain)) {
            return false;
        }
        return FilePathUtils.isOptionalHttpUrlValid(domain);
    }
}
