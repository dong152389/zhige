package com.zhige.module.doc.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.module.doc.event.BookTreeChangedEvent;
import com.zhige.module.doc.event.DocDeletedEvent;
import com.zhige.module.doc.event.DocPublishedEvent;
import com.zhige.module.doc.vo.PublicDocTreeNodeVO;
import com.zhige.module.doc.vo.TocItemVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReaderCacheService {

    static final String TREE_KEY_PREFIX = "reader:tree:";
    static final String DOC_KEY_PREFIX = "reader:doc:";
    static final Duration CACHE_TTL = Duration.ofMinutes(5);

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<List<PublicDocTreeNodeVO>> TREE_TYPE = new TypeReference<>() {};

    private final StringRedisTemplate redisTemplate;

    public record CachedDocContent(String content, List<TocItemVO> toc) {
        public CachedDocContent {
            content = content == null ? "" : content;
            toc = toc == null ? List.of() : toc;
        }
    }

    public List<PublicDocTreeNodeVO> getOrLoadTree(Long bookId, Supplier<List<PublicDocTreeNodeVO>> loader) {
        if (bookId == null) {
            return loader.get();
        }
        String key = treeKey(bookId);
        try {
            String cached = redisTemplate.opsForValue().get(key);
            if (StrUtil.isNotEmpty(cached)) {
                return JSON_MAPPER.readValue(cached, TREE_TYPE);
            }
        } catch (Exception ex) {
            log.warn("Failed to read reader tree cache for book {}: {}", bookId, ex.getMessage());
        }

        List<PublicDocTreeNodeVO> loaded = loader.get();
        List<PublicDocTreeNodeVO> safeLoaded = loaded == null ? List.of() : loaded;
        try {
            redisTemplate.opsForValue().set(key, JSON_MAPPER.writeValueAsString(safeLoaded), CACHE_TTL);
        } catch (Exception ex) {
            log.warn("Failed to write reader tree cache for book {}: {}", bookId, ex.getMessage());
        }
        return safeLoaded;
    }

    public CachedDocContent getOrLoadDocContent(Long docId, Supplier<CachedDocContent> loader) {
        if (docId == null) {
            return loader.get();
        }
        String key = docKey(docId);
        try {
            String cached = redisTemplate.opsForValue().get(key);
            if (StrUtil.isNotEmpty(cached)) {
                return JSON_MAPPER.readValue(cached, CachedDocContent.class);
            }
        } catch (Exception ex) {
            log.warn("Failed to read reader doc cache for doc {}: {}", docId, ex.getMessage());
        }

        CachedDocContent loaded = loader.get();
        CachedDocContent safeLoaded = loaded == null ? new CachedDocContent("", List.of()) : loaded;
        try {
            redisTemplate.opsForValue().set(key, JSON_MAPPER.writeValueAsString(safeLoaded), CACHE_TTL);
        } catch (Exception ex) {
            log.warn("Failed to write reader doc cache for doc {}: {}", docId, ex.getMessage());
        }
        return safeLoaded;
    }

    public void evictTree(Long bookId) {
        if (bookId == null) {
            return;
        }
        safeDelete(treeKey(bookId));
    }

    public void evictDoc(Long docId) {
        if (docId == null) {
            return;
        }
        safeDelete(docKey(docId));
    }

    @EventListener
    public void onDocPublished(DocPublishedEvent event) {
        if (event == null) {
            return;
        }
        evictTree(event.bookId());
        evictDoc(event.docId());
    }

    @EventListener
    public void onDocDeleted(DocDeletedEvent event) {
        if (event == null) {
            return;
        }
        evictTree(event.bookId());
        evictDoc(event.docId());
    }

    @EventListener
    public void onBookTreeChanged(BookTreeChangedEvent event) {
        if (event == null) {
            return;
        }
        evictTree(event.bookId());
    }

    private void safeDelete(String key) {
        try {
            redisTemplate.delete(key);
        } catch (Exception ex) {
            log.warn("Failed to evict reader cache key {}: {}", key, ex.getMessage());
        }
    }

    static String treeKey(Long bookId) {
        return TREE_KEY_PREFIX + bookId;
    }

    static String docKey(Long docId) {
        return DOC_KEY_PREFIX + docId;
    }
}
