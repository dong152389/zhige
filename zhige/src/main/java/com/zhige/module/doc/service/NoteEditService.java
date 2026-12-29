package com.zhige.module.doc.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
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

/**
 * 文档编辑与发布服务，负责草稿读写、发布事务、TOC 与摘要提取、历史版本快照管理及裁剪。
 */
@Service
@RequiredArgsConstructor
public class NoteEditService {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final DocVersionMapper docVersionMapper;
    private final AfterCommitExecutor afterCommitExecutor;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 获取指定活跃文档的编辑草稿详情；若正文记录尚不存在则自动初始化。
     *
     * @param docId 文档节点 ID
     * @return 文档草稿视图对象
     * @throws BizException 当文档不存在、已删除或节点类型不是 DOC 时抛出
     */
    public NoteDraftVO getDraft(Long docId) {
        DocNode node = requireActiveDoc(docId);
        DocContent content = getOrCreateContent(node);
        return NoteDraftVO.of(node, content);
    }

    /**
     * 保存文档草稿内容及可选元数据（标题、可见性、分类、标签）。
     * 若可见性发生变化，或已发布文档的分类/标签发生变化，将在事务提交后触发缓存与索引刷新事件。
     *
     * @param docId   文档节点 ID
     * @param request 草稿保存请求参数
     * @return 更新后的文档草稿视图对象
     * @throws BizException 当文档不可编辑或参数校验失败时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public NoteDraftVO saveDraft(Long docId, SaveDraftRequest request) {
        DocNode node = requireActiveDoc(docId);
        DocContent content = getOrCreateContent(node);

        String draftContent = request.getContent() == null ? "" : request.getContent();

        String newTitle = null;
        if (StrUtil.isNotBlank(request.getTitle())) {
            String trimmedTitle = request.getTitle().trim();
            if (trimmedTitle.length() > 128) {
                throw new BizException(ErrorCodeConstants.DOC_TITLE_TOO_LONG);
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

    /**
     * 放弃当前文档所有未发布的草稿修改，将草稿正文与标题还原为当前线上已发布版本，并清除未发布改动标记。
     * 若标题被还原，将在事务提交后触发目录树与文档缓存刷新事件。
     *
     * @param docId 文档节点 ID
     * @return 还原后的文档草稿视图对象
     * @throws BizException 当文档不存在、非 DOC 节点或尚未发布过任何版本时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public NoteDraftVO discardDraft(Long docId) {
        DocNode node = requireActiveDoc(docId);
        if (!Boolean.TRUE.equals(node.getIsPublished())) {
            throw new BizException(ErrorCodeConstants.DOC_NOT_PUBLISHED);
        }

        DocContent content = getOrCreateContent(node);
        String publishedContent = StrUtil.nullToEmpty(content.getPublishedContent());

        docContentMapper.update(null, new LambdaUpdateWrapper<DocContent>()
                .eq(DocContent::getDocId, docId)
                .set(DocContent::getDraftContent, publishedContent));
        content.setDraftContent(publishedContent);

        // 若未发布草稿修改过标题，尝试从最新发布快照恢复线上标题
        String restoredTitle = null;
        DocVersion latestVersion = docVersionMapper.selectOne(new LambdaQueryWrapperX<DocVersion>()
                .select(DocVersion::getId, DocVersion::getVersionNo, DocVersion::getTitle)
                .eq(DocVersion::getDocId, docId)
                .orderByDesc(DocVersion::getVersionNo)
                .last("LIMIT 1"));
        if (latestVersion != null && StrUtil.isNotBlank(latestVersion.getTitle())) {
            String snapshotTitle = latestVersion.getTitle().trim();
            if (!snapshotTitle.equals(node.getTitle())) {
                restoredTitle = snapshotTitle;
            }
        }

        LambdaUpdateWrapper<DocNode> nodeUpdate = new LambdaUpdateWrapper<DocNode>()
                .eq(DocNode::getId, docId)
                .set(DocNode::getHasUnpublishedChanges, false);
        if (restoredTitle != null) {
            nodeUpdate.set(DocNode::getTitle, restoredTitle);
            node.setTitle(restoredTitle);
        }
        docNodeMapper.update(null, nodeUpdate);
        node.setHasUnpublishedChanges(false);

        if (restoredTitle != null) {
            afterCommitExecutor.execute(() -> {
                eventPublisher.publishEvent(new TreeChangedEvent());
                eventPublisher.publishEvent(new NotePublishedEvent(docId));
            });
        }

        return NoteDraftVO.of(node, content);
    }

    /**
     * 将当前草稿正式发布，提取大纲（TOC）、字数与摘要，生成不可变版本快照并裁剪超出上限的历史版本。
     * 缓存失效与检索索引更新严格通过 {@link AfterCommitExecutor} 在事务提交后触发。
     *
     * @param userId  执行发布操作的用户 ID
     * @param docId   文档节点 ID
     * @param request 发布参数（备注、可见性、分类、标签，可为 {@code null}）
     * @return 发布结果视图对象
     * @throws BizException 当文档不可编辑或参数校验失败时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public NotePublishVO publish(Long userId, Long docId, PublishDocRequest request) {
        DocNode node = requireActiveDoc(docId);
        DocContent content = getOrCreateContent(node);

        String changeLog = request == null ? "" : StrUtil.trimToEmpty(request.getChangeLog());
        if (changeLog.length() > 256) {
            throw new BizException(ErrorCodeConstants.DOC_CHANGE_LOG_TOO_LONG);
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

    /**
     * 查询指定文档的历史版本摘要列表，按版本号倒序返回，最多保留 {@link DocConstants#MAX_VERSION_COUNT} 版。
     *
     * @param docId 文档节点 ID
     * @return 历史版本摘要列表；无快照时返回空列表
     * @throws BizException 当文档不存在、已删除或节点类型不是 DOC 时抛出
     */
    public List<DocVersionSummaryVO> listVersions(Long docId) {
        requireActiveDoc(docId);
        List<DocVersion> versions = docVersionMapper.selectList(new LambdaQueryWrapperX<DocVersion>()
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

    /**
     * 获取指定文档某个历史版本的完整快照详情。
     *
     * @param docId     文档节点 ID
     * @param versionId 历史版本主键 ID
     * @return 历史版本详情视图对象
     * @throws BizException 当文档或指定历史版本不存在时抛出
     */
    public DocVersionDetailVO getVersionDetail(Long docId, Long versionId) {
        requireActiveDoc(docId);
        DocVersion version = requireDocVersion(docId, versionId);
        return DocVersionDetailVO.fromEntity(version);
    }

    /**
     * 将指定历史版本的正文内容恢复到当前草稿，并标记存在未发布改动。
     *
     * @param docId     文档节点 ID
     * @param versionId 待恢复的历史版本主键 ID
     * @return 恢复后的文档草稿视图对象
     * @throws BizException 当文档或指定历史版本不存在时抛出
     */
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

    /**
     * 裁剪超出 {@link DocConstants#MAX_VERSION_COUNT} 上限的较旧历史版本记录。
     *
     * @param docId 文档节点 ID
     */
    private void trimExcessVersions(Long docId) {
        List<DocVersion> versions = docVersionMapper.selectList(new LambdaQueryWrapperX<DocVersion>()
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
            docVersionMapper.delete(new LambdaQueryWrapperX<DocVersion>()
                    .eq(DocVersion::getDocId, docId)
                    .in(DocVersion::getId, excessIds));
        }
    }

    /**
     * 校验并返回处于未删除状态的 DOC 类型节点。
     *
     * @param docId 文档节点 ID
     * @return 有效的文档节点实体
     * @throws BizException 当 ID 为空、节点不存在/已删除或节点类型不是 DOC 时抛出
     */
    private DocNode requireActiveDoc(Long docId) {
        if (docId == null) {
            throw new BizException(ErrorCodeConstants.DOC_NOT_FOUND);
        }
        DocNode node = docNodeMapper.selectById(docId);
        if (node == null || !Long.valueOf(0L).equals(node.getDeletedTs())) {
            throw new BizException(ErrorCodeConstants.DOC_NOT_FOUND);
        }
        if (!DocConstants.NODE_TYPE_DOC.equals(node.getNodeType())) {
            throw new BizException(ErrorCodeConstants.DOC_EDIT_ONLY_DOC_NODE);
        }
        return node;
    }

    /**
     * 校验并返回归属于指定文档的历史版本记录。
     *
     * @param docId     文档节点 ID
     * @param versionId 历史版本主键 ID
     * @return 匹配的历史版本实体
     * @throws BizException 当版本 ID 为空或对应记录不存在时抛出
     */
    private DocVersion requireDocVersion(Long docId, Long versionId) {
        if (versionId == null) {
            throw new BizException(ErrorCodeConstants.DOC_VERSION_NOT_FOUND);
        }
        DocVersion version = docVersionMapper.selectOne(new LambdaQueryWrapperX<DocVersion>()
                .eq(DocVersion::getId, versionId)
                .eq(DocVersion::getDocId, docId)
                .last("LIMIT 1"));
        if (version == null) {
            throw new BizException(ErrorCodeConstants.DOC_VERSION_NOT_FOUND);
        }
        return version;
    }

    /**
     * 获取文档正文记录；若不存在则自动插入一条空草稿记录。
     *
     * @param node 文档节点实体
     * @return 文档正文实体
     */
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
