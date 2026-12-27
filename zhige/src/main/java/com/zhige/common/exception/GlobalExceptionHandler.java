package com.zhige.common.exception;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpStatus;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.api.ErrorCodeConstants;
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
        return ResponseEntity
                .status(resolveHttpStatus(errorCode.getCode()))
                .body(Result.fail(errorCode, ex.getData()));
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
            message = ErrorCodeConstants.BAD_REQUEST.getMsg();
        }
        ErrorCode errorCode = ErrorCodeConstants.withMsg(ErrorCodeConstants.BAD_REQUEST, message);
        return ResponseEntity
                .status(resolveHttpStatus(errorCode.getCode()))
                .body(Result.fail(errorCode));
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
            message = ErrorCodeConstants.BAD_REQUEST.getMsg();
        }
        ErrorCode errorCode = ErrorCodeConstants.withMsg(ErrorCodeConstants.BAD_REQUEST, message);
        return ResponseEntity
                .status(resolveHttpStatus(errorCode.getCode()))
                .body(Result.fail(errorCode));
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
        return buildErrorResponse(ErrorCodeConstants.REQUEST_BODY_NOT_READABLE);
    }

    /**
     * 处理缺少必需查询或表单参数异常。
     *
     * @param ex 缺少请求参数异常
     * @return 指明缺失参数名的 400 响应实体
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Result<Void>> handleMissingRequestParam(MissingServletRequestParameterException ex) {
        return buildErrorResponse(ErrorCodeConstants.missingRequestParam(ex.getParameterName()));
    }

    /**
     * 处理请求参数类型转换失败异常。
     *
     * @param ex 参数类型不匹配异常
     * @return 指明异常参数名的 400 响应实体
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result<Void>> handleMethodArgumentTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return buildErrorResponse(ErrorCodeConstants.paramTypeMismatch(ex.getName()));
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
        return buildErrorResponse(ErrorCodeConstants.UPLOAD_SIZE_EXCEEDED);
    }

    /**
     * 处理缺少必需 Multipart 上传文件分片异常。
     *
     * @param ex 缺少请求分片异常
     * @return 指明缺失分片名的 400 响应实体
     */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<Result<Void>> handleMissingServletRequestPart(MissingServletRequestPartException ex) {
        return buildErrorResponse(ErrorCodeConstants.missingUploadPart(ex.getRequestPartName()));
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
        return buildErrorResponse(ErrorCodeConstants.INTERNAL_ERROR);
    }

    /**
     * 根据错误码对象构建统一失败响应实体。
     *
     * @param errorCode 业务错误码对象
     * @return 对应 HTTP 状态的失败响应实体
     */
    private ResponseEntity<Result<Void>> buildErrorResponse(ErrorCode errorCode) {
        return ResponseEntity
                .status(resolveHttpStatus(errorCode.getCode()))
                .body(Result.fail(errorCode));
    }

    /**
     * 根据业务错误码的百位前缀映射对应的标准 HTTP 响应状态码。
     * <p>
     * 约定五位业务错误码的前三位为 HTTP 状态码（如 40001 对应 400、40401 对应 404、50000 对应 500），
     * 标准 HTTP 状态码统一复用 Hutool 的 {@link HttpStatus} 常量。
     *
     * @param code 业务错误码
     * @return 对应的标准 HTTP 响应状态码；无法映射时回退为 500
     */
    private int resolveHttpStatus(Integer code) {
        if (code == null || code <= 0) {
            return HttpStatus.HTTP_INTERNAL_ERROR;
        }
        int httpStatus = code / 100;
        return switch (httpStatus) {
            case HttpStatus.HTTP_BAD_REQUEST -> HttpStatus.HTTP_BAD_REQUEST;
            case HttpStatus.HTTP_UNAUTHORIZED -> HttpStatus.HTTP_UNAUTHORIZED;
            case HttpStatus.HTTP_FORBIDDEN -> HttpStatus.HTTP_FORBIDDEN;
            case HttpStatus.HTTP_NOT_FOUND -> HttpStatus.HTTP_NOT_FOUND;
            case HttpStatus.HTTP_TOO_MANY_REQUESTS -> HttpStatus.HTTP_TOO_MANY_REQUESTS;
            case HttpStatus.HTTP_INTERNAL_ERROR -> HttpStatus.HTTP_INTERNAL_ERROR;
            default -> HttpStatus.HTTP_INTERNAL_ERROR;
        };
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
