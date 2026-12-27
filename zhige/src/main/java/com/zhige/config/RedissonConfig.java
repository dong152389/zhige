package com.zhige.config;

import cn.hutool.core.util.StrUtil;
import org.redisson.spring.starter.RedissonAutoConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Redisson 客户端自动配置定制类。
 * <p>
 * 解决 {@code application.yml} 中 {@code REDIS_PASSWORD} 未设置时被解析为空字符串 {@code ""}，
 * 导致 Redisson 4.9 向无密码 Redis 发送 {@code AUTH ""} 并启动失败的问题。
 */
@Configuration
public class RedissonConfig {

    /**
     * 注册 Redisson 配置定制器，将顶层 {@code Config} 中空白的用户名与密码归一化为 {@code null}。
     * <p>
     * Redisson 4.9 已废弃 {@code BaseConfig} 上的用户名与密码方法，改为统一在顶层
     * {@code Config#setPassword} / {@code Config#setUsername} 中设置连接凭据，
     * 此定制器兼容单机、哨兵及集群模式，且非空密码与用户名保持原样不变。
     *
     * @return Redisson 自动配置定制器实例
     */
    @Bean
    public RedissonAutoConfigurationCustomizer redissonCredentialsCustomizer() {
        return config -> {
            if (StrUtil.isBlank(config.getPassword())) {
                config.setPassword(null);
            }
            if (StrUtil.isBlank(config.getUsername())) {
                config.setUsername(null);
            }
        };
    }
}
