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

@Slf4j
@Component
@RequiredArgsConstructor
public class SearchIndexSyncListener {

    private final SearchService searchService;
    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;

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
            log.warn("Failed to sync published note {} to search index: {}", event.docId(), ex.getMessage());
        }
    }

    @EventListener
    public void onNoteDeleted(NoteDeletedEvent event) {
        if (event == null || event.docId() == null) {
            return;
        }
        try {
            searchService.deleteDoc(event.docId());
        } catch (Exception ex) {
            log.warn("Failed to delete note {} from search index: {}", event.docId(), ex.getMessage());
        }
    }

    private boolean isIndexableNode(DocNode node) {
        return node != null
                && Long.valueOf(0L).equals(node.getDeletedTs())
                && DocConstants.NODE_TYPE_DOC.equals(node.getNodeType())
                && Boolean.TRUE.equals(node.getIsPublished());
    }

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
