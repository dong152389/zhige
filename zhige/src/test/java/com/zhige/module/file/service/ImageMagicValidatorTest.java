package com.zhige.module.file.service;

import com.zhige.common.api.ErrorCode;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageMagicValidatorTest {

    @Test
    void acceptsValidRasterHeaders() {
        byte[] png = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
        byte[] gif87a = "GIF87a0000".getBytes(StandardCharsets.US_ASCII);
        byte[] gif89a = "GIF89a0000".getBytes(StandardCharsets.US_ASCII);
        byte[] webp = "RIFF\u0010\u0000\u0000\u0000WEBP".getBytes(StandardCharsets.ISO_8859_1);

        assertThat(ImageMagicValidator.detect(png))
                .isEqualTo(new ImageMagicValidator.DetectedImage("image/png", "png"));
        assertThat(ImageMagicValidator.detect(jpeg))
                .isEqualTo(new ImageMagicValidator.DetectedImage("image/jpeg", "jpg"));
        assertThat(ImageMagicValidator.detect(gif87a))
                .isEqualTo(new ImageMagicValidator.DetectedImage("image/gif", "gif"));
        assertThat(ImageMagicValidator.detect(gif89a))
                .isEqualTo(new ImageMagicValidator.DetectedImage("image/gif", "gif"));
        assertThat(ImageMagicValidator.detect(webp))
                .isEqualTo(new ImageMagicValidator.DetectedImage("image/webp", "webp"));
    }

    @Test
    void rejectsSvgHtmlSpoofedAndEmptyPayloads() {
        assertRejected("<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".getBytes(StandardCharsets.UTF_8),
                ErrorCodeConstants.IMAGE_FORMAT_UNSUPPORTED);
        assertRejected("<?xml version=\"1.0\"?><svg></svg>".getBytes(StandardCharsets.UTF_8),
                ErrorCodeConstants.IMAGE_FORMAT_UNSUPPORTED);
        assertRejected("<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8),
                ErrorCodeConstants.IMAGE_FORMAT_UNSUPPORTED);
        assertRejected("not actually a png".getBytes(StandardCharsets.UTF_8),
                ErrorCodeConstants.IMAGE_FORMAT_UNSUPPORTED);
        assertRejected("RIFF1234AVI ".getBytes(StandardCharsets.US_ASCII),
                ErrorCodeConstants.IMAGE_FORMAT_UNSUPPORTED);
        assertRejected(new byte[0], ErrorCodeConstants.IMAGE_CONTENT_EMPTY);
        assertRejected(null, ErrorCodeConstants.IMAGE_CONTENT_EMPTY);
    }

    private void assertRejected(byte[] bytes, ErrorCode expectedErrorCode) {
        assertThatThrownBy(() -> ImageMagicValidator.detect(bytes))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(expectedErrorCode);
    }
}
