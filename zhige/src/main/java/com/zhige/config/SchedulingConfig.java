package com.zhige.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 定时任务调度开关配置类。
 * <p>
 * 通过 {@code zhige.scheduling.enabled} 属性控制是否启用 Spring Scheduling，默认开启。
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "zhige.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
