package com.zhige.module.ai.service;

import com.sun.net.httpserver.HttpServer;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.ai.vo.AiModelCatalogItemVO;
import com.zhige.module.ai.vo.AiModelCatalogStatusVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * Models.dev 模型元数据库本地解析、原厂优先索引、模糊匹配与 Gzip 后台缓存单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AiModelCatalogServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    /**
     * 验证 models.dev JSON 解析支持原厂优先覆盖，以及精确/去前缀/去标签/去日期等多策略匹配。
     */
    @Test
    void parseAndLookupPrefersCanonicalProviderAndMatchesVariants() {
        ZhigeProperties props = new ZhigeProperties();
        AiModelCatalogService service = new AiModelCatalogService(props, (StringRedisTemplate) null);

        String sampleJson = """
                {
                  "thirdparty-relay": {
                    "models": {
                      "deepseek-flash": {
                        "id": "deepseek-flash",
                        "name": "Relay Flash",
                        "reasoning": false,
                        "limit": { "context": 64000, "output": 4096 }
                      }
                    }
                  },
                  "deepseek": {
                    "models": {
                      "deepseek-flash": {
                        "id": "deepseek-flash",
                        "name": "DeepSeek V4.1 Flash",
                        "canonical_model_id": "deepseek/deepseek-v4.1-flash-1214",
                        "reasoning": true,
                        "tool_call": true,
                        "limit": { "context": 1048576, "output": 393216 }
                      }
                    }
                  },
                  "alibaba": {
                    "models": {
                      "qwen3.5-flash": {
                        "id": "qwen3.5-flash",
                        "name": "Qwen3.5 Flash",
                        "reasoning": true,
                        "limit": { "context": 1000000, "output": 65536 }
                      }
                    }
                  }
                }
                """;

        AiModelCatalogService.CatalogSnapshot snap = service.parseRawCatalogJson(sampleJson, LocalDateTime.now());
        service.installSnapshotForTest(snap);

        // 原厂 deepseek 覆盖第三方 thirdparty-relay
        Optional<AiModelCatalogItemVO> deepseek = service.lookup("deepseek-flash", "custom");
        assertThat(deepseek).isPresent();
        assertThat(deepseek.get().getProvider()).isEqualTo("deepseek");
        assertThat(deepseek.get().getContextWindow()).isEqualTo(1048576);
        assertThat(deepseek.get().getMaxTokens()).isEqualTo(393216);
        assertThat(deepseek.get().getSupportsReasoning()).isTrue();

        // 带组织前缀、tag 与日期后缀均能智能命中
        assertThat(service.lookup("Qwen/qwen3.5-flash:latest", "qwen"))
                .isPresent()
                .get()
                .extracting(AiModelCatalogItemVO::getContextWindow, AiModelCatalogItemVO::getMaxTokens)
                .containsExactly(1000000, 65536);

        assertThat(service.lookup("qwen3.5-flash-20260223", "custom"))
                .isPresent()
                .get()
                .extracting(AiModelCatalogItemVO::getId)
                .isEqualTo("qwen3.5-flash");

        // 批量查询仅返回命中条目
        Map<String, AiModelCatalogItemVO> batch = service.batchLookup(
                List.of("deepseek-flash", "unknown-private-model-xyz"), "custom");
        assertThat(batch).containsOnlyKeys("deepseek-flash");
    }

    /**
     * 验证后台异步同步支持 Gzip 解压、写入 Redis 缓存并在新服务实例启动时毫秒级恢复。
     */
    @Test
    void asyncSyncDecodesGzipAndRestoresFromRedis() throws Exception {
        String rawJson = """
                {
                  "openai": {
                    "models": {
                      "gpt-4o-mini": {
                        "id": "gpt-4o-mini",
                        "name": "GPT-4o mini",
                        "reasoning": false,
                        "tool_call": true,
                        "limit": { "context": 128000, "output": 16384 }
                      }
                    }
                  }
                }
                """;
        byte[] gzipped = gzip(rawJson);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api.json", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Content-Encoding", "gzip");
            exchange.sendResponseHeaders(200, gzipped.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(gzipped);
            }
        });
        server.start();
        try {
            AtomicReference<String> storedRedisJson = new AtomicReference<>();
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            doAnswer(inv -> {
                storedRedisJson.set(inv.getArgument(1));
                return null;
            }).when(valueOperations).set(eq("zhige:ai:model_catalog:v1"), any(String.class), any(Duration.class));

            ZhigeProperties props = new ZhigeProperties();
            props.getAi().getModelCatalog().setUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/api.json");
            props.getAi().getModelCatalog().setSyncOnStartup(false);

            AiModelCatalogService service = new AiModelCatalogService(props, redisTemplate);
            service.triggerAsyncSync("单元测试同步");

            // 等待异步线程完成（本地回环通常 < 100ms）
            long deadline = System.currentTimeMillis() + 5000;
            while (service.getStatus().isSyncing() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }

            AiModelCatalogStatusVO status = service.getStatus();
            assertThat(status.isReady()).isTrue();
            assertThat(status.getModelCount()).isGreaterThanOrEqualTo(1);
            assertThat(storedRedisJson.get()).isNotBlank();

            // 模拟重启后从 Redis 直接恢复缓存（无需再次请求远端）
            when(valueOperations.get("zhige:ai:model_catalog:v1")).thenReturn(storedRedisJson.get());
            AiModelCatalogService restarted = new AiModelCatalogService(props, redisTemplate);
            restarted.run(null);

            Optional<AiModelCatalogItemVO> restored = restarted.lookup("gpt-4o-mini", "openai");
            assertThat(restored).isPresent();
            assertThat(restored.get().getContextWindow()).isEqualTo(128000);
            assertThat(restored.get().getMaxTokens()).isEqualTo(16384);
        } finally {
            server.stop(0);
        }
    }

    /**
     * 验证 Spring 容器能够通过带 {@code @Autowired} 的主构造器正常实例化 {@link AiModelCatalogService}。
     */
    @Test
    void springContainerInstantiatesCatalogServiceCleanly() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(ZhigeProperties.class, ZhigeProperties::new);
            context.register(AiModelCatalogService.class);
            context.refresh();

            AiModelCatalogService bean = context.getBean(AiModelCatalogService.class);
            assertThat(bean).isNotNull();
            assertThat(bean.getStatus().isEnabled()).isTrue();
        }
    }

    /**
     * 将字符串压缩为 Gzip 字节数组。
     *
     * @param content 原始文本
     * @return Gzip 字节数组
     */
    private byte[] gzip(String content) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPOutputStream gos = new GZIPOutputStream(baos)) {
            gos.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return baos.toByteArray();
    }
}
