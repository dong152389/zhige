package com.zhige.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@Data
@ConfigurationProperties(prefix = "zhige")
public class ZhigeProperties {

    private String appName = "知阁";
    private List<String> corsAllowedOrigins = new ArrayList<>(List.of("http://localhost:5173"));
    private Mail mail = new Mail();
    private Jwt jwt = new Jwt();
    private Admin admin = new Admin();
    private Storage storage = new Storage();
    private Search search = new Search();

    @Data
    public static class Mail {
        private boolean enabled = false;
        private String from = "noreply@zhige.local";
        private long codeTtlSeconds = 300;
    }

    @Data
    public static class Jwt {
        private String secret = "zhige-dev-secret-change-me-in-production-min-32-chars";
        private long accessTokenExpireMinutes = 30;
        private long refreshTokenExpireDays = 7;
        private long bookAccessTokenExpireHours = 24;
    }

    @Data
    public static class Admin {
        private boolean initEnabled = false;
        private String username = "admin";
        private String email = "admin@zhige.local";
        private String password = "";
        private String nickname = "管理员";
    }

    @Data
    public static class Storage {
        private String provider = "local";
        private String publicBaseUrl = "/uploads";
        private Local local = new Local();
        private S3 s3 = new S3();

        @Data
        public static class Local {
            private String rootDir = "./uploads";
        }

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

    @Data
    public static class Search {
        private String provider = "mysql";
        private Meilisearch meilisearch = new Meilisearch();

        @Data
        public static class Meilisearch {
            private String url = "http://localhost:7700";
            private String apiKey = "";
            private String indexName = "zhige_docs";
        }
    }
}
