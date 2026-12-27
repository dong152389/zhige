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
import com.zhige.module.doc.event.DocPublishedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.mapper.DocVersionMapper;
import com.zhige.module.doc.vo.DocDraftVO;
import com.zhige.module.doc.vo.DocPublishVO;
import com.zhige.module.doc.vo.DocVersionDetailVO;
import com.zhige.module.doc.vo.DocVersionSummaryVO;
import com.zhige.module.doc.vo.TocItemVO;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.service.KbAccessService;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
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
public class DocEditService {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final DocVersionMapper docVersionMapper;
    private final SysUserMapper sysUserMapper;
    private final KbAccessService kbAccessService;
    private final AfterCommitExecutor afterCommitExecutor;
    private final ApplicationEventPublisher eventPublisher;

    public DocDraftVO getDraft(Long userId, Long docId) {
        DocAccess access = requireWritableDoc(userId, docId);
        DocContent content = getOrCreateContent(access.node());
        return DocDraftVO.of(access.node(), content, access.book(), resolveOwnerUsername(access.book()));
    }

    @Transactional(rollbackFor = Exception.class)
    public DocDraftVO saveDraft(Long userId, Long docId, SaveDraftRequest request) {
        DocAccess access = requireWritableDoc(userId, docId);
        DocNode node = access.node();
        DocContent content = getOrCreateContent(node);

        String draftContent = request.getContent() == null ? "" : request.getContent();
        docContentMapper.update(null, new LambdaUpdateWrapper<DocContent>()
                .eq(DocContent::getDocId, docId)
                .set(DocContent::getDraftContent, draftContent));
        content.setDraftContent(draftContent);

        LambdaUpdateWrapper<DocNode> nodeUpdate = new LambdaUpdateWrapper<DocNode>()
                .eq(DocNode::getId, docId)
                .set(DocNode::getHasUnpublishedChanges, true);

        if (StrUtil.isNotBlank(request.getTitle())) {
            String trimmedTitle = request.getTitle().trim();
            if (trimmedTitle.length() > 128) {
                throw new BizException(ErrorCode.BAD_REQUEST, "文档标题不能超过 128 个字符");
            }
            nodeUpdate.set(DocNode::getTitle, trimmedTitle);
            node.setTitle(trimmedTitle);
        }

        docNodeMapper.update(null, nodeUpdate);
        node.setHasUnpublishedChanges(true);

        return DocDraftVO.of(node, content, access.book(), resolveOwnerUsername(access.book()));
    }

    @Transactional(rollbackFor = Exception.class)
    public DocPublishVO publish(Long userId, Long docId, PublishDocRequest request) {
        DocAccess access = requireWritableDoc(userId, docId);
        DocNode node = access.node();
        DocContent content = getOrCreateContent(node);

        String draftContent = content.getDraftContent() == null ? "" : content.getDraftContent();
        List<TocItemVO> toc = MarkdownTocExtractor.extractToc(draftContent);
        String tocJson = JSON_MAPPER.writeValueAsString(toc);
        int wordCount = MarkdownTocExtractor.countWords(draftContent);
        LocalDateTime now = LocalDateTime.now();
        int newVersionNo = (node.getCurrentVersionNo() == null ? 0 : node.getCurrentVersionNo()) + 1;

        docContentMapper.update(null, new LambdaUpdateWrapper<DocContent>()
                .eq(DocContent::getDocId, docId)
                .set(DocContent::getPublishedContent, draftContent)
                .set(DocContent::getPublishedTocJson, tocJson));

        docNodeMapper.update(null, new LambdaUpdateWrapper<DocNode>()
                .eq(DocNode::getId, docId)
                .set(DocNode::getCurrentVersionNo, newVersionNo)
                .set(DocNode::getIsPublished, true)
                .set(DocNode::getHasUnpublishedChanges, false)
                .set(DocNode::getWordCount, wordCount)
                .set(DocNode::getLastPublishedAt, now));

        String changeLog = request == null ? "" : StrUtil.trimToEmpty(request.getChangeLog());
        if (changeLog.length() > 256) {
            throw new BizException(ErrorCode.BAD_REQUEST, "发布备注不能超过 256 个字符");
        }

        DocVersion snapshot = DocVersion.builder()
                .docId(docId)
                .bookId(node.getBookId())
                .versionNo(newVersionNo)
                .title(node.getTitle())
                .content(draftContent)
                .changeLog(changeLog)
                .creatorId(userId)
                .build();
        docVersionMapper.insert(snapshot);

        trimExcessVersions(docId);

        Long bookId = node.getBookId();
        afterCommitExecutor.execute(() -> eventPublisher.publishEvent(new DocPublishedEvent(bookId, docId)));

        return DocPublishVO.builder()
                .id(String.valueOf(docId))
                .versionNo(newVersionNo)
                .wordCount(wordCount)
                .lastPublishedAt(now)
                .publishedToc(toc)
                .build();
    }

    public List<DocVersionSummaryVO> listVersions(Long userId, Long docId) {
        requireWritableDoc(userId, docId);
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

    public DocVersionDetailVO getVersionDetail(Long userId, Long docId, Long versionId) {
        requireWritableDoc(userId, docId);
        DocVersion version = requireDocVersion(docId, versionId);
        return DocVersionDetailVO.fromEntity(version);
    }

    @Transactional(rollbackFor = Exception.class)
    public DocDraftVO restoreVersion(Long userId, Long docId, Long versionId) {
        DocAccess access = requireWritableDoc(userId, docId);
        DocNode node = access.node();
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

        return DocDraftVO.of(node, content, access.book(), resolveOwnerUsername(access.book()));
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

    private DocAccess requireWritableDoc(Long userId, Long docId) {
        if (docId == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }
        DocNode node = docNodeMapper.selectById(docId);
        if (node == null || !Long.valueOf(0L).equals(node.getDeletedTs())) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }
        KbBook book = kbAccessService.requireActiveBook(node.getBookId());
        kbAccessService.assertCanWrite(userId, book);
        if (!DocConstants.NODE_TYPE_DOC.equals(node.getNodeType())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "仅文档节点支持编辑");
        }
        return new DocAccess(node, book);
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
                .bookId(node.getBookId())
                .draftContent("")
                .publishedContent(null)
                .publishedTocJson(null)
                .build();
        docContentMapper.insert(created);
        return created;
    }

    private String resolveOwnerUsername(KbBook book) {
        if (book.getOwnerId() == null) {
            return "";
        }
        SysUser owner = sysUserMapper.selectById(book.getOwnerId());
        return owner == null || owner.getUsername() == null ? "" : owner.getUsername();
    }

    private record DocAccess(DocNode node, KbBook book) {
    }
}
