package com.zhige.module.search.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.event.DocDeletedEvent;
import com.zhige.module.doc.event.DocPublishedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.mapper.KbBookMapper;
import com.zhige.module.search.event.BookSearchSyncEvent;
import com.zhige.module.search.model.SearchDocIndex;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class SearchIndexSyncListener {

    private final SearchService searchService;
    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final KbBookMapper kbBookMapper;
    private final SysUserMapper sysUserMapper;

    @EventListener
    public void onDocPublished(DocPublishedEvent event) {
        if (event == null || event.docId() == null) {
            return;
        }
        try {
            DocNode node = docNodeMapper.selectById(event.docId());
            if (!isIndexableNode(node)) {
                searchService.deleteDoc(event.docId());
                return;
            }
            KbBook book = kbBookMapper.selectById(node.getBookId());
            if (book == null || !Long.valueOf(0L).equals(book.getDeletedTs())) {
                searchService.deleteDoc(event.docId());
                return;
            }
            DocContent content = docContentMapper.selectById(node.getId());
            if (content == null) {
                searchService.deleteDoc(event.docId());
                return;
            }
            SysUser owner = book.getOwnerId() == null ? null : sysUserMapper.selectById(book.getOwnerId());
            searchService.upsertDoc(buildIndexDoc(node, content, book, owner));
        } catch (Exception ex) {
            log.warn("Failed to sync published doc {} to search index: {}", event.docId(), ex.getMessage());
        }
    }

    @EventListener
    public void onDocDeleted(DocDeletedEvent event) {
        if (event == null || event.docId() == null) {
            return;
        }
        try {
            searchService.deleteDoc(event.docId());
        } catch (Exception ex) {
            log.warn("Failed to delete doc {} from search index: {}", event.docId(), ex.getMessage());
        }
    }

    @EventListener
    public void onBookSearchSync(BookSearchSyncEvent event) {
        if (event == null || event.bookId() == null) {
            return;
        }
        try {
            if (event.deleted()) {
                searchService.deleteDocsByBook(event.bookId());
                return;
            }
            KbBook book = kbBookMapper.selectById(event.bookId());
            if (book == null || !Long.valueOf(0L).equals(book.getDeletedTs())) {
                searchService.deleteDocsByBook(event.bookId());
                return;
            }

            searchService.deleteDocsByBook(event.bookId());

            List<DocNode> publishedDocs = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                    .eq(DocNode::getBookId, event.bookId())
                    .eq(DocNode::getDeletedTs, 0L)
                    .eq(DocNode::getNodeType, DocConstants.NODE_TYPE_DOC)
                    .eq(DocNode::getIsPublished, true));
            if (CollUtil.isEmpty(publishedDocs)) {
                return;
            }

            List<Long> docIds = publishedDocs.stream().map(DocNode::getId).toList();
            List<DocContent> contents = docContentMapper.selectByIds(docIds);
            Map<Long, DocContent> contentMap = CollUtil.isEmpty(contents)
                    ? Map.of()
                    : contents.stream().collect(Collectors.toMap(DocContent::getDocId, Function.identity(), (a, b) -> a));

            SysUser owner = book.getOwnerId() == null ? null : sysUserMapper.selectById(book.getOwnerId());
            for (DocNode node : publishedDocs) {
                DocContent content = contentMap.get(node.getId());
                if (content != null) {
                    searchService.upsertDoc(buildIndexDoc(node, content, book, owner));
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to sync book {} to search index: {}", event.bookId(), ex.getMessage());
        }
    }

    private boolean isIndexableNode(DocNode node) {
        return node != null
                && Long.valueOf(0L).equals(node.getDeletedTs())
                && DocConstants.NODE_TYPE_DOC.equals(node.getNodeType())
                && Boolean.TRUE.equals(node.getIsPublished());
    }

    private SearchDocIndex buildIndexDoc(DocNode node, DocContent content, KbBook book, SysUser owner) {
        boolean ownerActive = owner == null || !Integer.valueOf(0).equals(owner.getStatus());
        LocalDateTime updatedAt = node.getLastPublishedAt() != null ? node.getLastPublishedAt() : node.getUpdatedAt();
        long updatedAtTs = updatedAt == null
                ? System.currentTimeMillis()
                : updatedAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

        return SearchDocIndex.builder()
                .docId(String.valueOf(node.getId()))
                .bookId(String.valueOf(book.getId()))
                .ownerId(String.valueOf(book.getOwnerId()))
                .ownerUsername(owner == null ? "" : StrUtil.nullToEmpty(owner.getUsername()))
                .bookSlug(StrUtil.nullToEmpty(book.getSlug()))
                .bookName(StrUtil.nullToEmpty(book.getName()))
                .docSlug(StrUtil.nullToEmpty(node.getSlug()))
                .title(StrUtil.nullToEmpty(node.getTitle()))
                .plainText(MarkdownPlainTextExtractor.toPlainText(content.getPublishedContent()))
                .visibility(book.getVisibility())
                .showInPlaza(Boolean.TRUE.equals(book.getShowInPlaza()) && ownerActive)
                .auditStatus(book.getAuditStatus())
                .updatedAtTs(updatedAtTs)
                .build();
    }
}
