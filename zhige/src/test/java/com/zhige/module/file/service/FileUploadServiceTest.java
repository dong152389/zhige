package com.zhige.module.file.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.file.client.FileClient;
import com.zhige.module.file.client.db.DbFileClient;
import com.zhige.module.file.client.db.DbFileClientConfig;
import com.zhige.module.file.client.local.LocalFileClient;
import com.zhige.module.file.client.local.LocalFileClientConfig;
import com.zhige.module.file.entity.SysFile;
import com.zhige.module.file.entity.SysFileContent;
import com.zhige.module.file.mapper.SysFileContentMapper;
import com.zhige.module.file.mapper.SysFileMapper;
import com.zhige.module.file.vo.FileUploadVO;
import com.zhige.module.site.service.SiteConfigService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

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

/**
 * 文件上传、动态读取及本地/数据库存储客户端单元测试。
 */
@ExtendWith(MockitoExtension.class)
class FileUploadServiceTest {

    private static final byte[] VALID_PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
    };

    @Mock
    private FileConfigService fileConfigService;

    @Mock
    private SysFileMapper sysFileMapper;

    @Mock
    private SiteConfigService siteConfigService;

    @InjectMocks
    private FileUploadService fileUploadService;

    /**
     * 验证合法 PNG 上传可正确委托主客户端写入并持久化 configId 与文件元数据。
     */
    @Test
    void uploadValidImageStoresWithMasterClientAndRecordsSysFile() {
        FileClient client = mock(FileClient.class);
        when(siteConfigService.getMaxImageMb()).thenReturn(10);
        when(fileConfigService.getMasterFileClient()).thenReturn(client);
        when(client.getId()).thenReturn(1L);
        when(client.getStorageType()).thenReturn("LOCAL");
        when(client.upload(eq(VALID_PNG), anyString(), eq("image/png")))
                .thenAnswer(inv -> "/api/files/1/get/" + inv.getArgument(1));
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
        assertThat(vo.getUrl()).matches("^/api/files/1/get/\\d{4}/\\d{2}/[0-9a-f]{32}\\.png$");

        ArgumentCaptor<SysFile> entityCaptor = ArgumentCaptor.forClass(SysFile.class);
        verify(sysFileMapper).insert(entityCaptor.capture());
        SysFile saved = entityCaptor.getValue();
        assertThat(saved.getConfigId()).isEqualTo(1L);
        assertThat(saved.getUploaderId()).isEqualTo(42L);
        assertThat(saved.getStorageType()).isEqualTo("LOCAL");
        assertThat(saved.getSha256()).isEqualTo(DigestUtil.sha256Hex(VALID_PNG));
        assertThat(saved.getObjectKey()).doesNotContain("..").endsWith(".png");
    }

    /**
     * 验证伪装为 PNG 扩展名的 SVG 载荷会被真实魔数校验拦截。
     */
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
        verify(fileConfigService, never()).getMasterFileClient();
        verify(sysFileMapper, never()).insert(any(SysFile.class));
    }

    /**
     * 验证超过站点体积上限的图片上传被拒绝。
     */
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
        verify(fileConfigService, never()).getMasterFileClient();
        verify(sysFileMapper, never()).insert(any(SysFile.class));
    }

    /**
     * 验证按配置 ID 动态读取文件内容可识别安全位图并放行内联渲染。
     */
    @Test
    void getFileContentReturnsSafeInlineMetadataForValidImage() {
        FileClient client = mock(FileClient.class);
        when(fileConfigService.getFileClient(10L)).thenReturn(client);
        when(client.getContent("2026/12/sample.png")).thenReturn(VALID_PNG);
        when(sysFileMapper.selectOne(any())).thenReturn(SysFile.builder()
                .originalName("sample.png")
                .mimeType("image/png")
                .build());

        FileUploadService.FileContentResult result = fileUploadService.getFileContent(10L, "2026/12/sample.png");

        assertThat(result).isNotNull();
        assertThat(result.content()).isEqualTo(VALID_PNG);
        assertThat(result.mimeType()).isEqualTo("image/png");
        assertThat(result.inlineSafe()).isTrue();
        assertThat(result.filename()).isEqualTo("sample.png");
    }

    /**
     * 验证本地磁盘客户端的上传、读取、删除、相对路径 URL 与目录穿越防护。
     */
    @Test
    void localFileClientSavesReadsDeletesAndBlocksPathTraversal(@TempDir Path tempDir) throws Exception {
        LocalFileClientConfig config = new LocalFileClientConfig();
        config.setBasePath(tempDir.toString());
        config.setDomain("");

        LocalFileClient local = new LocalFileClient(1L, config);
        local.init();

        String url = local.upload(VALID_PNG, "2026/12/test.png", "image/png");
        assertThat(url).isEqualTo("/api/files/1/get/2026/12/test.png");
        assertThat(Files.readAllBytes(tempDir.resolve("2026/12/test.png"))).isEqualTo(VALID_PNG);
        assertThat(local.getContent("2026/12/test.png")).isEqualTo(VALID_PNG);
        assertThat(local.getContent("2026/12/missing.png")).isNull();

        assertThatThrownBy(() -> local.upload(VALID_PNG, "../escape.png", "image/png"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.STORAGE_ILLEGAL_PATH);

        assertThatThrownBy(() -> local.upload(VALID_PNG, "/abs.png", "image/png"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.STORAGE_ILLEGAL_PATH);

        local.delete("2026/12/test.png");
        assertThat(tempDir.resolve("2026/12/test.png")).doesNotExist();
    }

    /**
     * 验证数据库存储客户端可将二进制内容写入并按最新记录读取。
     */
    @Test
    void dbFileClientUploadsAndReadsLatestBlob() {
        SysFileContentMapper contentMapper = mock(SysFileContentMapper.class);
        DbFileClientConfig config = new DbFileClientConfig();
        config.setDomain("https://notes.example.com/");

        DbFileClient dbClient = new DbFileClient(8L, config, contentMapper);
        dbClient.init();

        String url = dbClient.upload(VALID_PNG, "2026/12/db.png", "image/png");
        assertThat(url).isEqualTo("https://notes.example.com/api/files/8/get/2026/12/db.png");
        verify(contentMapper).insert(any(SysFileContent.class));

        List<SysFileContent> records = new ArrayList<>();
        records.add(SysFileContent.builder().id(1L).configId(8L).path("2026/12/db.png").content(new byte[]{1}).build());
        records.add(SysFileContent.builder().id(2L).configId(8L).path("2026/12/db.png").content(VALID_PNG).build());
        when(contentMapper.selectList(any())).thenReturn(records);

        assertThat(dbClient.getContent("2026/12/db.png")).isEqualTo(VALID_PNG);
    }
}
