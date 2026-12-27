package com.zhige.module.recycle.job;

import com.zhige.module.recycle.constant.RecycleConstants;
import com.zhige.module.recycle.service.RecycleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 回收站定时清理任务，定期物理删除已超过保留期的节点数据。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecycleCleanupJob {

    private final RecycleService recycleService;

    /**
     * 每日凌晨 3 点执行一次回收站过期条目清理，彻底删除早于保留截止时间戳的节点。
     */
    @Scheduled(cron = "0 0 3 * * ?")
    public void cleanupExpiredItems() {
        long cutoffTs = System.currentTimeMillis() - RecycleConstants.RETENTION_MILLIS;
        int purgedCount = recycleService.purgeExpiredItems(cutoffTs);
        if (purgedCount > 0) {
            log.info("回收站定时清理完成：共彻底清除 {} 条过期节点（cutoffTs={}）",
                    purgedCount, cutoffTs);
        }
    }
}
