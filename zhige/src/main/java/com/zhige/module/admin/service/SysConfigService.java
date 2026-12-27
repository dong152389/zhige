package com.zhige.module.admin.service;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.admin.dto.UpdateConfigRequest;
import com.zhige.module.admin.entity.SysConfig;
import com.zhige.module.admin.mapper.SysConfigMapper;
import com.zhige.module.admin.vo.SysConfigVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SysConfigService {

    public static final String KEY_REGISTRATION_ENABLED = "registration.enabled";
    public static final String KEY_UPLOAD_MAX_IMAGE_MB = "upload.max_image_mb";

    private static final Map<String, String> DEFAULT_DESCRIPTIONS = Map.of(
            KEY_REGISTRATION_ENABLED, "是否开放新用户注册",
            KEY_UPLOAD_MAX_IMAGE_MB, "单张图片最大上传体积(MB)"
    );

    private final SysConfigMapper sysConfigMapper;

    public String getValue(String key, String defaultValue) {
        SysConfig config = sysConfigMapper.selectById(key);
        if (config == null || config.getConfigValue() == null) {
            return defaultValue;
        }
        return config.getConfigValue();
    }

    public boolean isRegistrationEnabled() {
        String raw = getValue(KEY_REGISTRATION_ENABLED, "true");
        return !"false".equalsIgnoreCase(StrUtil.trim(raw));
    }

    public int getMaxImageMb() {
        String raw = getValue(KEY_UPLOAD_MAX_IMAGE_MB, "10");
        try {
            int mb = Integer.parseInt(StrUtil.trim(raw));
            return (mb >= 1 && mb <= 100) ? mb : 10;
        } catch (NumberFormatException ex) {
            return 10;
        }
    }

    public List<SysConfigVO> listAll() {
        List<SysConfig> list = sysConfigMapper.selectList(new LambdaQueryWrapper<SysConfig>()
                .orderByAsc(SysConfig::getConfigKey));
        return list.stream().map(SysConfigVO::fromEntity).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public List<SysConfigVO> updateConfigs(UpdateConfigRequest request) {
        for (UpdateConfigRequest.ConfigItem item : request.getConfigs()) {
            String key = StrUtil.trim(item.getConfigKey());
            String normalizedValue = validateAndNormalize(key, item.getConfigValue());

            SysConfig existing = sysConfigMapper.selectById(key);
            if (existing == null) {
                SysConfig created = SysConfig.builder()
                        .configKey(key)
                        .configValue(normalizedValue)
                        .description(DEFAULT_DESCRIPTIONS.getOrDefault(key, ""))
                        .build();
                sysConfigMapper.insert(created);
            } else {
                SysConfig update = SysConfig.builder()
                        .configKey(key)
                        .configValue(normalizedValue)
                        .description(existing.getDescription())
                        .build();
                sysConfigMapper.updateById(update);
            }
        }
        return listAll();
    }

    private String validateAndNormalize(String key, String rawValue) {
        String value = StrUtil.trim(rawValue);
        if (KEY_REGISTRATION_ENABLED.equals(key)) {
            String lower = value.toLowerCase(Locale.ROOT);
            if (!"true".equals(lower) && !"false".equals(lower)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "registration.enabled 仅允许 true 或 false");
            }
            return lower;
        }
        if (KEY_UPLOAD_MAX_IMAGE_MB.equals(key)) {
            try {
                int mb = Integer.parseInt(value);
                if (mb < 1 || mb > 100) {
                    throw new BizException(ErrorCode.BAD_REQUEST, "upload.max_image_mb 需在 1 到 100 之间");
                }
                return String.valueOf(mb);
            } catch (NumberFormatException ex) {
                throw new BizException(ErrorCode.BAD_REQUEST, "upload.max_image_mb 必须为整数");
            }
        }
        throw new BizException(ErrorCode.BAD_REQUEST, "不支持的系统配置项: " + key);
    }
}
