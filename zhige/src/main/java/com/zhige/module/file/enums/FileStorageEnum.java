package com.zhige.module.file.enums;

import cn.hutool.core.util.ArrayUtil;
import com.zhige.module.file.client.FileClient;
import com.zhige.module.file.client.FileClientConfig;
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
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 文件存储器类型枚举，定义数据库、本地磁盘、FTP、SFTP 与 S3 兼容对象存储的编码及对应配置与客户端类。
 */
@Getter
@AllArgsConstructor
public enum FileStorageEnum {

    /**
     * 数据库存储（将二进制文件内容保存在 {@code sys_file_content} 表中）。
     */
    DB(1, "DB", "数据库存储", DbFileClientConfig.class, DbFileClient.class),

    /**
     * 本地磁盘存储。
     */
    LOCAL(10, "LOCAL", "本地磁盘存储", LocalFileClientConfig.class, LocalFileClient.class),

    /**
     * FTP 服务器存储。
     */
    FTP(11, "FTP", "FTP 服务器", FtpFileClientConfig.class, FtpFileClient.class),

    /**
     * SFTP 服务器存储。
     */
    SFTP(12, "SFTP", "SFTP 服务器", SftpFileClientConfig.class, SftpFileClient.class),

    /**
     * S3 兼容对象存储（支持 MinIO、Silo、阿里云 OSS、腾讯云 COS、七牛云、华为云 OBS、火山引擎与 AWS S3）。
     */
    S3(20, "S3", "S3 兼容对象存储", S3FileClientConfig.class, S3FileClient.class),

    /**
     * 自定义 Web 图床（兼容 PicGo web-uploader 协议与 CloudFlare ImgBed）。
     */
    CF_IMGBED(30, "CF_IMGBED", "自定义 Web 图床", CfImgBedFileClientConfig.class, CfImgBedFileClient.class);

    /**
     * 存储器类型数值编码（持久化于 {@code sys_file_config.storage}）。
     */
    private final Integer storage;

    /**
     * 存储器英文类型代码（记录于 {@code sys_file.storage_type} 与健康检查）。
     */
    private final String code;

    /**
     * 存储器中文名称。
     */
    private final String label;

    /**
     * 对应的配置模型类。
     */
    private final Class<? extends FileClientConfig> configClass;

    /**
     * 对应的客户端实现类。
     */
    private final Class<? extends FileClient> clientClass;

    /**
     * 按存储器类型数值编码查找对应枚举项。
     *
     * @param storage 存储器类型编码
     * @return 匹配的枚举项，未匹配时返回 {@code null}
     */
    public static FileStorageEnum getByStorage(Integer storage) {
        if (storage == null) {
            return null;
        }
        return ArrayUtil.firstMatch(item -> item.getStorage().equals(storage), values());
    }
}
