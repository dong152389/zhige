package com.zhige.module.file.service;

import cn.hutool.core.util.IdUtil;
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
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Set;

/**
 * 图片上传与动态文件读取业务服务。
 * <p>
 * 负责图片体积与魔数安全校验、通过当前主文件存储配置动态上传写入、元数据持久化，
 * 以及按配置 ID 动态读取非直链（LOCAL / DB / FTP / SFTP / 私有 S3）存储的文件内容。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileUploadService {

    private static final DateTimeFormatter KEY_MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyy/MM");

    /**
     * 允许浏览器直接内联渲染的安全位图 MIME 白名单（严禁 SVG/HTML）。
     */
    private static final Set<String> SAFE_INLINE_IMAGE_MIMES = Set.of(
            "image/png",
            "image/jpeg",
            "image/gif",
            "image/webp"
    );

    private final FileConfigService fileConfigService;
    private final SysFileMapper sysFileMapper;
    private final SiteConfigService siteConfigService;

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
     * 校验并上传图片至当前主文件存储配置，并在数据库记录文件元数据。
     * <p>若数据库插入失败，将尝试回滚删除已写入存储的对象以减少孤儿文件。</p>
     *
     * @param userId 上传用户 ID
     * @param file   上传的图片文件
     * @return 上传完成后的文件展示信息
     * @throws BizException 当文件为空、超过大小限制、读取失败、魔数不受支持或未配置主存储器时抛出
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
        String objectKey = LocalDate.now().format(KEY_MONTH_FORMATTER)
                + "/" + IdUtil.fastSimpleUUID()
                + "." + detected.extension();
        String sha256 = DigestUtil.sha256Hex(bytes);
        String originalName = sanitizeOriginalName(file.getOriginalFilename(), detected.extension());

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
        } catch (RuntimeException ex) {
            try {
                client.delete(objectKey);
            } catch (RuntimeException cleanupEx) {
                log.warn("数据库记录插入失败后回滚已上传对象失败：configId={}, key={}", client.getId(), objectKey, cleanupEx);
            }
            throw ex;
        }

        return FileUploadVO.fromEntity(record);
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
