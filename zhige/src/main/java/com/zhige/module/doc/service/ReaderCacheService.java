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

/**
 * 阅读端 Redis 缓存服务，负责公开目录树与已发布文档正文/大纲的读写缓存及事件驱动失效。
 * 所有缓存故障均降级记录中文告警日志，避免阻断主阅读链路。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReaderCacheService {

    /**
     * 公开目录树缓存键。
     */
    static final String PUBLIC_TREE_KEY = "site:tree:public";

    /**
     * 已发布文档正文缓存键前缀。
     */
    static final String DOC_KEY_PREFIX = "site:doc:";

    /**
     * 阅读端缓存默认过期时间（5 分钟）。
     */
    static final Duration CACHE_TTL = Duration.ofMinutes(5);

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<List<NoteTreeNodeVO>> TREE_TYPE = new TypeReference<>() {};

    private final StringRedisTemplate redisTemplate;

    /**
     * 已发布文档缓存值对象，包含正文 Markdown 与预提取的 TOC 大纲列表。
     *
     * @param content 文档正文内容
     * @param toc     文档 TOC 大纲项列表
     */
    public record CachedDocContent(String content, List<TocItemVO> toc) {
        /**
         * 紧凑构造函数，将空正文与空大纲列表归一化为安全默认值。
         */
        public CachedDocContent {
            content = content == null ? "" : content;
            toc = toc == null ? List.of() : toc;
        }
    }

    /**
     * 读取公开目录树缓存；未命中或缓存读取异常时通过回源加载器获取并尽力回填缓存。
     *
     * @param loader 缓存未命中时的回源加载函数
     * @return 公开目录树节点列表（不会返回 {@code null}）
     */
    public List<NoteTreeNodeVO> getOrLoadPublicTree(Supplier<List<NoteTreeNodeVO>> loader) {
        try {
            String cached = redisTemplate.opsForValue().get(PUBLIC_TREE_KEY);
            if (StrUtil.isNotEmpty(cached)) {
                return JSON_MAPPER.readValue(cached, TREE_TYPE);
            }
        } catch (Exception ex) {
            log.warn("读取公开目录树缓存失败：{}", ex.getMessage());
        }

        List<NoteTreeNodeVO> loaded = loader.get();
        List<NoteTreeNodeVO> safeLoaded = loaded == null ? List.of() : loaded;
        try {
            redisTemplate.opsForValue().set(PUBLIC_TREE_KEY, JSON_MAPPER.writeValueAsString(safeLoaded), CACHE_TTL);
        } catch (Exception ex) {
            log.warn("写入公开目录树缓存失败：{}", ex.getMessage());
        }
        return safeLoaded;
    }

    /**
     * 读取指定文档的阅读端缓存；未命中或异常时回源加载并尽力写回 Redis。
     *
     * @param docId  文档节点 ID
     * @param loader 缓存未命中时的回源加载函数
     * @return 缓存或回源加载的文档正文与大纲包装对象
     */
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
            log.warn("读取文档 {} 的阅读器缓存失败：{}", docId, ex.getMessage());
        }

        CachedDocContent loaded = loader.get();
        CachedDocContent safeLoaded = loaded == null ? new CachedDocContent("", List.of()) : loaded;
        try {
            redisTemplate.opsForValue().set(key, JSON_MAPPER.writeValueAsString(safeLoaded), CACHE_TTL);
        } catch (Exception ex) {
            log.warn("写入文档 {} 的阅读器缓存失败：{}", docId, ex.getMessage());
        }
        return safeLoaded;
    }

    /**
     * 失效公开目录树缓存。
     */
    public void evictPublicTree() {
        safeDelete(PUBLIC_TREE_KEY);
    }

    /**
     * 失效指定文档的阅读端正文缓存。
     *
     * @param docId 文档节点 ID，为 {@code null} 时直接忽略
     */
    public void evictDoc(Long docId) {
        if (docId == null) {
            return;
        }
        safeDelete(docKey(docId));
    }

    /**
     * 监听文档发布事件并清理公开目录树及对应文档缓存。
     *
     * @param event 文档发布事件对象
     */
    @EventListener
    public void onNotePublished(NotePublishedEvent event) {
        if (event == null) {
            return;
        }
        evictPublicTree();
        evictDoc(event.docId());
    }

    /**
     * 监听文档删除事件并清理公开目录树及对应文档缓存。
     *
     * @param event 文档删除事件对象
     */
    @EventListener
    public void onNoteDeleted(NoteDeletedEvent event) {
        if (event == null) {
            return;
        }
        evictPublicTree();
        evictDoc(event.docId());
    }

    /**
     * 监听目录树变更事件并清理公开目录树缓存。
     *
     * @param event 目录树变更事件对象
     */
    @EventListener
    public void onTreeChanged(TreeChangedEvent event) {
        if (event == null) {
            return;
        }
        evictPublicTree();
    }

    /**
     * 安全删除指定的 Redis 缓存键；异常时仅记录告警日志。
     *
     * @param key 待删除的 Redis 键
     */
    private void safeDelete(String key) {
        try {
            redisTemplate.delete(key);
        } catch (Exception ex) {
            log.warn("失效阅读器缓存键 {} 失败：{}", key, ex.getMessage());
        }
    }

    /**
     * 构造指定文档对应的 Redis 缓存键。
     *
     * @param docId 文档节点 ID
     * @return 完整的文档缓存键
     */
    static String docKey(Long docId) {
        return DOC_KEY_PREFIX + docId;
    }
}
