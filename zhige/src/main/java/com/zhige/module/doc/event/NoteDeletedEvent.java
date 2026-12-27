package com.zhige.module.doc.event;

/**
 * 文档删除事件，用于在事务提交后触发阅读缓存清理与检索索引移除。
 *
 * @param docId 被删除的文档节点 ID
 */
public record NoteDeletedEvent(Long docId) {
}
