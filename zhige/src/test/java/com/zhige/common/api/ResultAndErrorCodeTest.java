package com.zhige.common.api;

import com.zhige.common.exception.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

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
    void failUsesErrorCodeAndCustomMessage() {
        Result<String> result = Result.fail(ErrorCode.BOOK_PASSWORD_REQUIRED, "请输入访问密码", "book-meta");

        assertThat(result.getCode()).isEqualTo(40302);
        assertThat(result.getMessage()).isEqualTo("请输入访问密码");
        assertThat(result.getData()).isEqualTo("book-meta");
        assertThat(result.getTimestamp()).isPositive();
    }

    @Test
    void failWithRawCodeSetsFields() {
        Result<Void> result = Result.fail(40001, "custom error");

        assertThat(result.getCode()).isEqualTo(40001);
        assertThat(result.getMessage()).isEqualTo("custom error");
        assertThat(result.getData()).isNull();
    }

    @Test
    void allSpecErrorCodesAndHttpStatusesAreDefined() {
        assertThat(ErrorCode.OK.getCode()).isEqualTo(0);
        assertThat(ErrorCode.BAD_REQUEST.getCode()).isEqualTo(40001);
        assertThat(ErrorCode.BAD_REQUEST.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(ErrorCode.UNAUTHORIZED.getCode()).isEqualTo(40101);
        assertThat(ErrorCode.UNAUTHORIZED.getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(ErrorCode.REFRESH_TOKEN_INVALID.getCode()).isEqualTo(40102);
        assertThat(ErrorCode.REFRESH_TOKEN_INVALID.getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(ErrorCode.FORBIDDEN.getCode()).isEqualTo(40301);
        assertThat(ErrorCode.FORBIDDEN.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(ErrorCode.BOOK_PASSWORD_REQUIRED.getCode()).isEqualTo(40302);
        assertThat(ErrorCode.BOOK_PASSWORD_REQUIRED.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(ErrorCode.REGISTRATION_DISABLED.getCode()).isEqualTo(40303);
        assertThat(ErrorCode.REGISTRATION_DISABLED.getHttpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(ErrorCode.NOT_FOUND.getCode()).isEqualTo(40401);
        assertThat(ErrorCode.NOT_FOUND.getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(ErrorCode.TOO_MANY_REQUESTS.getCode()).isEqualTo(42901);
        assertThat(ErrorCode.TOO_MANY_REQUESTS.getHttpStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(ErrorCode.INTERNAL_ERROR.getCode()).isEqualTo(50000);
        assertThat(ErrorCode.INTERNAL_ERROR.getHttpStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    void bizExceptionPreservesErrorCodeMessageAndData() {
        BizException defaultEx = new BizException(ErrorCode.REGISTRATION_DISABLED);
        assertThat(defaultEx.getErrorCode()).isEqualTo(ErrorCode.REGISTRATION_DISABLED);
        assertThat(defaultEx.getMessage()).isEqualTo("REGISTRATION_DISABLED");
        assertThat(defaultEx.getData()).isNull();

        BizException richEx = new BizException(ErrorCode.BOOK_PASSWORD_REQUIRED, "需要密码", Map.of("bookName", "测试库"));
        assertThat(richEx.getErrorCode()).isEqualTo(ErrorCode.BOOK_PASSWORD_REQUIRED);
        assertThat(richEx.getMessage()).isEqualTo("需要密码");
        assertThat(richEx.getData()).isEqualTo(Map.of("bookName", "测试库"));
    }
}
