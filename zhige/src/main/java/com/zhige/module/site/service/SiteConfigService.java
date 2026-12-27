package com.zhige.module.site.service;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.site.dto.UpdateSiteSettingsRequest;
import com.zhige.module.site.entity.SysConfig;
import com.zhige.module.site.mapper.SysConfigMapper;
import com.zhige.module.site.vo.SiteInfoVO;
import com.zhige.module.site.vo.SiteNavLinkVO;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class SiteConfigService {

    public static final String KEY_SITE_TITLE = "site.title";
    public static final String KEY_SITE_TAGLINE = "site.tagline";
    public static final String KEY_UPLOAD_MAX_IMAGE_MB = "upload.max_image_mb";
    public static final String KEY_SITE_NAV_LINKS = "site.nav_links";

    public static final String DEFAULT_SITE_TITLE = "知阁";
    public static final String DEFAULT_SITE_TAGLINE = "沉淀思考，构建清晰优雅的技术笔记与数字花园";
    public static final int DEFAULT_MAX_IMAGE_MB = 10;
    public static final int MAX_NAV_LINKS = 6;
    public static final int MAX_NAV_LINK_TITLE_LENGTH = 24;
    public static final int MAX_NAV_LINK_URL_LENGTH = 512;

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<List<SiteNavLinkVO>> NAV_LINKS_TYPE = new TypeReference<>() {};

    private static final Map<String, String> DEFAULT_DESCRIPTIONS = Map.of(
            KEY_SITE_TITLE, "站点名称",
            KEY_SITE_TAGLINE, "首页副标题标语",
            KEY_UPLOAD_MAX_IMAGE_MB, "单张图片最大上传体积(MB)",
            KEY_SITE_NAV_LINKS, "顶栏自定义外链配置(JSON数组)"
    );

    private final SysConfigMapper sysConfigMapper;
    private final SysUserMapper sysUserMapper;

    public String getValue(String key, String defaultValue) {
        SysConfig config = sysConfigMapper.selectById(key);
        if (config == null || config.getConfigValue() == null) {
            return defaultValue;
        }
        return config.getConfigValue();
    }

    public String getSiteTitle() {
        return StrUtil.blankToDefault(StrUtil.trim(getValue(KEY_SITE_TITLE, DEFAULT_SITE_TITLE)), DEFAULT_SITE_TITLE);
    }

    public String getSiteTagline() {
        String raw = getValue(KEY_SITE_TAGLINE, DEFAULT_SITE_TAGLINE);
        return raw == null ? DEFAULT_SITE_TAGLINE : raw.trim();
    }

    public int getMaxImageMb() {
        String raw = getValue(KEY_UPLOAD_MAX_IMAGE_MB, String.valueOf(DEFAULT_MAX_IMAGE_MB));
        try {
            int mb = Integer.parseInt(StrUtil.trim(raw));
            return (mb >= 1 && mb <= 100) ? mb : DEFAULT_MAX_IMAGE_MB;
        } catch (NumberFormatException ex) {
            return DEFAULT_MAX_IMAGE_MB;
        }
    }

    public List<SiteNavLinkVO> getNavLinks() {
        String raw = getValue(KEY_SITE_NAV_LINKS, "[]");
        if (StrUtil.isBlank(raw)) {
            return List.of();
        }
        try {
            List<SiteNavLinkVO> parsed = JSON_MAPPER.readValue(raw, NAV_LINKS_TYPE);
            if (parsed == null || parsed.isEmpty()) {
                return List.of();
            }
            List<SiteNavLinkVO> sanitized = new ArrayList<>(Math.min(parsed.size(), MAX_NAV_LINKS));
            for (SiteNavLinkVO item : parsed) {
                if (sanitized.size() >= MAX_NAV_LINKS) {
                    break;
                }
                if (item == null) {
                    continue;
                }
                String title = StrUtil.trim(item.getTitle());
                String url = StrUtil.trim(item.getUrl());
                if (StrUtil.isBlank(title) || title.length() > MAX_NAV_LINK_TITLE_LENGTH || !isSafeHttpUrl(url)) {
                    continue;
                }
                sanitized.add(new SiteNavLinkVO(title, url));
            }
            return sanitized.isEmpty() ? List.of() : List.copyOf(sanitized);
        } catch (Exception ex) {
            log.warn("Failed to parse site.nav_links config: {}", ex.getMessage());
            return List.of();
        }
    }

    public SiteInfoVO getSiteInfo() {
        SysUser owner = findPrimaryOwner();
        return SiteInfoVO.builder()
                .title(getSiteTitle())
                .tagline(getSiteTagline())
                .uploadMaxImageMb(getMaxImageMb())
                .ownerNickname(owner == null ? "" : StrUtil.nullToEmpty(owner.getNickname()))
                .ownerAvatarUrl(owner == null ? "" : StrUtil.nullToEmpty(owner.getAvatarUrl()))
                .ownerBio(owner == null ? "" : StrUtil.nullToEmpty(owner.getBio()))
                .navLinks(getNavLinks())
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public SiteInfoVO updateSiteSettings(UpdateSiteSettingsRequest request) {
        String title = StrUtil.trim(request.getTitle());
        if (StrUtil.isBlank(title) || title.length() > 64) {
            throw new BizException(ErrorCode.BAD_REQUEST, "站点名称长度需在 1 到 64 个字符之间");
        }
        upsertConfig(KEY_SITE_TITLE, title);

        if (request.getTagline() != null) {
            String tagline = StrUtil.trim(request.getTagline());
            if (tagline.length() > 256) {
                throw new BizException(ErrorCode.BAD_REQUEST, "站点标语长度不能超过 256 个字符");
            }
            upsertConfig(KEY_SITE_TAGLINE, tagline);
        }

        if (request.getUploadMaxImageMb() != null) {
            int maxImageMb = request.getUploadMaxImageMb();
            if (maxImageMb < 1 || maxImageMb > 100) {
                throw new BizException(ErrorCode.BAD_REQUEST, "upload.max_image_mb 需在 1 到 100 之间");
            }
            upsertConfig(KEY_UPLOAD_MAX_IMAGE_MB, String.valueOf(maxImageMb));
        }

        if (request.getNavLinks() != null) {
            List<SiteNavLinkVO> normalized = validateAndNormalizeNavLinks(request.getNavLinks());
            try {
                upsertConfig(KEY_SITE_NAV_LINKS, JSON_MAPPER.writeValueAsString(normalized));
            } catch (Exception ex) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "顶栏外链配置序列化失败");
            }
        }

        return getSiteInfo();
    }

    private List<SiteNavLinkVO> validateAndNormalizeNavLinks(List<SiteNavLinkVO> navLinks) {
        if (navLinks.size() > MAX_NAV_LINKS) {
            throw new BizException(ErrorCode.BAD_REQUEST, "顶栏外链最多支持 " + MAX_NAV_LINKS + " 个");
        }
        List<SiteNavLinkVO> normalized = new ArrayList<>(navLinks.size());
        for (SiteNavLinkVO item : navLinks) {
            if (item == null) {
                throw new BizException(ErrorCode.BAD_REQUEST, "顶栏外链项不能为空");
            }
            String title = StrUtil.trim(item.getTitle());
            if (StrUtil.isBlank(title) || title.length() > MAX_NAV_LINK_TITLE_LENGTH) {
                throw new BizException(ErrorCode.BAD_REQUEST, "顶栏外链名称长度需在 1 到 " + MAX_NAV_LINK_TITLE_LENGTH + " 个字符之间");
            }
            String url = StrUtil.trim(item.getUrl());
            if (!isSafeHttpUrl(url)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "顶栏外链 URL 必须以 http:// 或 https:// 开头且不超过 " + MAX_NAV_LINK_URL_LENGTH + " 个字符");
            }
            normalized.add(new SiteNavLinkVO(title, url));
        }
        return normalized;
    }

    private static boolean isSafeHttpUrl(String url) {
        if (StrUtil.isBlank(url) || url.length() > MAX_NAV_LINK_URL_LENGTH) {
            return false;
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return false;
        }
        int schemeEnd = url.indexOf("://") + 3;
        String afterScheme = url.substring(schemeEnd);
        return StrUtil.isNotBlank(afterScheme) && !afterScheme.startsWith("/");
    }

    private void upsertConfig(String key, String value) {
        SysConfig existing = sysConfigMapper.selectById(key);
        if (existing == null) {
            sysConfigMapper.insert(SysConfig.builder()
                    .configKey(key)
                    .configValue(value)
                    .description(DEFAULT_DESCRIPTIONS.getOrDefault(key, ""))
                    .build());
        } else {
            sysConfigMapper.updateById(SysConfig.builder()
                    .configKey(key)
                    .configValue(value)
                    .description(existing.getDescription())
                    .build());
        }
    }

    private SysUser findPrimaryOwner() {
        return sysUserMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getRole, "ADMIN")
                .eq(SysUser::getStatus, 1)
                .orderByAsc(SysUser::getId)
                .last("LIMIT 1"));
    }
}
