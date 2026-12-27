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

@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private final FileUploadService fileUploadService;

    @RequireAuth
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<FileUploadVO> upload(@RequestParam("file") MultipartFile file) {
        return Result.ok(fileUploadService.uploadImage(UserContext.requireUserId(), file));
    }
}
