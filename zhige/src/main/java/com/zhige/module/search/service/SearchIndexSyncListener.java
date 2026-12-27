package com.zhige.module.search.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.event.NoteDeletedEvent;
import com.zhige.module.doc.event.NotePublishedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.service.NoteReaderService;
import com.zhige.module.search.model.SearchDocIndex;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 检索索引同步事件监听器，在文档发布或删除事务提交后更新搜索引擎索引。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SearchIndexSyncListener {

    private final SearchService searchService;
    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;

    /**
     * 监听文档发布事件，将可索引的已发布文档写入索引；若节点已下线或缺失正文则移除索引。
     *
     * @param event 文档发布领域事件
     */
    @EventListener
    public void onNotePublished(NotePublishedEvent event) {
        if (event == null || event.docId() == null) {
            return;
        }
        try {
            DocNode node = docNodeMapper.selectById(event.docId());
            if (!isIndexableNode(node)) {
                searchService.deleteDoc(event.docId());
                return;
            }
            DocContent content = docContentMapper.selectById(node.getId());
            if (content == null) {
                searchService.deleteDoc(event.docId());
                return;
            }
            searchService.upsertDoc(buildIndexDoc(node, content));
        } catch (Exception ex) {
            log.warn("同步已发布文档 {} 到检索索引失败：{}", event.docId(), ex.getMessage());
        }
    }

    /**
     * 监听文档删除事件，从检索索引中移除对应文档记录。
     *
     * @param event 文档删除领域事件
     */
    @EventListener
    public void onNoteDeleted(NoteDeletedEvent event) {
        if (event == null || event.docId() == null) {
            return;
        }
        try {
            searchService.deleteDoc(event.docId());
        } catch (Exception ex) {
            log.warn("从检索索引删除文档 {} 失败：{}", event.docId(), ex.getMessage());
        }
    }

    /**
     * 判断节点是否满足建立检索索引的条件（未删除、文档类型且已发布）。
     *
     * @param node 目录节点实体
     * @return 若可建立索引则返回 {@code true}
     */
    private boolean isIndexableNode(DocNode node) {
        return node != null
                && Long.valueOf(0L).equals(node.getDeletedTs())
                && DocConstants.NODE_TYPE_DOC.equals(node.getNodeType())
                && Boolean.TRUE.equals(node.getIsPublished());
    }

    /**
     * 将文档节点与已发布正文组装为搜索引擎索引模型。
     *
     * @param node    文档节点元数据
     * @param content 文档正文实体
     * @return 检索索引文档对象
     */
    private SearchDocIndex buildIndexDoc(DocNode node, DocContent content) {
        LocalDateTime updatedAt = node.getLastPublishedAt() != null ? node.getLastPublishedAt() : node.getUpdatedAt();
        long updatedAtTs = updatedAt == null
                ? System.currentTimeMillis()
                : updatedAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

        return SearchDocIndex.builder()
                .docId(String.valueOf(node.getId()))
                .docSlug(StrUtil.nullToEmpty(node.getSlug()))
                .title(StrUtil.nullToEmpty(node.getTitle()))
                .plainText(MarkdownPlainTextExtractor.toPlainText(content.getPublishedContent()))
                .visibility(NoteReaderService.effectiveVisibility(node))
                .isPublished(true)
                .updatedAtTs(updatedAtTs)
                .build();
    }
}
