package com.zhige.module.file.client.imgbed;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.file.client.AbstractFileClient;
import com.zhige.module.file.client.FilePathUtils;
import com.zhige.module.file.enums.FileStorageEnum;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 通用自定义 Web 图床存储客户端（兼容 PicGo {@code web-uploader} 协议与 CloudFlare ImgBed）。
 * <p>
 * 按用户配置的完整 API 地址原样发起 {@code multipart/form-data} 上传请求，
 * 附加可选自定义请求头，并按配置的 JSON 路径提取返回图片直链。
 */
@Slf4j
public class CfImgBedFileClient extends AbstractFileClient<CfImgBedFileClientConfig> {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(60);
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    /**
     * 禁止通过自定义请求头覆盖的底层协议头（避免破坏 multipart 边界或连接头）。
     */
    private static final Set<String> RESTRICTED_HEADERS = Set.of(
            "content-type",
            "content-length",
            "host",
            "connection"
    );

    private HttpClient httpClient;
    private URI uploadUri;
    private String endpointOrigin;
    private Map<String, String> customHeaders;

    /**
     * 构造自定义 Web 图床存储客户端。
     *
     * @param id     文件存储配置 ID
     * @param config 图床配置对象
     */
    public CfImgBedFileClient(Long id, CfImgBedFileClientConfig config) {
        super(id, config);
    }

    /**
     * 初始化 HTTP 客户端、解析上传 API 地址及可选自定义请求头。
     */
    @Override
    protected void doInit() {
        String rawEndpoint = StrUtil.trim(config.getEndpoint());
        this.uploadUri = URI.create(rawEndpoint);
        this.endpointOrigin = extractOrigin(this.uploadUri);
        this.customHeaders = parseCustomHeaders(config.getCustomHeader());
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * 返回存储器类型代码 {@code CF_IMGBED}。
     *
     * @return {@code CF_IMGBED}
     */
    @Override
    public String getStorageType() {
        return FileStorageEnum.CF_IMGBED.getCode();
    }

    /**
     * 以 {@code multipart/form-data} 上传图片至配置的图床 API 地址，并按 JSON 路径解析返回的图片链接。
     *
     * @param content 文件二进制字节数组
     * @param path    文件相对路径（取末级文件名作为上传文件名，例如 {@code 20261219191344.png}）
     * @param type    文件 MIME 类型
     * @return 可直接访问的图片 URL
     * @throws BizException 当网络异常、图床返回非 2xx 状态或未提取到图片链接时抛出
     */
    @Override
    public String upload(byte[] content, String path, String type) {
        String safePath = FilePathUtils.validatePath(path);
        String fileName = extractFileName(safePath);
        String fieldName = StrUtil.blankToDefault(StrUtil.trim(config.getParamName()), "file");
        String mimeType = StrUtil.blankToDefault(StrUtil.trim(type), "application/octet-stream");
        String boundary = "----ZhigeWebImgBedBoundary" + UUID.randomUUID().toString().replace("-", "");

        byte[] body = buildMultipartBody(boundary, fieldName, fileName, mimeType, content);

        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                .uri(uploadUri)
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));

        for (Map.Entry<String, String> entry : customHeaders.entrySet()) {
            reqBuilder.header(entry.getKey(), entry.getValue());
        }

        HttpResponse<String> response;
        try {
            response = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("上传图片至自定义图床被中断：configId={}, fileName={}", getId(), fileName, ex);
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.FILE_STORAGE_IO_FAILED,
                    "图床上传被中断，请稍后重试"
            ));
        } catch (IOException ex) {
            log.error("连接自定义图床服务失败：configId={}, origin={}, err={}",
                    getId(), endpointOrigin, ex.getMessage(), ex);
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.FILE_STORAGE_IO_FAILED,
                    "连接图床服务失败：" + ex.getMessage()
            ));
        }

        int statusCode = response.statusCode();
        String responseBody = StrUtil.nullToEmpty(response.body());
        if (statusCode < 200 || statusCode >= 300) {
            String snippet = StrUtil.maxLength(responseBody.replaceAll("\\s+", " ").trim(), 180);
            log.warn("自定义图床返回非 2xx 状态：configId={}, status={}, body={}",
                    getId(), statusCode, snippet);
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.FILE_STORAGE_IO_FAILED,
                    "图床上传失败（HTTP " + statusCode + "）：" + (StrUtil.isBlank(snippet) ? "请检查图床 API 地址与鉴权信息" : snippet)
            ));
        }

        String rawUrl = extractUrlFromResponse(responseBody, config.getJsonPath());
        if (StrUtil.isBlank(rawUrl)) {
            log.warn("未能按 JSON 路径提取图床返回链接：configId={}, jsonPath={}, body={}",
                    getId(), config.getJsonPath(), StrUtil.maxLength(responseBody, 200));
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.FILE_STORAGE_IO_FAILED,
                    "图床响应解析失败，请检查 JSON 路径配置（如 0.src 或 data.url）"
            ));
        }

        String resolvedUrl = resolveAccessUrl(rawUrl);
        log.info("图片已上传至自定义图床：configId={}, fileName={}, url={}", getId(), fileName, resolvedUrl);
        return resolvedUrl;
    }

    /**
     * 自定义 Web 图床为外部直链托管，跳过本地触发的远程删除。
     *
     * @param path 文件相对路径
     */
    @Override
    public void delete(String path) {
        log.info("自定义 Web 图床为外部直链托管，跳过远程删除：configId={}, path={}", getId(), path);
    }

    /**
     * 外部图床文件由浏览器直接访问直链，不经后端读取二进制流，固定返回 {@code null}。
     *
     * @param path 文件相对路径
     * @return 固定返回 {@code null}
     */
    @Override
    public byte[] getContent(String path) {
        return null;
    }

    /**
     * 按点分/下标 JSON 路径（如 {@code 0.src}、{@code [0].src}、{@code data.url}）从响应体提取图片地址；
     * 若未显式配置路径或按路径未命中，则回退尝试常见字段（{@code 0.src}、{@code src}、{@code data.src}、{@code data.url}）。
     *
     * @param responseBody 图床响应文本
     * @param jsonPath     配置的 JSON 路径
     * @return 提取到的图片地址，未提取到时返回 {@code null}
     */
    static String extractUrlFromResponse(String responseBody, String jsonPath) {
        if (StrUtil.isBlank(responseBody)) {
            return null;
        }
        try {
            JsonNode root = JSON_MAPPER.readTree(responseBody);
            if (root == null) {
                return null;
            }
            if (StrUtil.isNotBlank(jsonPath)) {
                String byPath = resolveByJsonPath(root, jsonPath);
                if (StrUtil.isNotBlank(byPath)) {
                    return byPath;
                }
            }
            // 常见图床结构兜底兼容
            for (String candidate : new String[]{"0.src", "src", "data.url", "data.src", "data.0.src", "url"}) {
                String val = resolveByJsonPath(root, candidate);
                if (StrUtil.isNotBlank(val)) {
                    return val;
                }
            }
            return null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /**
     * 按点分/方括号路径遍历 Jackson {@link JsonNode} 并读取字符串值。
     *
     * @param root 响应 JSON 根节点
     * @param path 路径表达式（例如 {@code 0.src}、{@code [0].src}、{@code data.url}）
     * @return 命中的字符串值，未命中时返回 {@code null}
     */
    private static String resolveByJsonPath(JsonNode root, String path) {
        String normalized = path.trim()
                .replaceAll("^\\$\\.?", "")
                .replaceAll("\\[(\\d+)]", ".$1")
                .replaceAll("^\\.+", "");
        if (normalized.isEmpty()) {
            return null;
        }
        JsonNode current = root;
        for (String segment : normalized.split("\\.")) {
            if (current == null || segment.isEmpty()) {
                return null;
            }
            if (current.isArray()) {
                try {
                    int idx = Integer.parseInt(segment);
                    current = (idx >= 0 && idx < current.size()) ? current.get(idx) : null;
                } catch (NumberFormatException ex) {
                    return null;
                }
            } else if (current.isObject()) {
                current = current.get(segment);
            } else {
                return null;
            }
        }
        return (current != null && current.isString()) ? current.asString() : null;
    }

    /**
     * 将图床返回的地址拼接为完整可访问 URL：
     * 若返回相对路径，优先拼接自定义 URL 前缀，留空则拼接图床 API 地址的根域名；
     * 若已为完整 URL 且填写了自定义 URL 前缀，则替换协议与域名部分并保留路径。
     *
     * @param rawUrl 图床返回的图片地址
     * @return 最终对外访问 URL
     */
    String resolveAccessUrl(String rawUrl) {
        String trimmed = StrUtil.trim(rawUrl);
        String customPrefix = FilePathUtils.stripTrailingSlashes(config.getDomain());

        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            if (StrUtil.isBlank(customPrefix)) {
                return trimmed;
            }
            try {
                URI parsed = URI.create(trimmed);
                String pathPart = StrUtil.blankToDefault(parsed.getRawPath(), "");
                String queryPart = StrUtil.isNotBlank(parsed.getRawQuery()) ? "?" + parsed.getRawQuery() : "";
                return customPrefix + (pathPart.startsWith("/") ? pathPart : "/" + pathPart) + queryPart;
            } catch (IllegalArgumentException ex) {
                return trimmed;
            }
        }

        String prefix = StrUtil.isNotBlank(customPrefix) ? customPrefix : endpointOrigin;
        String relative = trimmed.startsWith("/") ? trimmed : "/" + trimmed;
        return prefix + relative;
    }

    /**
     * 解析可选自定义请求头 JSON 对象，并过滤不允许覆盖的协议头。
     *
     * @param rawJson 自定义请求头 JSON 字符串
     * @return 安全可用的请求头键值映射
     */
    private static Map<String, String> parseCustomHeaders(String rawJson) {
        if (StrUtil.isBlank(rawJson)) {
            return Map.of();
        }
        Map<String, String> headers = new LinkedHashMap<>();
        try {
            JsonNode root = JSON_MAPPER.readTree(rawJson.trim());
            if (root == null || !root.isObject()) {
                return Map.of();
            }
            for (Map.Entry<String, JsonNode> entry : root.properties()) {
                String name = StrUtil.trim(entry.getKey());
                JsonNode valNode = entry.getValue();
                if (StrUtil.isBlank(name) || valNode == null || valNode.isNull()) {
                    continue;
                }
                if (RESTRICTED_HEADERS.contains(name.toLowerCase())) {
                    continue;
                }
                String value = valNode.isString() ? valNode.asString() : valNode.toString();
                if (StrUtil.isNotBlank(value)) {
                    headers.put(name, value.trim());
                }
            }
        } catch (RuntimeException ex) {
            log.warn("解析自定义图床请求头失败，已忽略：{}", ex.getMessage());
            return Map.of();
        }
        return headers;
    }

    /**
     * 提取 URI 的根源地址（{@code scheme://host[:port]}）。
     *
     * @param uri 目标 URI
     * @return 根源地址字符串
     */
    private static String extractOrigin(URI uri) {
        StringBuilder sb = new StringBuilder();
        sb.append(uri.getScheme()).append("://").append(uri.getHost());
        if (uri.getPort() != -1) {
            sb.append(":").append(uri.getPort());
        }
        return sb.toString();
    }

    /**
     * 构造符合 RFC 7578 标准的 {@code multipart/form-data} 请求体。
     *
     * @param boundary  分隔边界字符串
     * @param fieldName 表单文件字段名（默认 {@code file}）
     * @param fileName  上传文件名（已按时间戳重命名）
     * @param mimeType  文件 MIME 类型
     * @param content   文件二进制字节数组
     * @return 完整请求体字节数组
     */
    private byte[] buildMultipartBody(
            String boundary,
            String fieldName,
            String fileName,
            String mimeType,
            byte[] content
    ) {
        String safeField = fieldName.replace("\"", "").replace("\r", "").replace("\n", "");
        String safeFileName = fileName.replace("\"", "").replace("\r", "").replace("\n", "");
        String safeMime = mimeType.replace("\r", "").replace("\n", "");
        String header = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + safeField + "\"; filename=\"" + safeFileName + "\"\r\n"
                + "Content-Type: " + safeMime + "\r\n\r\n";
        String footer = "\r\n--" + boundary + "--\r\n";

        ByteArrayOutputStream out = new ByteArrayOutputStream(header.length() + content.length + footer.length());
        try {
            out.write(header.getBytes(StandardCharsets.UTF_8));
            out.write(content);
            out.write(footer.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new IllegalStateException("构建 multipart 请求体失败", ex);
        }
        return out.toByteArray();
    }

    /**
     * 从相对存储路径中提取末级文件名。
     *
     * @param path 校验后的相对存储路径
     * @return 末级文件名（如 {@code 20261219191344.png}）
     */
    private static String extractFileName(String path) {
        int idx = path.lastIndexOf('/');
        return idx >= 0 ? path.substring(idx + 1) : path;
    }
}
