package com.zhige.module.file.client.ftp;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.CharsetUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.ftp.Ftp;
import cn.hutool.extra.ftp.FtpConfig;
import cn.hutool.extra.ftp.FtpMode;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.file.client.AbstractFileClient;
import com.zhige.module.file.client.FilePathUtils;
import com.zhige.module.file.enums.FileStorageEnum;
import lombok.extern.slf4j.Slf4j;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * 基于 FTP 协议的文件存储客户端实现（底层使用 Hutool {@link Ftp} 与 Apache Commons Net）。
 */
@Slf4j
public class FtpFileClient extends AbstractFileClient<FtpFileClientConfig> {

    /**
     * FTP 建立连接超时时间（毫秒）。
     */
    private static final long CONNECTION_TIMEOUT_MS = 3000L;

    /**
     * FTP 读写超时时间（毫秒）。
     */
    private static final long SO_TIMEOUT_MS = 10000L;

    private volatile Ftp ftp;

    /**
     * 构造 FTP 文件存储客户端实例。
     *
     * @param id     文件存储配置 ID
     * @param config FTP 存储配置
     */
    public FtpFileClient(Long id, FtpFileClientConfig config) {
        super(id, config);
    }

    /**
     * 根据当前配置创建新的 FTP 客户端实例并安全释放旧连接。
     */
    @Override
    protected synchronized void doInit() {
        Ftp oldFtp = this.ftp;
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
        FtpMode ftpMode = FtpMode.valueOf(config.getMode().trim());
        this.ftp = new Ftp(ftpConfig, ftpMode);
        closeQuietly(oldFtp);
    }

    /**
     * 返回 FTP 存储器类型代码。
     *
     * @return 固定返回 {@code FTP}
     */
    @Override
    public String getStorageType() {
        return FileStorageEnum.FTP.getCode();
    }

    /**
     * 将文件上传至 FTP 服务器并返回访问 URL。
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
        try {
            reconnectIfTimeout();
            boolean success = ftp.upload(dir, fileName, new ByteArrayInputStream(content));
            if (!success) {
                log.error("FTP 上传文件返回失败：configId={}, remotePath={}", getId(), filePath);
                throw new BizException(ErrorCodeConstants.FILE_STORAGE_IO_FAILED);
            }
            return formatFileUrl(config.getDomain(), safePath);
        } catch (BizException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.error("FTP 上传文件发生异常：configId={}, remotePath={}", getId(), filePath, ex);
            throw new BizException(ErrorCodeConstants.FILE_STORAGE_IO_FAILED);
        }
    }

    /**
     * 从 FTP 服务器删除指定相对路径的文件。
     *
     * @param path 文件相对路径
     */
    @Override
    public synchronized void delete(String path) {
        String safePath = FilePathUtils.validatePath(path);
        String filePath = buildRemotePath(safePath);
        try {
            reconnectIfTimeout();
            ftp.delFile(filePath);
        } catch (RuntimeException ex) {
            log.warn("FTP 删除文件失败：configId={}, remotePath={}", getId(), filePath, ex);
        }
    }

    /**
     * 从 FTP 服务器下载指定相对路径的文件内容；文件不存在时返回 {@code null}。
     *
     * @param path 文件相对路径
     * @return 文件字节数组，不存在时返回 {@code null}
     * @throws BizException 当下载发生通信错误时抛出
     */
    @Override
    public synchronized byte[] getContent(String path) {
        String safePath = FilePathUtils.validatePath(path);
        String filePath = buildRemotePath(safePath);
        String fileName = FileUtil.getName(filePath);
        String dir = StrUtil.removeSuffix(filePath, fileName);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            reconnectIfTimeout();
            if (!ftp.existFile(filePath)) {
                return null;
            }
            ftp.download(dir, fileName, out);
            return out.toByteArray();
        } catch (RuntimeException ex) {
            log.error("FTP 读取文件失败：configId={}, remotePath={}", getId(), filePath, ex);
            throw new BizException(ErrorCodeConstants.FILE_STORAGE_IO_FAILED);
        }
    }

    /**
     * 关闭当前 FTP 连接。
     */
    @Override
    public synchronized void close() {
        closeQuietly(this.ftp);
        this.ftp = null;
    }

    /**
     * 拼接远程 FTP 路径并规范化斜杠。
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
     * 若当前 FTP 连接超时或已断开则自动重连。
     */
    private void reconnectIfTimeout() {
        if (this.ftp == null) {
            doInit();
        }
        this.ftp.reconnectIfTimeout();
    }

    /**
     * 静默关闭旧 FTP 连接，避免连接泄漏。
     *
     * @param target 待关闭的 FTP 客户端实例
     */
    private void closeQuietly(Ftp target) {
        if (target == null) {
            return;
        }
        try {
            target.close();
        } catch (IOException | RuntimeException ex) {
            log.warn("关闭旧 FTP 客户端连接失败：configId={}", getId(), ex);
        }
    }
}
