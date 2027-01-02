package com.zhige.module.system.controller;

import cn.hutool.core.date.DateUtil;
import com.zhige.common.api.Result;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.file.service.FileConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 系统健康检查接口控制器。
 */
@Tag(name = "系统探活", description = "服务运行状态与基础能力摘要接口")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class HealthController {

    private final ZhigeProperties zhigeProperties;
    private final FileConfigService fileConfigService;

    /**
     * 返回服务运行状态及当前启用的检索策略与动态主文件存储类型摘要。
     *
     * @return 包含应用名称、状态、提供方信息及时间戳的响应
     */
    @Operation(summary = "系统健康检查")
    @GetMapping("/health")
    public Result<Map<String, Object>> health() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("app", zhigeProperties.getAppName());
        payload.put("status", "UP");
        payload.put("searchProvider", zhigeProperties.getSearch().getProvider());
        payload.put("storageProvider", fileConfigService.getMasterStorageType());
        payload.put("timestamp", DateUtil.now());
        return Result.ok(payload);
    }
}
