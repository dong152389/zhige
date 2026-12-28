package com.zhige.module.file.client;

/**
 * 动态文件存储客户端工厂接口，负责按配置 ID 创建、热更新、缓存及回收各类存储器客户端实例。
 */
public interface FileClientFactory {

    /**
     * 根据配置 ID 获取已缓存的文件客户端实例。
     *
     * @param configId 文件存储配置 ID
     * @return 文件客户端实例，未缓存时返回 {@code null}
     */
    FileClient getFileClient(Long configId);

    /**
     * 按指定配置创建或热刷新文件存储客户端实例。
     *
     * @param configId 文件存储配置 ID
     * @param storage  存储器类型编码
     * @param config   对应存储器的具体配置对象
     * @param <Config> 配置对象泛型
     * @return 创建或刷新后的文件客户端实例
     */
    <Config extends FileClientConfig> FileClient createOrUpdateFileClient(Long configId, Integer storage, Config config);

    /**
     * 移除并关闭指定配置 ID 对应的客户端缓存。
     *
     * @param configId 文件存储配置 ID
     */
    void removeFileClient(Long configId);
}
