package com.zhige.module.ai.service;

import com.zhige.config.ZhigeProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * AI 知识库向量索引启动自动补齐运行器。
 * <p>
 * 应用启动完成后检查配置开关、PostgreSQL pgvector 向量库与默认 Embedding 模型是否均已就绪；
 * 若开启启动自动补齐且向量库分块为空或存在未索引/待更新的存量已发布笔记，则自动通过独立异步线程池执行后台增量补齐，
 * 避免新接入向量库或重启后存量笔记始终缺失向量数据。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiKnowledgeIndexBootstrapRunner implements ApplicationRunner {

    private final AiKnowledgeIndexService knowledgeIndexService;
    private final ZhigeProperties zhigeProperties;

    /**
     * 启动完成后按配置决定是否异步触发存量未索引已发布文档的向量化补齐。
     *
     * @param args Spring Boot 应用启动参数
     */
    @Override
    public void run(ApplicationArguments args) {
        if (!isAutoSyncOnStartupEnabled()) {
            log.info("已关闭启动自动补齐 AI 知识库向量索引（zhige.ai.pgvector.auto-sync-on-startup=false）");
            return;
        }
        try {
            knowledgeIndexService.syncUnindexedPublishedDocsAsync("应用启动存量检查");
        } catch (Exception ex) {
            log.warn("启动检查 AI 知识库向量索引状态失败，已跳过自动补齐：{}", ex.getMessage());
        }
    }

    /**
     * 读取启动自动补齐开关配置（未显式配置时默认开启）。
     *
     * @return 开启启动自动补齐返回 {@code true}
     */
    private boolean isAutoSyncOnStartupEnabled() {
        if (zhigeProperties == null || zhigeProperties.getAi() == null
                || zhigeProperties.getAi().getPgvector() == null) {
            return true;
        }
        return zhigeProperties.getAi().getPgvector().isAutoSyncOnStartup();
    }
}
