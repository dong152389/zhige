package com.zhige.module.ai.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.ai.entity.AiModelConfig;
import com.zhige.module.ai.entity.AiUsageLog;
import com.zhige.module.ai.enums.AiScene;
import com.zhige.module.ai.mapper.AiModelConfigMapper;
import com.zhige.module.ai.mapper.AiUsageLogMapper;
import com.zhige.module.ai.vo.AiDailyUsageItemVO;
import com.zhige.module.ai.vo.AiModelUsageItemVO;
import com.zhige.module.ai.vo.AiSceneUsageItemVO;
import com.zhige.module.ai.vo.AiUsageSummaryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 调用日志与 Token 用量统计服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiUsageService {

    private final AiUsageLogMapper aiUsageLogMapper;
    private final AiModelConfigMapper aiModelConfigMapper;

    /**
     * 安全记录单次 AI 模型调用的 Token 消耗；写入失败时仅输出告警日志，不中断主流程。
     *
     * @param userId           触发用户 ID（系统任务传 0 或 null）
     * @param scene            业务调用场景
     * @param modelConfigId    模型配置 ID
     * @param modelName        模型标识名称快照
     * @param promptTokens     输入 Token 数
     * @param completionTokens 输出 Token 数
     * @param totalTokens      总 Token 数
     */
    public void recordUsage(
            Long userId,
            AiScene scene,
            Long modelConfigId,
            String modelName,
            int promptTokens,
            int completionTokens,
            int totalTokens
    ) {
        try {
            int safePrompt = Math.max(0, promptTokens);
            int safeCompletion = Math.max(0, completionTokens);
            int safeTotal = totalTokens > 0 ? totalTokens : (safePrompt + safeCompletion);
            aiUsageLogMapper.insert(AiUsageLog.builder()
                    .userId(userId == null ? 0L : userId)
                    .scene(scene == null ? AiScene.CHAT.name() : scene.name())
                    .modelConfigId(modelConfigId)
                    .modelName(StrUtil.maxLength(StrUtil.nullToEmpty(modelName), 128))
                    .promptTokens(safePrompt)
                    .completionTokens(safeCompletion)
                    .totalTokens(safeTotal)
                    .createdAt(LocalDateTime.now())
                    .build());
        } catch (Exception ex) {
            log.warn("写入 AI Token 用量明细失败：scene={}, model={}, err={}", scene, modelName, ex.getMessage());
        }
    }

    /**
     * 汇总今日、近 7 天、近 30 天及指定统计窗口内的 AI Token 消耗与请求分布。
     *
     * @param days 统计窗口天数（限制在 1 到 365 之间）
     * @return 用量统计汇总视图对象
     */
    public AiUsageSummaryVO getUsageSummary(int days) {
        int safeDays = Math.min(Math.max(days, 1), 365);
        LocalDate today = LocalDate.now();
        LocalDate start30d = today.minusDays(29);
        LocalDate startPeriod = today.minusDays(safeDays - 1L);
        LocalDate fetchStart = startPeriod.isBefore(start30d) ? startPeriod : start30d;
        LocalDateTime fetchStartTime = fetchStart.atStartOfDay();

        List<AiUsageLog> logs = aiUsageLogMapper.selectList(new LambdaQueryWrapperX<AiUsageLog>()
                .ge(AiUsageLog::getCreatedAt, fetchStartTime)
                .orderByAsc(AiUsageLog::getCreatedAt));
        if (logs == null) {
            logs = List.of();
        }

        Map<Long, AiModelConfig> modelMap = loadModelMap();
        long todayTokens = 0L;
        long todayRequests = 0L;
        long last7dTokens = 0L;
        long last7dRequests = 0L;
        long last30dTokens = 0L;
        long last30dRequests = 0L;
        long periodTokens = 0L;
        long periodRequests = 0L;

        LocalDate start7d = today.minusDays(6);
        Map<LocalDate, long[]> dailyBuckets = new LinkedHashMap<>();
        for (int i = 0; i < safeDays; i++) {
            dailyBuckets.put(startPeriod.plusDays(i), new long[4]);
        }
        Map<String, AiModelUsageItemVO> modelBuckets = new HashMap<>();
        Map<String, AiSceneUsageItemVO> sceneBuckets = new HashMap<>();

        for (AiUsageLog item : logs) {
            if (item == null || item.getCreatedAt() == null) {
                continue;
            }
            LocalDate date = item.getCreatedAt().toLocalDate();
            long prompt = item.getPromptTokens() == null ? 0L : item.getPromptTokens();
            long completion = item.getCompletionTokens() == null ? 0L : item.getCompletionTokens();
            long total = item.getTotalTokens() == null ? (prompt + completion) : item.getTotalTokens();

            if (!date.isBefore(today)) {
                todayTokens += total;
                todayRequests++;
            }
            if (!date.isBefore(start7d)) {
                last7dTokens += total;
                last7dRequests++;
            }
            if (!date.isBefore(start30d)) {
                last30dTokens += total;
                last30dRequests++;
            }
            if (date.isBefore(startPeriod)) {
                continue;
            }

            periodTokens += total;
            periodRequests++;

            long[] dayStat = dailyBuckets.get(date);
            if (dayStat != null) {
                dayStat[0]++;
                dayStat[1] += prompt;
                dayStat[2] += completion;
                dayStat[3] += total;
            }

            String modelKey = (item.getModelConfigId() == null ? "0" : item.getModelConfigId())
                    + "|" + StrUtil.nullToEmpty(item.getModelName());
            AiModelConfig config = item.getModelConfigId() == null ? null : modelMap.get(item.getModelConfigId());
            AiModelUsageItemVO modelStat = modelBuckets.computeIfAbsent(modelKey, ignored -> AiModelUsageItemVO.builder()
                    .modelConfigId(item.getModelConfigId() == null ? null : String.valueOf(item.getModelConfigId()))
                    .modelName(StrUtil.blankToDefault(item.getModelName(), "未知模型"))
                    .provider(config == null ? null : config.getProvider())
                    .modelType(config == null ? null : config.getModelType())
                    .build());
            modelStat.setRequestCount(modelStat.getRequestCount() + 1);
            modelStat.setPromptTokens(modelStat.getPromptTokens() + prompt);
            modelStat.setCompletionTokens(modelStat.getCompletionTokens() + completion);
            modelStat.setTotalTokens(modelStat.getTotalTokens() + total);

            String sceneCode = StrUtil.blankToDefault(item.getScene(), AiScene.CHAT.name()).toUpperCase();
            AiSceneUsageItemVO sceneStat = sceneBuckets.computeIfAbsent(sceneCode, code -> AiSceneUsageItemVO.builder()
                    .scene(code)
                    .sceneLabel(AiScene.labelOf(code))
                    .build());
            sceneStat.setRequestCount(sceneStat.getRequestCount() + 1);
            sceneStat.setPromptTokens(sceneStat.getPromptTokens() + prompt);
            sceneStat.setCompletionTokens(sceneStat.getCompletionTokens() + completion);
            sceneStat.setTotalTokens(sceneStat.getTotalTokens() + total);
        }

        List<AiDailyUsageItemVO> dailyTrend = new ArrayList<>(dailyBuckets.size());
        for (Map.Entry<LocalDate, long[]> entry : dailyBuckets.entrySet()) {
            long[] stat = entry.getValue();
            dailyTrend.add(AiDailyUsageItemVO.builder()
                    .date(entry.getKey().toString())
                    .requestCount(stat[0])
                    .promptTokens(stat[1])
                    .completionTokens(stat[2])
                    .totalTokens(stat[3])
                    .build());
        }

        List<AiModelUsageItemVO> byModel = new ArrayList<>(modelBuckets.values());
        byModel.sort(Comparator.comparingLong(AiModelUsageItemVO::getTotalTokens).reversed());

        List<AiSceneUsageItemVO> byScene = new ArrayList<>(sceneBuckets.values());
        byScene.sort(Comparator.comparingLong(AiSceneUsageItemVO::getTotalTokens).reversed());

        return AiUsageSummaryVO.builder()
                .days(safeDays)
                .todayTokens(todayTokens)
                .todayRequests(todayRequests)
                .last7dTokens(last7dTokens)
                .last7dRequests(last7dRequests)
                .last30dTokens(last30dTokens)
                .last30dRequests(last30dRequests)
                .periodTokens(periodTokens)
                .periodRequests(periodRequests)
                .dailyTrend(dailyTrend)
                .byModel(byModel)
                .byScene(byScene)
                .build();
    }

    /**
     * 加载模型配置 ID 到实体的映射，用于补全用量统计中的供应商与模型类型展示信息。
     *
     * @return 模型配置映射表
     */
    private Map<Long, AiModelConfig> loadModelMap() {
        List<AiModelConfig> configs = aiModelConfigMapper.selectList(new LambdaQueryWrapperX<>());
        if (CollUtil.isEmpty(configs)) {
            return Map.of();
        }
        Map<Long, AiModelConfig> map = new HashMap<>(configs.size());
        for (AiModelConfig config : configs) {
            if (config.getId() != null) {
                map.put(config.getId(), config);
            }
        }
        return map;
    }
}
