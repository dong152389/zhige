package com.zhige.module.ai.model;

/**
 * Markdown 标题语义切片结果模型。
 *
 * @param chunkIndex  文档内分块序号（从 0 开始）
 * @param headingId   最近章节锚点 ID（与阅读页 TOC 对齐）
 * @param headingPath 章节面包屑路径（例如“一级标题 > 二级标题”）
 * @param content     切片正文内容
 * @param charCount   切片字符数
 */
public record AiDocChunk(
        int chunkIndex,
        String headingId,
        String headingPath,
        String content,
        int charCount
) {
}
