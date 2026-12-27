package com.zhige.module.site.service;

import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.service.NoteReaderService;
import com.zhige.module.doc.service.ReaderCacheService;
import com.zhige.module.site.dto.UpdateSiteSettingsRequest;
import com.zhige.module.site.entity.SysConfig;
import com.zhige.module.site.mapper.SysConfigMapper;
import com.zhige.module.site.vo.HomeVO;
import com.zhige.module.site.vo.RecentDocVO;
import com.zhige.module.site.vo.SiteInfoVO;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SiteHomeServiceTest {

    @Mock
    private SysConfigMapper sysConfigMapper;
    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private DocNodeMapper docNodeMapper;
    @Mock
    private DocContentMapper docContentMapper;
    @Mock
    private ReaderCacheService readerCacheService;

    private SiteConfigService siteConfigService;
    private SiteHomeService siteHomeService;

    @BeforeEach
    void setUp() {
        siteConfigService = new SiteConfigService(sysConfigMapper, sysUserMapper);
        NoteReaderService readerService = new NoteReaderService(docNodeMapper, docContentMapper, readerCacheService);
        siteHomeService = new SiteHomeService(siteConfigService, readerService);
    }

    @Test
    void getSiteInfoFallsBackGracefullyWhenNoAdminOrConfig() {
        when(sysConfigMapper.selectById(any())).thenReturn(null);
        when(sysUserMapper.selectOne(any())).thenReturn(null);

        SiteInfoVO info = siteConfigService.getSiteInfo();

        assertThat(info.getTitle()).isEqualTo("知阁");
        assertThat(info.getTagline()).isNotBlank();
        assertThat(info.getUploadMaxImageMb()).isEqualTo(10);
        assertThat(info.getOwnerNickname()).isEmpty();
        assertThat(info.getOwnerAvatarUrl()).isEmpty();
        assertThat(info.getOwnerBio()).isEmpty();
    }

    @Test
    void updateSiteSettingsPersistsAndReturnsUpdatedInfo() {
        SysConfig existingTitle = SysConfig.builder()
                .configKey(SiteConfigService.KEY_SITE_TITLE).configValue("知阁").description("站点名称").build();
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_TITLE)).thenReturn(existingTitle);
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_TAGLINE)).thenReturn(null);
        when(sysConfigMapper.selectById(SiteConfigService.KEY_UPLOAD_MAX_IMAGE_MB)).thenReturn(null);
        when(sysUserMapper.selectOne(any())).thenReturn(SysUser.builder()
                .id(1L).nickname("站长").avatarUrl("/uploads/avatar.png").bio("Hello").role("ADMIN").status(1).build());

        siteConfigService.updateSiteSettings(new UpdateSiteSettingsRequest("我的数字花园", "记录思考", 20));

        verify(sysConfigMapper).updateById(any(SysConfig.class));
        verify(sysConfigMapper, org.mockito.Mockito.times(2)).insert(any(SysConfig.class));
    }

    @Test
    void getHomeAggregatesCategoriesRecentDocsMax12AndIsolatesPrivateForAnonymous() {
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_TITLE)).thenReturn(
                SysConfig.builder().configKey(SiteConfigService.KEY_SITE_TITLE).configValue("知阁").build());
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_TAGLINE)).thenReturn(
                SysConfig.builder().configKey(SiteConfigService.KEY_SITE_TAGLINE).configValue("技术笔记").build());
        when(sysConfigMapper.selectById(SiteConfigService.KEY_UPLOAD_MAX_IMAGE_MB)).thenReturn(
                SysConfig.builder().configKey(SiteConfigService.KEY_UPLOAD_MAX_IMAGE_MB).configValue("10").build());
        when(sysUserMapper.selectOne(any())).thenReturn(
                SysUser.builder().id(1L).nickname("作者").role("ADMIN").status(1).build());

        List<DocNode> nodes = new ArrayList<>();
        DocNode group = DocNode.builder()
                .id(1L).parentId(0L).nodeType("GROUP").slug("java").title("Java 专栏")
                .visibility("PUBLIC").depth(1).sortOrder(0).isPublished(false).deletedTs(0L).build();
        nodes.add(group);

        LocalDateTime baseTime = LocalDateTime.of(2026, 12, 1, 10, 0);
        for (int i = 1; i <= 14; i++) {
            nodes.add(DocNode.builder()
                    .id(100L + i).parentId(1L).nodeType("DOC").slug("post-" + i).title("文章 " + i)
                    .visibility("PUBLIC").excerpt("摘要 " + i).depth(2).sortOrder(i * 10)
                    .isPublished(true).wordCount(100 + i).lastPublishedAt(baseTime.plusDays(i)).deletedTs(0L).build());
        }
        // Private published doc (must be excluded for anonymous, included for logged in)
        nodes.add(DocNode.builder()
                .id(200L).parentId(0L).nodeType("DOC").slug("private-post").title("私密笔记")
                .visibility("PRIVATE").excerpt("内部摘要").depth(1).sortOrder(20)
                .isPublished(true).wordCount(50).lastPublishedAt(baseTime.plusDays(30)).deletedTs(0L).build());
        // Unpublished draft (must be excluded from recent/count for both)
        nodes.add(DocNode.builder()
                .id(201L).parentId(0L).nodeType("DOC").slug("draft-post").title("草稿")
                .visibility("PUBLIC").excerpt("").depth(1).sortOrder(30)
                .isPublished(false).wordCount(0).deletedTs(0L).build());

        when(docNodeMapper.selectList(any())).thenReturn(nodes);

        HomeVO anonHome = siteHomeService.getHome(false);
        assertThat(anonHome.getFirstDocSlug()).isEqualTo("post-1");
        assertThat(anonHome.getTotalPublishedDocs()).isEqualTo(14);
        assertThat(anonHome.getTopCategories()).hasSize(1);
        assertThat(anonHome.getTopCategories().getFirst().getTitle()).isEqualTo("Java 专栏");
        assertThat(anonHome.getTopCategories().getFirst().getDocCount()).isEqualTo(14);
        assertThat(anonHome.getTopCategories().getFirst().getFirstDocSlug()).isEqualTo("post-1");
        assertThat(anonHome.getRecentDocs()).hasSize(12);
        assertThat(anonHome.getRecentDocs().getFirst().getSlug()).isEqualTo("post-14");
        assertThat(anonHome.getRecentDocs().getFirst().getExcerpt()).isEqualTo("摘要 14");
        assertThat(anonHome.getRecentDocs().getFirst().getParentPath()).containsExactly("Java 专栏");

        HomeVO ownerHome = siteHomeService.getHome(true);
        assertThat(ownerHome.getTotalPublishedDocs()).isEqualTo(15);
        assertThat(ownerHome.getTopCategories()).hasSize(2);
        assertThat(ownerHome.getRecentDocs()).extracting(RecentDocVO::getSlug).startsWith("private-post", "post-14");
    }
}
