package com.zhige.module.file.client.imgbed;

import com.sun.net.httpserver.HttpServer;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link CfImgBedFileClient} 自定义 Web 图床（PicGo web-uploader / CloudFlare ImgBed）单元测试。
 */
class CfImgBedFileClientTest {

    private static final byte[] VALID_PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
    };

    private HttpServer server;

    /**
     * 每次测试结束后关闭本地模拟 HTTP 服务。
     */
    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    /**
     * 验证按用户填写的完整 API 地址原样上传（保留 authCode 等查询参数）、携带自定义请求头并按 JSON 路径提取直链。
     *
     * @throws Exception 启动本地模拟服务失败时抛出
     */
    @Test
    void uploadsToExactEndpointWithCustomHeaderAndExtractsJsonPath() throws Exception {
        AtomicReference<String> capturedQuery = new AtomicReference<>();
        AtomicReference<String> capturedAuthHeader = new AtomicReference<>();
        AtomicReference<String> capturedBody = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/upload", exchange -> {
            capturedQuery.set(exchange.getRequestURI().getRawQuery());
            capturedAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] reqBytes = exchange.getRequestBody().readAllBytes();
            capturedBody.set(new String(reqBytes, StandardCharsets.ISO_8859_1));

            byte[] resp = "[{\"src\":\"/file/20261219191344.png\"}]".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();
        int port = server.getAddress().getPort();

        CfImgBedFileClientConfig config = new CfImgBedFileClientConfig();
        config.setEndpoint("http://127.0.0.1:" + port + "/upload?authCode=my-secret&uploadNameType=origin");
        config.setParamName("file");
        config.setJsonPath("0.src");
        config.setCustomHeader("{\"Authorization\":\"Bearer token-123\"}");

        CfImgBedFileClient client = new CfImgBedFileClient(30L, config);
        client.init();

        String url = client.upload(VALID_PNG, "2026/12/20261219191344.png", "image/png");

        assertThat(url).isEqualTo("http://127.0.0.1:" + port + "/file/20261219191344.png");
        assertThat(capturedQuery.get()).isEqualTo("authCode=my-secret&uploadNameType=origin");
        assertThat(capturedAuthHeader.get()).isEqualTo("Bearer token-123");
        assertThat(capturedBody.get()).contains("name=\"file\"; filename=\"20261219191344.png\"");
        assertThat(capturedBody.get()).contains("Content-Type: image/png");
        assertThat(client.getStorageType()).isEqualTo("CF_IMGBED");
        assertThat(client.getContent("2026/12/20261219191344.png")).isNull();
    }

    /**
     * 验证支持自定义 JSON 路径（如 data.url）及自定义 URL 前缀拼接。
     *
     * @throws Exception 启动本地模拟服务失败时抛出
     */
    @Test
    void supportsNestedJsonPathAndCustomUrlPrefix() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/upload", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] resp = "{\"data\":{\"url\":\"/file/20261219191344.png\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();
        int port = server.getAddress().getPort();

        CfImgBedFileClientConfig config = new CfImgBedFileClientConfig();
        config.setEndpoint("http://127.0.0.1:" + port + "/api/upload");
        config.setParamName("image");
        config.setJsonPath("data.url");
        config.setDomain("https://img.example.com/");

        CfImgBedFileClient client = new CfImgBedFileClient(31L, config);
        client.init();

        String url = client.upload(VALID_PNG, "2026/12/20261219191344.png", "image/png");
        assertThat(url).isEqualTo("https://img.example.com/file/20261219191344.png");
    }

    /**
     * 验证图床返回非 2xx 错误状态时抛出明确业务异常。
     *
     * @throws Exception 启动本地模拟服务失败时抛出
     */
    @Test
    void throwsBizExceptionOnHttpErrorStatus() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/upload", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] resp = "{\"error\":\"Unauthorized\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(401, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();
        int port = server.getAddress().getPort();

        CfImgBedFileClientConfig config = new CfImgBedFileClientConfig();
        config.setEndpoint("http://127.0.0.1:" + port + "/upload");

        CfImgBedFileClient client = new CfImgBedFileClient(32L, config);
        client.init();

        assertThatThrownBy(() -> client.upload(VALID_PNG, "2026/12/20261219191344.png", "image/png"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode().getCode())
                .isEqualTo(ErrorCodeConstants.FILE_STORAGE_IO_FAILED.getCode());
    }
}
