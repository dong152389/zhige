package com.zhige.module.ai.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.module.ai.constant.AiConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Embedding 向量模型请求速率平滑节流器（按模型维度控制 RPM 间隔与 429 冷却期）。
 * <p>
 * 采用单调时钟平滑放行策略：空闲时的首次调用零等待，连续批量索引调用严格按
 * {@code ceil(60_000 / rpm)} 毫秒错峰执行；当上游返回 HTTP 429 时可通过 {@link #penalize(String, long)}
 * 将全局冷却窗口向后顺延，避免多任务撞车引发雪崩限流。
 */
@Slf4j
@Component
public class AiEmbeddingPacer {

    private final ConcurrentHashMap<String, Object> locks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> nextAllowedNanos = new ConcurrentHashMap<>();

    /**
     * 按指定模型标识与 RPM 上限获取一次发送许可，必要时平滑等待至下一可用时间槽。
     *
     * @param modelKey 模型限流隔离键（如配置 ID 或模型标识）
     * @param rpm      允许的每分钟最大请求数（小于等于 0 时回退系统默认值）
     * @throws InterruptedException 等待期间线程被中断时抛出
     */
    public void acquire(String modelKey, int rpm) throws InterruptedException {
        int safeRpm = rpm > 0 ? Math.min(rpm, 600) : AiConstants.DEFAULT_EMBEDDING_RPM;
        long intervalMs = (long) Math.ceil(60_000.0 / safeRpm);
        long intervalNanos = TimeUnit.MILLISECONDS.toNanos(intervalMs);
        String key = StrUtil.blankToDefault(modelKey, "default");
        Object lock = locks.computeIfAbsent(key, ignored -> new Object());

        long waitNanos;
        synchronized (lock) {
            long now = System.nanoTime();
            long scheduled = nextAllowedNanos.getOrDefault(key, now);
            long permitTime = Math.max(now, scheduled);
            nextAllowedNanos.put(key, permitTime + intervalNanos);
            waitNanos = permitTime - now;
        }

        if (waitNanos > 0L) {
            long waitMs = TimeUnit.NANOSECONDS.toMillis(waitNanos);
            if (waitMs >= 500L) {
                log.debug("Embedding 节流平滑等待 {} ms（modelKey={}, rpm={}）", waitMs, key, safeRpm);
            }
            sleepNanos(waitNanos);
        }
    }

    /**
     * 当上游返回 HTTP 429 限流时，强制将该模型的下一次放行时间推迟指定冷却时长。
     *
     * @param modelKey  模型限流隔离键
     * @param backoffMs 冷却等待时长（毫秒）
     */
    public void penalize(String modelKey, long backoffMs) {
        if (backoffMs <= 0L) {
            return;
        }
        String key = StrUtil.blankToDefault(modelKey, "default");
        Object lock = locks.computeIfAbsent(key, ignored -> new Object());
        long target = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(backoffMs);
        synchronized (lock) {
            long current = nextAllowedNanos.getOrDefault(key, 0L);
            if (target > current) {
                nextAllowedNanos.put(key, target);
            }
        }
    }

    /**
     * 按纳秒精度休眠当前线程（供单元测试可覆写或平滑等待）。
     *
     * @param nanos 需休眠的纳秒数
     * @throws InterruptedException 线程被中断时抛出
     */
    protected void sleepNanos(long nanos) throws InterruptedException {
        long millis = nanos / 1_000_000L;
        int extraNanos = (int) (nanos % 1_000_000L);
        Thread.sleep(millis, extraNanos);
    }
}
