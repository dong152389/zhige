package com.zhige.module.doc.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.dto.PublishDocRequest;
import com.zhige.module.doc.dto.SaveDraftRequest;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.entity.DocVersion;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.doc.event.NotePublishedEvent;
import com.zhige.module.doc.event.TreeChangedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.mapper.DocVersionMapper;
import com.zhige.module.doc.vo.DocVersionDetailVO;
import com.zhige.module.doc.vo.DocVersionSummaryVO;
import com.zhige.module.doc.vo.NoteDraftVO;
import com.zhige.module.doc.vo.NotePublishVO;
import com.zhige.module.doc.vo.TocItemVO;
import com.zhige.module.search.service.MarkdownPlainTextExtractor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NoteEditService {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final DocVersionMapper docVersionMapper;
    private final AfterCommitExecutor afterCommitExecutor;
    private final ApplicationEventPublisher eventPublisher;

    public NoteDraftVO getDraft(Long docId) {
        DocNode node = requireActiveDoc(docId);
        DocContent content = getOrCreateContent(node);
        return NoteDraftVO.of(node, content);
    }

    @Transactional(rollbackFor = Exception.class)
    public NoteDraftVO saveDraft(Long docId, SaveDraftRequest request) {
        DocNode node = requireActiveDoc(docId);
        DocContent content = getOrCreateContent(node);

        String draftContent = request.getContent() == null ? "" : request.getContent();

        String newTitle = null;
        if (StrUtil.isNotBlank(request.getTitle())) {
            String trimmedTitle = request.getTitle().trim();
            if (trimmedTitle.length() > 128) {
                throw new BizException(ErrorCode.BAD_REQUEST, "文档标题不能超过 128 个字符");
            }
            newTitle = trimmedTitle;
        }

        boolean visibilityChanged = false;
        String newVisibility = null;
        if (StrUtil.isNotBlank(request.getVisibility())) {
            String currentVisibility = NoteReaderService.effectiveVisibility(node);
            newVisibility = NoteTreeService.normalizeVisibility(request.getVisibility(), currentVisibility);
            visibilityChanged = !newVisibility.equals(currentVisibility);
        }

        boolean taxonomyChanged = false;
        String newCategory = null;
        if (request.getCategory() != null) {
            String currentCategory = StrUtil.trimToEmpty(node.getCategory());
            newCategory = DocTaxonomyUtils.normalizeCategory(request.getCategory());
            if (!newCategory.equals(currentCategory)) {
                taxonomyChanged = true;
            }
        }

        String newTags = null;
        if (request.getTags() != null) {
            String currentTags = StrUtil.nullToEmpty(node.getTags());
            newTags = DocTaxonomyUtils.serializeTags(request.getTags());
            if (!newTags.equals(currentTags)) {
                taxonomyChanged = true;
            }
        }

        docContentMapper.update(null, new LambdaUpdateWrapper<DocContent>()
                .eq(DocContent::getDocId, docId)
                .set(DocContent::getDraftContent, draftContent));
        content.setDraftContent(draftContent);

        LambdaUpdateWrapper<DocNode> nodeUpdate = new LambdaUpdateWrapper<DocNode>()
                .eq(DocNode::getId, docId)
                .set(DocNode::getHasUnpublishedChanges, true);

        if (newTitle != null) {
            nodeUpdate.set(DocNode::getTitle, newTitle);
            node.setTitle(newTitle);
        }

        if (newVisibility != null && visibilityChanged) {
            nodeUpdate.set(DocNode::getVisibility, newVisibility);
            node.setVisibility(newVisibility);
        }

        if (newCategory != null) {
            nodeUpdate.set(DocNode::getCategory, newCategory);
            node.setCategory(newCategory);
        }

        if (newTags != null) {
            nodeUpdate.set(DocNode::getTags, newTags);
            node.setTags(newTags);
        }

        docNodeMapper.update(null, nodeUpdate);
        node.setHasUnpublishedChanges(true);

        boolean isPublished = Boolean.TRUE.equals(node.getIsPublished());
        if (visibilityChanged || (isPublished && taxonomyChanged)) {
            afterCommitExecutor.execute(() -> {
                eventPublisher.publishEvent(new TreeChangedEvent());
                if (isPublished) {
                    eventPublisher.publishEvent(new NotePublishedEvent(docId));
                }
            });
        }

        return NoteDraftVO.of(node, content);
    }

    @Transactional(rollbackFor = Exception.class)
    public NotePublishVO publish(Long userId, Long docId, PublishDocRequest request) {
        DocNode node = requireActiveDoc(docId);
        DocContent content = getOrCreateContent(node);

        String changeLog = request == null ? "" : StrUtil.trimToEmpty(request.getChangeLog());
        if (changeLog.length() > 256) {
            throw new BizException(ErrorCode.BAD_REQUEST, "发布备注不能超过 256 个字符");
        }

        String visibility = NoteReaderService.effectiveVisibility(node);
        if (request != null && StrUtil.isNotBlank(request.getVisibility())) {
            visibility = NoteTreeService.normalizeVisibility(request.getVisibility(), visibility);
        }

        String newCategory = null;
        if (request != null && request.getCategory() != null) {
            newCategory = DocTaxonomyUtils.normalizeCategory(request.getCategory());
        }

        String newTags = null;
        if (request != null && request.getTags() != null) {
            newTags = DocTaxonomyUtils.serializeTags(request.getTags());
        }

        String draftContent = content.getDraftContent() == null ? "" : content.getDraftContent();
        List<TocItemVO> toc = MarkdownTocExtractor.extractToc(draftContent);
        String tocJson = JSON_MAPPER.writeValueAsString(toc);
        int wordCount = MarkdownTocExtractor.countWords(draftContent);
        String excerpt = MarkdownPlainTextExtractor.extractExcerpt(
                draftContent,
                DocConstants.DEFAULT_EXCERPT_LENGTH,
                DocConstants.MAX_EXCERPT_LENGTH
        );
        LocalDateTime now = LocalDateTime.now();
        int newVersionNo = (node.getCurrentVersionNo() == null ? 0 : node.getCurrentVersionNo()) + 1;

        docContentMapper.update(null, new LambdaUpdateWrapper<DocContent>()
                .eq(DocContent::getDocId, docId)
                .set(DocContent::getPublishedContent, draftContent)
                .set(DocContent::getPublishedTocJson, tocJson));

        LambdaUpdateWrapper<DocNode> publishUpdate = new LambdaUpdateWrapper<DocNode>()
                .eq(DocNode::getId, docId)
                .set(DocNode::getVisibility, visibility)
                .set(DocNode::getCurrentVersionNo, newVersionNo)
                .set(DocNode::getIsPublished, true)
                .set(DocNode::getHasUnpublishedChanges, false)
                .set(DocNode::getWordCount, wordCount)
                .set(DocNode::getExcerpt, excerpt)
                .set(DocNode::getLastPublishedAt, now);
        if (newCategory != null) {
            publishUpdate.set(DocNode::getCategory, newCategory);
            node.setCategory(newCategory);
        }
        if (newTags != null) {
            publishUpdate.set(DocNode::getTags, newTags);
            node.setTags(newTags);
        }
        docNodeMapper.update(null, publishUpdate);

        DocVersion snapshot = DocVersion.builder()
                .docId(docId)
                .versionNo(newVersionNo)
                .title(node.getTitle())
                .content(draftContent)
                .changeLog(changeLog)
                .creatorId(userId)
                .build();
        docVersionMapper.insert(snapshot);

        trimExcessVersions(docId);

        afterCommitExecutor.execute(() -> {
            eventPublisher.publishEvent(new NotePublishedEvent(docId));
            eventPublisher.publishEvent(new TreeChangedEvent());
        });

        return NotePublishVO.builder()
                .id(String.valueOf(docId))
                .slug(node.getSlug())
                .versionNo(newVersionNo)
                .wordCount(wordCount)
                .excerpt(excerpt)
                .lastPublishedAt(now)
                .publishedToc(toc)
                .build();
    }

    public List<DocVersionSummaryVO> listVersions(Long docId) {
        requireActiveDoc(docId);
        List<DocVersion> versions = docVersionMapper.selectList(new LambdaQueryWrapper<DocVersion>()
                .select(
                        DocVersion::getId,
                        DocVersion::getDocId,
                        DocVersion::getVersionNo,
                        DocVersion::getTitle,
                        DocVersion::getChangeLog,
                        DocVersion::getCreatorId,
                        DocVersion::getCreatedAt
                )
                .eq(DocVersion::getDocId, docId)
                .orderByDesc(DocVersion::getVersionNo)
                .last("LIMIT " + DocConstants.MAX_VERSION_COUNT));
        if (CollUtil.isEmpty(versions)) {
            return List.of();
        }
        return versions.stream().map(DocVersionSummaryVO::fromEntity).toList();
    }

    public DocVersionDetailVO getVersionDetail(Long docId, Long versionId) {
        requireActiveDoc(docId);
        DocVersion version = requireDocVersion(docId, versionId);
        return DocVersionDetailVO.fromEntity(version);
    }

    @Transactional(rollbackFor = Exception.class)
    public NoteDraftVO restoreVersion(Long docId, Long versionId) {
        DocNode node = requireActiveDoc(docId);
        DocVersion version = requireDocVersion(docId, versionId);
        DocContent content = getOrCreateContent(node);

        String restoredContent = version.getContent() == null ? "" : version.getContent();
        docContentMapper.update(null, new LambdaUpdateWrapper<DocContent>()
                .eq(DocContent::getDocId, docId)
                .set(DocContent::getDraftContent, restoredContent));
        content.setDraftContent(restoredContent);

        docNodeMapper.update(null, new LambdaUpdateWrapper<DocNode>()
                .eq(DocNode::getId, docId)
                .set(DocNode::getHasUnpublishedChanges, true));
        node.setHasUnpublishedChanges(true);

        return NoteDraftVO.of(node, content);
    }

    private void trimExcessVersions(Long docId) {
        List<DocVersion> versions = docVersionMapper.selectList(new LambdaQueryWrapper<DocVersion>()
                .select(DocVersion::getId, DocVersion::getVersionNo)
                .eq(DocVersion::getDocId, docId)
                .orderByDesc(DocVersion::getVersionNo));
        if (versions == null || versions.size() <= DocConstants.MAX_VERSION_COUNT) {
            return;
        }
        List<Long> excessIds = new ArrayList<>();
        for (int i = DocConstants.MAX_VERSION_COUNT; i < versions.size(); i++) {
            Long id = versions.get(i).getId();
            if (id != null) {
                excessIds.add(id);
            }
        }
        if (!excessIds.isEmpty()) {
            docVersionMapper.delete(new LambdaQueryWrapper<DocVersion>()
                    .eq(DocVersion::getDocId, docId)
                    .in(DocVersion::getId, excessIds));
        }
    }

    private DocNode requireActiveDoc(Long docId) {
        if (docId == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }
        DocNode node = docNodeMapper.selectById(docId);
        if (node == null || !Long.valueOf(0L).equals(node.getDeletedTs())) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }
        if (!DocConstants.NODE_TYPE_DOC.equals(node.getNodeType())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "仅文档节点支持编辑");
        }
        return node;
    }

    private DocVersion requireDocVersion(Long docId, Long versionId) {
        if (versionId == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "历史版本不存在");
        }
        DocVersion version = docVersionMapper.selectOne(new LambdaQueryWrapper<DocVersion>()
                .eq(DocVersion::getId, versionId)
                .eq(DocVersion::getDocId, docId)
                .last("LIMIT 1"));
        if (version == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "历史版本不存在");
        }
        return version;
    }

    private DocContent getOrCreateContent(DocNode node) {
        DocContent content = docContentMapper.selectById(node.getId());
        if (content != null) {
            return content;
        }
        DocContent created = DocContent.builder()
                .docId(node.getId())
                .draftContent("")
                .publishedContent(null)
                .publishedTocJson(null)
                .build();
        docContentMapper.insert(created);
        return created;
    }
}
