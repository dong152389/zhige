package com.zhige.module.file.client.local;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.file.client.AbstractFileClient;
import com.zhige.module.file.client.FilePathUtils;
import com.zhige.module.file.enums.FileStorageEnum;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 基于本地磁盘文件系统的文件存储客户端实现。
 */
@Slf4j
public class LocalFileClient extends AbstractFileClient<LocalFileClientConfig> {

    private volatile Path rootDir;

    /**
     * 构造本地磁盘文件存储客户端实例。
     *
     * @param id     文件存储配置 ID
     * @param config 本地磁盘存储配置
     */
    public LocalFileClient(Long id, LocalFileClientConfig config) {
        super(id, config);
    }

    /**
     * 解析并规范化本地存储根目录绝对路径。
     */
    @Override
    protected void doInit() {
        this.rootDir = Paths.get(config.getBasePath().trim()).toAbsolutePath().normalize();
    }

    /**
     * 返回本地存储器类型代码。
     *
     * @return 固定返回 {@code LOCAL}
     */
    @Override
    public String getStorageType() {
        return FileStorageEnum.LOCAL.getCode();
    }

    /**
     * 将文件字节内容写入本地存储目录并返回对外访问 URL。
     *
     * @param content 文件字节数据
     * @param path    文件相对存储路径
     * @param type    文件 MIME 类型
     * @return 文件的公开访问 URL
     * @throws BizException 当路径非法或本地 IO 写入失败时抛出
     */
    @Override
    public String upload(byte[] content, String path, String type) {
        String safePath = FilePathUtils.validatePath(path);
        Path target = resolveSafePath(safePath);
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(target, content);
            return formatFileUrl(config.getDomain(), safePath);
        } catch (IOException ex) {
            log.error("本地存储写入文件失败：configId={}, path={}", getId(), safePath, ex);
            throw new BizException(ErrorCodeConstants.STORAGE_LOCAL_SAVE_FAILED);
        }
    }

    /**
     * 删除本地存储中指定路径对应的文件；文件不存在时静默忽略。
     *
     * @param path 文件相对存储路径
     * @throws BizException 当路径非法时抛出
     */
    @Override
    public void delete(String path) {
        String safePath = FilePathUtils.validatePath(path);
        Path target = resolveSafePath(safePath);
        try {
            Files.deleteIfExists(target);
        } catch (IOException ex) {
            log.warn("删除本地存储文件失败：configId={}, path={}", getId(), safePath, ex);
        }
    }

    /**
     * 从本地磁盘读取指定路径的文件内容；若文件不存在则返回 {@code null}。
     *
     * @param path 文件相对存储路径
     * @return 文件字节数组，不存在时返回 {@code null}
     * @throws BizException 当路径非法或读取失败时抛出
     */
    @Override
    public byte[] getContent(String path) {
        String safePath = FilePathUtils.validatePath(path);
        Path target = resolveSafePath(safePath);
        if (!Files.exists(target) || Files.isDirectory(target)) {
            return null;
        }
        try {
            return Files.readAllBytes(target);
        } catch (IOException ex) {
            log.error("读取本地存储文件失败：configId={}, path={}", getId(), safePath, ex);
            throw new BizException(ErrorCodeConstants.FILE_STORAGE_IO_FAILED);
        }
    }

    /**
     * 将已校验的相对路径解析为根目录之内的安全绝对路径，彻底阻止目录穿越。
     *
     * @param safePath 已通过校验的相对路径
     * @return 安全目标文件路径
     * @throws BizException 当解析结果越界或指向根目录本身时抛出
     */
    private Path resolveSafePath(String safePath) {
        Path base = this.rootDir;
        Path target = base.resolve(safePath).normalize();
        if (!target.startsWith(base) || target.equals(base)) {
            throw new BizException(ErrorCodeConstants.STORAGE_ILLEGAL_PATH);
        }
        return target;
    }
}
