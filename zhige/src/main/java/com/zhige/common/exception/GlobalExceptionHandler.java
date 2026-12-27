package com.zhige.common.exception;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.api.Result;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.stream.Collectors;

/**
 * 全局 REST 控制器异常处理器。
 * <p>
 * 统一拦截业务异常、参数校验异常、文件上传异常以及未捕获系统异常，并输出标准 {@link Result} 响应。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 处理业务异常并按错误码对应的 HTTP 状态返回。
     *
     * @param ex 业务异常对象
     * @return 封装后的失败响应实体
     */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<Result<Object>> handleBizException(BizException ex) {
        ErrorCode errorCode = ex.getErrorCode();
        String message = StrUtil.blankToDefault(ex.getMessage(), errorCode.getMessage());
        return ResponseEntity
                .status(errorCode.getHttpStatus())
                .body(Result.fail(errorCode, message, ex.getData()));
    }

    /**
     * 处理请求体对象字段校验失败异常。
     *
     * @param ex 方法参数校验异常
     * @return 包含字段错误摘要的 400 响应实体
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(this::formatFieldError)
                .collect(Collectors.joining("; "));
        if (StrUtil.isBlank(message)) {
            message = ErrorCode.BAD_REQUEST.getMessage();
        }
        return ResponseEntity
                .status(ErrorCode.BAD_REQUEST.getHttpStatus())
                .body(Result.fail(ErrorCode.BAD_REQUEST, message));
    }

    /**
     * 处理单参数约束校验失败异常。
     *
     * @param ex 约束违反异常
     * @return 包含校验提示摘要的 400 响应实体
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        String message = ex.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .filter(StrUtil::isNotBlank)
                .collect(Collectors.joining("; "));
        if (StrUtil.isBlank(message)) {
            message = ErrorCode.BAD_REQUEST.getMessage();
        }
        return ResponseEntity
                .status(ErrorCode.BAD_REQUEST.getHttpStatus())
                .body(Result.fail(ErrorCode.BAD_REQUEST, message));
    }

    /**
     * 处理 HTTP 请求体反序列化失败或格式非法异常。
     *
     * @param ex 请求体不可读异常
     * @return 400 格式错误响应实体
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Void>> handleHttpMessageNotReadable(HttpMessageNotReadableException ex) {
        log.warn("HTTP 请求体格式错误: {}", ex.getMessage());
        return ResponseEntity
                .status(ErrorCode.BAD_REQUEST.getHttpStatus())
                .body(Result.fail(ErrorCode.BAD_REQUEST, "请求体格式错误"));
    }

    /**
     * 处理缺少必需查询或表单参数异常。
     *
     * @param ex 缺少请求参数异常
     * @return 指明缺失参数名的 400 响应实体
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Result<Void>> handleMissingRequestParam(MissingServletRequestParameterException ex) {
        return ResponseEntity
                .status(ErrorCode.BAD_REQUEST.getHttpStatus())
                .body(Result.fail(ErrorCode.BAD_REQUEST, "缺少必需参数: " + ex.getParameterName()));
    }

    /**
     * 处理请求参数类型转换失败异常。
     *
     * @param ex 参数类型不匹配异常
     * @return 指明异常参数名的 400 响应实体
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result<Void>> handleMethodArgumentTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return ResponseEntity
                .status(ErrorCode.BAD_REQUEST.getHttpStatus())
                .body(Result.fail(ErrorCode.BAD_REQUEST, "参数格式错误: " + ex.getName()));
    }

    /**
     * 处理上传文件超过服务端大小上限异常。
     *
     * @param ex 文件大小超限异常
     * @return 400 文件超限响应实体
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Result<Void>> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException ex) {
        log.warn("上传文件大小超出限制: {}", ex.getMessage());
        return ResponseEntity
                .status(ErrorCode.BAD_REQUEST.getHttpStatus())
                .body(Result.fail(ErrorCode.BAD_REQUEST, "上传文件大小超出限制"));
    }

    /**
     * 处理缺少必需 Multipart 上传文件分片异常。
     *
     * @param ex 缺少请求分片异常
     * @return 指明缺失分片名的 400 响应实体
     */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<Result<Void>> handleMissingServletRequestPart(MissingServletRequestPartException ex) {
        return ResponseEntity
                .status(ErrorCode.BAD_REQUEST.getHttpStatus())
                .body(Result.fail(ErrorCode.BAD_REQUEST, "缺少必需上传文件: " + ex.getRequestPartName()));
    }

    /**
     * 兜底处理未预期的服务端异常，避免泄露内部堆栈细节。
     *
     * @param ex 未捕获异常
     * @return 500 系统内部错误响应实体
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleGenericException(Exception ex) {
        log.error("服务端发生未处理异常", ex);
        return ResponseEntity
                .status(ErrorCode.INTERNAL_ERROR.getHttpStatus())
                .body(Result.fail(ErrorCode.INTERNAL_ERROR));
    }

    /**
     * 将单个字段校验错误格式化为"字段名: 错误信息"。
     *
     * @param error 字段校验错误对象
     * @return 格式化后的错误描述文本
     */
    private String formatFieldError(FieldError error) {
        String defaultMessage = StrUtil.blankToDefault(error.getDefaultMessage(), "invalid");
        return error.getField() + ": " + defaultMessage;
    }
}
