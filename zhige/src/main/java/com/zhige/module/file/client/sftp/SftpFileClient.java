package com.zhige.module.file.client.sftp;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.CharsetUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.ftp.FtpConfig;
import cn.hutool.extra.ssh.Sftp;
import com.jcraft.jsch.JSch;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.file.client.AbstractFileClient;
import com.zhige.module.file.client.FilePathUtils;
import com.zhige.module.file.enums.FileStorageEnum;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 基于 SFTP 协议的文件存储客户端实现（底层使用 Hutool {@link Sftp} 与 JSch）。
 */
@Slf4j
public class SftpFileClient extends AbstractFileClient<SftpFileClientConfig> {

    /**
     * SFTP 建立连接超时时间（毫秒）。
     */
    private static final long CONNECTION_TIMEOUT_MS = 3000L;

    /**
     * SFTP 读写超时时间（毫秒）。
     */
    private static final long SO_TIMEOUT_MS = 10000L;

    static {
        String hostKeys = JSch.getConfig("server_host_key");
        if (StrUtil.isNotBlank(hostKeys) && !hostKeys.contains("ssh-dss")) {
            JSch.setConfig("server_host_key", hostKeys + ",ssh-dss");
        }
    }

    private volatile Sftp sftp;

    /**
     * 构造 SFTP 文件存储客户端实例。
     *
     * @param id     文件存储配置 ID
     * @param config SFTP 存储配置
     */
    public SftpFileClient(Long id, SftpFileClientConfig config) {
        super(id, config);
    }

    /**
     * 根据当前配置建立 SFTP 连接并释放旧连接。
     */
    @Override
    protected synchronized void doInit() {
        Sftp oldSftp = this.sftp;
        FtpConfig ftpConfig = new FtpConfig(
                config.getHost().trim(),
                config.getPort(),
                config.getUsername().trim(),
                config.getPassword(),
                CharsetUtil.CHARSET_UTF_8,
                null,
                null
        );
        ftpConfig.setConnectionTimeout(CONNECTION_TIMEOUT_MS);
        ftpConfig.setSoTimeout(SO_TIMEOUT_MS);
        this.sftp = new Sftp(ftpConfig);
        closeQuietly(oldSftp);
    }

    /**
     * 返回 SFTP 存储器类型代码。
     *
     * @return 固定返回 {@code SFTP}
     */
    @Override
    public String getStorageType() {
        return FileStorageEnum.SFTP.getCode();
    }

    /**
     * 将文件上传至 SFTP 服务器并返回对外访问 URL。
     *
     * @param content 文件字节数据
     * @param path    文件相对路径
     * @param type    文件 MIME 类型
     * @return 文件对外访问 URL
     * @throws BizException 当路径非法或上传失败时抛出
     */
    @Override
    public synchronized String upload(byte[] content, String path, String type) {
        String safePath = FilePathUtils.validatePath(path);
        String filePath = buildRemotePath(safePath);
        String fileName = FileUtil.getName(filePath);
        String dir = StrUtil.removeSuffix(filePath, fileName);
        Path tempFile = null;
        try {
            tempFile = Files.createTempFile("zhige-sftp-up-", ".tmp");
            Files.write(tempFile, content);
            reconnectIfTimeout();
            sftp.mkDirs(dir);
            boolean success = sftp.upload(filePath, tempFile.toFile());
            if (!success) {
                log.error("SFTP 上传文件返回失败：configId={}, remotePath={}", getId(), filePath);
                throw new BizException(ErrorCodeConstants.FILE_STORAGE_IO_FAILED);
            }
            return formatFileUrl(config.getDomain(), safePath);
        } catch (BizException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            log.error("SFTP 上传文件发生异常：configId={}, remotePath={}", getId(), filePath, ex);
            throw new BizException(ErrorCodeConstants.FILE_STORAGE_IO_FAILED);
        } finally {
            deleteTempQuietly(tempFile);
        }
    }

    /**
     * 从 SFTP 服务器删除指定相对路径的文件。
     *
     * @param path 文件相对路径
     */
    @Override
    public synchronized void delete(String path) {
        String safePath = FilePathUtils.validatePath(path);
        String filePath = buildRemotePath(safePath);
        try {
            reconnectIfTimeout();
            sftp.delFile(filePath);
        } catch (RuntimeException ex) {
            log.warn("SFTP 删除文件失败：configId={}, remotePath={}", getId(), filePath, ex);
        }
    }

    /**
     * 从 SFTP 服务器读取指定相对路径的文件内容；若文件不存在则返回 {@code null}。
     *
     * @param path 文件相对路径
     * @return 文件字节数组，不存在时返回 {@code null}
     * @throws BizException 当读取发生通信错误时抛出
     */
    @Override
    public synchronized byte[] getContent(String path) {
        String safePath = FilePathUtils.validatePath(path);
        String filePath = buildRemotePath(safePath);
        Path tempFile = null;
        try {
            reconnectIfTimeout();
            if (!sftp.exist(filePath)) {
                return null;
            }
            tempFile = Files.createTempFile("zhige-sftp-dl-", ".tmp");
            sftp.download(filePath, tempFile.toFile());
            return Files.readAllBytes(tempFile);
        } catch (IOException | RuntimeException ex) {
            log.error("SFTP 读取文件失败：configId={}, remotePath={}", getId(), filePath, ex);
            throw new BizException(ErrorCodeConstants.FILE_STORAGE_IO_FAILED);
        } finally {
            deleteTempQuietly(tempFile);
        }
    }

    /**
     * 关闭当前 SFTP 连接。
     */
    @Override
    public synchronized void close() {
        closeQuietly(this.sftp);
        this.sftp = null;
    }

    /**
     * 拼接远程 SFTP 路径，统一使用 POSIX 斜杠避免在 Windows 宿主机上出现反斜杠。
     *
     * @param safePath 已通过校验的相对路径
     * @return 完整远程路径
     */
    private String buildRemotePath(String safePath) {
        String base = FilePathUtils.stripTrailingSlashes(config.getBasePath());
        if (StrUtil.isBlank(base)) {
            return "/" + safePath;
        }
        return base + "/" + safePath;
    }

    /**
     * 若当前 SFTP 会话超时或已断开则自动重连。
     */
    private void reconnectIfTimeout() {
        if (this.sftp == null) {
            doInit();
        }
        this.sftp.reconnectIfTimeout();
    }

    /**
     * 静默关闭旧 SFTP 连接。
     *
     * @param target 待关闭的 SFTP 客户端实例
     */
    private void closeQuietly(Sftp target) {
        if (target == null) {
            return;
        }
        try {
            target.close();
        } catch (RuntimeException ex) {
            log.warn("关闭旧 SFTP 客户端连接失败：configId={}", getId(), ex);
        }
    }

    /**
     * 静默清理临时中转文件。
     *
     * @param tempFile 临时文件路径
     */
    private void deleteTempQuietly(Path tempFile) {
        if (tempFile == null) {
            return;
        }
        try {
            Files.deleteIfExists(tempFile);
        } catch (IOException ex) {
            log.warn("清理 SFTP 临时文件失败：path={}", tempFile, ex);
        }
    }
}
