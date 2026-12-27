package com.zhige.module.doc.event;

/**
 * 目录树结构或可见性变更事件，用于在事务提交后失效公开目录树缓存。
 */
public record TreeChangedEvent() {
}
