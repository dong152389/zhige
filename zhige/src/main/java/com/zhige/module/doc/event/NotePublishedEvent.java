package com.zhige.module.doc.event;

/**
 * 文档发布或元数据变更事件，用于在事务提交后触发阅读缓存失效与检索索引刷新。
 *
 * @param docId 已发布或已更新元数据的文档节点 ID
 */
public record NotePublishedEvent(Long docId) {
}
