package com.zhige.module.file.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文件存储配置连通性测试响应视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileConfigTestVO {

    /**
     * 测试上传成功后生成的图片访问 URL。
     */
    private String url;
}
