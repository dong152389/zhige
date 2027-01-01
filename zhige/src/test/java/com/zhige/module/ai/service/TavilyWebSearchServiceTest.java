package com.zhige.module.ai.service;

import com.sun.net.httpserver.HttpServer;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.ai.constant.AiConstants;
import com.zhige.module.ai.tool.WebSearchAgentToolkit;
import com.zhige.module.ai.vo.AiCitationVO;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tavily 联网搜索客户端、联网工具集与混合提示词单元测试。
 */
class TavilyWebSearchServiceTest {

    /**
     * 验证未配置 Tavily API Key 时服务返回未就绪并优雅降级，不发起外部网络请求。
     */
    @Test
    void shouldReportNotReadyAndDegradeWhenApiKeyMissing() {
        ZhigeProperties props = new ZhigeProperties();
        props.getAi().getTavily().setEnabled(true);
        props.getAi().getTavily().setApiKey("");

        TavilyWebSearchService service = new TavilyWebSearchService(props);
        assertThat(service.isReady()).isFalse();

        TavilyWebSearchService.WebSearchResult result = service.search("Spring Boot 4 新特性", 5);
        assertThat(result.degraded()).isTrue();
        assertThat(result.items()).isEmpty();
    }

    /**
     * 验证 Tavily 客户端正确携带 Bearer 鉴权头、解析搜索结果、过滤不安全链接，并通过工具集收集去重网页引用。
     */
    @Test
    void shouldCallTavilySearchApiFilterUnsafeUrlsAndCollectCitations() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        AtomicReference<String> authHeader = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();

        server.createContext("/search", exchange -> {
            authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String json = """
                    {
                      "query": "Spring Boot 4",
                      "answer": "Spring Boot 4 基于 Spring Framework 7 与 Jackson 3。",
                      "results": [
                        {
                          "title": "Spring Boot 4 Release Notes",
                          "url": "https://spring.io/projects/spring-boot",
                          "content": "Spring Boot 4 introduces modular starters and Jackson 3.",
                          "score": 0.92,
                          "published_date": "2026-01-15"
                        },
                        {
                          "title": "Duplicate Link",
                          "url": "https://spring.io/projects/spring-boot",
                          "content": "Duplicate entry should be deduplicated.",
                          "score": 0.88
                        },
                        {
                          "title": "Unsafe Link",
                          "url": "javascript:alert(1)",
                          "content": "Should be filtered out",
                          "score": 0.99
                        }
                      ]
                    }
                    """;
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();

        try {
            ZhigeProperties props = new ZhigeProperties();
            ZhigeProperties.Ai.Tavily tavily = props.getAi().getTavily();
            tavily.setEnabled(true);
            tavily.setApiKey("tvly-unit-test-key");
            tavily.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
            tavily.setMaxResults(5);
            tavily.setIncludeAnswer(true);

            TavilyWebSearchService service = new TavilyWebSearchService(props);
            assertThat(service.isReady()).isTrue();

            WebSearchAgentToolkit toolkit = new WebSearchAgentToolkit(service);
            String output = toolkit.searchWeb("Spring Boot 4", 5);

            assertThat(authHeader.get()).isEqualTo("Bearer tvly-unit-test-key");
            assertThat(requestBody.get()).contains("\"query\":\"Spring Boot 4\"");
            assertThat(requestBody.get()).doesNotContain("\"api_key\"");
            assertThat(output).contains("Spring Boot 4 Release Notes");
            assertThat(output).contains("Spring Boot 4 基于 Spring Framework 7");
            assertThat(output).doesNotContain("javascript:alert(1)");

            List<AiCitationVO> citations = toolkit.getCollectedCitations();
            assertThat(citations).hasSize(1);
            assertThat(citations.getFirst().getSourceType()).isEqualTo(AiConstants.CITATION_SOURCE_WEB);
            assertThat(citations.getFirst().getUrl()).isEqualTo("https://spring.io/projects/spring-boot");
            assertThat(citations.getFirst().getDocTitle()).isEqualTo("Spring Boot 4 Release Notes");
        } finally {
            server.stop(0);
        }
    }

    /**
     * 验证自定义第三方中转 {@code base-url}（含已自带 {@code /search} 后缀与免 Key 场景）均可正常请求且不重复拼接路径。
     */
    @Test
    void shouldSupportCustomProxyBaseUrlWithExplicitSearchPathAndOptionalKey() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        AtomicReference<String> receivedPath = new AtomicReference<>();
        AtomicReference<String> authHeader = new AtomicReference<>();

        server.createContext("/proxy/tavily/search", exchange -> {
            receivedPath.set(exchange.getRequestURI().getPath());
            authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.getRequestBody().readAllBytes();
            String json = """
                    {
                      "query": "Java 25",
                      "results": [
                        {
                          "title": "JDK 25 Features",
                          "url": "https://openjdk.org/projects/jdk/25/",
                          "content": "JDK 25 LTS release notes.",
                          "score": 0.91
                        }
                      ]
                    }
                    """;
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();

        try {
            ZhigeProperties props = new ZhigeProperties();
            ZhigeProperties.Ai.Tavily tavily = props.getAi().getTavily();
            tavily.setEnabled(true);
            tavily.setApiKey("");
            tavily.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/proxy/tavily/search/");

            TavilyWebSearchService service = new TavilyWebSearchService(props);
            assertThat(service.isReady()).isTrue();

            TavilyWebSearchService.WebSearchResult result = service.search("Java 25", 3);
            assertThat(result.degraded()).isFalse();
            assertThat(receivedPath.get()).isEqualTo("/proxy/tavily/search");
            assertThat(authHeader.get()).isNull();
            assertThat(result.items()).hasSize(1);
            assertThat(result.items().getFirst().title()).isEqualTo("JDK 25 Features");
        } finally {
            server.stop(0);
        }
    }

    /**
     * 验证混合问答系统提示词已彻底移除“仅知识库拒答”规则，并在联网就绪时明确引导调用 {@code web_search}。
     */
    @Test
    void shouldBuildHybridKnowledgeAndWebPromptsWithoutStrictRefusal() {
        String allPrompt = AiPromptBuilder.buildAllKnowledgeSystemPrompt(true, null, true, null, null);
        String docPrompt = AiPromptBuilder.buildSingleDocSystemPrompt("Java 集合", "java-col", true, null, false, "正文内容");

        assertThat(allPrompt).contains("web_search");
        assertThat(allPrompt).doesNotContain("严格知识库模式");
        assertThat(docPrompt).contains("web_search");
        assertThat(docPrompt).doesNotContain("严格知识库模式");
    }
}
