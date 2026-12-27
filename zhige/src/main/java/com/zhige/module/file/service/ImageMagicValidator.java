package com.zhige.module.file.service;

import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;

/**
 * Validates raster image type strictly from leading magic bytes.
 * Explicitly rejects SVG, HTML, text, and spoofed file extensions.
 */
public final class ImageMagicValidator {

    private static final int[] PNG_MAGIC = {0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final int[] JPEG_MAGIC = {0xFF, 0xD8, 0xFF};
    private static final int[] GIF87A_MAGIC = {'G', 'I', 'F', '8', '7', 'a'};
    private static final int[] GIF89A_MAGIC = {'G', 'I', 'F', '8', '9', 'a'};
    private static final int[] RIFF_MAGIC = {'R', 'I', 'F', 'F'};
    private static final int[] WEBP_MAGIC = {'W', 'E', 'B', 'P'};

    private ImageMagicValidator() {
    }

    public static DetectedImage detect(byte[] data) {
        if (data == null || data.length == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传图片内容不能为空");
        }
        if (matches(data, 0, PNG_MAGIC)) {
            return new DetectedImage("image/png", "png");
        }
        if (matches(data, 0, JPEG_MAGIC)) {
            return new DetectedImage("image/jpeg", "jpg");
        }
        if (matches(data, 0, GIF87A_MAGIC) || matches(data, 0, GIF89A_MAGIC)) {
            return new DetectedImage("image/gif", "gif");
        }
        if (data.length >= 12 && matches(data, 0, RIFF_MAGIC) && matches(data, 8, WEBP_MAGIC)) {
            return new DetectedImage("image/webp", "webp");
        }
        throw new BizException(ErrorCode.BAD_REQUEST, "仅支持 PNG、JPEG、GIF、WEBP 图片格式（禁止 SVG 等非位图文件）");
    }

    private static boolean matches(byte[] data, int offset, int[] signature) {
        if (data.length < offset + signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((data[offset + i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    public record DetectedImage(String mimeType, String extension) {
    }
}
