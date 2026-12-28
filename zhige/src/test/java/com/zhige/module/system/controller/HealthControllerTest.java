package com.zhige.module.system.controller;

import com.zhige.common.exception.GlobalExceptionHandler;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.file.service.FileConfigService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 系统健康检查接口单元测试。
 */
class HealthControllerTest {

    /**
     * 验证健康检查接口返回动态主存储类型与配置的检索策略。
     */
    @Test
    void healthEndpointReturnsUnifiedResultWithDynamicStorageProvider() throws Exception {
        ZhigeProperties properties = new ZhigeProperties();
        properties.setAppName("知阁");
        properties.getSearch().setProvider("meilisearch");

        FileConfigService fileConfigService = mock(FileConfigService.class);
        when(fileConfigService.getMasterStorageType()).thenReturn("S3");

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new HealthController(properties, fileConfigService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("ok"))
                .andExpect(jsonPath("$.timestamp").isNumber())
                .andExpect(jsonPath("$.data.app").value("知阁"))
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.data.searchProvider").value("meilisearch"))
                .andExpect(jsonPath("$.data.storageProvider").value("S3"))
                .andExpect(jsonPath("$.data.timestamp").isString());
    }
}
