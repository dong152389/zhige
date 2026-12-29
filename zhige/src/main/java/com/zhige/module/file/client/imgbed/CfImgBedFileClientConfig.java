package com.zhige.module.file.client.imgbed;

import cn.hutool.core.util.StrUtil;
import com.zhige.module.file.client.FileClientConfig;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import org.hibernate.validator.constraints.URL;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 通用自定义 Web 图床配置类（对齐 PicGo {@code web-uploader} 协议，原生适配 CloudFlare ImgBed）。
 * <p>
 * 只需填写完整的图床上传 API 地址（可直接携带 {@code ?authCode=...} 等查询参数），
 * 后端上传时会自动将截图/图片重命名为 {@code yyyyMMddHHmmss} 日期时间戳文件名发送。
 */
@Data
public class CfImgBedFileClientConfig implements FileClientConfig {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    /**
     * 图床上传 API 完整地址（如 {@code https://img.example.com/upload?authCode=你的密码}）。
     */
    @NotBlank(message = "图床 API 地址不能为空")
    @URL(message = "图床 API 地址必须是合法的 http(s) URL")
    private String endpoint;

    /**
     * {@code multipart/form-data} 文件表单字段名（默认 {@code file}）。
     */
    private String paramName = "file";

    /**
     * 从图床响应 JSON 中提取图片地址的路径（默认 {@code 0.src}，支持如 {@code 0.src}、{@code data.url}、{@code src}）。
     */
    private String jsonPath = "0.src";

    /**
     * 可选自定义请求头（JSON 对象格式，例如 {@code {"Authorization": "Bearer your_token"}}）。
     */
    private String customHeader = "";

    /**
     * 可选自定义图片访问 URL 前缀（当图床返回相对路径时用于拼接，留空自动使用 API 地址根域名）。
     */
    @URL(message = "自定义 URL 前缀必须是合法的 http(s) URL")
    private String domain = "";

    /**
     * 校验图床 API 地址必须使用 HTTP 或 HTTPS 协议。
     *
     * @return 协议合法时返回 {@code true}
     */
    @AssertTrue(message = "图床 API 地址必须以 http:// 或 https:// 开头")
    public boolean isEndpointHttpSchemeValid() {
        if (StrUtil.isBlank(endpoint)) {
            return true;
        }
        String trimmed = endpoint.trim();
        return trimmed.startsWith("http://") || trimmed.startsWith("https://");
    }

    /**
     * 校验自定义 URL 前缀（若填写）必须使用 HTTP 或 HTTPS 协议。
     *
     * @return 协议合法或留空时返回 {@code true}
     */
    @AssertTrue(message = "自定义 URL 前缀必须以 http:// 或 https:// 开头")
    public boolean isDomainHttpSchemeValid() {
        if (StrUtil.isBlank(domain)) {
            return true;
        }
        String trimmed = domain.trim();
        return trimmed.startsWith("http://") || trimmed.startsWith("https://");
    }

    /**
     * 校验自定义请求头（若填写）必须为合法的 JSON 对象字符串。
     *
     * @return 格式合法或留空时返回 {@code true}
     */
    @AssertTrue(message = "自定义请求头必须是合法的 JSON 对象，例如 {\"Authorization\":\"Bearer xxx\"}")
    public boolean isCustomHeaderJsonValid() {
        if (StrUtil.isBlank(customHeader)) {
            return true;
        }
        try {
            JsonNode node = JSON_MAPPER.readTree(customHeader.trim());
            return node != null && node.isObject();
        } catch (RuntimeException ex) {
            return false;
        }
    }
}
