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
}
