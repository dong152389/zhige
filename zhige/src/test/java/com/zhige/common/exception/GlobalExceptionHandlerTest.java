package com.zhige.common.exception;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.api.Result;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler();
        mockMvc = MockMvcBuilders.standaloneSetup(new DummyController())
                .setControllerAdvice(handler)
                .build();
    }

    @Test
    void handlesBizExceptionWithStatusCodeAndData() throws Exception {
        mockMvc.perform(get("/test/biz"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302))
                .andExpect(jsonPath("$.message").value("访问密码凭证无效或已过期"))
                .andExpect(jsonPath("$.data.slug").value("secret-book"))
                .andExpect(jsonPath("$.timestamp").isNumber());
    }

    @Test
    void handlesMethodArgumentNotValidException() throws Exception {
        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("name:")));
    }

    @Test
    void handlesHttpMessageNotReadableException() throws Exception {
        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40002))
                .andExpect(jsonPath("$.message").value("请求体格式错误"));
    }

    @Test
    void handlesConstraintViolationExceptionDirectly() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        ConstraintViolationException ex = new ConstraintViolationException(validator.validate(new SampleRequest("")));

        ResponseEntity<Result<Void>> response = handler.handleConstraintViolation(ex);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(ErrorCodeConstants.BAD_REQUEST.getCode());
        assertThat(response.getBody().getMessage()).isNotBlank();
    }

    @Test
    void handlesMaxUploadSizeExceededException() {
        ResponseEntity<Result<Void>> response = handler.handleMaxUploadSizeExceeded(
                new MaxUploadSizeExceededException(10L * 1024 * 1024)
        );

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(ErrorCodeConstants.UPLOAD_SIZE_EXCEEDED.getCode());
    }

    @Test
    void handlesGenericExceptionWithoutLeakingInternalDetails() throws Exception {
        mockMvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(50000))
                .andExpect(jsonPath("$.message").value("系统内部错误"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    record SampleRequest(@NotBlank(message = "不能为空") @Size(max = 10) String name) {
    }

    @RestController
    @RequestMapping("/test")
    static class DummyController {

        @GetMapping("/biz")
        Result<Void> biz() {
            throw new BizException(ErrorCodeConstants.BOOK_PASSWORD_REQUIRED, Map.of("slug", "secret-book"));
        }

        @PostMapping("/validate")
        Result<String> validate(@Valid @RequestBody SampleRequest request) {
            return Result.ok(request.name());
        }

        @GetMapping("/boom")
        Result<Void> boom() {
            throw new IllegalStateException("sensitive internal message");
        }
    }
}
