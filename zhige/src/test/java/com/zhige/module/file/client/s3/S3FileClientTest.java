package com.zhige.module.file.client.s3;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * S3 兼容对象存储客户端 URL 生成、区域识别及上传删除委托单元测试。
 */
class S3FileClientTest {

    private static final byte[] VALID_PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
    };

    /**
     * 验证 Path-Style、自定义 CDN 域名、虚拟主机风格、私有桶服务端代理及自动 Region 解析行为。
     */
    @Test
    void s3FileClientBuildsExpectedUrlsAndResolvesRegion() {
        S3Client mockSdkClient = mock(S3Client.class);

        S3FileClientConfig pathStyleCfg = new S3FileClientConfig();
        pathStyleCfg.setEndpoint("http://127.0.0.1:9000");
        pathStyleCfg.setBucket("zhige");
        pathStyleCfg.setAccessKey("ak");
        pathStyleCfg.setAccessSecret("sk");
        pathStyleCfg.setEnablePathStyleAccess(true);
        pathStyleCfg.setEnablePublicAccess(true);

        S3FileClient pathStyleClient = new S3FileClient(2L, pathStyleCfg, mockSdkClient);
        String url = pathStyleClient.upload(VALID_PNG, "2026/12/abc.png", "image/png");
        assertThat(url).isEqualTo("http://127.0.0.1:9000/zhige/2026/12/abc.png");
        verify(mockSdkClient).putObject(any(PutObjectRequest.class), any(RequestBody.class));

        pathStyleClient.delete("2026/12/abc.png");
        verify(mockSdkClient).deleteObject(any(DeleteObjectRequest.class));

        S3FileClientConfig cdnCfg = new S3FileClientConfig();
        cdnCfg.setEndpoint("oss-cn-hangzhou.aliyuncs.com");
        cdnCfg.setDomain("https://cdn.example.com/");
        cdnCfg.setBucket("zhige");
        cdnCfg.setAccessKey("ak");
        cdnCfg.setAccessSecret("sk");
        cdnCfg.setEnablePathStyleAccess(false);
        cdnCfg.setEnablePublicAccess(true);

        S3FileClient cdnClient = new S3FileClient(3L, cdnCfg, mockSdkClient);
        assertThat(cdnClient.buildAccessUrl("2026/12/abc.png")).isEqualTo("https://cdn.example.com/2026/12/abc.png");
        assertThat(cdnClient.resolveRegion()).isEqualTo("cn-hangzhou");

        S3FileClientConfig privateBucketCfg = new S3FileClientConfig();
        privateBucketCfg.setEndpoint("https://cos.ap-shanghai.myqcloud.com");
        privateBucketCfg.setBucket("zhige-private");
        privateBucketCfg.setAccessKey("ak");
        privateBucketCfg.setAccessSecret("sk");
        privateBucketCfg.setEnablePathStyleAccess(false);
        privateBucketCfg.setEnablePublicAccess(false);

        S3FileClient privateClient = new S3FileClient(4L, privateBucketCfg, mockSdkClient);
        assertThat(privateClient.buildAccessUrl("2026/12/secret.png")).isEqualTo("/api/files/4/get/2026/12/secret.png");
        assertThat(privateClient.resolveRegion()).isEqualTo("ap-shanghai");
    }
}
