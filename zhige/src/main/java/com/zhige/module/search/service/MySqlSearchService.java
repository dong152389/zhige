package com.zhige.module.search.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.common.util.SqlLikeUtils;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.search.mapper.SearchMapper;
import com.zhige.module.search.model.SearchDocIndex;
import com.zhige.module.search.model.SearchDocRow;
import com.zhige.module.search.vo.SearchHitVO;
import com.zhige.module.search.vo.SearchResultVO;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 基于 MySQL 的兜底检索服务实现，当 {@code zhige.search.provider=mysql} 或未配置时默认启用。
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "zhige.search", name = "provider", havingValue = "mysql", matchIfMissing = true)
public class MySqlSearchService implements SearchService {

    private final SearchMapper searchMapper;

    /**
     * MySQL 兜底模式下无需维护外部索引，直接跳过写入。
     *
     * @param doc 文档索引模型
     */
    @Override
    public void upsertDoc(SearchDocIndex doc) {
        // MySQL 兜底模式下无需操作，查询时直接读取数据库权威表
    }

    /**
     * MySQL 兜底模式下无需维护外部索引，直接跳过删除。
     *
     * @param docId 文档节点 ID
     */
    @Override
    public void deleteDoc(Long docId) {
        // MySQL 兜底模式下无需操作
    }

    /**
     * 通过 MySQL {@code LIKE} 分页查询已发布文档并生成纯文本检索摘要。
     *
     * @param query          检索关键词
     * @param includePrivate 是否允许检索私密文档
     * @param page           页码（从 1 开始）
     * @param size           每页条数
     * @return 检索结果分页视图对象
     */
    @Override
    public SearchResultVO search(String query, boolean includePrivate, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        String trimmedQuery = StrUtil.trimToEmpty(query);
        if (trimmedQuery.isEmpty()) {
            return SearchResultVO.empty("", safePage, safeSize);
        }

        Page<SearchDocRow> resultPage = searchMapper.searchDocs(
                new Page<>(safePage, safeSize),
                SqlLikeUtils.escape(trimmedQuery),
                includePrivate
        );
        return toResultVO(trimmedQuery, safePage, safeSize, resultPage);
    }

    /**
     * 将 MySQL 分页查询结果转换为标准检索响应视图对象并提取居中纯文本摘要。
     *
     * @param query      检索关键词
     * @param page       当前页码
     * @param size       每页条数
     * @param resultPage MyBatis-Plus 分页结果对象
     * @return 检索结果分页视图对象
     */
    private SearchResultVO toResultVO(String query, int page, int size, Page<SearchDocRow> resultPage) {
        List<SearchDocRow> rows = resultPage.getRecords();
        if (CollUtil.isEmpty(rows)) {
            return SearchResultVO.builder()
                    .query(query)
                    .total(resultPage.getTotal())
                    .page(page)
                    .size(size)
                    .hits(List.of())
                    .build();
        }

        List<SearchHitVO> hits = rows.stream()
                .map(row -> {
                    String plainText = MarkdownPlainTextExtractor.toPlainText(row.getPublishedContent());
                    return SearchHitVO.builder()
                            .docId(row.getDocId() == null ? "" : String.valueOf(row.getDocId()))
                            .slug(StrUtil.nullToEmpty(row.getDocSlug()))
                            .title(StrUtil.nullToEmpty(row.getTitle()))
                            .snippet(MarkdownPlainTextExtractor.extractSnippet(plainText, query))
                            .visibility(StrUtil.blankToDefault(row.getVisibility(), DocConstants.VISIBILITY_PUBLIC))
                            .updatedAt(row.getUpdatedAt())
                            .build();
                })
                .toList();

        return SearchResultVO.builder()
                .query(query)
                .total(resultPage.getTotal())
                .page(page)
                .size(size)
                .hits(hits)
                .build();
    }
}
