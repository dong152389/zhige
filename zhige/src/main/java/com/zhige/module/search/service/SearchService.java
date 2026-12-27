package com.zhige.module.search.service;

import com.zhige.module.search.model.SearchDocIndex;
import com.zhige.module.search.vo.SearchResultVO;

public interface SearchService {

    void upsertDoc(SearchDocIndex doc);

    void deleteDoc(Long docId);

    SearchResultVO search(String query, boolean includePrivate, int page, int size);
}
