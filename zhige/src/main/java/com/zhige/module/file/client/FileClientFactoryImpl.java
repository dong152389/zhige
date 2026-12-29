package com.zhige.module.file.client;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.file.client.db.DbFileClient;
import com.zhige.module.file.client.db.DbFileClientConfig;
import com.zhige.module.file.client.ftp.FtpFileClient;
import com.zhige.module.file.client.ftp.FtpFileClientConfig;
import com.zhige.module.file.client.imgbed.CfImgBedFileClient;
import com.zhige.module.file.client.imgbed.CfImgBedFileClientConfig;
import com.zhige.module.file.client.local.LocalFileClient;
import com.zhige.module.file.client.local.LocalFileClientConfig;
import com.zhige.module.file.client.s3.S3FileClient;
import com.zhige.module.file.client.s3.S3FileClientConfig;
import com.zhige.module.file.client.sftp.SftpFileClient;
import com.zhige.module.file.client.sftp.SftpFileClientConfig;
import com.zhige.module.file.enums.FileStorageEnum;
import com.zhige.module.file.mapper.SysFileContentMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 动态文件存储客户端工厂默认实现，支持 DB / LOCAL / FTP / SFTP / S3 客户端的热创建、刷新与容器关闭资源释放。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FileClientFactoryImpl implements FileClientFactory, DisposableBean {

    private final SysFileContentMapper sysFileContentMapper;

    /**
     * 已初始化的文件客户端缓存（键为 {@code sys_file_config.id}）。
     */
    private final ConcurrentMap<Long, AbstractFileClient<?>> clients = new ConcurrentHashMap<>();

    /**
     * 按配置 ID 获取缓存中的文件客户端实例。
     *
     * @param configId 文件存储配置 ID
     * @return 文件客户端实例，未找到时返回 {@code null}
     */
    @Override
    public FileClient getFileClient(Long configId) {
        if (configId == null) {
            return null;
        }
        return clients.get(configId);
    }

    /**
     * 创建新的文件客户端或对已有客户端执行配置热刷新。
     *
     * @param configId 文件存储配置 ID
     * @param storage  存储器类型编码
     * @param config   对应存储器的具体配置对象
     * @param <Config> 配置对象泛型
     * @return 生效中的文件客户端实例
     * @throws BizException 当存储器类型不支持或客户端初始化失败时抛出
     */
    @Override
    @SuppressWarnings("unchecked")
    public <Config extends FileClientConfig> FileClient createOrUpdateFileClient(
            Long configId,
            Integer storage,
            Config config
    ) {
        return clients.compute(configId, (id, existing) -> {
            try {
                if (existing == null) {
                    AbstractFileClient<Config> created = instantiateClient(id, storage, config);
                    created.init();
                    return created;
                }
                AbstractFileClient<Config> typedExisting = (AbstractFileClient<Config>) existing;
                typedExisting.refresh(config);
                return typedExisting;
            } catch (BizException ex) {
                throw ex;
            } catch (RuntimeException ex) {
                log.error("初始化或刷新文件存储客户端失败：configId={}, storage={}", id, storage, ex);
                throw new BizException(ErrorCodeConstants.withMsg(
                        ErrorCodeConstants.FILE_CLIENT_INIT_FAILED,
                        "文件存储客户端初始化失败：" + ex.getMessage()
                ));
            }
        });
    }

    /**
     * 从缓存中移除指定配置对应的客户端，并安全关闭其底层连接资源。
     *
     * @param configId 文件存储配置 ID
     */
    @Override
    public void removeFileClient(Long configId) {
        if (configId == null) {
            return;
        }
        AbstractFileClient<?> removed = clients.remove(configId);
        if (removed != null) {
            try {
                removed.close();
            } catch (RuntimeException ex) {
                log.warn("移除文件客户端时关闭资源失败：configId={}", configId, ex);
            }
        }
    }

    /**
     * 在 Spring 容器销毁时统一关闭全部已缓存的客户端实例。
     */
    @Override
    public void destroy() {
        for (AbstractFileClient<?> client : clients.values()) {
            try {
                client.close();
            } catch (RuntimeException ex) {
                log.warn("容器关闭时释放文件客户端资源失败：configId={}", client.getId(), ex);
            }
        }
        clients.clear();
    }

    /**
     * 根据存储器枚举类型实例化对应的具体客户端对象。
     *
     * @param configId 文件存储配置 ID
     * @param storage  存储器类型编码
     * @param config   对应存储器的具体配置对象
     * @param <Config> 配置对象泛型
     * @return 新创建但尚未初始化的客户端实例
     * @throws BizException 当存储器类型非法时抛出
     */
    @SuppressWarnings("unchecked")
    private <Config extends FileClientConfig> AbstractFileClient<Config> instantiateClient(
            Long configId,
            Integer storage,
            Config config
    ) {
        FileStorageEnum storageEnum = FileStorageEnum.getByStorage(storage);
        if (storageEnum == null) {
            throw new BizException(ErrorCodeConstants.FILE_STORAGE_TYPE_INVALID);
        }
        return switch (storageEnum) {
            case DB -> (AbstractFileClient<Config>) new DbFileClient(
                    configId, (DbFileClientConfig) config, sysFileContentMapper);
            case LOCAL -> (AbstractFileClient<Config>) new LocalFileClient(
                    configId, (LocalFileClientConfig) config);
            case FTP -> (AbstractFileClient<Config>) new FtpFileClient(
                    configId, (FtpFileClientConfig) config);
            case SFTP -> (AbstractFileClient<Config>) new SftpFileClient(
                    configId, (SftpFileClientConfig) config);
            case S3 -> (AbstractFileClient<Config>) new S3FileClient(
                    configId, (S3FileClientConfig) config);
            case CF_IMGBED -> (AbstractFileClient<Config>) new CfImgBedFileClient(
                    configId, (CfImgBedFileClientConfig) config);
        };
    }
}
