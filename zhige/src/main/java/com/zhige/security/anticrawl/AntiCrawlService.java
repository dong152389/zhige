package com.zhige.security.anticrawl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.HMac;
import cn.hutool.crypto.digest.HmacAlgorithm;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import com.zhige.security.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 全站反爬虫风控核心服务。
 * <p>
 * 提供多维纵深防爬校验能力：
 * 1) 基于 Redis 的 IP 动态黑名单与累犯指数级自动封禁（Redis 异常时自动降级本地有界缓存）；
 * 2) 空 UA、已知搜索引擎/AI 训练爬虫/命令行工具/无头浏览器 UA 与前端自动化指纹（WebDriver/Selenium/Puppeteer）拦截；
 * 3) 基于时间戳 + 防重放 Nonce（Redis SETNX）+ HMAC-SHA256 常量时间比对的动态请求签名校验；
 * 4) 按接口类型区分的突发/分钟级多维限流与深分页/超大分页越界拦截；
 * 5) 文件代理接口跨站 Referer 防盗链校验与蜜罐诱捕即刻封禁。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AntiCrawlService {

    /**
     * 前端请求时间戳头（Unix 毫秒时间戳）。
     */
    public static final String HEADER_TIMESTAMP = "X-Zhige-Ts";

    /**
     * 前端防重放随机串头（16~64 位字母数字/下划线/短横线）。
     */
    public static final String HEADER_NONCE = "X-Zhige-Nonce";

    /**
     * 前端客户端环境摘要与自动化特征标记头。
     */
    public static final String HEADER_FINGERPRINT = "X-Zhige-Fp";

    /**
     * 前端 HMAC-SHA256 动态请求签名头。
     */
    public static final String HEADER_SIGNATURE = "X-Zhige-Sign";

    static final String BAN_IP_KEY_PREFIX = "anticrawl:ban:ip:";
    static final String BAN_COUNT_KEY_PREFIX = "anticrawl:ban-count:ip:";
    static final String STRIKE_KEY_PREFIX = "anticrawl:strike:ip:";
    static final String NONCE_KEY_PREFIX = "anticrawl:nonce:";

    private static final int LOCAL_CACHE_MAX_SIZE = 4096;
    private static final long MAX_BAN_MINUTES = 24L * 60L;

    /**
     * 合法防重放 Nonce 格式正则（16 至 64 位安全字符）。
     */
    private static final Pattern NONCE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");

    /**
     * 恶意爬虫、AI 抓取机器人、脚本 HTTP 客户端与无头浏览器 User-Agent 特征正则。
     */
    private static final Pattern BAD_BOT_UA_PATTERN = Pattern.compile(
            "(?i)(scrapy|python-requests|python-urllib|aiohttp|httpx|pycurl|mechanize|"
                    + "curl/|wget/|libwww-perl|lwp-trivial|go-http-client|java/|apache-httpclient|okhttp|"
                    + "axios/|node-fetch|undici|got/|superagent|ruby|php/|guzzlehttp|postmanruntime|insomnia|"
                    + "headlesschrome|phantomjs|selenium|webdriver|puppeteer|playwright|splash|htmlunit|casperjs|"
                    + "gptbot|chatgpt-user|oai-searchbot|claudebot|claude-web|anthropic-ai|google-extended|"
                    + "ccbot|bytespider|amazonbot|meta-externalagent|perplexitybot|applebot-extended|"
                    + "googlebot|bingbot|baiduspider|sogou|360spider|yisouspider|yandexbot|duckduckbot|slurp|"
                    + "ahrefsbot|semrushbot|mj12bot|dotbot|blexbot|petalbot|dataforseobot|megaindex|seznambot|"
                    + "sqlmap|nikto|nmap|masscan|zgrab|dirbuster|gobuster|nuclei|wpscan)"
    );

    /**
     * 诱捕扫描器与链接跟随爬虫的蜜罐路径集合。
     */
    private static final Set<String> HONEYPOT_PATHS = Set.of(
            "/api/notes/export",
            "/api/notes/all",
            "/api/sitemap.json",
            "/api/backup/dump"
    );

    /**
     * Redis 异常时的本地降级 IP 封禁表（IP -> 过期时间戳毫秒）。
     */
    private final Map<String, Long> localBanCache = new ConcurrentHashMap<>();

    /**
     * Redis 异常时的本地降级防重放 Nonce 表（Nonce -> 过期时间戳毫秒）。
     */
    private final Map<String, Long> localNonceCache = new ConcurrentHashMap<>();

    /**
     * Redis 异常时的本地降级违规计数表（IP -> 计数与窗口截止时间）。
     */
    private final Map<String, LocalStrike> localStrikeCache = new ConcurrentHashMap<>();

    private final ZhigeProperties zhigeProperties;
    private final StringRedisTemplate redisTemplate;
    private final RateLimitService rateLimitService;

    /**
     * 本地降级违规计数记录。
     *
     * @param count       窗口内累计违规次数
     * @param expiresAtMs 统计窗口截止时间戳（毫秒）
     */
    private record LocalStrike(int count, long expiresAtMs) {
    }

    /**
     * 判断当前是否启用反爬虫机制。
     *
     * @return 启用返回 {@code true}
     */
    public boolean isEnabled() {
        return zhigeProperties.getAntiCrawl().isEnabled();
    }

    /**
     * 判断指定 IP 是否位于白名单中（豁免反爬虫拦截）。
     *
     * @param clientIp 客户端 IP 地址
     * @return 命中白名单返回 {@code true}
     */
    public boolean isWhitelisted(String clientIp) {
        if (StrUtil.isBlank(clientIp)) {
            return false;
        }
        List<String> whitelist = zhigeProperties.getAntiCrawl().getWhitelistedIps();
        return CollUtil.isNotEmpty(whitelist) && whitelist.contains(clientIp);
    }

    /**
     * 判断目标路径是否属于反爬虫蜜罐诱捕路径。
     *
     * @param requestUri 请求路径
     * @return 命中蜜罐返回 {@code true}
     */
    public boolean isHoneypotPath(String requestUri) {
        if (StrUtil.isBlank(requestUri)) {
            return false;
        }
        String normalized = normalizePath(requestUri);
        return HONEYPOT_PATHS.contains(normalized);
    }

    /**
     * 触发蜜罐诱捕规则：立即拉黑来源 IP 并抛出封禁异常。
     *
     * @param clientIp   触发蜜罐的客户端 IP
     * @param requestUri 命中的蜜罐请求路径
     * @throws BizException 始终抛出 {@link ErrorCodeConstants#ANTI_CRAWL_IP_BANNED}
     */
    public void handleHoneypotHit(String clientIp, String requestUri) {
        long hours = Math.max(1L, zhigeProperties.getAntiCrawl().getHoneypotBanHours());
        banIp(clientIp, Duration.ofHours(hours), "命中反爬虫蜜罐接口：" + requestUri);
        throw new BizException(ErrorCodeConstants.ANTI_CRAWL_IP_BANNED);
    }

    /**
     * 校验来源 IP 当前是否处于黑名单封禁期。
     *
     * @param clientIp 客户端 IP
     * @throws BizException 若已被封禁则抛出 {@link ErrorCodeConstants#ANTI_CRAWL_IP_BANNED}
     */
    public void verifyIpNotBanned(String clientIp) {
        if (isIpBanned(clientIp)) {
            log.warn("拦截已封禁 IP 的访问请求：ip={}", clientIp);
            throw new BizException(ErrorCodeConstants.ANTI_CRAWL_IP_BANNED);
        }
    }

    /**
     * 查询指定 IP 当前是否处于封禁状态。
     *
     * @param clientIp 客户端 IP
     * @return 被封禁返回 {@code true}，否则返回 {@code false}
     */
    public boolean isIpBanned(String clientIp) {
        if (StrUtil.isBlank(clientIp)) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(BAN_IP_KEY_PREFIX + clientIp));
        } catch (RuntimeException ex) {
            log.warn("查询 Redis IP 封禁状态异常，降级使用本地封禁表：ip={}, err={}", clientIp, ex.getMessage());
            Long expiresAt = localBanCache.get(clientIp);
            if (expiresAt == null) {
                return false;
            }
            if (expiresAt <= System.currentTimeMillis()) {
                localBanCache.remove(clientIp);
                return false;
            }
            return true;
        }
    }

    /**
     * 校验 User-Agent、浏览器基础特征头及前端自动化环境标记，拦截脚本客户端、爬虫与无头浏览器。
     *
     * @param request     当前 HTTP 请求
     * @param clientIp    客户端 IP
     * @param isFileProxy 是否为静态文件/图片代理读取接口（图片标签请求可能缺失部分自定义头）
     * @throws BizException 命中爬虫或自动化特征时抛出 {@link ErrorCodeConstants#ANTI_CRAWL_BLOCKED}
     */
    public void verifyUserAgentAndBrowserSignals(HttpServletRequest request, String clientIp, boolean isFileProxy) {
        String ua = request.getHeader("User-Agent");
        if (StrUtil.isBlank(ua) || ua.trim().length() < 12) {
            recordStrike(clientIp, "空或异常过短的 User-Agent");
            throw new BizException(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);
        }
        if (BAD_BOT_UA_PATTERN.matcher(ua).find()) {
            recordStrike(clientIp, "命中爬虫或脚本工具 User-Agent：" + StrUtil.maxLength(ua, 120));
            throw new BizException(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);
        }
        if (!isFileProxy) {
            String fp = request.getHeader(HEADER_FINGERPRINT);
            if (StrUtil.isNotBlank(fp) && (fp.contains("wd=1") || fp.contains("bot=1"))) {
                recordStrike(clientIp, "检测到无头浏览器或 WebDriver 自动化特征：" + StrUtil.maxLength(fp, 120));
                throw new BizException(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);
            }
            String accept = request.getHeader("Accept");
            if (StrUtil.isBlank(accept)) {
                recordStrike(clientIp, "缺少标准浏览器 Accept 请求头");
                throw new BizException(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);
            }
        }
    }

    /**
     * 校验前端动态 HMAC-SHA256 请求签名、时间戳有效性及 Nonce 一次性防重放机制。
     *
     * @param request  当前 HTTP 请求
     * @param clientIp 客户端 IP
     * @throws BizException 签名缺失或篡改抛出 {@link ErrorCodeConstants#ANTI_CRAWL_SIGNATURE_INVALID}，
     *                      时间戳过期或 Nonce 重放抛出 {@link ErrorCodeConstants#ANTI_CRAWL_REPLAY_DETECTED}
     */
    public void verifyRequestSignature(HttpServletRequest request, String clientIp) {
        ZhigeProperties.AntiCrawl config = zhigeProperties.getAntiCrawl();
        if (!config.isSignatureRequired()) {
            return;
        }

        String tsRaw = StrUtil.trimToEmpty(request.getHeader(HEADER_TIMESTAMP));
        String nonce = StrUtil.trimToEmpty(request.getHeader(HEADER_NONCE));
        String fp = StrUtil.trimToEmpty(request.getHeader(HEADER_FINGERPRINT));
        String providedSign = StrUtil.trimToEmpty(request.getHeader(HEADER_SIGNATURE));

        if (StrUtil.isBlank(tsRaw) || StrUtil.isBlank(nonce) || StrUtil.isBlank(providedSign)) {
            recordStrike(clientIp, "缺少防爬动态签名请求头：" + request.getRequestURI());
            throw new BizException(ErrorCodeConstants.ANTI_CRAWL_SIGNATURE_INVALID);
        }
        if (!NONCE_PATTERN.matcher(nonce).matches()) {
            recordStrike(clientIp, "防爬 Nonce 格式非法");
            throw new BizException(ErrorCodeConstants.ANTI_CRAWL_SIGNATURE_INVALID);
        }

        long timestampMs;
        try {
            timestampMs = Long.parseLong(tsRaw);
        } catch (NumberFormatException ex) {
            recordStrike(clientIp, "防爬时间戳格式非法");
            throw new BizException(ErrorCodeConstants.ANTI_CRAWL_SIGNATURE_INVALID);
        }

        long maxSkewMs = Math.max(10L, config.getTimestampSkewSeconds()) * 1000L;
        long nowMs = System.currentTimeMillis();
        if (Math.abs(nowMs - timestampMs) > maxSkewMs) {
            recordStrike(clientIp, "请求时间戳超出允许偏差窗口");
            throw new BizException(ErrorCodeConstants.ANTI_CRAWL_REPLAY_DETECTED);
        }

        String canonicalPath = normalizePath(request.getRequestURI());
        String expectedSign = computeSignature(
                request.getMethod(),
                canonicalPath,
                tsRaw,
                nonce,
                fp,
                config.getSignSecret()
        );
        byte[] expectedBytes = expectedSign.getBytes(StandardCharsets.UTF_8);
        byte[] providedBytes = providedSign.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expectedBytes, providedBytes)) {
            recordStrike(clientIp, "请求动态签名校验不通过：" + canonicalPath);
            throw new BizException(ErrorCodeConstants.ANTI_CRAWL_SIGNATURE_INVALID);
        }

        if (!consumeNonceOnce(nonce, config.getNonceTtlSeconds())) {
            recordStrike(clientIp, "检测到重复使用的防爬 Nonce（重放攻击）");
            throw new BizException(ErrorCodeConstants.ANTI_CRAWL_REPLAY_DETECTED);
        }
    }

    /**
     * 校验分页与批量抓取越界参数，防止通过超大 page/size 一次拖取全库或深度翻页遍历。
     *
     * @param request  当前 HTTP 请求
     * @param clientIp 客户端 IP
     * @throws BizException 当分页深度或单页大小超出上限时抛出 {@link ErrorCodeConstants#ANTI_CRAWL_BLOCKED}
     */
    public void verifyPaginationBounds(HttpServletRequest request, String clientIp) {
        ZhigeProperties.AntiCrawl config = zhigeProperties.getAntiCrawl();
        Integer page = parseOptionalInt(request.getParameter("page"));
        if (page != null && (page < 1 || page > config.getMaxPageDepth())) {
            recordStrike(clientIp, "分页深度参数越界：page=" + page);
            throw new BizException(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);
        }
        Integer size = parseOptionalInt(request.getParameter("size"));
        if (size != null && (size < 1 || size > config.getMaxPageSize())) {
            recordStrike(clientIp, "单页条数参数越界：size=" + size);
            throw new BizException(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);
        }
        Integer limit = parseOptionalInt(request.getParameter("limit"));
        if (limit != null && (limit < 1 || limit > config.getMaxPageSize())) {
            recordStrike(clientIp, "返回条数上限参数越界：limit=" + limit);
            throw new BizException(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);
        }
    }

    /**
     * 针对动态文件代理读取接口校验 Referer，拦截第三方外部站点直接盗链图片资源。
     *
     * @param request  当前 HTTP 请求
     * @param clientIp 客户端 IP
     * @throws BizException 检测到非法跨站 Referer 盗链时抛出 {@link ErrorCodeConstants#ANTI_CRAWL_BLOCKED}
     */
    public void verifyFileHotlinkReferer(HttpServletRequest request, String clientIp) {
        if (!zhigeProperties.getAntiCrawl().isFileHotlinkProtection()) {
            return;
        }
        String referer = request.getHeader("Referer");
        if (StrUtil.isBlank(referer)) {
            return;
        }
        if (isAllowedReferer(referer, request)) {
            return;
        }
        recordStrike(clientIp, "触发文件代理防盗链拦截：referer=" + StrUtil.maxLength(referer, 120));
        throw new BizException(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);
    }

    /**
     * 按接口敏感级别执行多维分布式限流，超限时计入违规分并在必要时升级为自动封禁。
     *
     * @param requestUri 当前请求路径
     * @param clientIp   客户端 IP
     * @throws BizException 触发任意维度限流时抛出 {@link ErrorCodeConstants#TOO_MANY_REQUESTS}
     */
    public void verifyRateLimits(String requestUri, String clientIp) {
        ZhigeProperties.AntiCrawl config = zhigeProperties.getAntiCrawl();
        String path = normalizePath(requestUri);
        try {
            // 1. 全局单 IP 短时突发限流（5 秒窗）与分钟级限流
            rateLimitService.checkAndConsume("ac:burst5s:" + clientIp, config.getGlobalPerIpBurst5s(), 5);
            rateLimitService.checkAndConsume("ac:global60s:" + clientIp, config.getGlobalPerIpPerMinute(), 60);

            // 2. 公开首页、目录树与检索接口收紧限流，防止目录枚举与关键词爆破
            if (isPublicListOrSearchPath(path)) {
                rateLimitService.checkAndConsume("ac:public60s:" + clientIp, config.getPublicListPerIpPerMinute(), 60);
            }

            // 3. 文章正文接口独立限速，防止登录态自动化脚本批量拖库
            if (path.startsWith("/api/notes/by-slug/")) {
                rateLimitService.checkAndConsume("ac:article60s:" + clientIp, config.getArticleReadPerIpPerMinute(), 60);
            }
        } catch (BizException ex) {
            if (ErrorCodeConstants.TOO_MANY_REQUESTS.getCode().equals(ex.getErrorCode().getCode())) {
                recordStrike(clientIp, "高频请求触发反爬限流：" + path);
            }
            throw ex;
        }
    }

    /**
     * 计算标准防爬 HMAC-SHA256 十六进制签名（小写）。
     *
     * @param method      HTTP 请求方法
     * @param path        规范化后的请求路径（不含查询串）
     * @param timestampMs 毫秒级时间戳字符串
     * @param nonce       一次性随机串
     * @param fingerprint 客户端环境指纹字符串
     * @param secret      HMAC 密钥
     * @return 64 位小写十六进制签名串
     */
    public String computeSignature(
            String method,
            String path,
            String timestampMs,
            String nonce,
            String fingerprint,
            String secret
    ) {
        String normalizedMethod = StrUtil.blankToDefault(method, "GET").toUpperCase(Locale.ROOT);
        String normalizedPath = normalizePath(path);
        String payload = normalizedMethod + "\n"
                + normalizedPath + "\n"
                + StrUtil.nullToEmpty(timestampMs) + "\n"
                + StrUtil.nullToEmpty(nonce) + "\n"
                + StrUtil.nullToEmpty(fingerprint);
        HMac hmac = new HMac(HmacAlgorithm.HmacSHA256, StrUtil.nullToEmpty(secret).getBytes(StandardCharsets.UTF_8));
        return hmac.digestHex(payload, StandardCharsets.UTF_8);
    }

    /**
     * 规范化请求路径：去除查询串与锚点、解码 UTF-8 百分号编码，确保前后端签名原文完全一致。
     *
     * @param rawPath 原始请求路径
     * @return 规范化后的路径字符串
     */
    public String normalizePath(String rawPath) {
        if (StrUtil.isBlank(rawPath)) {
            return "/";
        }
        String path = rawPath.trim();
        int queryIdx = path.indexOf('?');
        if (queryIdx >= 0) {
            path = path.substring(0, queryIdx);
        }
        int hashIdx = path.indexOf('#');
        if (hashIdx >= 0) {
            path = path.substring(0, hashIdx);
        }
        try {
            path = UriUtils.decode(path, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ignored) {
            // 保留原始路径以供后续严格比对失败拦截
        }
        while (path.startsWith("//")) {
            path = path.substring(1);
        }
        return path.startsWith("/") ? path : "/" + path;
    }

    /**
     * 累计记录指定 IP 的反爬虫违规分；达到阈值后按累犯次数指数级升级封禁时长（最高 24 小时）。
     *
     * @param clientIp 来源客户端 IP
     * @param reason   违规原因描述（用于中文审计日志）
     */
    public void recordStrike(String clientIp, String reason) {
        if (StrUtil.isBlank(clientIp)) {
            return;
        }
        ZhigeProperties.AntiCrawl config = zhigeProperties.getAntiCrawl();
        int threshold = Math.max(1, config.getStrikeThreshold());
        long windowSeconds = Math.max(30L, config.getStrikeWindowSeconds());

        long strikes = incrementStrikeCount(clientIp, windowSeconds);
        log.warn("记录反爬虫违规告警：ip={}, strikes={}/{}, reason={}", clientIp, strikes, threshold, reason);

        if (strikes >= threshold) {
            long banMinutes = computeEscalatedBanMinutes(clientIp, Math.max(1L, config.getIpBanMinutes()));
            banIp(clientIp, Duration.ofMinutes(banMinutes), "累计违规达阈值（" + strikes + "次）：" + reason);
        }
    }

    /**
     * 将指定 IP 写入封禁黑名单并设置过期时长。
     *
     * @param clientIp 目标 IP
     * @param duration 封禁持续时长
     * @param reason   封禁原因
     */
    public void banIp(String clientIp, Duration duration, String reason) {
        if (StrUtil.isBlank(clientIp) || duration == null || duration.isNegative() || duration.isZero()) {
            return;
        }
        log.warn("执行反爬虫 IP 自动封禁：ip={}, durationSeconds={}, reason={}",
                clientIp, duration.toSeconds(), reason);
        try {
            redisTemplate.opsForValue().set(BAN_IP_KEY_PREFIX + clientIp, StrUtil.maxLength(reason, 200), duration);
        } catch (RuntimeException ex) {
            log.warn("写入 Redis IP 封禁记录失败，降级写入本地封禁表：ip={}, err={}", clientIp, ex.getMessage());
            pruneIfOversized(localBanCache);
            localBanCache.put(clientIp, System.currentTimeMillis() + duration.toMillis());
        }
    }

    /**
     * 解析客户端真实 IP（委托现有 {@link RateLimitService#resolveClientIp(HttpServletRequest)}）。
     *
     * @param request 当前 HTTP 请求
     * @return 解析后的客户端 IP
     */
    public String resolveClientIp(HttpServletRequest request) {
        return rateLimitService.resolveClientIp(request);
    }

    /**
     * 原子消费一次性防重放 Nonce，首次消费返回 {@code true}，重复提交返回 {@code false}。
     *
     * @param nonce      随机串
     * @param ttlSeconds Nonce 防重放保留时长（秒）
     * @return 首次合法消费返回 {@code true}，重放返回 {@code false}
     */
    private boolean consumeNonceOnce(String nonce, long ttlSeconds) {
        Duration ttl = Duration.ofSeconds(Math.max(30L, ttlSeconds));
        try {
            Boolean inserted = redisTemplate.opsForValue().setIfAbsent(NONCE_KEY_PREFIX + nonce, "1", ttl);
            return Boolean.TRUE.equals(inserted);
        } catch (RuntimeException ex) {
            log.warn("写入 Redis 防重放 Nonce 失败，降级使用本地防重放表：err={}", ex.getMessage());
            long now = System.currentTimeMillis();
            pruneIfOversized(localNonceCache);
            Long existing = localNonceCache.putIfAbsent(nonce, now + ttl.toMillis());
            if (existing == null) {
                return true;
            }
            if (existing <= now) {
                localNonceCache.put(nonce, now + ttl.toMillis());
                return true;
            }
            return false;
        }
    }

    /**
     * 递增指定 IP 在统计窗口内的违规次数。
     *
     * @param clientIp      客户端 IP
     * @param windowSeconds 违规统计窗口（秒）
     * @return 递增后的累计违规次数
     */
    private long incrementStrikeCount(String clientIp, long windowSeconds) {
        String key = STRIKE_KEY_PREFIX + clientIp;
        try {
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redisTemplate.expire(key, Duration.ofSeconds(windowSeconds));
            }
            return count == null ? 1L : count;
        } catch (RuntimeException ex) {
            long now = System.currentTimeMillis();
            if (localStrikeCache.size() >= LOCAL_CACHE_MAX_SIZE) {
                localStrikeCache.entrySet().removeIf(entry -> entry.getValue().expiresAtMs() <= now);
            }
            LocalStrike updated = localStrikeCache.compute(clientIp, (k, old) -> {
                if (old == null || old.expiresAtMs() <= now) {
                    return new LocalStrike(1, now + windowSeconds * 1000L);
                }
                return new LocalStrike(old.count() + 1, old.expiresAtMs());
            });
            return updated.count();
        }
    }

    /**
     * 按历史封禁累犯次数计算指数级递增封禁时长（基础时长 × 2^(n-1)，上限 24 小时）。
     *
     * @param clientIp    客户端 IP
     * @param baseMinutes 基础封禁时长（分钟）
     * @return 实际封禁时长（分钟）
     */
    private long computeEscalatedBanMinutes(String clientIp, long baseMinutes) {
        try {
            String key = BAN_COUNT_KEY_PREFIX + clientIp;
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redisTemplate.expire(key, Duration.ofDays(7));
            }
            long offenseIndex = count == null ? 1L : Math.min(count, 6L);
            long factor = 1L << (offenseIndex - 1L);
            return Math.min(MAX_BAN_MINUTES, baseMinutes * factor);
        } catch (RuntimeException ex) {
            return Math.min(MAX_BAN_MINUTES, baseMinutes);
        }
    }

    /**
     * 判断请求路径是否属于公开列表、目录树或全文检索接口。
     *
     * @param path 规范化后的请求路径
     * @return 属于公开列表或检索接口返回 {@code true}
     */
    private boolean isPublicListOrSearchPath(String path) {
        return path.startsWith("/api/home")
                || "/api/notes/tree".equals(path)
                || path.startsWith("/api/search");
    }

    /**
     * 校验文件读取请求的 Referer 是否来自本站同源或允许的跨域来源列表。
     *
     * @param referer Referer 请求头
     * @param request 当前 HTTP 请求
     * @return 合法来源返回 {@code true}
     */
    private boolean isAllowedReferer(String referer, HttpServletRequest request) {
        try {
            URI refUri = URI.create(referer.trim());
            String refHost = refUri.getHost();
            if (StrUtil.isBlank(refHost)) {
                return false;
            }
            String serverName = request.getServerName();
            if (StrUtil.isNotBlank(serverName) && refHost.equalsIgnoreCase(serverName)) {
                return true;
            }
            String hostHeader = request.getHeader("Host");
            if (StrUtil.isNotBlank(hostHeader)) {
                String cleanHost = StrUtil.subBefore(hostHeader.trim(), ':', false);
                if (refHost.equalsIgnoreCase(cleanHost)) {
                    return true;
                }
            }
            List<String> allowedOrigins = zhigeProperties.getCorsAllowedOrigins();
            if (CollUtil.isNotEmpty(allowedOrigins)) {
                for (String origin : allowedOrigins) {
                    if (StrUtil.isBlank(origin) || "*".equals(origin.trim())) {
                        continue;
                    }
                    URI originUri = URI.create(origin.trim());
                    if (StrUtil.isNotBlank(originUri.getHost()) && refHost.equalsIgnoreCase(originUri.getHost())) {
                        return true;
                    }
                }
            }
            return false;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    /**
     * 尝试解析可选整型查询参数，格式非法或为空时返回 {@code null}。
     *
     * @param raw 原始查询参数值
     * @return 解析得到的整数，或 {@code null}
     */
    private Integer parseOptionalInt(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 清理本地降级缓存中已过期的条目，防止极端场景下内存持续增长。
     *
     * @param map 目标过期时间戳缓存表
     */
    private void pruneIfOversized(Map<String, Long> map) {
        if (map.size() < LOCAL_CACHE_MAX_SIZE) {
            return;
        }
        long now = System.currentTimeMillis();
        map.entrySet().removeIf(entry -> entry.getValue() <= now);
    }
}
