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
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 文件上传、全局单份去重与并发幂等、动态读取及本地/数据库存储客户端单元测试。
 */
@ExtendWith(MockitoExtension.class)
class FileUploadServiceTest {

    private static final byte[] VALID_PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
    };

    private static final byte[] SECOND_VALID_PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0E
    };

    @Mock
    private FileConfigService fileConfigService;

    @Mock
    private SysFileMapper sysFileMapper;

    @Mock
    private SiteConfigService siteConfigService;

    @Mock
    private RedissonClient redissonClient;

    @InjectMocks
    private FileUploadService fileUploadService;

    /**
     * 构造基于真实 {@link ReentrantLock} 的模拟 Redisson {@link RLock}，用于验证高并发互斥语义。
     *
     * @return 按锁键隔离的模拟分布式锁工厂
     */
    private Map<String, ReentrantLock> stubReentrantDistributedLocks() {
        Map<String, ReentrantLock> lockMap = new ConcurrentHashMap<>();
        when(redissonClient.getLock(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            ReentrantLock realLock = lockMap.computeIfAbsent(key, ignored -> new ReentrantLock());
            RLock rLock = mock(RLock.class);
            when(rLock.tryLock(anyLong(), any(TimeUnit.class))).thenAnswer(tryInv -> {
                long wait = tryInv.getArgument(0);
                TimeUnit unit = tryInv.getArgument(1);
                return realLock.tryLock(wait, unit);
            });
            when(rLock.isHeldByCurrentThread()).thenAnswer(ignored -> realLock.isHeldByCurrentThread());
            doAnswer(ignored -> {
                realLock.unlock();
                return null;
            }).when(rLock).unlock();
            return rLock;
        });
        return lockMap;
    }

    /**
     * 验证合法 PNG 上传可正确委托主客户端写入并持久化 configId 与文件元数据，同时正常获取并释放分布式锁。
     */
    @Test
    void uploadValidImageStoresWithMasterClientAndRecordsSysFile() throws Exception {
        FileClient client = mock(FileClient.class);
        RLock rLock = mock(RLock.class);
        String expectedSha256 = DigestUtil.sha256Hex(VALID_PNG);

        when(siteConfigService.getMaxImageMb()).thenReturn(10);
        when(sysFileMapper.selectOne(any())).thenReturn(null);
        when(redissonClient.getLock("file:upload:lock:" + expectedSha256)).thenReturn(rLock);
        when(rLock.tryLock(30L, TimeUnit.SECONDS)).thenReturn(true);
        when(rLock.isHeldByCurrentThread()).thenReturn(true);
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
        assertThat(vo.getUrl()).matches("^/api/files/1/get/\\d{4}/\\d{2}/\\d{14}(_\\d+)?\\.png$");

        ArgumentCaptor<SysFile> entityCaptor = ArgumentCaptor.forClass(SysFile.class);
        verify(sysFileMapper).insert(entityCaptor.capture());
        verify(rLock).unlock();
        SysFile saved = entityCaptor.getValue();
        assertThat(saved.getConfigId()).isEqualTo(1L);
        assertThat(saved.getUploaderId()).isEqualTo(42L);
        assertThat(saved.getStorageType()).isEqualTo("LOCAL");
        assertThat(saved.getSha256()).isEqualTo(expectedSha256);
        assertThat(saved.getObjectKey()).doesNotContain("..").endsWith(".png");
    }

    /**
     * 验证相同内容文件重复上传时，第二次直接命中无锁快速路径复用已有记录，不再加锁也不再上传。
     */
    @Test
    void uploadSameFileTwiceHitsFastPathAndReusesExistingRecord() {
        FileClient client = mock(FileClient.class);
        AtomicReference<SysFile> stored = new AtomicReference<>();

        stubReentrantDistributedLocks();
        when(siteConfigService.getMaxImageMb()).thenReturn(10);
        when(sysFileMapper.selectOne(any())).thenAnswer(inv -> stored.get());
        when(fileConfigService.getMasterFileClient()).thenReturn(client);
        when(client.getId()).thenReturn(30L);
        when(client.getStorageType()).thenReturn("CF_IMGBED");
        when(client.upload(eq(VALID_PNG), anyString(), eq("image/png")))
                .thenReturn("https://image.example.com/file/20261229193000.png");
        doAnswer(inv -> {
            SysFile entity = inv.getArgument(0);
            entity.setId(9100L);
            stored.set(entity);
            return 1;
        }).when(sysFileMapper).insert(any(SysFile.class));

        MockMultipartFile first = new MockMultipartFile("file", "shot-1.png", "image/png", VALID_PNG);
        MockMultipartFile second = new MockMultipartFile("file", "shot-2.png", "image/png", VALID_PNG);

        FileUploadVO vo1 = fileUploadService.uploadImage(1L, first);
        FileUploadVO vo2 = fileUploadService.uploadImage(2L, second);

        assertThat(vo1.getId()).isEqualTo("9100");
        assertThat(vo2.getId()).isEqualTo(vo1.getId());
        assertThat(vo2.getUrl()).isEqualTo(vo1.getUrl());
        verify(client, times(1)).upload(any(), anyString(), anyString());
        verify(sysFileMapper, times(1)).insert(any(SysFile.class));
        verify(redissonClient, times(1)).getLock(anyString());
    }

    /**
     * 验证多线程高并发同时上传同一文件时，全局仅执行一次物理上传与一次入库，所有并发请求拿到完全一致的结果。
     */
    @Test
    void concurrentUploadsOfSameFileExecuteUploadAndInsertOnlyOnce() throws Exception {
        int concurrency = 12;
        FileClient client = mock(FileClient.class);
        AtomicReference<SysFile> stored = new AtomicReference<>();
        AtomicInteger uploadCalls = new AtomicInteger();

        stubReentrantDistributedLocks();
        when(siteConfigService.getMaxImageMb()).thenReturn(10);
        when(sysFileMapper.selectOne(any())).thenAnswer(inv -> stored.get());
        when(fileConfigService.getMasterFileClient()).thenReturn(client);
        when(client.getId()).thenReturn(30L);
        when(client.getStorageType()).thenReturn("CF_IMGBED");
        when(client.upload(eq(VALID_PNG), anyString(), eq("image/png"))).thenAnswer(inv -> {
            uploadCalls.incrementAndGet();
            // 模拟远程图床耗时，确保其余并发线程在锁上排队并触发锁内二次校验
            Thread.sleep(60L);
            return "https://image.example.com/file/only-one.png";
        });
        doAnswer(inv -> {
            SysFile entity = inv.getArgument(0);
            entity.setId(9901L);
            stored.set(entity);
            return 1;
        }).when(sysFileMapper).insert(any(SysFile.class));

        ExecutorService pool = Executors.newFixedThreadPool(concurrency);
        CountDownLatch ready = new CountDownLatch(concurrency);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<FileUploadVO>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < concurrency; i++) {
                final long uid = 100L + i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    MockMultipartFile file = new MockMultipartFile("file", "dup.png", "image/png", VALID_PNG);
                    return fileUploadService.uploadImage(uid, file);
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<FileUploadVO> results = new ArrayList<>();
            for (Future<FileUploadVO> f : futures) {
                results.add(f.get(10, TimeUnit.SECONDS));
            }

            assertThat(uploadCalls.get()).isEqualTo(1);
            verify(client, times(1)).upload(any(), anyString(), anyString());
            verify(sysFileMapper, times(1)).insert(any(SysFile.class));
            assertThat(results).hasSize(concurrency).allSatisfy(vo -> {
                assertThat(vo.getId()).isEqualTo("9901");
                assertThat(vo.getUrl()).isEqualTo("https://image.example.com/file/only-one.png");
            });
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * 验证不同内容文件使用各自独立的哈希锁键，互不阻塞且分别落库。
     */
    @Test
    void uploadDifferentFilesUsesDistinctLockKeysAndPersistsSeparately() {
        FileClient client = mock(FileClient.class);
        Map<String, ReentrantLock> lockMap = stubReentrantDistributedLocks();
        AtomicInteger idSeq = new AtomicInteger(1000);

        when(siteConfigService.getMaxImageMb()).thenReturn(10);
        when(sysFileMapper.selectOne(any())).thenReturn(null);
        when(fileConfigService.getMasterFileClient()).thenReturn(client);
        when(client.getId()).thenReturn(1L);
        when(client.getStorageType()).thenReturn("LOCAL");
        when(client.upload(any(), anyString(), eq("image/png")))
                .thenAnswer(inv -> "/api/files/1/get/" + inv.getArgument(1));
        doAnswer(inv -> {
            SysFile entity = inv.getArgument(0);
            entity.setId((long) idSeq.incrementAndGet());
            return 1;
        }).when(sysFileMapper).insert(any(SysFile.class));

        FileUploadVO vo1 = fileUploadService.uploadImage(1L,
                new MockMultipartFile("file", "a.png", "image/png", VALID_PNG));
        FileUploadVO vo2 = fileUploadService.uploadImage(1L,
                new MockMultipartFile("file", "b.png", "image/png", SECOND_VALID_PNG));

        assertThat(vo1.getId()).isNotEqualTo(vo2.getId());
        assertThat(lockMap.keySet()).containsExactlyInAnyOrder(
                "file:upload:lock:" + DigestUtil.sha256Hex(VALID_PNG),
                "file:upload:lock:" + DigestUtil.sha256Hex(SECOND_VALID_PNG)
        );
        verify(client, times(2)).upload(any(), anyString(), eq("image/png"));
        verify(sysFileMapper, times(2)).insert(any(SysFile.class));
    }

    /**
     * 验证极端场景触发数据库 uk_sha256 唯一约束冲突时，自动清理本次多余对象并回查复用胜出记录，不向调用方报错。
     */
    @Test
    void uploadCompensatesDuplicateKeyExceptionByDeletingOrphanAndReturningWinner() {
        FileClient client = mock(FileClient.class);
        stubReentrantDistributedLocks();

        SysFile winner = SysFile.builder()
                .id(7777L)
                .accessUrl("https://image.example.com/file/winner.png")
                .originalName("winner.png")
                .mimeType("image/png")
                .sizeBytes((long) VALID_PNG.length)
                .sha256(DigestUtil.sha256Hex(VALID_PNG))
                .build();

        when(siteConfigService.getMaxImageMb()).thenReturn(10);
        // 第 1 次无锁快查未命中，第 2 次锁内二查未命中，第 3 次唯一键冲突后回查命中胜出记录
        when(sysFileMapper.selectOne(any())).thenReturn(null, null, winner);
        when(fileConfigService.getMasterFileClient()).thenReturn(client);
        when(client.getId()).thenReturn(30L);
        when(client.getStorageType()).thenReturn("CF_IMGBED");
        when(client.upload(eq(VALID_PNG), anyString(), eq("image/png")))
                .thenReturn("https://image.example.com/file/orphan.png");
        when(sysFileMapper.insert(any(SysFile.class)))
                .thenThrow(new DuplicateKeyException("Duplicate entry for key 'uk_sha256'"));

        FileUploadVO vo = fileUploadService.uploadImage(1L,
                new MockMultipartFile("file", "race.png", "image/png", VALID_PNG));

        assertThat(vo.getId()).isEqualTo("7777");
        assertThat(vo.getUrl()).isEqualTo("https://image.example.com/file/winner.png");
        verify(client, times(1)).delete(anyString());
    }

    /**
     * 验证等待分布式锁超时且数据库中仍无记录时，抛出并发繁忙异常且不触发重复上传。
     */
    @Test
    void uploadThrowsConcurrentBusyWhenLockTimesOutAndRecordStillAbsent() throws Exception {
        RLock rLock = mock(RLock.class);
        when(siteConfigService.getMaxImageMb()).thenReturn(10);
        when(sysFileMapper.selectOne(any())).thenReturn(null);
        when(redissonClient.getLock(anyString())).thenReturn(rLock);
        when(rLock.tryLock(30L, TimeUnit.SECONDS)).thenReturn(false);

        MockMultipartFile file = new MockMultipartFile("file", "busy.png", "image/png", VALID_PNG);

        assertThatThrownBy(() -> fileUploadService.uploadImage(1L, file))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.FILE_UPLOAD_CONCURRENT_BUSY);
        verify(fileConfigService, never()).getMasterFileClient();
        verify(sysFileMapper, never()).insert(any(SysFile.class));
    }

    /**
     * 验证等待分布式锁超时但前序请求已完成入库时，二次查库直接复用已有文件而不报超时错。
     */
    @Test
    void uploadReturnsExistingRecordWhenLockTimesOutButWinnerCommitted() throws Exception {
        RLock rLock = mock(RLock.class);
        SysFile committed = SysFile.builder()
                .id(8888L)
                .accessUrl("https://image.example.com/file/committed.png")
                .originalName("committed.png")
                .mimeType("image/png")
                .sizeBytes((long) VALID_PNG.length)
                .sha256(DigestUtil.sha256Hex(VALID_PNG))
                .build();

        when(siteConfigService.getMaxImageMb()).thenReturn(10);
        when(sysFileMapper.selectOne(any())).thenReturn(null, committed);
        when(redissonClient.getLock(anyString())).thenReturn(rLock);
        when(rLock.tryLock(30L, TimeUnit.SECONDS)).thenReturn(false);

        FileUploadVO vo = fileUploadService.uploadImage(1L,
                new MockMultipartFile("file", "late.png", "image/png", VALID_PNG));

        assertThat(vo.getId()).isEqualTo("8888");
        assertThat(vo.getUrl()).isEqualTo("https://image.example.com/file/committed.png");
        verify(fileConfigService, never()).getMasterFileClient();
    }

    /**
     * 验证 Redis 异常不可用时自动降级到本地分段锁，多线程并发上传相同文件仍保持全局唯一上传与唯一入库。
     */
    @Test
    void uploadFallsBackToLocalStripeLockWhenRedisErrors() throws Exception {
        int concurrency = 6;
        FileClient client = mock(FileClient.class);
        AtomicReference<SysFile> stored = new AtomicReference<>();

        when(siteConfigService.getMaxImageMb()).thenReturn(10);
        when(redissonClient.getLock(anyString())).thenThrow(new RuntimeException("Redis 连接超时"));
        when(sysFileMapper.selectOne(any())).thenAnswer(inv -> stored.get());
        when(fileConfigService.getMasterFileClient()).thenReturn(client);
        when(client.getId()).thenReturn(1L);
        when(client.getStorageType()).thenReturn("LOCAL");
        when(client.upload(eq(VALID_PNG), anyString(), eq("image/png"))).thenAnswer(inv -> {
            Thread.sleep(40L);
            return "/api/files/1/get/fallback.png";
        });
        doAnswer(inv -> {
            SysFile entity = inv.getArgument(0);
            entity.setId(9500L);
            stored.set(entity);
            return 1;
        }).when(sysFileMapper).insert(any(SysFile.class));

        ExecutorService pool = Executors.newFixedThreadPool(concurrency);
        CountDownLatch ready = new CountDownLatch(concurrency);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<FileUploadVO>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < concurrency; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    return fileUploadService.uploadImage(1L,
                            new MockMultipartFile("file", "fb.png", "image/png", VALID_PNG));
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            for (Future<FileUploadVO> f : futures) {
                FileUploadVO vo = f.get(10, TimeUnit.SECONDS);
                assertThat(vo.getId()).isEqualTo("9500");
                assertThat(vo.getUrl()).isEqualTo("/api/files/1/get/fallback.png");
            }
            verify(client, times(1)).upload(any(), anyString(), anyString());
            verify(sysFileMapper, times(1)).insert(any(SysFile.class));
        } finally {
            pool.shutdownNow();
        }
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

    /**
     * 验证上传文件名严格按年月日时分秒格式（yyyyMMddHHmmss）生成，同一秒内连续上传自动追加递增序号防冲突。
     */
    @Test
    void generateTimestampFileNameFormatsYyyyMMddHHmmssAndAvoidsSameSecondCollision() {
        java.time.LocalDateTime t1 = java.time.LocalDateTime.of(2026, 12, 19, 19, 13, 44);
        java.time.LocalDateTime t2 = java.time.LocalDateTime.of(2026, 12, 19, 19, 13, 45);

        assertThat(fileUploadService.generateTimestampFileName(t1, "png")).isEqualTo("20261219191344.png");
        assertThat(fileUploadService.generateTimestampFileName(t1, "png")).isEqualTo("20261219191344_1.png");
        assertThat(fileUploadService.generateTimestampFileName(t2, "jpg")).isEqualTo("20261219191345.jpg");
    }
}
