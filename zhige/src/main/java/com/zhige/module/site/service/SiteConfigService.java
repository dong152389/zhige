package com.zhige.module.site.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 站点全局配置业务服务，负责读写 {@code sys_config} 配置项、安全校验顶栏外链并聚合站长公开资料。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SiteConfigService {

    /** 站点名称配置键。 */
    public static final String KEY_SITE_TITLE = "site.title";
    /** 站点标语配置键。 */
    public static final String KEY_SITE_TAGLINE = "site.tagline";
    /** 单张图片上传体积上限配置键（单位 MB）。 */
    public static final String KEY_UPLOAD_MAX_IMAGE_MB = "upload.max_image_mb";
    /** 顶栏自定义外链 JSON 配置键。 */
    public static final String KEY_SITE_NAV_LINKS = "site.nav_links";
    /** 顶栏自定义专题展示与排序 JSON 配置键（留空表示自动跟随目录树）。 */
    public static final String KEY_SITE_NAV_SECTIONS = "site.nav_sections";

    /** 默认站点名称。 */
    public static final String DEFAULT_SITE_TITLE = "知阁";
    /** 默认站点标语。 */
    public static final String DEFAULT_SITE_TAGLINE = "沉淀思考，构建清晰优雅的技术笔记与数字花园";
    /** 默认单张图片上传上限（MB）。 */
    public static final int DEFAULT_MAX_IMAGE_MB = 10;
    /** 顶栏自定义外链最大数量。 */
    public static final int MAX_NAV_LINKS = 6;
    /** 顶栏外链名称最大字符数。 */
    public static final int MAX_NAV_LINK_TITLE_LENGTH = 24;
    /** 顶栏外链 URL 最大字符数。 */
    public static final int MAX_NAV_LINK_URL_LENGTH = 512;
    /** 顶栏自定义专题最大数量。 */
    public static final int MAX_NAV_SECTIONS = 24;
    /** 顶栏专题 ID 最大字符数。 */
    public static final int MAX_NAV_SECTION_ID_LENGTH = 32;

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<List<SiteNavLinkVO>> NAV_LINKS_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<String>> NAV_SECTIONS_TYPE = new TypeReference<>() {};

    private static final Map<String, String> DEFAULT_DESCRIPTIONS = Map.of(
            KEY_SITE_TITLE, "站点名称",
            KEY_SITE_TAGLINE, "首页副标题标语",
            KEY_UPLOAD_MAX_IMAGE_MB, "单张图片最大上传体积(MB)",
            KEY_SITE_NAV_LINKS, "顶栏自定义外链配置(JSON数组)",
            KEY_SITE_NAV_SECTIONS, "顶栏自定义专题导航配置(JSON数组，留空自动跟随目录树)"
    );

    private final SysConfigMapper sysConfigMapper;
    private final SysUserMapper sysUserMapper;

    /**
     * 按配置键读取字符串配置值；记录不存在或值为空时返回默认值。
     *
     * @param key          配置键
     * @param defaultValue 默认回退值
     * @return 配置值或默认值
     */
    public String getValue(String key, String defaultValue) {
        SysConfig config = sysConfigMapper.selectById(key);
        if (config == null || config.getConfigValue() == null) {
            return defaultValue;
        }
        return config.getConfigValue();
    }

    /**
     * 获取站点名称，空值时回退至默认名称。
     *
     * @return 站点名称
     */
    public String getSiteTitle() {
        return StrUtil.blankToDefault(StrUtil.trim(getValue(KEY_SITE_TITLE, DEFAULT_SITE_TITLE)), DEFAULT_SITE_TITLE);
    }

    /**
     * 获取站点副标题标语，空值时回退至默认标语。
     *
     * @return 站点标语
     */
    public String getSiteTagline() {
        String raw = getValue(KEY_SITE_TAGLINE, DEFAULT_SITE_TAGLINE);
        return raw == null ? DEFAULT_SITE_TAGLINE : raw.trim();
    }

    /**
     * 获取单张图片上传体积上限（MB），非法值或越界值时回退为默认值。
     *
     * @return 有效上传上限（1 到 100 之间）
     */
    public int getMaxImageMb() {
        String raw = getValue(KEY_UPLOAD_MAX_IMAGE_MB, String.valueOf(DEFAULT_MAX_IMAGE_MB));
        try {
            int mb = Integer.parseInt(StrUtil.trim(raw));
            return (mb >= 1 && mb <= 100) ? mb : DEFAULT_MAX_IMAGE_MB;
        } catch (NumberFormatException ex) {
            return DEFAULT_MAX_IMAGE_MB;
        }
    }

    /**
     * 读取并清洗顶栏自定义外链列表，自动过滤非 HTTP(S) 链接与超限项。
     *
     * @return 合法且不可变的顶栏外链列表
     */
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
            log.warn("解析 site.nav_links 配置失败：{}", ex.getMessage());
            return List.of();
        }
    }

    /**
     * 读取顶栏自定义专题 ID 列表；未配置或留空时返回 {@code null}，表示自动跟随目录树默认顺序。
     *
     * @return 去重并按自定义顺序排列的专题 ID 列表，未启用自定义时返回 {@code null}
     */
    public List<String> getNavSectionIds() {
        String raw = getValue(KEY_SITE_NAV_SECTIONS, "");
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        try {
            List<String> parsed = JSON_MAPPER.readValue(raw, NAV_SECTIONS_TYPE);
            if (parsed == null) {
                return null;
            }
            Set<String> sanitized = new LinkedHashSet<>();
            for (String id : parsed) {
                if (sanitized.size() >= MAX_NAV_SECTIONS) {
                    break;
                }
                String trimmed = StrUtil.trim(id);
                if (isValidSectionId(trimmed)) {
                    sanitized.add(trimmed);
                }
            }
            return List.copyOf(sanitized);
        } catch (Exception ex) {
            log.warn("解析 site.nav_sections 配置失败，将回退为自动跟随目录树：{}", ex.getMessage());
            return null;
        }
    }

    /**
     * 聚合站点基础配置与主站长公开资料。
     *
     * @return 站点信息视图对象
     */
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
                .navSectionIds(getNavSectionIds())
                .build();
    }

    /**
     * 校验并持久化站点配置项（名称、标语、图片大小上限及顶栏外链）。
     *
     * @param request 站点设置更新请求参数
     * @return 更新后的站点信息视图对象
     * @throws BizException 当参数越界、外链不合法或 JSON 序列化失败时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public SiteInfoVO updateSiteSettings(UpdateSiteSettingsRequest request) {
        String title = StrUtil.trim(request.getTitle());
        if (StrUtil.isBlank(title) || title.length() > 64) {
            throw new BizException(ErrorCodeConstants.SITE_TITLE_LENGTH_INVALID);
        }
        upsertConfig(KEY_SITE_TITLE, title);

        if (request.getTagline() != null) {
            String tagline = StrUtil.trim(request.getTagline());
            if (tagline.length() > 256) {
                throw new BizException(ErrorCodeConstants.SITE_TAGLINE_TOO_LONG);
            }
            upsertConfig(KEY_SITE_TAGLINE, tagline);
        }

        if (request.getUploadMaxImageMb() != null) {
            int maxImageMb = request.getUploadMaxImageMb();
            if (maxImageMb < 1 || maxImageMb > 100) {
                throw new BizException(ErrorCodeConstants.SITE_UPLOAD_MAX_IMAGE_MB_INVALID);
            }
            upsertConfig(KEY_UPLOAD_MAX_IMAGE_MB, String.valueOf(maxImageMb));
        }

        if (request.getNavLinks() != null) {
            List<SiteNavLinkVO> normalized = validateAndNormalizeNavLinks(request.getNavLinks());
            try {
                upsertConfig(KEY_SITE_NAV_LINKS, JSON_MAPPER.writeValueAsString(normalized));
            } catch (Exception ex) {
                throw new BizException(ErrorCodeConstants.SITE_NAV_LINKS_SERIALIZE_FAILED);
            }
        }

        if (Boolean.FALSE.equals(request.getUseCustomNavSections())) {
            upsertConfig(KEY_SITE_NAV_SECTIONS, "");
        } else if (Boolean.TRUE.equals(request.getUseCustomNavSections()) || request.getNavSectionIds() != null) {
            List<String> normalizedSections = validateAndNormalizeNavSectionIds(
                    request.getNavSectionIds() == null ? List.of() : request.getNavSectionIds()
            );
            try {
                upsertConfig(KEY_SITE_NAV_SECTIONS, JSON_MAPPER.writeValueAsString(normalizedSections));
            } catch (Exception ex) {
                throw new BizException(ErrorCodeConstants.SITE_NAV_SECTIONS_SERIALIZE_FAILED);
            }
        }

        return getSiteInfo();
    }

    /**
     * 校验、去重并规范化顶栏自定义专题节点 ID 列表。
     *
     * @param rawIds 原始专题节点 ID 列表
     * @return 校验通过且保序去重后的节点 ID 列表
     * @throws BizException 当数量超过上限或存在非法 ID 时抛出
     */
    private List<String> validateAndNormalizeNavSectionIds(List<String> rawIds) {
        if (rawIds.size() > MAX_NAV_SECTIONS) {
            throw new BizException(ErrorCodeConstants.SITE_NAV_SECTIONS_TOO_MANY);
        }
        Set<String> normalized = new LinkedHashSet<>(rawIds.size());
        for (String raw : rawIds) {
            String trimmed = StrUtil.trim(raw);
            if (!isValidSectionId(trimmed)) {
                throw new BizException(ErrorCodeConstants.SITE_NAV_SECTION_ID_INVALID);
            }
            normalized.add(trimmed);
        }
        return new ArrayList<>(normalized);
    }

    /**
     * 校验专题节点 ID 是否为非空且仅含数字的安全标识符。
     *
     * @param id 待校验的节点 ID 字符串
     * @return 格式合法时返回 {@code true}
     */
    private static boolean isValidSectionId(String id) {
        if (StrUtil.isBlank(id) || id.length() > MAX_NAV_SECTION_ID_LENGTH) {
            return false;
        }
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /**
     * 严格校验并规范化顶栏自定义外链列表。
     *
     * @param navLinks 原始外链配置列表
     * @return 校验通过并去除首尾空白后的外链列表
     * @throws BizException 当数量超限、项为空、名称超长或 URL 协议非法时抛出
     */
    private List<SiteNavLinkVO> validateAndNormalizeNavLinks(List<SiteNavLinkVO> navLinks) {
        if (navLinks.size() > MAX_NAV_LINKS) {
            throw new BizException(ErrorCodeConstants.SITE_NAV_LINKS_TOO_MANY);
        }
        List<SiteNavLinkVO> normalized = new ArrayList<>(navLinks.size());
        for (SiteNavLinkVO item : navLinks) {
            if (item == null) {
                throw new BizException(ErrorCodeConstants.SITE_NAV_LINK_ITEM_REQUIRED);
            }
            String title = StrUtil.trim(item.getTitle());
            if (StrUtil.isBlank(title) || title.length() > MAX_NAV_LINK_TITLE_LENGTH) {
                throw new BizException(ErrorCodeConstants.SITE_NAV_LINK_TITLE_LENGTH_INVALID);
            }
            String url = StrUtil.trim(item.getUrl());
            if (!isSafeHttpUrl(url)) {
                throw new BizException(ErrorCodeConstants.SITE_NAV_LINK_URL_INVALID);
            }
            normalized.add(new SiteNavLinkVO(title, url));
        }
        return normalized;
    }

    /**
     * 检查链接是否为长度合法且以 {@code http://} 或 {@code https://} 开头的安全外部 URL。
     *
     * @param url 待校验的 URL 字符串
     * @return 若协议与格式合法则返回 {@code true}
     */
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

    /**
     * 新增或更新指定键对应的系统配置项。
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

    /**
     * 查询站点首个启用状态的主管理员账号信息作为站长展示资料。
     *
     * @return 主站长用户实体，不存在时返回 {@code null}
     */
    private SysUser findPrimaryOwner() {
        return sysUserMapper.selectOne(new LambdaQueryWrapperX<SysUser>()
                .eq(SysUser::getRole, "ADMIN")
                .eq(SysUser::getStatus, 1)
                .orderByAsc(SysUser::getId)
                .last("LIMIT 1"));
    }
}
