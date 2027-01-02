package com.zhige.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 知阁应用自定义配置属性绑定类，对应配置文件中的 {@code zhige.*} 前缀。
 */
@Data
@ConfigurationProperties(prefix = "zhige")
public class ZhigeProperties {

    private String appName = "知阁";
    private List<String> corsAllowedOrigins = new ArrayList<>(List.of("http://localhost:5173"));
    private Jwt jwt = new Jwt();
    private Admin admin = new Admin();
    private Search search = new Search();
    private AntiCrawl antiCrawl = new AntiCrawl();
    private Ai ai = new Ai();

    /**
     * JWT 签名密钥与各类令牌有效期配置。
     */
    @Data
    public static class Jwt {
        private String secret = "zhige-dev-secret-change-me-in-production-min-32-chars";
        private long accessTokenExpireMinutes = 30;
        private long refreshTokenExpireDays = 7;
        private long bookAccessTokenExpireHours = 24;
    }

    /**
     * 启动时默认管理员账号初始化配置。
     */
    @Data
    public static class Admin {
        private boolean initEnabled = false;
        private String username = "admin";
        private String email = "admin@zhige.local";
        private String password = "";
        private String nickname = "管理员";
    }

    /**
     * 全文检索策略及外部搜索引擎配置。
     */
    @Data
    public static class Search {
        private String provider = "mysql";
        private Meilisearch meilisearch = new Meilisearch();

        /**
         * Meilisearch 服务端连接与索引配置。
         */
        @Data
        public static class Meilisearch {
            private String url = "http://localhost:7700";
            private String apiKey = "";
            private String indexName = "zhige_docs";
        }
    }

    /**
     * 全站严格防爬、防重放签名、频率风控与蜜罐封禁配置。
     */
    @Data
    public static class AntiCrawl {
        /** 是否开启防爬总开关 */
        private boolean enabled = true;
        /** 是否强制校验前端动态请求签名与防重放 Nonce */
        private boolean signatureRequired = true;
        /** 请求 HMAC-SHA256 签名密钥（需与前端构建变量保持一致） */
        private String signSecret = "zhige-ac-v2-default-sign-salt-2026";
        /** 请求时间戳允许的最大时钟偏差（秒） */
        private long timestampSkewSeconds = 90L;
        /** 防重放 Nonce 在 Redis 中的保留时长（秒） */
        private long nonceTtlSeconds = 180L;
        /** 累计违规多少次后自动拉黑该 IP */
        private int strikeThreshold = 5;
        /** 违规次数统计时间窗口（秒） */
        private long strikeWindowSeconds = 600L;
        /** 达到违规阈值后的基础封禁时长（分钟，累犯指数递增至最高 24 小时） */
        private long ipBanMinutes = 60L;
        /** 命中蜜罐接口后的即刻封禁时长（小时） */
        private long honeypotBanHours = 24L;
        /** 单 IP 全局 API 每分钟最大请求数 */
        private int globalPerIpPerMinute = 90;
        /** 单 IP 全局 API 每 5 秒突发最大请求数 */
        private int globalPerIpBurst5s = 25;
        /** 单 IP 公开列表/目录树/搜索接口每分钟最大请求数 */
        private int publicListPerIpPerMinute = 30;
        /** 单 IP 文章正文读取接口每分钟最大请求数（防登录态批量拖库） */
        private int articleReadPerIpPerMinute = 20;
        /** 分页查询允许的最大页码深度 */
        private int maxPageDepth = 50;
        /** 分页查询允许的单页最大条数 */
        private int maxPageSize = 50;
        /** 是否禁止对文件代理读取接口携带第三方 Referer（图片防盗链） */
        private boolean fileHotlinkProtection = true;
        /** 豁免防爬拦截的受信 IP 白名单（如内网监控节点） */
        private List<String> whitelistedIps = new ArrayList<>();
    }

    /**
     * AI 知识库问答、独立向量库（PostgreSQL + pgvector）与 Tavily 联网搜索配置。
     */
    @Data
    public static class Ai {
        /** AI 模型 API Key AES-GCM 加密主密钥（留空时回退使用 zhige.jwt.secret 派生） */
        private String encryptSecret = "";
        /** PostgreSQL + pgvector 独立向量存储配置 */
        private PgVector pgvector = new PgVector();
        /** Tavily 联网搜索 API 配置 */
        private Tavily tavily = new Tavily();
        /** Models.dev 模型元数据库缓存与每日定时同步配置 */
        private ModelCatalog modelCatalog = new ModelCatalog();

        /**
         * PostgreSQL + pgvector 独立数据源配置（不干扰主 MySQL 数据源）。
         */
        @Data
        public static class PgVector {
            /** 是否启用 PostgreSQL pgvector 向量存储 */
            private boolean enabled = false;
            /** JDBC 连接地址 */
            private String url = "jdbc:postgresql://127.0.0.1:5432/zhige_ai";
            /** 数据库用户名 */
            private String username = "postgres";
            /** 数据库密码 */
            private String password = "";
            /** 启动连接成功后是否自动初始化扩展与向量切片表 */
            private boolean autoInitSchema = true;
            /** 应用启动完成后是否自动检查并补齐未索引的已发布文档 */
            private boolean autoSyncOnStartup = true;
            /** 独立连接池最大连接数 */
            private int maxPoolSize = 6;
        }

        /**
         * Tavily 联网搜索服务配置（用于配合知识库补充互联网最新资料）。
         */
        @Data
        public static class Tavily {
            /** 是否启用 Tavily 联网搜索（配置了有效 apiKey 后自动生效） */
            private boolean enabled = true;
            /** Tavily API Key（形如 tvly-xxxx，建议通过 application-local.yml 或环境变量注入） */
            private String apiKey = "";
            /** Tavily API 基础地址 */
            private String baseUrl = "https://api.tavily.com";
            /** 搜索深度：basic（快速，1 credit）或 advanced（深度，2 credits） */
            private String searchDepth = "basic";
            /** 默认返回的最大网页结果条数（1~10） */
            private int maxResults = 5;
            /** 单次联网请求超时时间（秒） */
            private int timeoutSeconds = 15;
            /** 是否请求 Tavily 附带简短汇总 answer 字段 */
            private boolean includeAnswer = false;
        }

        /**
         * Models.dev 模型元数据库（上下文窗口、最大输出、推理能力等）本地缓存与每日定时同步配置。
         */
        @Data
        public static class ModelCatalog {
            /** 是否启用模型元数据库同步与自动匹配 */
            private boolean enabled = true;
            /** 元数据 JSON 远端地址（支持配置国内加速代理或自建镜像） */
            private String url = "https://models.dev/api.json";
            /** 单次远端拉取超时时间（秒） */
            private int timeoutSeconds = 45;
            /** 应用启动时若缓存为空是否后台异步预热 */
            private boolean syncOnStartup = true;
            /** Redis 持久化缓存有效期（小时） */
            private int cacheTtlHours = 48;
        }
    }
}
