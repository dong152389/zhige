package com.zhige.module.ai.controller;

import com.zhige.common.api.PageVO;
import com.zhige.common.api.Result;
import com.zhige.module.ai.dto.AiChannelDeleteRequest;
import com.zhige.module.ai.dto.AiChannelSaveRequest;
import com.zhige.module.ai.dto.AiChannelToggleRequest;
import com.zhige.module.ai.dto.AiFetchRemoteModelsRequest;
import com.zhige.module.ai.dto.AiModelCatalogLookupRequest;
import com.zhige.module.ai.dto.AiModelConfigSaveRequest;
import com.zhige.module.ai.dto.AiSettingsDTO;
import com.zhige.module.ai.service.AiKnowledgeIndexService;
import com.zhige.module.ai.service.AiModelCatalogService;
import com.zhige.module.ai.service.AiModelConfigService;
import com.zhige.module.ai.service.AiSettingsService;
import com.zhige.module.ai.service.AiUsageService;
import com.zhige.module.ai.vo.AiChannelVO;
import com.zhige.module.ai.vo.AiDocIndexStatusVO;
import com.zhige.module.ai.vo.AiIndexSummaryVO;
import com.zhige.module.ai.vo.AiModelCatalogItemVO;
import com.zhige.module.ai.vo.AiModelCatalogStatusVO;
import com.zhige.module.ai.vo.AiModelConfigVO;
import com.zhige.module.ai.vo.AiModelTestResultVO;
import com.zhige.module.ai.vo.AiRemoteModelsFetchVO;
import com.zhige.module.ai.vo.AiUsageSummaryVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAdmin;
import com.zhige.security.annotation.RequireAuth;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 管理后台 AI 模型、知识库向量索引、Token 用量与限流策略控制器（仅管理员访问）。
 */
@Tag(name = "AI 管理后台", description = "AI 模型、渠道、元数据库、向量索引、用量统计与策略配置接口")
@RestController
@RequestMapping("/api/admin/ai")
@RequireAuth
@RequireAdmin
@RequiredArgsConstructor
public class AiAdminController {

    private final AiModelConfigService modelConfigService;
    private final AiModelCatalogService modelCatalogService;
    private final AiKnowledgeIndexService knowledgeIndexService;
    private final AiUsageService usageService;
    private final AiSettingsService settingsService;

    /**
     * 查询全部 AI 模型配置列表（API Key 脱敏返回）。
     *
     * @return 模型配置视图对象列表
     */
    @Operation(summary = "查询 AI 模型配置列表")
    @GetMapping("/models")
    public Result<List<AiModelConfigVO>> listModels() {
        return Result.ok(modelConfigService.listAllModels());
    }

    /**
     * 新增 AI 模型配置。
     *
     * @param request 模型配置创建参数
     * @return 创建后的模型配置（脱敏）
     */
    @Operation(summary = "新增 AI 模型配置")
    @PostMapping("/models")
    public Result<AiModelConfigVO> createModel(@Valid @RequestBody AiModelConfigSaveRequest request) {
        return Result.ok(modelConfigService.createModel(request));
    }

    /**
     * 更新指定 AI 模型配置。
     *
     * @param id      模型配置 ID
     * @param request 更新参数（apiKey 留空表示保持原有密钥不变）
     * @return 更新后的模型配置（脱敏）
     */
    @Operation(summary = "更新 AI 模型配置")
    @PutMapping("/models/{id}")
    public Result<AiModelConfigVO> updateModel(
            @Parameter(description = "AI 模型配置 ID", example = "1")
            @PathVariable Long id,
            @Valid @RequestBody AiModelConfigSaveRequest request
    ) {
        return Result.ok(modelConfigService.updateModel(id, request));
    }

    /**
     * 删除指定 AI 模型配置。
     *
     * @param id 模型配置 ID
     * @return 空成功响应
     */
    @Operation(summary = "删除 AI 模型配置")
    @DeleteMapping("/models/{id}")
    public Result<Void> deleteModel(
            @Parameter(description = "AI 模型配置 ID", example = "1")
            @PathVariable Long id
    ) {
        modelConfigService.deleteModel(id);
        return Result.ok();
    }

    /**
     * 将指定模型切换为同类型默认主模型。
     *
     * @param id 模型配置 ID
     * @return 空成功响应
     */
    @Operation(summary = "设为同类型默认主模型")
    @PutMapping("/models/{id}/default")
    public Result<Void> setDefaultModel(
            @Parameter(description = "AI 模型配置 ID", example = "1")
            @PathVariable Long id
    ) {
        modelConfigService.setDefaultModel(id);
        return Result.ok();
    }

    /**
     * 测试指定 AI 模型的网络连通性与凭据可用性。
     *
     * @param id 模型配置 ID
     * @return 连通性测试结果
     */
    @Operation(summary = "测试 AI 模型连通性")
    @PostMapping("/models/{id}/test")
    public Result<AiModelTestResultVO> testModel(
            @Parameter(description = "AI 模型配置 ID", example = "1")
            @PathVariable Long id
    ) {
        return Result.ok(modelConfigService.testModel(id, UserContext.requireUserId()));
    }

    /**
     * 拉取指定上游接口地址与凭据对应的全部可用模型列表。
     *
     * @param request 上游模型拉取请求参数
     * @return 拉取到的可用模型元数据列表与耗时
     */
    @Operation(summary = "拉取上游可用模型列表")
    @PostMapping("/models/fetch-remote")
    public Result<AiRemoteModelsFetchVO> fetchRemoteModels(
            @Valid @RequestBody AiFetchRemoteModelsRequest request
    ) {
        return Result.ok(modelConfigService.fetchRemoteModels(request));
    }

    /**
     * 按渠道聚合查询全部 AI 模型配置（参考 New-API 渠道列表视图）。
     *
     * @return 聚合后的 AI 渠道列表
     */
    @Operation(summary = "按渠道聚合查询模型列表")
    @GetMapping("/channels")
    public Result<List<AiChannelVO>> listChannels() {
        return Result.ok(modelConfigService.listChannels());
    }

    /**
     * 原子新增或更新 AI 渠道及其挂载的全部模型配置。
     *
     * @param request 渠道保存请求参数
     * @return 保存后的渠道聚合视图对象
     */
    @Operation(summary = "新增或更新 AI 渠道")
    @PostMapping("/channels/save")
    public Result<AiChannelVO> saveChannel(@Valid @RequestBody AiChannelSaveRequest request) {
        return Result.ok(modelConfigService.saveChannel(request));
    }

    /**
     * 批量启用或停用指定渠道下的全部模型。
     *
     * @param request 渠道启停请求参数
     * @return 空成功响应
     */
    @Operation(summary = "批量启停 AI 渠道")
    @PutMapping("/channels/toggle")
    public Result<Void> toggleChannel(@Valid @RequestBody AiChannelToggleRequest request) {
        modelConfigService.toggleChannel(request);
        return Result.ok();
    }

    /**
     * 批量删除指定渠道及其挂载的全部模型配置。
     *
     * @param request 渠道删除请求参数
     * @return 空成功响应
     */
    @Operation(summary = "批量删除 AI 渠道")
    @PostMapping("/channels/delete")
    public Result<Void> deleteChannel(@Valid @RequestBody AiChannelDeleteRequest request) {
        modelConfigService.deleteChannel(request);
        return Result.ok();
    }

    /**
     * 查询 Models.dev 模型元数据库本地缓存与后台同步状态。
     *
     * @return 元数据库状态视图对象
     */
    @Operation(summary = "查询模型元数据库缓存状态")
    @GetMapping("/catalog/status")
    public Result<AiModelCatalogStatusVO> getCatalogStatus() {
        return Result.ok(modelCatalogService.getStatus());
    }

    /**
     * 触发后台异步同步 Models.dev 模型元数据库（带防重入锁，不阻塞当前请求）。
     *
     * @return 触发后的即时同步状态
     */
    @Operation(summary = "触发模型元数据库异步同步")
    @PostMapping("/catalog/sync")
    public Result<AiModelCatalogStatusVO> syncCatalog() {
        return Result.ok(modelCatalogService.triggerAsyncSync("管理员手动后台同步"));
    }

    /**
     * 批量从本地模型元数据库缓存查询上下文窗口、最大输出与推理能力等参数（纯内存查询，零外部网络请求）。
     *
     * @param request 批量模型查询参数
     * @return 命中的模型名到元数据映射
     */
    @Operation(summary = "批量查询本地模型元数据")
    @PostMapping("/catalog/lookup")
    public Result<Map<String, AiModelCatalogItemVO>> lookupCatalog(
            @Valid @RequestBody AiModelCatalogLookupRequest request
    ) {
        return Result.ok(modelCatalogService.batchLookup(request.getModelNames(), request.getProvider()));
    }

    /**
     * 获取知识库向量索引全局统计概览。
     *
     * @return 索引概览视图对象
     */
    @Operation(summary = "获取知识库向量索引概览")
    @GetMapping("/index/summary")
    public Result<AiIndexSummaryVO> getIndexSummary() {
        return Result.ok(knowledgeIndexService.getIndexSummary());
    }

    /**
     * 分页查询已发布文档的向量索引状态明细。
     *
     * @param page    页码（默认 1）
     * @param size    每页条数（默认 20）
     * @param status  可选状态筛选
     * @param keyword 可选标题/Slug 关键词
     * @return 分页结果
     */
    @Operation(summary = "分页查询文档向量索引状态")
    @GetMapping("/index/docs")
    public Result<PageVO<AiDocIndexStatusVO>> listIndexDocs(
            @Parameter(description = "页码（从 1 开始），默认 1", example = "1")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页条数，默认 20", example = "20")
            @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "可选的向量索引状态筛选条件", example = "INDEXED")
            @RequestParam(required = false) String status,
            @Parameter(description = "可选的文档标题或 Slug 关键词")
            @RequestParam(required = false) String keyword
    ) {
        return Result.ok(knowledgeIndexService.listIndexDocs(page, size, status, keyword));
    }

    /**
     * 触发单篇文档强制重建向量索引。
     *
     * @param docId 目标文档 ID
     * @return 空成功响应
     */
    @Operation(summary = "强制重建单篇文档向量索引")
    @PostMapping("/index/docs/{docId}/reindex")
    public Result<Void> reindexDoc(
            @Parameter(description = "目标文档 ID", example = "1001")
            @PathVariable Long docId
    ) {
        knowledgeIndexService.reindexDoc(docId);
        return Result.ok();
    }

    /**
     * 一键异步全量重建全部已发布文档的向量索引。
     *
     * @return 空成功响应
     */
    @Operation(summary = "异步全量重建向量索引")
    @PostMapping("/index/rebuild-all")
    public Result<Void> rebuildAll() {
        knowledgeIndexService.rebuildAllPublishedDocs();
        return Result.ok();
    }

    /**
     * 获取指定时间窗口内的 AI 调用量与 Token 消耗统计汇总。
     *
     * @param days 统计窗口天数（默认 30）
     * @return 用量统计汇总视图对象
     */
    @Operation(summary = "获取 AI 调用与 Token 用量汇总")
    @GetMapping("/usage/summary")
    public Result<AiUsageSummaryVO> getUsageSummary(
            @Parameter(description = "统计时间窗口天数，默认 30", example = "30")
            @RequestParam(defaultValue = "30") int days
    ) {
        return Result.ok(usageService.getUsageSummary(days));
    }

    /**
     * 获取 AI 全局策略与限流设置。
     *
     * @return 当前生效的策略设置
     */
    @Operation(summary = "获取 AI 全局策略与限流设置")
    @GetMapping("/settings")
    public Result<AiSettingsDTO> getSettings() {
        return Result.ok(settingsService.getSettings());
    }

    /**
     * 更新 AI 全局策略与限流设置。
     *
     * @param request 策略设置更新载荷
     * @return 更新后生效的策略设置
     */
    @Operation(summary = "更新 AI 全局策略与限流设置")
    @PutMapping("/settings")
    public Result<AiSettingsDTO> updateSettings(@Valid @RequestBody AiSettingsDTO request) {
        return Result.ok(settingsService.updateSettings(request));
    }
}
