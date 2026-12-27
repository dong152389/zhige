package com.zhige.module.file.service;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.site.service.SiteConfigService;
import com.zhige.module.file.entity.SysFile;
import com.zhige.module.file.mapper.SysFileMapper;
import com.zhige.module.file.vo.FileUploadVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 图片上传业务服务，负责体积校验、魔数识别、对象存储写入及元数据持久化。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileUploadService {

    private static final DateTimeFormatter KEY_MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyy/MM");

    private final StorageService storageService;
    private final SysFileMapper sysFileMapper;
    private final SiteConfigService siteConfigService;

    /**
     * 校验并上传图片至当前配置的对象存储，并在数据库记录文件元数据。
     * <p>若数据库插入失败，将尝试回滚删除已写入存储的对象以减少孤儿文件。</p>
     *
     * @param userId 上传用户 ID
     * @param file   上传的图片文件
     * @return 上传完成后的文件展示信息
     * @throws BizException 当文件为空、超过大小限制、读取失败或文件类型不受支持时抛出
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

        String accessUrl = storageService.putObject(objectKey, bytes, detected.mimeType());
        SysFile record = SysFile.builder()
                .uploaderId(userId)
                .storageType(storageService.getStorageType())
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
                storageService.deleteObject(objectKey);
            } catch (RuntimeException cleanupEx) {
                log.warn("数据库记录插入失败后回滚已上传对象失败：key={}", objectKey, cleanupEx);
            }
            throw ex;
        }

        return FileUploadVO.fromEntity(record);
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
