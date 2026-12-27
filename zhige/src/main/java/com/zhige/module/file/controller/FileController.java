package com.zhige.module.file.controller;

import com.zhige.common.api.Result;
import com.zhige.module.file.service.FileUploadService;
import com.zhige.module.file.vo.FileUploadVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAuth;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件上传接口控制器，提供站点图片资源的鉴权上传能力。
 */
@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private final FileUploadService fileUploadService;

    /**
     * 上传单张图片文件并返回文件访问元数据。
     *
     * @param file 前端上传的 multipart 图片文件
     * @return 包含文件 ID、访问 URL、原始文件名与大小等信息的响应结果
     */
    @RequireAuth
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<FileUploadVO> upload(@RequestParam("file") MultipartFile file) {
        return Result.ok(fileUploadService.uploadImage(UserContext.requireUserId(), file));
    }
}
