package com.zhige.module.file.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.file.client.FileClient;
import com.zhige.module.file.client.FilePathUtils;
import com.zhige.module.file.entity.SysFile;
import com.zhige.module.file.mapper.SysFileMapper;
import com.zhige.module.file.vo.FileUploadVO;
import com.zhige.module.site.service.SiteConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 图片上传与动态文件读取业务服务。
 * <p>
 * 负责图片体积与魔数安全校验、全局内容哈希（SHA-256）去重与并发幂等控制、
 * 通过当前主文件存储配置动态上传写入、元数据持久化，
 * 以及按配置 ID 动态读取非直链（LOCAL / DB / FTP / SFTP / 私有 S3）存储的文件内容。
 * <p>
 * 全局单份文件保障采用四层机制：
 * 1) 无锁快速路径按 {@code sha256} 查库命中直接复用；
 * 2) 按 {@code sha256} 获取 Redisson 分布式互斥锁（开启 Watchdog 自动续期，Redis 异常时降级至本地分段锁）；
 * 3) 锁内二次查库防止并发重复上传；
 * 4) 数据库 {@code UNIQUE KEY uk_sha256(sha256)} 终极约束 + {@link DuplicateKeyException} 补偿清理并回查复用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileUploadService {

    private static final DateTimeFormatter KEY_MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyy/MM");
    private static final DateTimeFormatter FILE_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /**
     * 按内容哈希加分布式上传锁的 Redis 键前缀。
     */
    private static final String UPLOAD_LOCK_PREFIX = "file:upload:lock:";

    /**
     * 相同文件并发上传等待锁的最大时长（秒）；采用 Redisson Watchdog 自动续期避免大文件或图床慢响应提前释锁。
     */
    private static final long UPLOAD_LOCK_WAIT_SECONDS = 30L;

    /**
     * Redis 异常时用于单机并发互斥的本地分段锁槽位数（避免动态 Map 引发内存泄漏）。
     */
    private static final int LOCAL_LOCK_STRIPES = 256;

    /**
     * 允许浏览器直接内联渲染的安全位图 MIME 白名单（严禁 SVG/HTML）。
     */
    private static final Set<String> SAFE_INLINE_IMAGE_MIMES = Set.of(
            "image/png",
            "image/jpeg",
            "image/gif",
            "image/webp"
    );

    private final Object timestampLock = new Object();
    private String lastTimestamp = "";
    private int sameSecondSeq = 0;

    private final ReentrantLock[] localStripeLocks = createLocalStripeLocks();

    private final FileConfigService fileConfigService;
    private final SysFileMapper sysFileMapper;
    private final SiteConfigService siteConfigService;
    private final RedissonClient redissonClient;

    /**
     * 动态读取文件后的内容与安全元数据载体。
     *
     * @param content    文件二进制字节数组
     * @param mimeType   校验后的安全 MIME 类型
     * @param inlineSafe 是否允许浏览器内联渲染
     * @param filename   建议下载文件名
     */
    public record FileContentResult(byte[] content, String mimeType, boolean inlineSafe, String filename) {
    }

    /**
     * 校验并上传图片至当前主文件存储配置，保证相同内容的文件在全局仅保存一份（幂等且并发安全）。
     *
     * @param userId 上传用户 ID
     * @param file   上传的图片文件
     * @return 上传完成或去重复用后的文件展示信息
     * @throws BizException 当文件为空、超过大小限制、读取失败、魔数不受支持、并发锁超时或未配置主存储器时抛出
     */
    public FileUploadVO uploadImage(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCodeConstants.IMAGE_UPLOAD_REQUIRED);
        }

        int maxImageMb = siteConfigService.getMaxImageMb();
        long maxBytes = maxImageMb * 1024L * 1024L;
        if (file.getSize() > maxBytes) {
            throw new BizException(ErrorCodeConstants.imageSizeExceeded(maxImageMb));
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BizException(ErrorCodeConstants.FILE_READ_FAILED);
        }
        if (bytes.length == 0) {
            throw new BizException(ErrorCodeConstants.IMAGE_UPLOAD_REQUIRED);
        }
        if (bytes.length > maxBytes) {
            throw new BizException(ErrorCodeConstants.imageSizeExceeded(maxImageMb));
        }

        ImageMagicValidator.DetectedImage detected = ImageMagicValidator.detect(bytes);
        String sha256 = DigestUtil.sha256Hex(bytes);

        // 第一层：无锁快速幂等命中，相同文件直接复用全局唯一记录
        SysFile fastHit = findBySha256(sha256);
        if (fastHit != null) {
            log.info("命中全局文件去重（快速路径），直接复用已有文件：sha256={}, fileId={}, url={}",
                    sha256, fastHit.getId(), fastHit.getAccessUrl());
            return FileUploadVO.fromEntity(fastHit);
        }

        String originalName = sanitizeOriginalName(file.getOriginalFilename(), detected.extension());

        // 第二层：按 sha256 获取 Redisson 分布式锁（Redis 异常时降级至本地分段锁）
        RLock distributedLock = null;
        boolean distributedLocked = false;
        ReentrantLock fallbackLocalLock = null;
        boolean fallbackLocked = false;

        try {
            if (redissonClient != null) {
                try {
                    distributedLock = redissonClient.getLock(UPLOAD_LOCK_PREFIX + sha256);
                    distributedLocked = distributedLock.tryLock(UPLOAD_LOCK_WAIT_SECONDS, TimeUnit.SECONDS);
                    if (!distributedLocked) {
                        SysFile waitedHit = findBySha256(sha256);
                        if (waitedHit != null) {
                            log.info("等待文件上传锁超时后二次查库命中，直接复用已有文件：sha256={}, fileId={}",
                                    sha256, waitedHit.getId());
                            return FileUploadVO.fromEntity(waitedHit);
                        }
                        log.warn("相同文件并发上传等待分布式锁超时：sha256={}", sha256);
                        throw new BizException(ErrorCodeConstants.FILE_UPLOAD_CONCURRENT_BUSY);
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    log.warn("等待文件上传分布式锁时线程被中断：sha256={}", sha256, ex);
                    throw new BizException(ErrorCodeConstants.FILE_UPLOAD_CONCURRENT_BUSY);
                } catch (BizException ex) {
                    throw ex;
                } catch (RuntimeException ex) {
                    log.warn("获取 Redisson 文件上传分布式锁异常，降级至本地分段锁：sha256={}, err={}",
                            sha256, ex.getMessage());
                    distributedLock = null;
                }
            }

            if (!distributedLocked) {
                fallbackLocalLock = localStripeLocks[Math.floorMod(sha256.hashCode(), LOCAL_LOCK_STRIPES)];
                try {
                    fallbackLocked = fallbackLocalLock.tryLock(UPLOAD_LOCK_WAIT_SECONDS, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    log.warn("等待本地文件上传分段锁时线程被中断：sha256={}", sha256, ex);
                    throw new BizException(ErrorCodeConstants.FILE_UPLOAD_CONCURRENT_BUSY);
                }
                if (!fallbackLocked) {
                    SysFile waitedHit = findBySha256(sha256);
                    if (waitedHit != null) {
                        return FileUploadVO.fromEntity(waitedHit);
                    }
                    log.warn("相同文件并发上传等待本地分段锁超时：sha256={}", sha256);
                    throw new BizException(ErrorCodeConstants.FILE_UPLOAD_CONCURRENT_BUSY);
                }
            }

            // 第三层：锁内二次校验，并发排队请求在此直接复用首个请求上传的结果
            SysFile lockedHit = findBySha256(sha256);
            if (lockedHit != null) {
                log.info("命中全局文件去重（锁内二次校验），复用并发已上传文件：sha256={}, fileId={}, url={}",
                        sha256, lockedHit.getId(), lockedHit.getAccessUrl());
                return FileUploadVO.fromEntity(lockedHit);
            }

            return uploadAndPersistOnce(userId, bytes, detected, sha256, originalName);
        } finally {
            if (distributedLocked && distributedLock != null) {
                try {
                    if (distributedLock.isHeldByCurrentThread()) {
                        distributedLock.unlock();
                    }
                } catch (RuntimeException ex) {
                    log.warn("释放文件上传分布式锁失败：sha256={}, err={}", sha256, ex.getMessage());
                }
            }
            if (fallbackLocked && fallbackLocalLock != null) {
                fallbackLocalLock.unlock();
            }
        }
    }

    /**
     * 在互斥锁保护下执行真实存储上传与元数据入库；若发生数据库唯一索引冲突则自动清理多余对象并回查复用胜出记录。
     *
     * @param userId       上传用户 ID
     * @param bytes        文件二进制内容
     * @param detected     魔数识别出的图片类型信息
     * @param sha256       文件 SHA-256 哈希
     * @param originalName 清洗后的原始文件名
     * @return 上传或冲突补偿后的文件展示信息
     */
    private FileUploadVO uploadAndPersistOnce(
            Long userId,
            byte[] bytes,
            ImageMagicValidator.DetectedImage detected,
            String sha256,
            String originalName
    ) {
        LocalDateTime now = LocalDateTime.now();
        String renamedFileName = generateTimestampFileName(now, detected.extension());
        String objectKey = now.toLocalDate().format(KEY_MONTH_FORMATTER) + "/" + renamedFileName;

        FileClient client = fileConfigService.getMasterFileClient();
        String accessUrl = client.upload(bytes, objectKey, detected.mimeType());
        SysFile record = SysFile.builder()
                .configId(client.getId())
                .uploaderId(userId)
                .storageType(client.getStorageType())
                .objectKey(objectKey)
                .accessUrl(accessUrl)
                .originalName(originalName)
                .mimeType(detected.mimeType())
                .sizeBytes((long) bytes.length)
                .sha256(sha256)
                .build();

        try {
            sysFileMapper.insert(record);
            return FileUploadVO.fromEntity(record);
        } catch (DuplicateKeyException dupEx) {
            // 第四层兜底：极端跨节点脑裂或外部并发触发 uk_sha256 唯一约束冲突时，清理本次上传并复用已入库记录
            log.info("触发数据库 uk_sha256 唯一约束幂等补偿，清理多余对象并回查复用：sha256={}, key={}",
                    sha256, objectKey);
            safeDeleteObject(client, objectKey);
            SysFile winner = findBySha256(sha256);
            if (winner != null) {
                return FileUploadVO.fromEntity(winner);
            }
            throw dupEx;
        } catch (RuntimeException ex) {
            safeDeleteObject(client, objectKey);
            throw ex;
        }
    }

    /**
     * 按全局内容哈希查询已存在的文件元数据记录。
     *
     * @param sha256 文件 SHA-256 哈希（64 位十六进制）
     * @return 命中的文件记录，不存在时返回 {@code null}
     */
    private SysFile findBySha256(String sha256) {
        return sysFileMapper.selectOne(new LambdaQueryWrapperX<SysFile>()
                .eq(SysFile::getSha256, sha256)
                .orderByAsc(SysFile::getId)
                .last("LIMIT 1"));
    }

    /**
     * 尽力删除已写入存储的对象以减少孤儿文件，删除异常仅记录告警日志不覆盖主异常。
     *
     * @param client    目标存储客户端
     * @param objectKey 对象存储路径
     */
    private void safeDeleteObject(FileClient client, String objectKey) {
        try {
            client.delete(objectKey);
        } catch (RuntimeException cleanupEx) {
            log.warn("回滚清理已上传存储对象失败：configId={}, key={}", client.getId(), objectKey, cleanupEx);
        }
    }

    /**
     * 按配置 ID 与相对路径动态读取文件内容及安全响应元数据。
     *
     * @param configId 所属文件存储配置 ID
     * @param path     文件相对路径
     * @return 文件内容与安全 MIME 元数据；配置或文件不存在时返回 {@code null}
     * @throws BizException 当路径存在目录穿越等非法格式时抛出
     */
    public FileContentResult getFileContent(Long configId, String path) {
        String safePath = FilePathUtils.validatePath(path);
        FileClient client = fileConfigService.getFileClient(configId);
        if (client == null) {
            log.warn("动态读取文件失败，未找到存储配置：configId={}, path={}", configId, safePath);
            return null;
        }
        byte[] content = client.getContent(safePath);
        if (content == null) {
            return null;
        }

        SysFile meta = sysFileMapper.selectOne(new LambdaQueryWrapperX<SysFile>()
                .eq(SysFile::getConfigId, configId)
                .eq(SysFile::getObjectKey, safePath)
                .orderByDesc(SysFile::getId)
                .last("LIMIT 1"));

        String detectedMime = detectSafeImageMime(content);
        String mimeType;
        boolean inlineSafe;
        if (detectedMime != null) {
            mimeType = detectedMime;
            inlineSafe = true;
        } else if (meta != null && SAFE_INLINE_IMAGE_MIMES.contains(meta.getMimeType())) {
            mimeType = meta.getMimeType();
            inlineSafe = true;
        } else {
            mimeType = "application/octet-stream";
            inlineSafe = false;
        }

        String fallbackName = safePath.contains("/")
                ? safePath.substring(safePath.lastIndexOf('/') + 1)
                : safePath;
        String filename = (meta != null && StrUtil.isNotBlank(meta.getOriginalName()))
                ? meta.getOriginalName()
                : fallbackName;

        return new FileContentResult(content, mimeType, inlineSafe, filename);
    }

    /**
     * 按年月日时分秒格式（{@code yyyyMMddHHmmss}，例如 {@code 20261219191344.png}）生成上传文件名；
     * 若同一秒内连续上传多张图片，自动追加递增后缀避免重名覆盖。
     *
     * @param now       当前时间戳
     * @param extension 真实识别的文件扩展名（不含点号）
     * @return 重命名后的时间戳文件名
     */
    String generateTimestampFileName(LocalDateTime now, String extension) {
        String ts = now.format(FILE_TIMESTAMP_FORMATTER);
        synchronized (timestampLock) {
            if (ts.equals(lastTimestamp)) {
                sameSecondSeq += 1;
                return ts + "_" + sameSecondSeq + "." + extension;
            }
            lastTimestamp = ts;
            sameSecondSeq = 0;
            return ts + "." + extension;
        }
    }

    /**
     * 初始化固定槽位数的本地分段可重入锁数组（Redis 不可用时的降级互斥保护）。
     *
     * @return 长度为 {@link #LOCAL_LOCK_STRIPES} 的锁数组
     */
    private static ReentrantLock[] createLocalStripeLocks() {
        ReentrantLock[] locks = new ReentrantLock[LOCAL_LOCK_STRIPES];
        for (int i = 0; i < locks.length; i++) {
            locks[i] = new ReentrantLock();
        }
        return locks;
    }

    /**
     * 基于真实文件头魔数尝试识别安全位图 MIME 类型；无法识别时返回 {@code null}。
     *
     * @param content 文件字节内容
     * @return 识别出的安全图片 MIME 类型，非支持位图时返回 {@code null}
     */
    private String detectSafeImageMime(byte[] content) {
        try {
            return ImageMagicValidator.detect(content).mimeType();
        } catch (BizException ex) {
            return null;
        }
    }

    /**
     * 清洗上传文件的原始名称，移除路径前缀与控制字符并限制最大长度为 256。
     *
     * @param rawName 客户端上报的原始文件名
     * @param ext     识别出的真实文件扩展名（不含点号）
     * @return 清洗后的安全文件名
     */
    private String sanitizeOriginalName(String rawName, String ext) {
        if (StrUtil.isBlank(rawName)) {
            return "image." + ext;
        }
        String trimmed = rawName.trim();
        int lastSlash = Math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'));
        String baseName = lastSlash >= 0 ? trimmed.substring(lastSlash + 1) : trimmed;
        StringBuilder cleaned = new StringBuilder(baseName.length());
        for (int i = 0; i < baseName.length(); i++) {
            char ch = baseName.charAt(i);
            if (!Character.isISOControl(ch)) {
                cleaned.append(ch);
            }
        }
        String result = cleaned.toString().trim();
        if (result.isEmpty()) {
            return "image." + ext;
        }
        return result.length() > 256 ? result.substring(0, 256) : result;
    }
}
