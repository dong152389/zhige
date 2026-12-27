package com.zhige.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.config.Config;
import org.redisson.spring.starter.RedissonAutoConfigurationCustomizer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link RedissonConfig} 单元测试。
 * <p>
 * 验证空白 Redis 凭据会被归一化为 {@code null}，而非空用户名与密码保持原样。
 */
class RedissonConfigTest {

    /**
     * 被测的 Redisson 自动配置定制器。
     */
    private RedissonAutoConfigurationCustomizer customizer;

    /**
     * 在每个测试执行前初始化定制器实例。
     */
    @BeforeEach
    void setUp() {
        customizer = new RedissonConfig().redissonCredentialsCustomizer();
    }

    /**
     * 验证空字符串和纯空白字符串密码与用户名会被归一化为 {@code null}。
     */
    @Test
    void normalizesBlankPasswordAndUsernameToNull() {
        Config emptyConfig = new Config();
        emptyConfig.setPassword("");
        emptyConfig.setUsername("");
        emptyConfig.useSingleServer().setAddress("redis://127.0.0.1:6379");

        customizer.customize(emptyConfig);

        assertThat(emptyConfig.getPassword()).isNull();
        assertThat(emptyConfig.getUsername()).isNull();

        Config whitespaceConfig = new Config();
        whitespaceConfig.setPassword("   ");
        whitespaceConfig.setUsername("\t ");
        whitespaceConfig.useSingleServer().setAddress("redis://127.0.0.1:6379");

        customizer.customize(whitespaceConfig);

        assertThat(whitespaceConfig.getPassword()).isNull();
        assertThat(whitespaceConfig.getUsername()).isNull();
    }

    /**
     * 验证非空密码与用户名保持原样不被覆盖。
     */
    @Test
    void preservesNonBlankPasswordAndUsername() {
        Config config = new Config();
        config.setPassword("s3cr3t-pass");
        config.setUsername("zhige-user");
        config.useSingleServer().setAddress("redis://127.0.0.1:6379");

        customizer.customize(config);

        assertThat(config.getPassword()).isEqualTo("s3cr3t-pass");
        assertThat(config.getUsername()).isEqualTo("zhige-user");
    }
}
