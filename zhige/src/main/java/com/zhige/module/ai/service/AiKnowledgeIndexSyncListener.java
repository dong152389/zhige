package com.zhige.module.ai.service;

import com.zhige.module.ai.event.AiEmbeddingModelReadyEvent;
import com.zhige.module.doc.event.NoteDeletedEvent;
import com.zhige.module.doc.event.NotePublishedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;

/**
 * 知识库向量索引同步领域事件监听器。
 * <p>
 * 监听文档发布与删除事件（由业务层在事务提交后发布），通过独立有界线程池异步更新或清理向量库，
 * 绝不拖慢用户发布或删除文档的主流程。
 */
@Slf4j
@Component
public class AiKnowledgeIndexSyncListener {

    private final AiKnowledgeIndexService knowledgeIndexService;
    private final Executor aiIndexExecutor;

    /**
     * 构造索引同步监听器。
     *
     * @param knowledgeIndexService 知识库索引服务
     * @param aiIndexExecutor       独立索引异步执行器
     */
    public AiKnowledgeIndexSyncListener(
            AiKnowledgeIndexService knowledgeIndexService,
            @Qualifier("aiIndexExecutor") Executor aiIndexExecutor
    ) {
        this.knowledgeIndexService = knowledgeIndexService;
        this.aiIndexExecutor = aiIndexExecutor;
    }

    /**
     * 监听文档发布事件并异步触发向量化同步。
     *
     * @param event 文档发布事件
     */
    @EventListener
    public void onNotePublished(NotePublishedEvent event) {
        if (event == null || event.docId() == null) {
            return;
        }
        Long docId = event.docId();
        try {
            aiIndexExecutor.execute(() -> {
                try {
                    knowledgeIndexService.syncDoc(docId, false);
                } catch (Exception ex) {
                    log.warn("异步同步文档 {} 向量索引失败：{}", docId, ex.getMessage());
                }
            });
        } catch (Exception ex) {
            log.warn("提交文档 {} 向量同步任务失败：{}", docId, ex.getMessage());
        }
    }

    /**
     * 监听 Embedding 向量模型新增、启用或默认切换事件，自动异步补齐尚未向量化的已发布文档。
     *
     * @param event 向量模型就绪事件
     */
    @EventListener
    public void onEmbeddingModelReady(AiEmbeddingModelReadyEvent event) {
        if (event == null) {
            return;
        }
        String reason = event.reason() == null || event.reason().isBlank()
                ? "Embedding 模型配置变更"
                : event.reason();
        knowledgeIndexService.syncUnindexedPublishedDocsAsync(reason);
    }

    /**
     * 监听文档删除事件并异步清理对应向量分块与索引状态。
     *
     * @param event 文档删除事件
     */
    @EventListener
    public void onNoteDeleted(NoteDeletedEvent event) {
        if (event == null || event.docId() == null) {
            return;
        }
        Long docId = event.docId();
        try {
            aiIndexExecutor.execute(() -> {
                try {
                    knowledgeIndexService.removeDoc(docId);
                } catch (Exception ex) {
                    log.warn("异步删除文档 {} 向量索引失败：{}", docId, ex.getMessage());
                }
            });
        } catch (Exception ex) {
            log.warn("提交文档 {} 向量清理任务失败：{}", docId, ex.getMessage());
        }
    }
}
