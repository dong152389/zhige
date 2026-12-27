package com.zhige.module.file.service;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import com.zhige.common.api.ErrorCode;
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

@Slf4j
@Service
@RequiredArgsConstructor
public class FileUploadService {

    private static final DateTimeFormatter KEY_MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyy/MM");

    private final StorageService storageService;
    private final SysFileMapper sysFileMapper;
    private final SiteConfigService siteConfigService;

    public FileUploadVO uploadImage(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传图片不能为空");
        }

        int maxImageMb = siteConfigService.getMaxImageMb();
        long maxBytes = maxImageMb * 1024L * 1024L;
        if (file.getSize() > maxBytes) {
            throw new BizException(ErrorCode.BAD_REQUEST, "图片大小不能超过 " + maxImageMb + "MB");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "读取上传文件失败");
        }
        if (bytes.length == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传图片不能为空");
        }
        if (bytes.length > maxBytes) {
            throw new BizException(ErrorCode.BAD_REQUEST, "图片大小不能超过 " + maxImageMb + "MB");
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
                log.warn("Failed to rollback uploaded object after DB insert error: key={}", objectKey, cleanupEx);
            }
            throw ex;
        }

        return FileUploadVO.fromEntity(record);
    }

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
