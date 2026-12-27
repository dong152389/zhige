package com.zhige.common.api;

import com.zhige.common.exception.BizException;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ResultAndErrorCodeTest {

    @Test
    void okWrapsDataWithZeroCodeAndTimestamp() {
        Result<Map<String, String>> result = Result.ok(Map.of("hello", "zhige"));

        assertThat(result.getCode()).isZero();
        assertThat(result.getMessage()).isEqualTo("ok");
        assertThat(result.getData()).containsEntry("hello", "zhige");
        assertThat(result.getTimestamp()).isPositive();
    }

    @Test
    void okWithoutDataLeavesDataNull() {
        Result<Void> result = Result.ok();

        assertThat(result.getCode()).isZero();
        assertThat(result.getMessage()).isEqualTo("ok");
        assertThat(result.getData()).isNull();
    }

    @Test
    void failUsesErrorCodeMessageAndData() {
        Result<String> result = Result.fail(ErrorCodeConstants.BOOK_PASSWORD_REQUIRED, "book-meta");

        assertThat(result.getCode()).isEqualTo(40302);
        assertThat(result.getMessage()).isEqualTo("访问密码凭证无效或已过期");
        assertThat(result.getData()).isEqualTo("book-meta");
        assertThat(result.getTimestamp()).isPositive();
    }

    @Test
    void failWithCustomErrorCodeSetsFields() {
        Result<Void> result = Result.fail(new ErrorCode(40001, "custom error"));

        assertThat(result.getCode()).isEqualTo(40001);
        assertThat(result.getMessage()).isEqualTo("custom error");
        assertThat(result.getData()).isNull();
    }

    @Test
    void allSpecErrorCodesAndMessagesAreDefined() {
        assertThat(ErrorCodeConstants.OK.getCode()).isEqualTo(0);
        assertThat(ErrorCodeConstants.OK.getMsg()).isEqualTo("ok");
        assertThat(ErrorCodeConstants.BAD_REQUEST.getCode()).isEqualTo(40001);
        assertThat(ErrorCodeConstants.UNAUTHORIZED.getCode()).isEqualTo(40101);
        assertThat(ErrorCodeConstants.REFRESH_TOKEN_INVALID.getCode()).isEqualTo(40102);
        assertThat(ErrorCodeConstants.FORBIDDEN.getCode()).isEqualTo(40301);
        assertThat(ErrorCodeConstants.BOOK_PASSWORD_REQUIRED.getCode()).isEqualTo(40302);
        assertThat(ErrorCodeConstants.REGISTRATION_DISABLED.getCode()).isEqualTo(40303);
        assertThat(ErrorCodeConstants.ACCOUNT_BANNED.getCode()).isEqualTo(40304);
        assertThat(ErrorCodeConstants.ADMIN_PERMISSION_REQUIRED.getCode()).isEqualTo(40305);
        assertThat(ErrorCodeConstants.NOT_FOUND.getCode()).isEqualTo(40401);
        assertThat(ErrorCodeConstants.TOO_MANY_REQUESTS.getCode()).isEqualTo(42901);
        assertThat(ErrorCodeConstants.INTERNAL_ERROR.getCode()).isEqualTo(50000);
    }

    @Test
    void bizExceptionPreservesErrorCodeMessageAndData() {
        BizException defaultEx = new BizException(ErrorCodeConstants.REGISTRATION_DISABLED);
        assertThat(defaultEx.getErrorCode()).isEqualTo(ErrorCodeConstants.REGISTRATION_DISABLED);
        assertThat(defaultEx.getMessage()).isEqualTo("公开注册已关闭");
        assertThat(defaultEx.getData()).isNull();

        BizException richEx = new BizException(ErrorCodeConstants.BOOK_PASSWORD_REQUIRED, Map.of("bookName", "测试库"));
        assertThat(richEx.getErrorCode()).isEqualTo(ErrorCodeConstants.BOOK_PASSWORD_REQUIRED);
        assertThat(richEx.getMessage()).isEqualTo("访问密码凭证无效或已过期");
        assertThat(richEx.getData()).isEqualTo(Map.of("bookName", "测试库"));
    }
}
