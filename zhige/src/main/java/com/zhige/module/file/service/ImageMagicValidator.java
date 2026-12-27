package com.zhige.module.file.service;

import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;

/**
 * 基于文件头魔数字节严格校验位图图片类型，显式拒绝 SVG、HTML、纯文本及伪造扩展名文件。
 */
public final class ImageMagicValidator {

    private static final int[] PNG_MAGIC = {0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final int[] JPEG_MAGIC = {0xFF, 0xD8, 0xFF};
    private static final int[] GIF87A_MAGIC = {'G', 'I', 'F', '8', '7', 'a'};
    private static final int[] GIF89A_MAGIC = {'G', 'I', 'F', '8', '9', 'a'};
    private static final int[] RIFF_MAGIC = {'R', 'I', 'F', 'F'};
    private static final int[] WEBP_MAGIC = {'W', 'E', 'B', 'P'};

    /**
     * 私有构造器，禁止实例化工具类。
     */
    private ImageMagicValidator() {
    }

    /**
     * 根据文件字节数组头部魔数识别受支持的位图图片格式（仅放行 PNG、JPEG、GIF、WEBP）。
     *
     * @param data 待校验的文件原始字节内容
     * @return 识别出的图片 MIME 类型与扩展名信息
     * @throws BizException 当内容为空或魔数不匹配受支持的图片格式时抛出
     */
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

    /**
     * 判断字节数组从指定偏移位置开始是否与目标签名字节序列完全匹配。
     *
     * @param data      待检查的字节数组
     * @param offset    起始偏移下标
     * @param signature 期望的无符号字节签名序列
     * @return 若长度充足且逐字节匹配则返回 {@code true}，否则返回 {@code false}
     */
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

    /**
     * 魔数检测得到的图片类型结果。
     *
     * @param mimeType  真实图片 MIME 类型
     * @param extension 对应的规范化文件扩展名（不含点号）
     */
    public record DetectedImage(String mimeType, String extension) {
    }
}
