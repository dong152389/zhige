package com.zhige.module.file.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;

/**
 * 统一对象存储抽象接口，屏蔽本地磁盘存储与 S3 兼容对象存储的实现差异。
 */
public interface StorageService {

    /** 本地磁盘存储类型标识。 */
    String STORAGE_TYPE_LOCAL = "LOCAL";
    /** S3 兼容对象存储类型标识。 */
    String STORAGE_TYPE_S3 = "S3";

    /**
     * 获取当前实现对应的存储类型标识。
     *
     * @return 存储类型（如 {@link #STORAGE_TYPE_LOCAL} 或 {@link #STORAGE_TYPE_S3}）
     */
    String getStorageType();

    /**
     * 保存对象二进制数据并返回可公开访问的 URL。
     *
     * @param objectKey   存储对象键路径
     * @param data        文件二进制内容
     * @param contentType 文件 MIME 类型
     * @return 对象公开访问 URL
     * @throws BizException 当路径非法或保存失败时抛出
     */
    String putObject(String objectKey, byte[] data, String contentType);

    /**
     * 删除指定对象键对应的存储文件。
     *
     * @param objectKey 存储对象键路径
     * @throws BizException 当路径非法时抛出
     */
    void deleteObject(String objectKey);

    /**
     * 获取指定对象键对应的公开访问 URL。
     *
     * @param objectKey 存储对象键路径
     * @return 对象公开访问 URL
     * @throws BizException 当路径非法时抛出
     */
    String getPublicUrl(String objectKey);

    /**
     * 规范化并严格校验对象键路径，禁止空值、前导斜杠、反斜杠、空字节及目录穿越段。
     *
     * @param objectKey 待校验的原始对象键路径
     * @return 去除首尾空白后的安全对象键
     * @throws BizException 当对象键为空或包含非法路径字符时抛出
     */
    static String normalizeObjectKey(String objectKey) {
        if (StrUtil.isBlank(objectKey)) {
            throw new BizException(ErrorCodeConstants.STORAGE_OBJECT_KEY_REQUIRED);
        }
        String key = objectKey.trim();
        if (key.startsWith("/") || key.contains("\\") || key.indexOf('\0') >= 0 || key.contains("..")) {
            throw new BizException(ErrorCodeConstants.STORAGE_ILLEGAL_PATH);
        }
        String[] segments = key.split("/");
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                throw new BizException(ErrorCodeConstants.STORAGE_ILLEGAL_PATH);
            }
        }
        return key;
    }
}
