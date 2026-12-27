package com.zhige.module.recycle.job;

import com.zhige.module.recycle.constant.RecycleConstants;
import com.zhige.module.recycle.service.RecycleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RecycleCleanupJob {

    private final RecycleService recycleService;

    @Scheduled(cron = "0 0 3 * * ?")
    public void cleanupExpiredItems() {
        long cutoffTs = System.currentTimeMillis() - RecycleConstants.RETENTION_MILLIS;
        int purgedCount = recycleService.purgeExpiredItems(cutoffTs);
        if (purgedCount > 0) {
            log.info("Recycle bin scheduled cleanup completed: purged {} expired items (cutoffTs={})",
                    purgedCount, cutoffTs);
        }
    }
}
