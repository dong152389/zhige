package com.zhige.module.search.service;

import com.zhige.module.search.model.SearchDocIndex;
import com.zhige.module.search.vo.SearchResultVO;

/**
 * 全文检索策略接口，支持 Meilisearch 与 MySQL 双引擎可插拔切换。
 */
public interface SearchService {

    /**
     * 新增或更新单篇文档的检索索引数据。
     *
     * @param doc 待写入的文档索引对象
     */
    void upsertDoc(SearchDocIndex doc);

    /**
     * 从检索索引中删除指定文档。
     *
     * @param docId 待删除的文档节点 ID
     */
    void deleteDoc(Long docId);

    /**
     * 执行文档关键词分页检索。
     *
     * @param query          检索关键词
     * @param includePrivate 是否允许检索私密文档
     * @param page           页码（从 1 开始）
     * @param size           每页条数
     * @return 检索结果分页视图对象
     */
    SearchResultVO search(String query, boolean includePrivate, int page, int size);
}
