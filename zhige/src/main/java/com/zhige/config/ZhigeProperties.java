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
    private Storage storage = new Storage();
    private Search search = new Search();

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
     * 文件存储策略及本地/S3 兼容存储配置。
     */
    @Data
    public static class Storage {
        private String provider = "local";
        private String publicBaseUrl = "/uploads";
        private Local local = new Local();
        private S3 s3 = new S3();

        /**
         * 本地文件系统存储配置。
         */
        @Data
        public static class Local {
            private String rootDir = "./uploads";
        }

        /**
         * S3 兼容对象存储（如 Silo、MinIO、OSS）连接配置。
         */
        @Data
        public static class S3 {
            private String endpoint = "";
            private String region = "us-east-1";
            private String bucket = "zhige";
            private String accessKey = "";
            private String secretKey = "";
            private boolean pathStyleAccess = false;
        }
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
}
