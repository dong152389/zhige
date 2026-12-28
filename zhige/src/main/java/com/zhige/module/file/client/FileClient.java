package com.zhige.module.file.client;

/**
 * 统一文件存储客户端抽象接口，屏蔽底层 DB、本地磁盘、FTP、SFTP 与 S3 对象存储的差异。
 */
public interface FileClient {

    /**
     * 获取当前客户端所属的文件存储配置 ID。
     *
     * @return 文件存储配置 ID
     */
    Long getId();

    /**
     * 获取当前客户端对应的存储器类型代码（如 {@code DB}、{@code LOCAL}、{@code FTP}、{@code SFTP}、{@code S3}）。
     *
     * @return 存储器类型代码
     */
    String getStorageType();

    /**
     * 上传文件字节内容并返回对外可访问的 URL。
     *
     * @param content 文件二进制字节数组
     * @param path    文件相对存储路径
     * @param type    文件 MIME 类型
     * @return 上传完成后的访问 URL
     */
    String upload(byte[] content, String path, String type);

    /**
     * 删除指定相对路径的文件对象。
     *
     * @param path 文件相对存储路径
     */
    void delete(String path);

    /**
     * 读取指定相对路径对应的文件二进制内容；若文件不存在则返回 {@code null}。
     *
     * @param path 文件相对存储路径
     * @return 文件字节数组，不存在时返回 {@code null}
     */
    byte[] getContent(String path);

    /**
     * 关闭并释放底层连接池或网络资源（默认无操作，按需由子类覆写）。
     */
    default void close() {
    }
}
