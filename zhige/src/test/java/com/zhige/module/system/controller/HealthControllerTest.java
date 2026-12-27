package com.zhige.module.system.controller;

import com.zhige.common.exception.GlobalExceptionHandler;
import com.zhige.config.ZhigeProperties;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HealthControllerTest {

    @Test
    void healthEndpointReturnsUnifiedResultWithConfiguredProviders() throws Exception {
        ZhigeProperties properties = new ZhigeProperties();
        properties.setAppName("知阁");
        properties.getSearch().setProvider("meilisearch");
        properties.getStorage().setProvider("s3");

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new HealthController(properties))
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
                .andExpect(jsonPath("$.data.storageProvider").value("s3"))
                .andExpect(jsonPath("$.data.timestamp").isString());
    }
}
