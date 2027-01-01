package com.zhige.module.ai.model;

/**
 * 混合检索命中的单条文档分块记录。
 *
 * @param docId        文档节点 ID
 * @param docSlug      文档路径标识
 * @param docTitle     文档标题
 * @param visibility   文档可见性（PUBLIC / PRIVATE）
 * @param headingId    章节锚点 ID
 * @param headingPath  章节面包屑路径
 * @param chunkIndex   分块序号
 * @param content      分块文本内容
 * @param vectorScore  向量余弦相似度得分
 * @param keywordScore 关键词相似度得分
 * @param rrfScore     RRF 融合排序得分
 */
public record VectorSearchHit(
        long docId,
        String docSlug,
        String docTitle,
        String visibility,
        String headingId,
        String headingPath,
        int chunkIndex,
        String content,
        double vectorScore,
        double keywordScore,
        double rrfScore
) {
}
