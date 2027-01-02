package com.zhige.module.file.controller;

import com.zhige.common.api.Result;
import com.zhige.module.file.dto.FileConfigSaveRequest;
import com.zhige.module.file.service.FileConfigService;
import com.zhige.module.file.vo.FileConfigTestVO;
import com.zhige.module.file.vo.FileConfigVO;
import com.zhige.security.annotation.RequireAdmin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 文件存储配置管理接口控制器，供站长在设置页动态维护 DB / LOCAL / FTP / SFTP / S3 存储方案。
 */
@Tag(name = "文件存储配置", description = "动态文件存储方案（DB / LOCAL / FTP / SFTP / S3 / CF_IMGBED）管理接口")
@RestController
@RequestMapping("/api/file-configs")
@RequireAdmin
@RequiredArgsConstructor
public class FileConfigController {

    private final FileConfigService fileConfigService;

    /**
     * 获取全部文件存储配置列表。
     *
     * @return 存储配置视图列表
     */
    @Operation(summary = "获取文件存储配置列表")
    @GetMapping
    public Result<List<FileConfigVO>> list() {
        return Result.ok(fileConfigService.listFileConfigs());
    }

    /**
     * 获取指定文件存储配置详情。
     *
     * @param id 配置主键 ID
     * @return 存储配置视图对象
     */
    @Operation(summary = "获取文件存储配置详情")
    @GetMapping("/{id}")
    public Result<FileConfigVO> get(
            @Parameter(description = "文件存储配置主键 ID", example = "1")
            @PathVariable("id") Long id
    ) {
        return Result.ok(fileConfigService.getFileConfig(id));
    }

    /**
     * 新增一条文件存储配置。
     *
     * @param request 新增存储配置请求体
     * @return 创建完成的配置视图对象
     */
    @Operation(summary = "新增文件存储配置")
    @PostMapping
    public Result<FileConfigVO> create(@Valid @RequestBody FileConfigSaveRequest request) {
        return Result.ok(fileConfigService.createFileConfig(request));
    }

    /**
     * 更新指定文件存储配置的名称、备注与具体参数。
     *
     * @param id      目标配置主键 ID
     * @param request 更新存储配置请求体
     * @return 更新后的配置视图对象
     */
    @Operation(summary = "更新文件存储配置")
    @PutMapping("/{id}")
    public Result<FileConfigVO> update(
            @Parameter(description = "目标文件存储配置主键 ID", example = "1")
            @PathVariable("id") Long id,
            @Valid @RequestBody FileConfigSaveRequest request
    ) {
        return Result.ok(fileConfigService.updateFileConfig(id, request));
    }

    /**
     * 将指定文件存储配置设为主配置。
     *
     * @param id 目标配置主键 ID
     * @return 统一成功响应
     */
    @Operation(summary = "设为主文件存储配置")
    @PutMapping("/{id}/master")
    public Result<Void> setMaster(
            @Parameter(description = "目标文件存储配置主键 ID", example = "1")
            @PathVariable("id") Long id
    ) {
        fileConfigService.updateFileConfigMaster(id);
        return Result.ok();
    }

    /**
     * 删除指定的非主文件存储配置。
     *
     * @param id 目标配置主键 ID
     * @return 统一成功响应
     */
    @Operation(summary = "删除文件存储配置")
    @DeleteMapping("/{id}")
    public Result<Void> delete(
            @Parameter(description = "目标文件存储配置主键 ID", example = "1")
            @PathVariable("id") Long id
    ) {
        fileConfigService.deleteFileConfig(id);
        return Result.ok();
    }

    /**
     * 测试指定文件存储配置是否可正常上传与访问。
     *
     * @param id 目标配置主键 ID
     * @return 包含测试上传图片访问 URL 的响应结果
     */
    @Operation(summary = "测试文件存储配置连通性")
    @PostMapping("/{id}/test")
    public Result<FileConfigTestVO> test(
            @Parameter(description = "目标文件存储配置主键 ID", example = "1")
            @PathVariable("id") Long id
    ) {
        return Result.ok(fileConfigService.testFileConfig(id));
    }
}
