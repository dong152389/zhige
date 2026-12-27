package com.zhige.module.search.service;

import com.zhige.module.search.model.SearchDocIndex;
import com.zhige.module.search.vo.SearchResultVO;

public interface SearchService {

    void upsertDoc(SearchDocIndex doc);

    void deleteDoc(Long docId);

    void deleteDocsByBook(Long bookId);

    SearchResultVO searchPlaza(String query, int page, int size);

    SearchResultVO searchBook(Long bookId, String query, int page, int size);
}
