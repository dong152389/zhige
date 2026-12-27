package com.zhige.module.doc.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.module.doc.event.NoteDeletedEvent;
import com.zhige.module.doc.event.NotePublishedEvent;
import com.zhige.module.doc.event.TreeChangedEvent;
import com.zhige.module.doc.vo.NoteTreeNodeVO;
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

    static final String PUBLIC_TREE_KEY = "site:tree:public";
    static final String DOC_KEY_PREFIX = "site:doc:";
    static final Duration CACHE_TTL = Duration.ofMinutes(5);

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<List<NoteTreeNodeVO>> TREE_TYPE = new TypeReference<>() {};

    private final StringRedisTemplate redisTemplate;

    public record CachedDocContent(String content, List<TocItemVO> toc) {
        public CachedDocContent {
            content = content == null ? "" : content;
            toc = toc == null ? List.of() : toc;
        }
    }

    public List<NoteTreeNodeVO> getOrLoadPublicTree(Supplier<List<NoteTreeNodeVO>> loader) {
        try {
            String cached = redisTemplate.opsForValue().get(PUBLIC_TREE_KEY);
            if (StrUtil.isNotEmpty(cached)) {
                return JSON_MAPPER.readValue(cached, TREE_TYPE);
            }
        } catch (Exception ex) {
            log.warn("Failed to read public tree cache: {}", ex.getMessage());
        }

        List<NoteTreeNodeVO> loaded = loader.get();
        List<NoteTreeNodeVO> safeLoaded = loaded == null ? List.of() : loaded;
        try {
            redisTemplate.opsForValue().set(PUBLIC_TREE_KEY, JSON_MAPPER.writeValueAsString(safeLoaded), CACHE_TTL);
        } catch (Exception ex) {
            log.warn("Failed to write public tree cache: {}", ex.getMessage());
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

    public void evictPublicTree() {
        safeDelete(PUBLIC_TREE_KEY);
    }

    public void evictDoc(Long docId) {
        if (docId == null) {
            return;
        }
        safeDelete(docKey(docId));
    }

    @EventListener
    public void onNotePublished(NotePublishedEvent event) {
        if (event == null) {
            return;
        }
        evictPublicTree();
        evictDoc(event.docId());
    }

    @EventListener
    public void onNoteDeleted(NoteDeletedEvent event) {
        if (event == null) {
            return;
        }
        evictPublicTree();
        evictDoc(event.docId());
    }

    @EventListener
    public void onTreeChanged(TreeChangedEvent event) {
        if (event == null) {
            return;
        }
        evictPublicTree();
    }

    private void safeDelete(String key) {
        try {
            redisTemplate.delete(key);
        } catch (Exception ex) {
            log.warn("Failed to evict reader cache key {}: {}", key, ex.getMessage());
        }
    }

    static String docKey(Long docId) {
        return DOC_KEY_PREFIX + docId;
    }
}
