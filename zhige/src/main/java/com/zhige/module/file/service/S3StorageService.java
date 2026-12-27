package com.zhige.module.file.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCode;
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

    @Override
    public String getStorageType() {
        return STORAGE_TYPE_S3;
    }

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
            log.error("Failed to upload object to S3: bucket={}, key={}", bucket, safeKey, ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "文件上传至对象存储失败");
        }
    }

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
            log.warn("Failed to delete object from S3: bucket={}, key={}", bucket, safeKey, ex);
        }
    }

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

    @Override
    public void destroy() {
        s3Client.close();
    }

    private static String stripTrailingSlashes(String value) {
        String result = value;
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
