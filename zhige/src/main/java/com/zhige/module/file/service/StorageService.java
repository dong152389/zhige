package com.zhige.module.file.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;

public interface StorageService {

    String STORAGE_TYPE_LOCAL = "LOCAL";
    String STORAGE_TYPE_S3 = "S3";

    String getStorageType();

    String putObject(String objectKey, byte[] data, String contentType);

    void deleteObject(String objectKey);

    String getPublicUrl(String objectKey);

    static String normalizeObjectKey(String objectKey) {
        if (StrUtil.isBlank(objectKey)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "存储对象路径不能为空");
        }
        String key = objectKey.trim();
        if (key.startsWith("/") || key.contains("\\") || key.indexOf('\0') >= 0 || key.contains("..")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法文件路径");
        }
        String[] segments = key.split("/");
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "非法文件路径");
            }
        }
        return key;
    }
}
