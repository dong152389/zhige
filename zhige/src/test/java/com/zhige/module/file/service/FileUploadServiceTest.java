package com.zhige.module.file.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.site.service.SiteConfigService;
import com.zhige.module.file.entity.SysFile;
import com.zhige.module.file.mapper.SysFileMapper;
import com.zhige.module.file.vo.FileUploadVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileUploadServiceTest {

    private static final byte[] VALID_PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
    };

    @Mock
    private StorageService storageService;

    @Mock
    private SysFileMapper sysFileMapper;

    @Mock
    private SiteConfigService siteConfigService;

    @InjectMocks
    private FileUploadService fileUploadService;

    @Test
    void uploadValidImageStoresWithSafeKeyAndRecordsSysFile() {
        when(siteConfigService.getMaxImageMb()).thenReturn(10);
        when(storageService.getStorageType()).thenReturn(StorageService.STORAGE_TYPE_LOCAL);
        when(storageService.putObject(anyString(), eq(VALID_PNG), eq("image/png")))
                .thenAnswer(inv -> "/uploads/" + inv.getArgument(0));
        doAnswer(inv -> {
            SysFile entity = inv.getArgument(0);
            entity.setId(9001L);
            return 1;
        }).when(sysFileMapper).insert(any(SysFile.class));

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "../../evil.jpg",
                "image/jpeg",
                VALID_PNG
        );

        FileUploadVO vo = fileUploadService.uploadImage(42L, file);

        assertThat(vo.getId()).isEqualTo("9001");
        assertThat(vo.getMimeType()).isEqualTo("image/png");
        assertThat(vo.getSizeBytes()).isEqualTo(VALID_PNG.length);
        assertThat(vo.getOriginalName()).isEqualTo("evil.jpg");
        assertThat(vo.getUrl()).matches("^/uploads/\\d{4}/\\d{2}/[0-9a-f]{32}\\.png$");

        ArgumentCaptor<SysFile> entityCaptor = ArgumentCaptor.forClass(SysFile.class);
        verify(sysFileMapper).insert(entityCaptor.capture());
        SysFile saved = entityCaptor.getValue();
        assertThat(saved.getUploaderId()).isEqualTo(42L);
        assertThat(saved.getStorageType()).isEqualTo("LOCAL");
        assertThat(saved.getSha256()).isEqualTo(DigestUtil.sha256Hex(VALID_PNG));
        assertThat(saved.getObjectKey()).doesNotContain("..").endsWith(".png");
    }

    @Test
    void uploadRejectsSpoofedSvgAsPng() {
        when(siteConfigService.getMaxImageMb()).thenReturn(10);
        MockMultipartFile spoofed = new MockMultipartFile(
                "file",
                "icon.png",
                "image/png",
                "<svg onload=alert(1)></svg>".getBytes(StandardCharsets.UTF_8)
        );

        assertThatThrownBy(() -> fileUploadService.uploadImage(42L, spoofed))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.IMAGE_FORMAT_UNSUPPORTED);
        verify(storageService, never()).putObject(anyString(), any(), anyString());
        verify(sysFileMapper, never()).insert(any(SysFile.class));
    }

    @Test
    void uploadRejectsOversizeFile() {
        when(siteConfigService.getMaxImageMb()).thenReturn(1);
        byte[] oversize = new byte[1024 * 1024 + 1];
        System.arraycopy(VALID_PNG, 0, oversize, 0, VALID_PNG.length);

        MockMultipartFile file = new MockMultipartFile("file", "big.png", "image/png", oversize);

        assertThatThrownBy(() -> fileUploadService.uploadImage(42L, file))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .satisfies(errorCode -> {
                    assertThat(errorCode.getCode()).isEqualTo(ErrorCodeConstants.IMAGE_SIZE_EXCEEDED.getCode());
                    assertThat(errorCode.getMsg()).isEqualTo("图片大小不能超过 1MB");
                });
        verify(storageService, never()).putObject(anyString(), any(), anyString());
        verify(sysFileMapper, never()).insert(any(SysFile.class));
    }

    @Test
    void localStorageSavesDeletesAndBlocksPathTraversal(@TempDir Path tempDir) throws Exception {
        ZhigeProperties props = new ZhigeProperties();
        props.getStorage().getLocal().setRootDir(tempDir.toString());
        props.getStorage().setPublicBaseUrl("/uploads/");

        LocalStorageService local = new LocalStorageService(props);
        String url = local.putObject("2026/12/test.png", VALID_PNG, "image/png");
        assertThat(url).isEqualTo("/uploads/2026/12/test.png");
        assertThat(Files.readAllBytes(tempDir.resolve("2026/12/test.png"))).isEqualTo(VALID_PNG);

        assertThatThrownBy(() -> local.putObject("../escape.png", VALID_PNG, "image/png"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.STORAGE_ILLEGAL_PATH);

        assertThatThrownBy(() -> local.putObject("/abs.png", VALID_PNG, "image/png"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.STORAGE_ILLEGAL_PATH);

        local.deleteObject("2026/12/test.png");
        assertThat(tempDir.resolve("2026/12/test.png")).doesNotExist();
    }

    @Test
    void s3StorageBuildsUrlsAndDelegatesToClient() {
        S3Client client = mock(S3Client.class);
        S3StorageService pathStyle = new S3StorageService(
                client, "zhige", "/uploads", "http://127.0.0.1:9000", "us-east-1", true
        );
        String url = pathStyle.putObject("2026/12/abc.png", VALID_PNG, "image/png");
        assertThat(url).isEqualTo("http://127.0.0.1:9000/zhige/2026/12/abc.png");
        verify(client).putObject(any(PutObjectRequest.class), any(RequestBody.class));

        pathStyle.deleteObject("2026/12/abc.png");
        verify(client).deleteObject(any(DeleteObjectRequest.class));

        S3StorageService customCdn = new S3StorageService(
                client, "zhige", "https://cdn.example.com/", "https://oss.example.com", "cn-hangzhou", false
        );
        assertThat(customCdn.getPublicUrl("2026/12/abc.png")).isEqualTo("https://cdn.example.com/2026/12/abc.png");

        S3StorageService virtualHost = new S3StorageService(
                client, "zhige", "", "https://oss-cn-hangzhou.aliyuncs.com", "cn-hangzhou", false
        );
        assertThat(virtualHost.getPublicUrl("2026/12/abc.png"))
                .isEqualTo("https://zhige.oss-cn-hangzhou.aliyuncs.com/2026/12/abc.png");
    }
}
