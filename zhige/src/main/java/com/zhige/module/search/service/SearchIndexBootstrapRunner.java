package com.zhige.module.search.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.service.NoteReaderService;
import com.zhige.module.search.model.SearchDocIndex;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Meilisearch 检索索引启动初始化运行器。
 * <p>
 * 仅在 {@code zhige.search.provider=meilisearch} 时生效：当远端索引尚未创建或文档数为 {@code 0} 时，
 * 自动将数据库中全部未删除的已发布文档分批写入 Meilisearch，避免从 MySQL 切换至 Meilisearch 后历史文章无法被检索。
 * 若索引已有文档则跳过，日常增量同步仍由 {@link SearchIndexSyncListener} 负责。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "zhige.search", name = "provider", havingValue = "meilisearch")
public class SearchIndexBootstrapRunner implements ApplicationRunner {

    /** 每批写入 Meilisearch 的文档数量上限。 */
    private static final int BATCH_SIZE = 100;

    private final MeilisearchSearchService meilisearchSearchService;
    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;

    /**
     * 应用启动完成后检查 Meilisearch 索引状态，仅在索引为空时执行存量已发布文档初始化同步。
     *
     * @param args Spring Boot 应用启动参数
     */
    @Override
    public void run(ApplicationArguments args) {
        boolean indexEmpty;
        try {
            indexEmpty = meilisearchSearchService.isIndexEmpty();
        } catch (Exception ex) {
            log.warn("检查 Meilisearch 索引状态失败，跳过启动自动同步（请检查 Meilisearch 服务地址与密钥配置）：{}", ex.getMessage());
            return;
        }

        if (!indexEmpty) {
            log.info("Meilisearch 全文检索已启用，远端索引已有数据，跳过启动全量同步");
            return;
        }

        try {
            List<DocNode> publishedNodes = loadPublishedNodes();
            if (publishedNodes.isEmpty()) {
                log.info("Meilisearch 全文检索已启用，当前数据库暂无已发布文档需要写入索引");
                return;
            }

            int totalBatches = (publishedNodes.size() + BATCH_SIZE - 1) / BATCH_SIZE;
            int submittedCount = 0;
            for (int batchIndex = 0; batchIndex < totalBatches; batchIndex++) {
                int fromIndex = batchIndex * BATCH_SIZE;
                int toIndex = Math.min(fromIndex + BATCH_SIZE, publishedNodes.size());
                List<SearchDocIndex> batchDocs = buildBatchIndexDocs(publishedNodes.subList(fromIndex, toIndex));
                if (!batchDocs.isEmpty()) {
                    meilisearchSearchService.upsertDocs(batchDocs);
                    submittedCount += batchDocs.size();
                }
            }
            log.info("Meilisearch 空索引初始化任务已提交：共 {} 篇已发布文档、{} 个批次，索引由 Meilisearch 异步构建",
                    submittedCount, totalBatches);
        } catch (Exception ex) {
            log.warn("启动自动同步存量文档到 Meilisearch 失败：{}", ex.getMessage());
        }
    }

    /**
     * 查询所有未逻辑删除且已发布的文档节点（仅查目录元数据表，不联表正文表）。
     *
     * @return 已发布文档节点列表
     */
    private List<DocNode> loadPublishedNodes() {
        return docNodeMapper.selectList(new LambdaQueryWrapperX<DocNode>()
                .eq(DocNode::getDeletedTs, 0L)
                .eq(DocNode::getNodeType, DocConstants.NODE_TYPE_DOC)
                .eq(DocNode::getIsPublished, true));
    }

    /**
     * 按批次批量读取正文表并组装搜索索引文档，跳过缺失正文记录的节点。
     *
     * @param batchNodes 当前批次的文档节点列表
     * @return 可直接写入 Meilisearch 的索引文档列表
     */
    private List<SearchDocIndex> buildBatchIndexDocs(List<DocNode> batchNodes) {
        List<Long> docIds = batchNodes.stream().map(DocNode::getId).toList();
        List<DocContent> contents = docContentMapper.selectList(new LambdaQueryWrapperX<DocContent>()
                .select(DocContent::getDocId, DocContent::getPublishedContent)
                .in(DocContent::getDocId, docIds));
        Map<Long, DocContent> contentMap = new HashMap<>();
        for (DocContent content : contents) {
            contentMap.put(content.getDocId(), content);
        }

        List<SearchDocIndex> docs = new ArrayList<>(batchNodes.size());
        for (DocNode node : batchNodes) {
            DocContent content = contentMap.get(node.getId());
            if (content == null) {
                continue;
            }
            docs.add(buildIndexDoc(node, content));
        }
        return docs;
    }

    /**
     * 将文档节点与已发布正文组装为搜索引擎索引模型。
     *
     * @param node    文档节点元数据
     * @param content 文档正文实体
     * @return 搜索引擎索引文档对象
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
