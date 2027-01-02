package com.zhige.module.file.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文件存储配置连通性测试响应视图对象。
 */
@Schema(description = "文件存储配置连通性测试响应视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileConfigTestVO {

    /**
     * 测试上传成功后生成的图片访问 URL。
     */
    @Schema(description = "测试上传成功后生成的图片访问 URL", example = "https://cdn.example.com/test/probe.png")
    private String url;
}
