package com.zhige.module.file.vo;

import com.zhige.module.file.entity.SysFile;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文件上传响应视图对象，返回前端插入图片所需的标识与元数据。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileUploadVO {

    private String id;
    private String url;
    private String originalName;
    private String mimeType;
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
