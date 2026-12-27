package com.zhige.module.file.vo;

import com.zhige.module.file.entity.SysFile;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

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
