package com.zhige.module.file.controller;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.api.Result;
import com.zhige.common.exception.BizException;
import com.zhige.module.file.client.FilePathUtils;
import com.zhige.module.file.service.FileUploadService;
import com.zhige.module.file.vo.FileUploadVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAdmin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 文件上传与动态内容访问接口控制器。
 * <p>
 * 提供需鉴权的图片上传接口，以及面向公开阅读的动态文件内容读取接口 {@code GET /api/files/{configId}/get/**}。
 */
@Slf4j
@Tag(name = "文件上传与访问", description = "图片上传与动态存储文件代理读取接口")
@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private static final String GET_PATH_MARKER = "/get/";

    private final FileUploadService fileUploadService;

    /**
     * 上传单张图片文件并返回文件访问元数据（仅管理员可操作）。
     *
     * @param file 前端上传的 multipart 图片文件
     * @return 包含文件 ID、访问 URL、原始文件名与大小等信息的响应结果
     */
    @Operation(summary = "上传单张图片文件")
    @RequireAdmin
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<FileUploadVO> upload(
            @Parameter(description = "待上传的图片文件（仅支持 PNG/JPEG/GIF/WEBP）")
            @RequestParam("file") MultipartFile file
    ) {
        return Result.ok(fileUploadService.uploadImage(UserContext.requireUserId(), file));
    }

    /**
     * 按存储配置 ID 与相对路径公开读取文件内容（适配本地磁盘、数据库、FTP、SFTP 及私有 S3 代理访问）。
     *
     * @param configId 所属文件存储配置 ID
     * @param request  当前 HTTP 请求对象
     * @return 包含文件字节流与安全缓存头的响应实体；文件不存在时返回 404
     */
    @Operation(summary = "按存储配置动态读取文件内容")
    @GetMapping("/{configId}/get/**")
    public ResponseEntity<byte[]> getFileContent(
            @Parameter(description = "所属文件存储配置 ID", example = "1")
            @PathVariable("configId") Long configId,
            HttpServletRequest request
    ) {
        String rawPath = StrUtil.subAfter(request.getRequestURI(), GET_PATH_MARKER, false);
        rawPath = FilePathUtils.removeQueryAndFragment(rawPath);
        if (StrUtil.isBlank(rawPath)) {
            throw new BizException(ErrorCodeConstants.STORAGE_OBJECT_KEY_REQUIRED);
        }
        String decodedPath = FilePathUtils.decodeUrlPath(rawPath);

        FileUploadService.FileContentResult result = fileUploadService.getFileContent(configId, decodedPath);
        if (result == null) {
            log.warn("请求的文件不存在：configId={}, path={}", configId, decodedPath);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(result.mimeType()));
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setCacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic().immutable());
        if (!result.inlineSafe()) {
            headers.setContentDisposition(ContentDisposition.attachment()
                    .filename(result.filename(), StandardCharsets.UTF_8)
                    .build());
        }
        return ResponseEntity.ok()
                .headers(headers)
                .body(result.content());
    }
}
