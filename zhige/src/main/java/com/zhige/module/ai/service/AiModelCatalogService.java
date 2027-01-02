package com.zhige.module.ai.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.ai.vo.AiModelCatalogItemVO;
import com.zhige.module.ai.vo.AiModelCatalogStatusVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Models.dev 模型元数据库缓存与每日定时同步服务。
 * <p>
 * 负责以 Gzip 压缩方式从 {@code https://models.dev/api.json} 后台拉取模型上下文长度、最大输出 Token、
 * 推理能力等元数据，提取精简索引后写入「JVM 内存 + Redis 持久化」双层缓存：
 * <ul>
 *   <li>应用启动时先尝试毫秒级从 Redis 恢复缓存；若缓存缺失则在后台异步预热，绝不阻塞启动；</li>
 *   <li>每天凌晨 03:30 自动定时刷新一次，避免高频请求慢速远端数据源；</li>
 *   <li>管理员在后台可点击隐式异步同步按钮立即在后台更新，内部使用原子锁防止重复并发请求；</li>
 *   <li>前端每次新增或拉取模型时仅查询内存缓存（零外部网络开销），支持原厂优先精确匹配与规范化模糊匹配。</li>
 * </ul>
 */
@Slf4j
@Service
public class AiModelCatalogService implements ApplicationRunner {

    private static final String REDIS_CACHE_KEY = "zhige:ai:model_catalog:v1";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    /** 去除常见日期版本号后缀（如 -20250514、-2025-05-14、-0528、-0324） */
    private static final Pattern TRAILING_DATE_PATTERN = Pattern.compile("[-_](20\\d{2}[-_]?\\d{2}[-_]?\\d{2}|\\d{4})$");

    /** 常见原厂供应商集合：当多渠道收录同一模型时，优先采用原厂元数据 */
    private static final Set<String> CANONICAL_PROVIDERS = Set.of(
            "openai", "anthropic", "google", "deepseek", "alibaba", "alibaba-cn",
            "zhipuai", "zhipuai-coding-plan", "moonshotai", "moonshotai-cn",
            "minimax", "minimax-cn", "xai", "mistral", "cohere", "meta", "baidu", "volcengine"
    );

    /** 知阁前端预设 provider 键值到 models.dev 供应商键值的别名映射 */
    private static final Map<String, List<String>> PROVIDER_ALIASES = Map.of(
            "qwen", List.of("alibaba", "alibaba-cn", "dashscope"),
            "dashscope", List.of("alibaba", "alibaba-cn"),
            "zhipu", List.of("zhipuai", "zhipu"),
            "kimi", List.of("moonshotai", "moonshotai-cn"),
            "moonshot", List.of("moonshotai", "moonshotai-cn"),
            "deepseek", List.of("deepseek"),
            "openai", List.of("openai"),
            "siliconflow", List.of("siliconflow", "siliconflow-cn")
    );

    private final ZhigeProperties zhigeProperties;
    private final StringRedisTemplate redisTemplate;
    private final HttpClient httpClient;
    private final AtomicBoolean syncing = new AtomicBoolean(false);
    private volatile CatalogSnapshot snapshot = CatalogSnapshot.empty();

    /**
     * Spring 注入构造器。
     *
     * @param zhigeProperties       站点与 AI 全局配置属性
     * @param redisTemplateProvider 可选 Redis 模板提供者（单元测试或未连 Redis 时允许为空）
     */
    @Autowired
    public AiModelCatalogService(
            ZhigeProperties zhigeProperties,
            ObjectProvider<StringRedisTemplate> redisTemplateProvider
    ) {
        this(zhigeProperties, redisTemplateProvider == null ? null : redisTemplateProvider.getIfAvailable());
    }

    /**
     * 供单元测试直接实例化使用的内部构造器。
     *
     * @param zhigeProperties 站点与 AI 全局配置属性
     * @param redisTemplate   可选 Redis 字符串模板
     */
    AiModelCatalogService(ZhigeProperties zhigeProperties, StringRedisTemplate redisTemplate) {
        this.zhigeProperties = zhigeProperties;
        this.redisTemplate = redisTemplate;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * 应用启动完成后恢复 Redis 中的精简模型目录缓存；若无缓存且允许启动预热，则异步后台同步一次。
     *
     * @param args 启动参数
     */
    @Override
    public void run(ApplicationArguments args) {
        ZhigeProperties.Ai.ModelCatalog cfg = getCatalogConfig();
        if (!cfg.isEnabled()) {
            log.info("AI 模型元数据库同步功能已关闭，跳过启动加载");
            return;
        }
        boolean restored = tryRestoreFromRedis();
        if (restored) {
            log.info("已从 Redis 恢复 AI 模型元数据库缓存：models={}, providers={}, syncedAt={}",
                    snapshot.modelCount(), snapshot.providerCount(), snapshot.syncedAt());
            return;
        }
        if (cfg.isSyncOnStartup()) {
            log.info("Redis 尚无 AI 模型元数据库缓存，启动后台异步预热同步：url={}", cfg.getUrl());
            triggerAsyncSync("应用启动预热");
        }
    }

    /**
     * 每日凌晨 03:30 定时刷新一次模型元数据库缓存。
     */
    @Scheduled(cron = "0 30 3 * * ?")
    public void scheduledDailySync() {
        if (!getCatalogConfig().isEnabled()) {
            return;
        }
        log.info("开始执行每日定时同步 AI 模型元数据库任务");
        triggerAsyncSync("每日定时更新");
    }

    /**
     * 查询当前本地模型元数据库缓存与同步状态。
     *
     * @return 元数据库缓存状态视图对象
     */
    public AiModelCatalogStatusVO getStatus() {
        ZhigeProperties.Ai.ModelCatalog cfg = getCatalogConfig();
        CatalogSnapshot current = this.snapshot;
        return AiModelCatalogStatusVO.builder()
                .enabled(cfg.isEnabled())
                .syncing(syncing.get())
                .ready(current.modelCount() > 0)
                .modelCount(current.modelCount())
                .providerCount(current.providerCount())
                .sourceUrl(cfg.getUrl())
                .syncedAt(current.syncedAt())
                .lastError(StrUtil.nullToEmpty(current.lastError()))
                .build();
    }

    /**
     * 异步触发一次后台同步（带原子防重入锁），立即返回当前同步状态，不阻塞调用方 HTTP 请求。
     *
     * @param reason 触发来源描述（用于中文日志）
     * @return 触发后的即时状态视图对象
     */
    public AiModelCatalogStatusVO triggerAsyncSync(String reason) {
        ZhigeProperties.Ai.ModelCatalog cfg = getCatalogConfig();
        if (!cfg.isEnabled()) {
            return getStatus();
        }
        if (!syncing.compareAndSet(false, true)) {
            log.debug("AI 模型元数据库正在后台同步中，忽略重复触发：reason={}", reason);
            return getStatus();
        }
        CompletableFuture.runAsync(() -> {
            try {
                syncFromRemoteInternal(reason);
            } finally {
                syncing.set(false);
            }
        });
        return getStatus();
    }

    /**
     * 在本地内存缓存中查找单个模型标识对应的上下文窗口、最大输出与推理能力等元数据（零网络开销）。
     *
     * @param modelName 模型标识名称（如 {@code deepseek-chat}、{@code Qwen/Qwen3.5-Flash}）
     * @param provider  可选供应商标识（用于多厂同名模型消歧）
     * @return 命中的元数据视图对象；未命中时返回 {@link Optional#empty()}
     */
    public Optional<AiModelCatalogItemVO> lookup(String modelName, String provider) {
        String raw = StrUtil.trimToEmpty(modelName);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        CatalogSnapshot current = this.snapshot;
        if (current.modelCount() == 0) {
            return Optional.empty();
        }

        String lower = raw.toLowerCase(Locale.ROOT);
        String stripped = stripOrgPrefix(lower);

        // 1. 优先按「供应商别名 + 模型 ID」精确命中
        for (String alias : resolveProviderAliases(provider)) {
            CatalogEntry hit = current.byProviderAndId().get(alias + "/" + lower);
            if (hit != null) {
                return Optional.of(toVO(hit));
            }
            if (!stripped.equals(lower)) {
                hit = current.byProviderAndId().get(alias + "/" + stripped);
                if (hit != null) {
                    return Optional.of(toVO(hit));
                }
            }
        }

        // 2. 按完整模型 ID 或标准 canonicalId 精确命中
        CatalogEntry exact = current.byExactId().get(lower);
        if (exact != null) {
            return Optional.of(toVO(exact));
        }
        if (!stripped.equals(lower)) {
            exact = current.byExactId().get(stripped);
            if (exact != null) {
                return Optional.of(toVO(exact));
            }
        }

        // 3. 规范化清洗（去除 :latest / :free / 日期后缀 / 符号归一）后匹配
        String normFull = normalizeKey(lower);
        CatalogEntry normHit = current.byNormalizedKey().get(normFull);
        if (normHit != null) {
            return Optional.of(toVO(normHit));
        }
        String normStripped = normalizeKey(stripped);
        if (!normStripped.equals(normFull)) {
            normHit = current.byNormalizedKey().get(normStripped);
            if (normHit != null) {
                return Optional.of(toVO(normHit));
            }
        }

        // 4. 边界前缀回退（例如 qwen3.5-flash-20260223 -> qwen3.5-flash），仅在词边界截断避免误匹配
        CatalogEntry prefixHit = matchByBoundaryPrefix(stripped, current);
        if (prefixHit != null) {
            return Optional.of(toVO(prefixHit));
        }
        return Optional.empty();
    }

    /**
     * 批量从本地内存缓存查询多个模型的元数据映射。
     *
     * @param modelNames 待查询模型 ID 列表
     * @param provider   可选供应商标识
     * @return 原始模型名到命中元数据的映射（仅包含命中的条目）
     */
    public Map<String, AiModelCatalogItemVO> batchLookup(List<String> modelNames, String provider) {
        if (CollUtil.isEmpty(modelNames)) {
            return Map.of();
        }
        Map<String, AiModelCatalogItemVO> result = new LinkedHashMap<>();
        for (String name : modelNames) {
            String trimmed = StrUtil.trimToEmpty(name);
            if (trimmed.isEmpty() || result.containsKey(trimmed)) {
                continue;
            }
            lookup(trimmed, provider).ifPresent(item -> result.put(trimmed, item));
        }
        return result;
    }

    /**
     * 解析 {@code models.dev/api.json} 原始 JSON 文本，构建精简内存索引快照（同时供单元测试直接验证）。
     *
     * @param rawJson  远端下载的 JSON 字符串
     * @param syncedAt 本次同步时间
     * @return 构建完成的精简快照对象
     */
    CatalogSnapshot parseRawCatalogJson(String rawJson, LocalDateTime syncedAt) {
        JsonNode root = JSON_MAPPER.readTree(StrUtil.nullToEmpty(rawJson));
        if (!root.isObject()) {
            throw new IllegalStateException("models.dev 响应顶层结构不是 JSON 对象");
        }

        Map<String, CatalogEntry> byProviderAndId = new HashMap<>();
        Map<String, CatalogEntry> byExactId = new HashMap<>();
        Map<String, CatalogEntry> byNormalizedKey = new HashMap<>();
        int providerCount = 0;

        for (Map.Entry<String, JsonNode> providerEntry : root.properties()) {
            String providerKey = StrUtil.trimToEmpty(providerEntry.getKey()).toLowerCase(Locale.ROOT);
            JsonNode providerNode = providerEntry.getValue();
            JsonNode modelsNode = providerNode == null ? null : providerNode.get("models");
            if (modelsNode == null || !modelsNode.isObject()) {
                continue;
            }
            providerCount++;
            boolean canonicalProvider = CANONICAL_PROVIDERS.contains(providerKey);

            for (Map.Entry<String, JsonNode> modelEntry : modelsNode.properties()) {
                JsonNode m = modelEntry.getValue();
                if (m == null || !m.isObject()) {
                    continue;
                }
                String modelId = StrUtil.trimToEmpty(m.path("id").asString(""));
                if (modelId.isEmpty()) {
                    modelId = StrUtil.trimToEmpty(modelEntry.getKey());
                }
                if (modelId.isEmpty()) {
                    continue;
                }

                JsonNode limitNode = m.get("limit");
                Integer contextWindow = extractPositiveInt(limitNode, "context");
                Integer maxOutputTokens = extractPositiveInt(limitNode, "output");
                // 无上下文也无输出上限的条目跳过，保持精简索引高效干净
                if (contextWindow == null && maxOutputTokens == null) {
                    continue;
                }

                String displayName = StrUtil.trimToEmpty(m.path("name").asString(""));
                String canonicalId = StrUtil.trimToEmpty(m.path("canonical_model_id").asString(""));
                Boolean reasoning = m.has("reasoning") && m.get("reasoning").isBoolean()
                        ? m.get("reasoning").asBoolean()
                        : null;
                Boolean toolCall = m.has("tool_call") && m.get("tool_call").isBoolean()
                        ? m.get("tool_call").asBoolean()
                        : null;

                CatalogEntry entry = new CatalogEntry(
                        modelId,
                        canonicalId,
                        displayName,
                        providerKey,
                        contextWindow,
                        maxOutputTokens,
                        reasoning,
                        toolCall,
                        canonicalProvider
                );

                indexEntry(entry, byProviderAndId, byExactId, byNormalizedKey);
            }
        }

        List<CatalogEntry> compactList = new ArrayList<>(new LinkedHashMap<>(byExactId).values());
        return new CatalogSnapshot(
                byProviderAndId,
                byExactId,
                byNormalizedKey,
                compactList.size(),
                providerCount,
                syncedAt,
                ""
        );
    }

    /**
     * 供单元测试注入预构建快照使用。
     *
     * @param testSnapshot 测试快照对象
     */
    void installSnapshotForTest(CatalogSnapshot testSnapshot) {
        this.snapshot = testSnapshot;
    }

    /**
     * 执行远端下载、Gzip 解压、解析索引与 Redis 持久化更新（失败时保留旧缓存不覆盖）。
     *
     * @param reason 触发原因描述
     */
    private void syncFromRemoteInternal(String reason) {
        ZhigeProperties.Ai.ModelCatalog cfg = getCatalogConfig();
        String url = StrUtil.trimToEmpty(cfg.getUrl());
        if (url.isEmpty()) {
            log.warn("AI 模型元数据库地址为空，跳过同步：reason={}", reason);
            return;
        }
        long startMs = System.currentTimeMillis();
        try {
            int timeoutSec = Math.max(10, cfg.getTimeoutSeconds());
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSec))
                    .header("Accept", "application/json")
                    .header("Accept-Encoding", "gzip")
                    .header("User-Agent", "ZhiGe-AI-Catalog-Sync/1.0")
                    .GET()
                    .build();

            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("远端返回 HTTP " + response.statusCode());
            }

            String rawJson = decodeBody(response);
            CatalogSnapshot parsed = parseRawCatalogJson(rawJson, LocalDateTime.now());
            if (parsed.modelCount() == 0) {
                throw new IllegalStateException("解析结果为空，拒绝覆盖现有缓存");
            }

            this.snapshot = parsed;
            persistToRedis(parsed, cfg.getCacheTtlHours());
            long elapsed = System.currentTimeMillis() - startMs;
            log.info("AI 模型元数据库同步成功：reason={}, providers={}, models={}, elapsedMs={}",
                    reason, parsed.providerCount(), parsed.modelCount(), elapsed);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            recordSyncFailure("同步任务被中断", reason);
        } catch (Exception ex) {
            String err = StrUtil.maxLength(StrUtil.blankToDefault(ex.getMessage(), "未知网络或解析异常"), 240);
            recordSyncFailure(err, reason);
        }
    }

    /**
     * 记录最近一次同步失败信息，同时完好保留旧的有效缓存数据。
     *
     * @param errorMessage 错误摘要
     * @param reason       触发原因
     */
    private void recordSyncFailure(String errorMessage, String reason) {
        log.warn("AI 模型元数据库同步失败（已保留现有缓存）：reason={}, err={}", reason, errorMessage);
        CatalogSnapshot current = this.snapshot;
        this.snapshot = new CatalogSnapshot(
                current.byProviderAndId(),
                current.byExactId(),
                current.byNormalizedKey(),
                current.modelCount(),
                current.providerCount(),
                current.syncedAt(),
                errorMessage
        );
    }

    /**
     * 将精简后的模型索引快照序列化写入 Redis，以便服务重启后直接毫秒级恢复。
     *
     * @param snap     精简快照
     * @param ttlHours 过期小时数
     */
    private void persistToRedis(CatalogSnapshot snap, int ttlHours) {
        if (redisTemplate == null) {
            return;
        }
        try {
            // 仅序列化去重后的唯一条目，体积控制在几百 KB 内
            Map<String, CatalogEntry> unique = new LinkedHashMap<>();
            for (CatalogEntry entry : snap.byProviderAndId().values()) {
                unique.put(entry.provider() + "/" + entry.id(), entry);
            }
            PersistedCatalogPayload payload = new PersistedCatalogPayload(
                    snap.providerCount(),
                    snap.syncedAt() == null ? "" : snap.syncedAt().toString(),
                    new ArrayList<>(unique.values())
            );
            String json = JSON_MAPPER.writeValueAsString(payload);
            long hours = Math.max(12, ttlHours);
            redisTemplate.opsForValue().set(REDIS_CACHE_KEY, json, Duration.ofHours(hours));
        } catch (Exception ex) {
            log.warn("将 AI 模型元数据库缓存写入 Redis 失败（不影响内存缓存使用）：err={}", ex.getMessage());
        }
    }

    /**
     * 尝试在应用启动时从 Redis 恢复精简模型索引快照。
     *
     * @return 成功恢复至少 1 条记录时返回 {@code true}
     */
    private boolean tryRestoreFromRedis() {
        if (redisTemplate == null) {
            return false;
        }
        try {
            String json = redisTemplate.opsForValue().get(REDIS_CACHE_KEY);
            if (StrUtil.isBlank(json)) {
                return false;
            }
            PersistedCatalogPayload payload = JSON_MAPPER.readValue(json, PersistedCatalogPayload.class);
            if (payload == null || CollUtil.isEmpty(payload.entries())) {
                return false;
            }
            Map<String, CatalogEntry> byProviderAndId = new HashMap<>();
            Map<String, CatalogEntry> byExactId = new HashMap<>();
            Map<String, CatalogEntry> byNormalizedKey = new HashMap<>();
            for (CatalogEntry entry : payload.entries()) {
                indexEntry(entry, byProviderAndId, byExactId, byNormalizedKey);
            }
            LocalDateTime syncedAt = StrUtil.isNotBlank(payload.syncedAt())
                    ? LocalDateTime.parse(payload.syncedAt())
                    : LocalDateTime.now();
            this.snapshot = new CatalogSnapshot(
                    byProviderAndId,
                    byExactId,
                    byNormalizedKey,
                    byExactId.size(),
                    payload.providerCount(),
                    syncedAt,
                    ""
            );
            return this.snapshot.modelCount() > 0;
        } catch (Exception ex) {
            log.warn("从 Redis 恢复 AI 模型元数据库缓存失败，将回退重新同步：err={}", ex.getMessage());
            return false;
        }
    }

    /**
     * 将单条模型元数据写入三层检索索引，并应用「原厂优先、参数更完整优先」的覆盖策略。
     *
     * @param entry           待索引条目
     * @param byProviderAndId 供应商+模型 ID 精确表
     * @param byExactId       模型 ID / 标准 ID 精确表
     * @param byNormalizedKey 规范化模糊键表
     */
    private void indexEntry(
            CatalogEntry entry,
            Map<String, CatalogEntry> byProviderAndId,
            Map<String, CatalogEntry> byExactId,
            Map<String, CatalogEntry> byNormalizedKey
    ) {
        String idLower = entry.id().toLowerCase(Locale.ROOT);
        String stripped = stripOrgPrefix(idLower);

        putPreferred(byProviderAndId, entry.provider() + "/" + idLower, entry);
        if (!stripped.equals(idLower)) {
            putPreferred(byProviderAndId, entry.provider() + "/" + stripped, entry);
        }

        putPreferred(byExactId, idLower, entry);
        if (!stripped.equals(idLower)) {
            putPreferred(byExactId, stripped, entry);
        }
        if (StrUtil.isNotBlank(entry.canonicalId())) {
            String canonicalLower = entry.canonicalId().toLowerCase(Locale.ROOT);
            putPreferred(byExactId, canonicalLower, entry);
            String canonicalStripped = stripOrgPrefix(canonicalLower);
            if (!canonicalStripped.equals(canonicalLower)) {
                putPreferred(byExactId, canonicalStripped, entry);
            }
        }

        String norm = normalizeKey(stripped);
        if (!norm.isEmpty()) {
            putPreferred(byNormalizedKey, norm, entry);
        }
    }

    /**
     * 向索引表写入条目；若键已存在，则优先保留原厂供应商且上下文/输出字段更完整的记录。
     *
     * @param map       目标索引表
     * @param key       索引键
     * @param candidate 候选条目
     */
    private void putPreferred(Map<String, CatalogEntry> map, String key, CatalogEntry candidate) {
        CatalogEntry existing = map.get(key);
        if (existing == null || scoreEntry(candidate) > scoreEntry(existing)) {
            map.put(key, candidate);
        }
    }

    /**
     * 评估元数据条目优先级分值（原厂权重最高，其次看字段完整度）。
     *
     * @param entry 元数据条目
     * @return 优先级分值
     */
    private int scoreEntry(CatalogEntry entry) {
        int score = 0;
        if (entry.canonicalProvider()) {
            score += 100;
        }
        if (entry.contextWindow() != null && entry.contextWindow() > 0) {
            score += 20;
        }
        if (entry.maxOutputTokens() != null && entry.maxOutputTokens() > 0) {
            score += 20;
        }
        if (entry.supportsReasoning() != null) {
            score += 5;
        }
        if (StrUtil.isNotBlank(entry.name())) {
            score += 5;
        }
        return score;
    }

    /**
     * 边界前缀回退匹配：逐步按末尾 {@code -}/{@code _}/{@code :} 分段截断（最短保留 6 字符）查找精确键。
     *
     * @param strippedLower 已去除组织前缀的小写模型 ID
     * @param current       当前内存快照
     * @return 命中的条目；未命中返回 {@code null}
     */
    private CatalogEntry matchByBoundaryPrefix(String strippedLower, CatalogSnapshot current) {
        String probe = strippedLower;
        int colonIdx = probe.indexOf(':');
        if (colonIdx >= 4) {
            probe = probe.substring(0, colonIdx);
            CatalogEntry hit = current.byExactId().get(probe);
            if (hit != null) {
                return hit;
            }
        }
        String withoutDate = TRAILING_DATE_PATTERN.matcher(probe).replaceFirst("");
        if (!withoutDate.equals(probe) && withoutDate.length() >= 4) {
            CatalogEntry hit = current.byExactId().get(withoutDate);
            if (hit != null) {
                return hit;
            }
            hit = current.byNormalizedKey().get(normalizeKey(withoutDate));
            if (hit != null) {
                return hit;
            }
        }
        // 最多回退截断两段后缀（例如 gpt-4o-mini-2024-07-18 或 qwen3-32b-instruct-fp8）
        String cursor = withoutDate;
        for (int i = 0; i < 2; i++) {
            int lastDash = Math.max(cursor.lastIndexOf('-'), cursor.lastIndexOf('_'));
            if (lastDash < 6) {
                break;
            }
            cursor = cursor.substring(0, lastDash);
            CatalogEntry hit = current.byExactId().get(cursor);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    /**
     * 去除模型 ID 中可能包含的组织/渠道斜杠前缀（如 {@code Qwen/Qwen2.5-72B-Instruct} -> {@code qwen2.5-72b-instruct}）。
     *
     * @param lowerId 小写模型 ID
     * @return 去除斜杠前缀后的尾部模型名
     */
    private String stripOrgPrefix(String lowerId) {
        int slashIdx = lowerId.lastIndexOf('/');
        return slashIdx >= 0 && slashIdx < lowerId.length() - 1
                ? lowerId.substring(slashIdx + 1)
                : lowerId;
    }

    /**
     * 规范化模型名称键（去除冒号标签与末尾日期版本，统一分隔符）。
     *
     * @param lowerId 小写模型名
     * @return 规范化检索键
     */
    private String normalizeKey(String lowerId) {
        String s = lowerId;
        int colonIdx = s.indexOf(':');
        if (colonIdx >= 3) {
            s = s.substring(0, colonIdx);
        }
        s = TRAILING_DATE_PATTERN.matcher(s).replaceFirst("");
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '.') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * 将知阁供应商键值映射为 models.dev 中可能对应的供应商键列表。
     *
     * @param provider 知阁渠道供应商标识
     * @return 候选 models.dev 供应商键列表
     */
    private List<String> resolveProviderAliases(String provider) {
        String p = StrUtil.trimToEmpty(provider).toLowerCase(Locale.ROOT);
        if (p.isEmpty() || "custom".equals(p)) {
            return List.of();
        }
        return PROVIDER_ALIASES.getOrDefault(p, List.of(p));
    }

    /**
     * 从 limit 节点安全提取正整数参数。
     *
     * @param limitNode JSON limit 对象节点
     * @param field     字段名（如 {@code context} 或 {@code output}）
     * @return 正整数值，不存在或非正数时返回 {@code null}
     */
    private Integer extractPositiveInt(JsonNode limitNode, String field) {
        if (limitNode == null || !limitNode.isObject() || !limitNode.has(field)) {
            return null;
        }
        int val = limitNode.path(field).asInt(0);
        return val > 0 ? val : null;
    }

    /**
     * 解码 HTTP 响应体（自动识别并解压 gzip 压缩流）。
     *
     * @param response 原始字节 HTTP 响应
     * @return UTF-8 文本内容
     * @throws IOException Gzip 解压失败时抛出
     */
    private String decodeBody(HttpResponse<byte[]> response) throws IOException {
        byte[] rawBytes = response.body();
        if (rawBytes == null || rawBytes.length == 0) {
            return "";
        }
        String encoding = response.headers().firstValue("Content-Encoding").orElse("").toLowerCase(Locale.ROOT);
        if (encoding.contains("gzip")) {
            try (InputStream gis = new GZIPInputStream(new ByteArrayInputStream(rawBytes));
                 ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                gis.transferTo(baos);
                return baos.toString(StandardCharsets.UTF_8);
            }
        }
        return new String(rawBytes, StandardCharsets.UTF_8);
    }

    /**
     * 将内部缓存条目转换为对外视图对象。
     *
     * @param entry 内部精简条目
     * @return 视图对象
     */
    private AiModelCatalogItemVO toVO(CatalogEntry entry) {
        return AiModelCatalogItemVO.builder()
                .id(entry.id())
                .canonicalId(entry.canonicalId())
                .name(entry.name())
                .provider(entry.provider())
                .contextWindow(entry.contextWindow())
                .maxTokens(entry.maxOutputTokens())
                .supportsReasoning(entry.supportsReasoning())
                .toolCall(entry.toolCall())
                .build();
    }

    /**
     * 安全读取模型元数据库配置段。
     *
     * @return 配置对象
     */
    private ZhigeProperties.Ai.ModelCatalog getCatalogConfig() {
        if (zhigeProperties == null || zhigeProperties.getAi() == null || zhigeProperties.getAi().getModelCatalog() == null) {
            return new ZhigeProperties.Ai.ModelCatalog();
        }
        return zhigeProperties.getAi().getModelCatalog();
    }

    /**
     * 精简单条模型元数据缓存记录。
     *
     * @param id                模型 ID
     * @param canonicalId       标准模型全名
     * @param name              展示名称
     * @param provider          来源供应商
     * @param contextWindow     上下文窗口长度
     * @param maxOutputTokens   最大输出 Token 数
     * @param supportsReasoning 是否支持推理
     * @param toolCall          是否支持工具调用
     * @param canonicalProvider 是否为原厂供应商
     */
    record CatalogEntry(
            String id,
            String canonicalId,
            String name,
            String provider,
            Integer contextWindow,
            Integer maxOutputTokens,
            Boolean supportsReasoning,
            Boolean toolCall,
            boolean canonicalProvider
    ) {
    }

    /**
     * Redis 序列化持久化载荷。
     *
     * @param providerCount 供应商数量
     * @param syncedAt      同步时间 ISO 字符串
     * @param entries       去重后的精简条目列表
     */
    record PersistedCatalogPayload(
            int providerCount,
            String syncedAt,
            List<CatalogEntry> entries
    ) {
    }

    /**
     * 不可变内存索引快照（通过 volatile 引用实现无锁并发读与原子切换）。
     *
     * @param byProviderAndId 供应商+ID 精确索引
     * @param byExactId       ID 精确索引
     * @param byNormalizedKey 规范化模糊索引
     * @param modelCount      收录唯一模型数
     * @param providerCount   覆盖供应商数
     * @param syncedAt        最近成功同步时间
     * @param lastError       最近失败错误摘要
     */
    record CatalogSnapshot(
            Map<String, CatalogEntry> byProviderAndId,
            Map<String, CatalogEntry> byExactId,
            Map<String, CatalogEntry> byNormalizedKey,
            int modelCount,
            int providerCount,
            LocalDateTime syncedAt,
            String lastError
    ) {
        /**
         * 构造初始空快照。
         *
         * @return 空快照实例
         */
        static CatalogSnapshot empty() {
            return new CatalogSnapshot(Map.of(), Map.of(), Map.of(), 0, 0, null, "");
        }
    }
}
