package com.zhige.module.file.vo;

import com.zhige.module.file.entity.SysFile;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文件上传响应视图对象，返回前端插入图片所需的标识与元数据。
 */
@Schema(description = "文件上传响应视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileUploadVO {

    /**
     * 文件主键 ID（字符串序列化）。
     */
    @Schema(description = "文件主键 ID（字符串序列化）", example = "1880000000000000901")
    private String id;

    /**
     * 文件访问 URL。
     */
    @Schema(description = "文件访问 URL", example = "/api/v1/files/2026/01/demo.png")
    private String url;

    /**
     * 原始上传文件名。
     */
    @Schema(description = "原始上传文件名", example = "architecture.png")
    private String originalName;

    /**
     * 文件 MIME 类型。
     */
    @Schema(description = "文件 MIME 类型", example = "image/png")
    private String mimeType;

    /**
     * 文件体积（字节）。
     */
    @Schema(description = "文件体积（字节）", example = "128450")
    private long sizeBytes;

    /**
     * 将文件实体转换为上传响应视图对象，并将雪花主键序列化为字符串。
     *
     * @param file 已持久化的系统文件实体
     * @return 对应的文件上传响应 VO
     */
    public static FileUploadVO fromEntity(SysFile file) {
        return FileUploadVO.builder()
                .id(file.getId() == null ? null : String.valueOf(file.getId()))
                .url(file.getAccessUrl())
                .originalName(file.getOriginalName())
                .mimeType(file.getMimeType())
                .sizeBytes(file.getSizeBytes() == null ? 0L : file.getSizeBytes())
                .build();
    }
}
