package com.zhige.module.file.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 基于本地文件系统的对象存储实现，当 {@code zhige.storage.provider=local} 或未配置时默认启用。
 */
@Slf4j
@Service
@ConditionalOnProperty(prefix = "zhige.storage", name = "provider", havingValue = "local", matchIfMissing = true)
public class LocalStorageService implements StorageService {

    private final Path rootDir;
    private final String publicBaseUrl;

    /**
     * 根据系统配置初始化本地存储根目录与公开访问基础路径。
     *
     * @param properties 知阁全局配置属性
     */
    public LocalStorageService(ZhigeProperties properties) {
        this.rootDir = Paths.get(StrUtil.blankToDefault(properties.getStorage().getLocal().getRootDir(), "./uploads"))
                .toAbsolutePath()
                .normalize();
        this.publicBaseUrl = stripTrailingSlashes(
                StrUtil.blankToDefault(properties.getStorage().getPublicBaseUrl(), "/uploads")
        );
    }

    /**
     * 返回本地存储类型标识。
     *
     * @return 固定返回 {@link #STORAGE_TYPE_LOCAL}
     */
    @Override
    public String getStorageType() {
        return STORAGE_TYPE_LOCAL;
    }

    /**
     * 将对象字节内容写入本地存储目录并返回可公开访问的 URL。
     *
     * @param objectKey   对象相对路径键
     * @param data        待写入的文件字节数据
     * @param contentType 文件 MIME 类型（本地磁盘存储不单独持久化该头信息）
     * @return 文件的公开访问 URL
     * @throws BizException 当路径非法或本地 IO 写入失败时抛出
     */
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
            log.error("本地存储写入对象失败：key={}", safeKey, ex);
            throw new BizException(ErrorCodeConstants.STORAGE_LOCAL_SAVE_FAILED);
        }
    }

    /**
     * 删除本地存储中指定键对应的文件；若文件不存在则忽略，删除异常仅记录告警日志。
     *
     * @param objectKey 对象相对路径键
     * @throws BizException 当路径非法时抛出
     */
    @Override
    public void deleteObject(String objectKey) {
        String safeKey = StorageService.normalizeObjectKey(objectKey);
        Path target = resolveSafePath(safeKey);
        try {
            Files.deleteIfExists(target);
        } catch (IOException ex) {
            log.warn("删除本地存储对象失败：key={}", safeKey, ex);
        }
    }

    /**
     * 根据公开访问基础路径与对象键拼接对外访问 URL。
     *
     * @param objectKey 对象相对路径键
     * @return 规范化后的公开访问 URL
     * @throws BizException 当路径非法时抛出
     */
    @Override
    public String getPublicUrl(String objectKey) {
        String safeKey = StorageService.normalizeObjectKey(objectKey);
        return publicBaseUrl + "/" + safeKey;
    }

    /**
     * 将规范化后的对象键解析为根目录下的安全绝对路径，防止目录穿越攻击。
     *
     * @param safeKey 已通过校验的对象键
     * @return 位于根目录之内的目标文件路径
     * @throws BizException 当解析结果越界或指向根目录本身时抛出
     */
    private Path resolveSafePath(String safeKey) {
        Path target = rootDir.resolve(safeKey).normalize();
        if (!target.startsWith(rootDir) || target.equals(rootDir)) {
            throw new BizException(ErrorCodeConstants.STORAGE_ILLEGAL_PATH);
        }
        return target;
    }

    /**
     * 去除字符串首尾空白并移除末尾所有斜杠字符。
     *
     * @param value 原始路径或 URL 字符串
     * @return 去除末尾斜杠后的字符串
     */
    private static String stripTrailingSlashes(String value) {
        String result = value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
