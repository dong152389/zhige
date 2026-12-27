package com.zhige.module.system.controller;

import cn.hutool.core.date.DateUtil;
import com.zhige.common.api.Result;
import com.zhige.config.ZhigeProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class HealthController {

    private final ZhigeProperties zhigeProperties;

    @GetMapping("/health")
    public Result<Map<String, Object>> health() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("app", zhigeProperties.getAppName());
        payload.put("status", "UP");
        payload.put("searchProvider", zhigeProperties.getSearch().getProvider());
        payload.put("storageProvider", zhigeProperties.getStorage().getProvider());
        payload.put("timestamp", DateUtil.now());
        return Result.ok(payload);
    }
}
