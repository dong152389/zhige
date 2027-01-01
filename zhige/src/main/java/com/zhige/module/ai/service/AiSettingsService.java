package com.zhige.module.ai.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.ai.constant.AiConstants;
import com.zhige.module.ai.dto.AiSettingsDTO;
import com.zhige.module.site.entity.SysConfig;
import com.zhige.module.site.mapper.SysConfigMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * AI 全局策略与限流配置服务，基于现有 {@code sys_config} 表完成键值持久化。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiSettingsService {

    private static final Map<String, String> DESCRIPTIONS = Map.ofEntries(
            Map.entry(AiConstants.CFG_ENABLED, "是否启用门户 AI 知识库问答助手"),
            Map.entry(AiConstants.CFG_SYSTEM_PROMPT_EXTRA, "AI 问答附加系统提示词指令(不超过500字)"),
            Map.entry(AiConstants.CFG_TOP_K, "知识库混合检索返回的最大分块数"),
            Map.entry(AiConstants.CFG_MIN_SCORE, "知识库向量检索最低相似度阈值"),
            Map.entry(AiConstants.CFG_MAX_REACT_STEPS, "AgentScope 全库问答最大推理工具调用步数"),
            Map.entry(AiConstants.CFG_FULL_DOC_CHAR_LIMIT, "当前文章模式直喂全文的最大字符阈值"),
            Map.entry(AiConstants.CFG_RATE_LIMIT_PER_MINUTE, "普通用户每分钟 AI 提问最大次数"),
            Map.entry(AiConstants.CFG_RATE_LIMIT_PER_DAY, "普通用户每日 AI 提问最大次数"),
            Map.entry(AiConstants.CFG_ADMIN_RATE_LIMIT_EXEMPT, "管理员是否豁免 AI 提问频率限流"),
            Map.entry(AiConstants.CFG_QUERY_REWRITE_ENABLED, "是否开启全库多轮追问指代消解改写"),
            Map.entry(AiConstants.CFG_EMBEDDING_RPM, "Embedding 向量接口每分钟最大请求数(RPM)节流上限")
    );

    private final SysConfigMapper sysConfigMapper;

    /**
     * 读取当前生效的全部 AI 策略与限流参数，缺失或非法配置项自动回退安全默认值。
     *
     * @return AI 策略配置对象
     */
    public AiSettingsDTO getSettings() {
        return AiSettingsDTO.builder()
                .enabled(getBoolean(AiConstants.CFG_ENABLED, true))
                .extraSystemPrompt(StrUtil.nullToEmpty(getString(AiConstants.CFG_SYSTEM_PROMPT_EXTRA, "")))
                .topK(clampInt(getInt(AiConstants.CFG_TOP_K, AiConstants.DEFAULT_TOP_K), 1, 20))
                .minSimilarity(clampDouble(getDouble(AiConstants.CFG_MIN_SCORE, AiConstants.DEFAULT_MIN_SCORE), 0.0, 1.0))
                .maxAgentSteps(clampInt(getInt(AiConstants.CFG_MAX_REACT_STEPS, AiConstants.DEFAULT_MAX_REACT_STEPS), 1, 10))
                .directDocMaxChars(clampInt(getInt(AiConstants.CFG_FULL_DOC_CHAR_LIMIT, AiConstants.DEFAULT_FULL_DOC_CHAR_LIMIT), 1000, 100000))
                .enableQueryRewrite(getBoolean(AiConstants.CFG_QUERY_REWRITE_ENABLED, true))
                .userRateLimitPerMinute(clampInt(getInt(AiConstants.CFG_RATE_LIMIT_PER_MINUTE, AiConstants.DEFAULT_RATE_LIMIT_PER_MINUTE), 1, 120))
                .userRateLimitPerDay(clampInt(getInt(AiConstants.CFG_RATE_LIMIT_PER_DAY, AiConstants.DEFAULT_RATE_LIMIT_PER_DAY), 1, 10000))
                .adminExemptRateLimit(getBoolean(AiConstants.CFG_ADMIN_RATE_LIMIT_EXEMPT, true))
                .embeddingRpm(clampInt(getInt(AiConstants.CFG_EMBEDDING_RPM, AiConstants.DEFAULT_EMBEDDING_RPM), 1, 600))
                .build();
    }

    /**
     * 校验并保存 AI 全局策略与限流参数。
     *
     * @param request 更新后的策略配置对象
     * @return 保存后实际生效的配置对象
     * @throws BizException 参数为空或越界时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public AiSettingsDTO updateSettings(AiSettingsDTO request) {
        if (request == null) {
            throw new BizException(ErrorCodeConstants.AI_SETTINGS_INVALID);
        }
        String extraPrompt = StrUtil.trimToEmpty(request.getExtraSystemPrompt());
        if (extraPrompt.length() > AiConstants.MAX_EXTRA_SYSTEM_PROMPT_LENGTH) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_SETTINGS_INVALID, "附加系统提示词不能超过 500 个字符"));
        }
        if (request.getTopK() < 1 || request.getTopK() > 20) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_SETTINGS_INVALID, "topK 需在 1 到 20 之间"));
        }
        if (request.getMinSimilarity() < 0.0 || request.getMinSimilarity() > 1.0) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_SETTINGS_INVALID, "最低相似度阈值需在 0 到 1 之间"));
        }
        if (request.getMaxAgentSteps() < 1 || request.getMaxAgentSteps() > 10) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_SETTINGS_INVALID, "Agent 最大步数需在 1 到 10 之间"));
        }
        if (request.getDirectDocMaxChars() < 1000 || request.getDirectDocMaxChars() > 100000) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_SETTINGS_INVALID, "单篇直喂字符上限需在 1000 到 100000 之间"));
        }
        if (request.getUserRateLimitPerMinute() < 1 || request.getUserRateLimitPerMinute() > 120) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_SETTINGS_INVALID, "每分钟限流次数需在 1 到 120 之间"));
        }
        if (request.getUserRateLimitPerDay() < 1 || request.getUserRateLimitPerDay() > 10000) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_SETTINGS_INVALID, "每日限流次数需在 1 到 10000 之间"));
        }

        int embeddingRpm = request.getEmbeddingRpm() == null
                ? AiConstants.DEFAULT_EMBEDDING_RPM
                : request.getEmbeddingRpm();
        if (embeddingRpm < 1 || embeddingRpm > 600) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_SETTINGS_INVALID, "向量模型 RPM 上限需在 1 到 600 之间"));
        }

        upsertConfig(AiConstants.CFG_ENABLED, String.valueOf(request.isEnabled()));
        upsertConfig(AiConstants.CFG_SYSTEM_PROMPT_EXTRA, extraPrompt);
        upsertConfig(AiConstants.CFG_TOP_K, String.valueOf(request.getTopK()));
        upsertConfig(AiConstants.CFG_MIN_SCORE, String.valueOf(request.getMinSimilarity()));
        upsertConfig(AiConstants.CFG_MAX_REACT_STEPS, String.valueOf(request.getMaxAgentSteps()));
        upsertConfig(AiConstants.CFG_FULL_DOC_CHAR_LIMIT, String.valueOf(request.getDirectDocMaxChars()));
        upsertConfig(AiConstants.CFG_QUERY_REWRITE_ENABLED, String.valueOf(request.isEnableQueryRewrite()));
        upsertConfig(AiConstants.CFG_RATE_LIMIT_PER_MINUTE, String.valueOf(request.getUserRateLimitPerMinute()));
        upsertConfig(AiConstants.CFG_RATE_LIMIT_PER_DAY, String.valueOf(request.getUserRateLimitPerDay()));
        upsertConfig(AiConstants.CFG_ADMIN_RATE_LIMIT_EXEMPT, String.valueOf(request.isAdminExemptRateLimit()));
        upsertConfig(AiConstants.CFG_EMBEDDING_RPM, String.valueOf(embeddingRpm));
        log.info("已更新 AI 全局策略配置：enabled={}, topK={}, maxSteps={}, rateLimit={}/min {}/day, embeddingRpm={}",
                request.isEnabled(), request.getTopK(), request.getMaxAgentSteps(),
                request.getUserRateLimitPerMinute(), request.getUserRateLimitPerDay(), embeddingRpm);
        return getSettings();
    }

    /**
     * 读取字符串配置值。
     *
     * @param key          配置键
     * @param defaultValue 默认值
     * @return 配置值或默认值
     */
    private String getString(String key, String defaultValue) {
        SysConfig config = sysConfigMapper.selectById(key);
        return config == null || config.getConfigValue() == null ? defaultValue : config.getConfigValue();
    }

    /**
     * 读取布尔配置值。
     *
     * @param key          配置键
     * @param defaultValue 默认值
     * @return 解析后的布尔值
     */
    private boolean getBoolean(String key, boolean defaultValue) {
        String raw = getString(key, null);
        if (StrUtil.isBlank(raw)) {
            return defaultValue;
        }
        return Boolean.parseBoolean(raw.trim());
    }

    /**
     * 读取整型配置值。
     *
     * @param key          配置键
     * @param defaultValue 默认值
     * @return 解析后的整数
     */
    private int getInt(String key, int defaultValue) {
        String raw = getString(key, null);
        if (StrUtil.isBlank(raw)) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return defaultValue;
        }
    }

    /**
     * 读取浮点配置值。
     *
     * @param key          配置键
     * @param defaultValue 默认值
     * @return 解析后的浮点数
     */
    private double getDouble(String key, double defaultValue) {
        String raw = getString(key, null);
        if (StrUtil.isBlank(raw)) {
            return defaultValue;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException ex) {
            return defaultValue;
        }
    }

    /**
     * 新增或更新单条 {@code sys_config} 记录。
     *
     * @param key   配置键
     * @param value 配置值
     */
    private void upsertConfig(String key, String value) {
        SysConfig existing = sysConfigMapper.selectById(key);
        if (existing == null) {
            sysConfigMapper.insert(SysConfig.builder()
                    .configKey(key)
                    .configValue(value)
                    .description(DESCRIPTIONS.getOrDefault(key, ""))
                    .build());
        } else {
            sysConfigMapper.updateById(SysConfig.builder()
                    .configKey(key)
                    .configValue(value)
                    .description(existing.getDescription())
                    .build());
        }
    }

    /**
     * 将整数限制在指定闭区间内。
     *
     * @param value 待裁剪值
     * @param min   最小值
     * @param max   最大值
     * @return 区间内的整数值
     */
    private int clampInt(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    /**
     * 将浮点数限制在指定闭区间内。
     *
     * @param value 待裁剪值
     * @param min   最小值
     * @param max   最大值
     * @return 区间内的浮点值
     */
    private double clampDouble(double value, double min, double max) {
        return Math.min(Math.max(value, min), max);
    }
}
