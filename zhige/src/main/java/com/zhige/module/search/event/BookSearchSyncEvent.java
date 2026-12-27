package com.zhige.module.search.event;

public record BookSearchSyncEvent(Long bookId, boolean deleted) {
}
