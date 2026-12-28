package com.zhige.module.file.client.s3;

import cn.hutool.core.io.IoUtil;
import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.file.client.AbstractFileClient;
import com.zhige.module.file.client.FilePathUtils;
import com.zhige.module.file.enums.FileStorageEnum;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.utils.SdkAutoCloseable;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;

/**
 * 基于 AWS SDK v2 S3 协议的对象存储客户端实现。
 * <p>
 * 兼容 MinIO、Silo、阿里云 OSS、腾讯云 COS、七牛云 Kodo、华为云 OBS、火山引擎 TOS 及 AWS S3，
 * 支持配置热更新并安全释放旧客户端连接池。
 */
@Slf4j
public class S3FileClient extends AbstractFileClient<S3FileClientConfig> {

    /** HTTP 建立连接超时时间。 */
    private static final Duration HTTP_CONNECTION_TIMEOUT = Duration.ofSeconds(15);
    /** HTTP 读写 Socket 超时时间。 */
    private static final Duration HTTP_SOCKET_TIMEOUT = Duration.ofMinutes(3);
    /** 连接池获取连接超时时间。 */
    private static final Duration HTTP_CONNECTION_ACQUISITION_TIMEOUT = Duration.ofSeconds(30);
    /** 连接最大空闲时长。 */
    private static final Duration HTTP_CONNECTION_MAX_IDLE_TIME = Duration.ofSeconds(30);
    /** 连接池最大连接数。 */
    private static final int HTTP_MAX_CONNECTIONS = 100;
    /** 单次 API 调用尝试超时时间。 */
    private static final Duration API_CALL_ATTEMPT_TIMEOUT = Duration.ofMinutes(3);
    /** 单次 API 调用总超时时间（含重试）。 */
    private static final Duration API_CALL_TIMEOUT = Duration.ofMinutes(6);
    /** SDK 标准重试最大尝试次数（含首次）。 */
    private static final int MAX_RETRY_ATTEMPTS = 4;

    private volatile S3Client client;
    private volatile String effectiveDomain;

    /**
     * 构造 S3 文件存储客户端实例。
     *
     * @param id     文件存储配置 ID
     * @param config S3 存储配置
     */
    public S3FileClient(Long id, S3FileClientConfig config) {
        super(id, config);
    }

    /**
     * 供单元测试注入模拟 {@link S3Client} 的包级构造方法。
     *
     * @param id         文件存储配置 ID
     * @param config     S3 存储配置
     * @param mockClient 自定义 S3 客户端实例
     */
    S3FileClient(Long id, S3FileClientConfig config, S3Client mockClient) {
        super(id, config);
        this.client = mockClient;
        this.effectiveDomain = resolveEffectiveDomain();
    }

    /**
     * 初始化或热重建底层 AWS S3 客户端及有效访问域名，并安全关闭旧客户端连接池。
     */
    @Override
    protected synchronized void doInit() {
        String resolvedDomain = resolveEffectiveDomain();
        String regionStr = resolveRegion();
        Region region = Region.of(regionStr);
        AwsCredentialsProvider credentialsProvider = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(config.getAccessKey().trim(), config.getAccessSecret().trim())
        );
        URI endpointUri = URI.create(buildEndpoint());
        S3Configuration serviceConfiguration = S3Configuration.builder()
                .pathStyleAccessEnabled(Boolean.TRUE.equals(config.getEnablePathStyleAccess()))
                .chunkedEncodingEnabled(false)
                .build();
        Apache5HttpClient.Builder httpClientBuilder = Apache5HttpClient.builder()
                .connectionTimeout(HTTP_CONNECTION_TIMEOUT)
                .socketTimeout(HTTP_SOCKET_TIMEOUT)
                .connectionAcquisitionTimeout(HTTP_CONNECTION_ACQUISITION_TIMEOUT)
                .connectionMaxIdleTime(HTTP_CONNECTION_MAX_IDLE_TIME)
                .useIdleConnectionReaper(true)
                .maxConnections(HTTP_MAX_CONNECTIONS);
        ClientOverrideConfiguration overrideConfiguration = ClientOverrideConfiguration.builder()
                .apiCallAttemptTimeout(API_CALL_ATTEMPT_TIMEOUT)
                .apiCallTimeout(API_CALL_TIMEOUT)
                .retryStrategy(builder -> builder.maxAttempts(MAX_RETRY_ATTEMPTS))
                .build();

        S3Client oldClient = this.client;
        S3Client newClient = S3Client.builder()
                .credentialsProvider(credentialsProvider)
                .region(region)
                .endpointOverride(endpointUri)
                .serviceConfiguration(serviceConfiguration)
                .httpClientBuilder(httpClientBuilder)
                .overrideConfiguration(overrideConfiguration)
                .build();

        this.client = newClient;
        this.effectiveDomain = resolvedDomain;
        closeQuietly(oldClient);
    }

    /**
     * 返回 S3 存储器类型代码。
     *
     * @return 固定返回 {@code S3}
     */
    @Override
    public String getStorageType() {
        return FileStorageEnum.S3.getCode();
    }

    /**
     * 将文件上传至 S3 存储桶，并根据公开访问开关返回对象存储直链或服务端代理访问地址。
     *
     * @param content 文件字节数据
     * @param path    对象相对路径键
     * @param type    文件 MIME 类型
     * @return 文件访问 URL
     * @throws BizException 当路径非法或上传失败时抛出
     */
    @Override
    public String upload(byte[] content, String path, String type) {
        String safePath = FilePathUtils.validatePath(path);
        try {
            PutObjectRequest putRequest = PutObjectRequest.builder()
                    .bucket(config.getBucket().trim())
                    .key(safePath)
                    .contentType(type)
                    .contentLength((long) content.length)
                    .build();
            client.putObject(putRequest, RequestBody.fromBytes(content));
            return buildAccessUrl(safePath);
        } catch (RuntimeException ex) {
            log.error("上传对象至 S3 失败：configId={}, bucket={}, key={}", getId(), config.getBucket(), safePath, ex);
            throw new BizException(ErrorCodeConstants.STORAGE_S3_UPLOAD_FAILED);
        }
    }

    /**
     * 从 S3 存储桶删除指定对象；删除失败时仅记录告警日志。
     *
     * @param path 对象相对路径键
     */
    @Override
    public void delete(String path) {
        String safePath = FilePathUtils.validatePath(path);
        try {
            DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
                    .bucket(config.getBucket().trim())
                    .key(safePath)
                    .build();
            client.deleteObject(deleteRequest);
        } catch (RuntimeException ex) {
            log.warn("从 S3 删除对象失败：configId={}, bucket={}, key={}", getId(), config.getBucket(), safePath, ex);
        }
    }

    /**
     * 从 S3 存储桶下载对象二进制内容；对象不存在时返回 {@code null}。
     *
     * @param path 对象相对路径键
     * @return 对象字节数组，不存在时返回 {@code null}
     * @throws BizException 当读取发生网络或存储异常时抛出
     */
    @Override
    public byte[] getContent(String path) {
        String safePath = FilePathUtils.validatePath(path);
        GetObjectRequest getRequest = GetObjectRequest.builder()
                .bucket(config.getBucket().trim())
                .key(safePath)
                .build();
        try (ResponseInputStream<GetObjectResponse> stream = client.getObject(getRequest)) {
            return IoUtil.readBytes(stream, false);
        } catch (NoSuchKeyException ex) {
            return null;
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                return null;
            }
            log.error("从 S3 读取对象失败：configId={}, bucket={}, key={}", getId(), config.getBucket(), safePath, ex);
            throw new BizException(ErrorCodeConstants.FILE_STORAGE_IO_FAILED);
        } catch (IOException | RuntimeException ex) {
            log.error("从 S3 读取对象流失败：configId={}, bucket={}, key={}", getId(), config.getBucket(), safePath, ex);
            throw new BizException(ErrorCodeConstants.FILE_STORAGE_IO_FAILED);
        }
    }

    /**
     * 关闭底层 S3 客户端并释放 HTTP 连接池资源。
     */
    @Override
    public synchronized void close() {
        closeQuietly(this.client);
        this.client = null;
    }

    /**
     * 根据公开访问策略构造对象访问 URL。
     * <p>
     * 公开访问开启时直接拼接对象存储或 CDN 直链；关闭（私有桶）时返回经后端代理的持久化访问地址，
     * 保证笔记文章中的图片不会因临时签名到期而失效。
     *
     * @param safePath 已校验的对象相对路径
     * @return 对外访问 URL
     */
    public String buildAccessUrl(String safePath) {
        if (BooleanUtil.isFalse(config.getEnablePublicAccess())) {
            return formatFileUrl("", safePath);
        }
        String currentDomain = StrUtil.isNotBlank(this.effectiveDomain) ? this.effectiveDomain : resolveEffectiveDomain();
        return FilePathUtils.stripTrailingSlashes(currentDomain) + "/" + FilePathUtils.encodeUrlPath(safePath);
    }

    /**
     * 计算生效的访问基础域名（优先使用显式配置的自定义域名，否则基于 endpoint 与 bucket 自动推导）。
     *
     * @return 去除末尾斜杠的有效基础域名
     */
    private String resolveEffectiveDomain() {
        if (StrUtil.isNotBlank(config.getDomain())) {
            return FilePathUtils.stripTrailingSlashes(config.getDomain());
        }
        String normalizedEndpoint = FilePathUtils.stripTrailingSlashes(config.getEndpoint());
        String bucket = config.getBucket().trim();
        if (HttpUtil.isHttp(normalizedEndpoint) || HttpUtil.isHttps(normalizedEndpoint)) {
            if (Boolean.TRUE.equals(config.getEnablePathStyleAccess())) {
                return normalizedEndpoint + "/" + bucket;
            }
            URI uri = URI.create(normalizedEndpoint);
            String host = uri.getHost();
            int port = uri.getPort();
            String authority = bucket + "." + host + (port > 0 ? ":" + port : "");
            String basePath = FilePathUtils.stripTrailingSlashes(StrUtil.nullToEmpty(uri.getRawPath()));
            return uri.getScheme() + "://" + authority + basePath;
        }
        if (Boolean.TRUE.equals(config.getEnablePathStyleAccess())) {
            return "https://" + normalizedEndpoint + "/" + bucket;
        }
        return "https://" + bucket + "." + normalizedEndpoint;
    }

    /**
     * 为未携带协议头的 S3 节点地址自动补全 {@code https://}。
     *
     * @return 带协议头的节点地址
     */
    private String buildEndpoint() {
        String normalized = FilePathUtils.stripTrailingSlashes(config.getEndpoint());
        if (HttpUtil.isHttp(normalized) || HttpUtil.isHttps(normalized)) {
            return normalized;
        }
        return "https://" + normalized;
    }

    /**
     * 解析 S3 区域标识：优先使用显式配置值，其次从主流云厂商 endpoint 自动识别，最后回退为 {@code us-east-1}。
     *
     * @return 区域标识字符串
     */
    String resolveRegion() {
        if (StrUtil.isNotBlank(config.getRegion())) {
            return config.getRegion().trim();
        }
        String ep = StrUtil.trimToEmpty(config.getEndpoint());
        if (StrUtil.isBlank(ep)) {
            return "us-east-1";
        }
        String host = ep;
        if (HttpUtil.isHttp(ep) || HttpUtil.isHttps(ep)) {
            try {
                host = URI.create(ep).getHost();
            } catch (IllegalArgumentException ex) {
                return "us-east-1";
            }
        }
        if (StrUtil.isBlank(host)) {
            return "us-east-1";
        }
        if (host.contains("amazonaws.com")) {
            if (host.startsWith("s3.") && host.contains(".amazonaws.com")) {
                String regionPart = host.substring(3, host.indexOf(".amazonaws.com"));
                if (StrUtil.isNotBlank(regionPart) && !"accelerate".equals(regionPart)) {
                    return regionPart;
                }
            }
            return "us-east-1";
        }
        if (host.contains(S3FileClientConfig.ENDPOINT_ALIYUN) && host.startsWith("oss-")) {
            String regionPart = host.substring(4, host.indexOf("." + S3FileClientConfig.ENDPOINT_ALIYUN));
            if (StrUtil.isNotBlank(regionPart)) {
                return regionPart;
            }
        }
        if (host.contains(S3FileClientConfig.ENDPOINT_TENCENT) && host.startsWith("cos.")) {
            String regionPart = host.substring(4, host.indexOf("." + S3FileClientConfig.ENDPOINT_TENCENT));
            if (StrUtil.isNotBlank(regionPart)) {
                return regionPart;
            }
        }
        return "us-east-1";
    }

    /**
     * 静默关闭旧 S3 资源，防止连接池或后台线程泄漏。
     *
     * @param resource 待关闭的 SDK 资源
     */
    private void closeQuietly(SdkAutoCloseable resource) {
        if (resource == null) {
            return;
        }
        try {
            resource.close();
        } catch (RuntimeException ex) {
            log.warn("关闭旧 S3 客户端连接池失败：configId={}", getId(), ex);
        }
    }
}
