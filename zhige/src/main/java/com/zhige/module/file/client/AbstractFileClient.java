package com.zhige.module.file.client;

import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;

import java.util.Objects;

/**
 * 文件存储客户端抽象基类，提供统一的初始化、热刷新及站内文件访问 URL 拼接模板方法。
 *
 * @param <Config> 具体存储器对应的配置类型
 */
@Slf4j
public abstract class AbstractFileClient<Config extends FileClientConfig> implements FileClient {

    /**
     * 关联的文件存储配置 ID。
     */
    private final Long id;

    /**
     * 当前生效的配置对象。
     */
    protected Config config;

    /**
     * 上一次初始化使用的原始配置快照，用于判断热更新时配置是否确实变化。
     */
    private Config originalConfig;

    /**
     * 构造抽象文件存储客户端实例。
     *
     * @param id     文件存储配置 ID
     * @param config 具体存储器配置对象
     */
    protected AbstractFileClient(Long id, Config config) {
        this.id = id;
        this.config = config;
        this.originalConfig = config;
    }

    /**
     * 执行客户端初始化并记录调试日志。
     */
    public final void init() {
        doInit();
        log.debug("文件存储客户端初始化完成：configId={}, storageType={}", id, getStorageType());
    }

    /**
     * 由子类实现的底层客户端初始化逻辑。
     */
    protected abstract void doInit();

    /**
     * 当配置内容发生变更时，使用新配置重新初始化客户端并释放旧资源。
     *
     * @param newConfig 变更后的配置对象
     */
    public final void refresh(Config newConfig) {
        if (Objects.equals(newConfig, this.originalConfig)) {
            return;
        }
        log.info("检测到文件存储配置变更，正在热刷新客户端：configId={}, storageType={}", id, getStorageType());
        this.config = newConfig;
        this.originalConfig = newConfig;
        this.init();
    }

    /**
     * 获取当前客户端关联的配置 ID。
     *
     * @return 文件存储配置 ID
     */
    @Override
    public Long getId() {
        return id;
    }

    /**
     * 拼接经由后端动态文件读取接口代理访问的 URL（适用于 DB / LOCAL / FTP / SFTP）。
     * <p>
     * 当自定义域名留空时返回站内相对路径 {@code /api/files/{configId}/get/{path}}，
     * 便于本地开发代理、Docker 与自定义域名无缝切换；当填写了自定义域名时拼接完整 HTTP(S) URL。
     *
     * @param domain 自定义访问域名（可为空）
     * @param path   文件相对路径
     * @return 对外访问 URL
     */
    protected String formatFileUrl(String domain, String path) {
        String encodedPath = FilePathUtils.encodeUrlPath(path);
        String prefix = FilePathUtils.stripTrailingSlashes(domain);
        if (StrUtil.isBlank(prefix)) {
            return "/api/files/" + getId() + "/get/" + encodedPath;
        }
        return prefix + "/api/files/" + getId() + "/get/" + encodedPath;
    }
}
