package com.zhige.module.file.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.net.URI;

/**
 * 兼容 S3 协议的对象存储实现（适用于 Silo、MinIO、OSS 及 AWS S3），当 {@code zhige.storage.provider=s3} 时启用。
 */
@Slf4j
@Service
@ConditionalOnProperty(prefix = "zhige.storage", name = "provider", havingValue = "s3")
public class S3StorageService implements StorageService, DisposableBean {

    private final S3Client s3Client;
    private final String bucket;
    private final String publicBaseUrl;
    private final String endpoint;
    private final String region;
    private final boolean pathStyleAccess;

    /**
     * 根据系统配置构建 S3 客户端与访问参数。
     *
     * @param properties 知阁全局配置属性
     * @throws IllegalArgumentException 当启用 S3 模式但未配置 bucket 名称时抛出
     */
    @Autowired
    public S3StorageService(ZhigeProperties properties) {
        ZhigeProperties.Storage storage = properties.getStorage();
        ZhigeProperties.Storage.S3 s3 = storage.getS3();
        if (StrUtil.isBlank(s3.getBucket())) {
            throw new IllegalArgumentException("zhige.storage.s3.bucket must not be blank when provider=s3");
        }
        this.bucket = s3.getBucket().trim();
        this.region = StrUtil.blankToDefault(s3.getRegion(), "us-east-1").trim();
        this.endpoint = StrUtil.trimToEmpty(s3.getEndpoint());
        this.pathStyleAccess = s3.isPathStyleAccess();
        this.publicBaseUrl = stripTrailingSlashes(StrUtil.trimToEmpty(storage.getPublicBaseUrl()));

        S3ClientBuilder builder = S3Client.builder()
                .region(Region.of(this.region))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(this.pathStyleAccess)
                        .build());

        if (StrUtil.isNotBlank(s3.getAccessKey()) && StrUtil.isNotBlank(s3.getSecretKey())) {
            builder.credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(s3.getAccessKey().trim(), s3.getSecretKey().trim())
            ));
        }
        if (StrUtil.isNotBlank(this.endpoint)) {
            builder.endpointOverride(URI.create(this.endpoint));
        }
        this.s3Client = builder.build();
    }

    /**
     * 供单元测试注入自定义 {@link S3Client} 的包级构造方法。
     *
     * @param s3Client        S3 客户端实例
     * @param bucket          目标存储桶名称
     * @param publicBaseUrl   自定义公开访问基础 URL
     * @param endpoint        自定义 S3 端点地址
     * @param region          区域标识
     * @param pathStyleAccess 是否启用路径风格访问
     */
    S3StorageService(
            S3Client s3Client,
            String bucket,
            String publicBaseUrl,
            String endpoint,
            String region,
            boolean pathStyleAccess
    ) {
        this.s3Client = s3Client;
        this.bucket = bucket;
        this.publicBaseUrl = stripTrailingSlashes(StrUtil.trimToEmpty(publicBaseUrl));
        this.endpoint = StrUtil.trimToEmpty(endpoint);
        this.region = StrUtil.blankToDefault(region, "us-east-1");
        this.pathStyleAccess = pathStyleAccess;
    }

    /**
     * 返回 S3 存储类型标识。
     *
     * @return 固定返回 {@link #STORAGE_TYPE_S3}
     */
    @Override
    public String getStorageType() {
        return STORAGE_TYPE_S3;
    }

    /**
     * 上传对象字节数据至 S3 存储桶并返回公开访问 URL。
     *
     * @param objectKey   对象键路径
     * @param data        待上传的字节数组
     * @param contentType 对象 MIME 类型
     * @return 对象公开访问 URL
     * @throws BizException 当路径非法或 S3 上传失败时抛出
     */
    @Override
    public String putObject(String objectKey, byte[] data, String contentType) {
        String safeKey = StorageService.normalizeObjectKey(objectKey);
        try {
            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(safeKey)
                    .contentType(contentType)
                    .contentLength((long) data.length)
                    .build();
            s3Client.putObject(request, RequestBody.fromBytes(data));
            return getPublicUrl(safeKey);
        } catch (RuntimeException ex) {
            log.error("上传对象至 S3 失败：bucket={}, key={}", bucket, safeKey, ex);
            throw new BizException(ErrorCodeConstants.STORAGE_S3_UPLOAD_FAILED);
        }
    }

    /**
     * 从 S3 存储桶删除指定对象；删除异常仅记录告警日志。
     *
     * @param objectKey 对象键路径
     * @throws BizException 当路径非法时抛出
     */
    @Override
    public void deleteObject(String objectKey) {
        String safeKey = StorageService.normalizeObjectKey(objectKey);
        try {
            DeleteObjectRequest request = DeleteObjectRequest.builder()
                    .bucket(bucket)
                    .key(safeKey)
                    .build();
            s3Client.deleteObject(request);
        } catch (RuntimeException ex) {
            log.warn("从 S3 删除对象失败：bucket={}, key={}", bucket, safeKey, ex);
        }
    }

    /**
     * 计算指定对象在当前 S3 配置下的公开访问 URL，优先使用自定义公开访问域名前缀。
     *
     * @param objectKey 对象键路径
     * @return 对象公开访问 URL
     * @throws BizException 当路径非法时抛出
     */
    @Override
    public String getPublicUrl(String objectKey) {
        String safeKey = StorageService.normalizeObjectKey(objectKey);
        if (StrUtil.isNotBlank(publicBaseUrl) && !"/uploads".equals(publicBaseUrl)) {
            return publicBaseUrl + "/" + safeKey;
        }
        if (StrUtil.isNotBlank(endpoint)) {
            String normalizedEndpoint = stripTrailingSlashes(endpoint);
            if (pathStyleAccess) {
                return normalizedEndpoint + "/" + bucket + "/" + safeKey;
            }
            URI uri = URI.create(normalizedEndpoint);
            String host = uri.getHost();
            int port = uri.getPort();
            String authority = bucket + "." + host + (port > 0 ? ":" + port : "");
            String path = stripTrailingSlashes(StrUtil.trimToEmpty(uri.getRawPath()));
            return uri.getScheme() + "://" + authority + path + "/" + safeKey;
        }
        return "https://" + bucket + ".s3." + region + ".amazonaws.com/" + safeKey;
    }

    /**
     * 在 Spring 容器销毁时关闭底层 S3 客户端并释放连接资源。
     */
    @Override
    public void destroy() {
        s3Client.close();
    }

    /**
     * 移除字符串末尾所有斜杠字符。
     *
     * @param value 原始 URL 或路径字符串
     * @return 去除末尾斜杠后的字符串
     */
    private static String stripTrailingSlashes(String value) {
        String result = value;
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
