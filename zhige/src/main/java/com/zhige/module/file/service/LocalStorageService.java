package com.zhige.module.file.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Slf4j
@Service
@ConditionalOnProperty(prefix = "zhige.storage", name = "provider", havingValue = "local", matchIfMissing = true)
public class LocalStorageService implements StorageService {

    private final Path rootDir;
    private final String publicBaseUrl;

    public LocalStorageService(ZhigeProperties properties) {
        this.rootDir = Paths.get(StrUtil.blankToDefault(properties.getStorage().getLocal().getRootDir(), "./uploads"))
                .toAbsolutePath()
                .normalize();
        this.publicBaseUrl = stripTrailingSlashes(
                StrUtil.blankToDefault(properties.getStorage().getPublicBaseUrl(), "/uploads")
        );
    }

    @Override
    public String getStorageType() {
        return STORAGE_TYPE_LOCAL;
    }

    @Override
    public String putObject(String objectKey, byte[] data, String contentType) {
        String safeKey = StorageService.normalizeObjectKey(objectKey);
        Path target = resolveSafePath(safeKey);
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(target, data);
            return getPublicUrl(safeKey);
        } catch (IOException ex) {
            log.error("Failed to store object locally: key={}", safeKey, ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "文件保存失败");
        }
    }

    @Override
    public void deleteObject(String objectKey) {
        String safeKey = StorageService.normalizeObjectKey(objectKey);
        Path target = resolveSafePath(safeKey);
        try {
            Files.deleteIfExists(target);
        } catch (IOException ex) {
            log.warn("Failed to delete local object: key={}", safeKey, ex);
        }
    }

    @Override
    public String getPublicUrl(String objectKey) {
        String safeKey = StorageService.normalizeObjectKey(objectKey);
        return publicBaseUrl + "/" + safeKey;
    }

    private Path resolveSafePath(String safeKey) {
        Path target = rootDir.resolve(safeKey).normalize();
        if (!target.startsWith(rootDir) || target.equals(rootDir)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法文件路径");
        }
        return target;
    }

    private static String stripTrailingSlashes(String value) {
        String result = value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
