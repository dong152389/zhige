package com.zhige.module.ai.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * AI 模块独立异步线程池配置。
 * <p>
 * 隔离知识库向量化同步任务与 SSE 流式问答调度，防止高延迟模型调用阻塞主业务线程。
 */
@Configuration
public class AiAsyncConfig {

    /**
     * 创建用于文档向量索引异步同步与全量重建的单线程有界线程池。
     * <p>
     * 强制单线程串行执行向量化任务，避免并发触发低配额 Embedding 接口的 RPM 限流（HTTP 429）。
     *
     * @return 知识库索引任务执行器
     */
    @Bean("aiIndexExecutor")
    public Executor aiIndexExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("ai-index-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(15);
        executor.initialize();
        return executor;
    }

    /**
     * 创建用于 AI 流式对话（SSE）的独立线程池。
     *
     * @return AI 对话流执行器
     */
    @Bean("aiChatExecutor")
    public Executor aiChatExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(64);
        executor.setThreadNamePrefix("ai-chat-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        executor.initialize();
        return executor;
    }
}
