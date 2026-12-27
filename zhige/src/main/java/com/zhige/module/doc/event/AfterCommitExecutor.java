package com.zhige.module.doc.event;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 事务提交后执行器，确保缓存失效、检索索引更新等副作用仅在数据库事务成功提交后触发。
 */
@Component
public class AfterCommitExecutor {

    /**
     * 在当前事务提交后执行指定动作；若当前无活跃事务同步上下文，则立即执行。
     *
     * @param action 待执行的回调任务，为 {@code null} 时直接忽略
     */
    public void execute(Runnable action) {
        if (action == null) {
            return;
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                /**
                 * 在事务提交完成后执行回调任务。
                 */
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
