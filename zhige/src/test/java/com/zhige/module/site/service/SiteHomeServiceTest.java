package com.zhige.module.site.service;

import com.zhige.common.api.PageVO;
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
import com.zhige.module.site.vo.TaxonomyCountVO;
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
                    .visibility("PUBLIC")
                    .category(i <= 10 ? "Java" : "Docker")
                    .tags(i % 2 == 0 ? "Java,Spring" : "java,Cloud")
                    .excerpt("摘要 " + i).depth(2).sortOrder(i * 10)
                    .isPublished(true).wordCount(100 + i).lastPublishedAt(baseTime.plusDays(i)).deletedTs(0L).build());
        }
        // Private published doc (must be excluded for anonymous, included for logged in)
        nodes.add(DocNode.builder()
                .id(200L).parentId(0L).nodeType("DOC").slug("private-post").title("私密笔记")
                .visibility("PRIVATE").category("私密分类").tags("SecretTag,JAVA")
                .excerpt("内部摘要").depth(1).sortOrder(20)
                .isPublished(true).wordCount(50).lastPublishedAt(baseTime.plusDays(30)).deletedTs(0L).build());
        // Unpublished draft (must be excluded from recent/count for both)
        nodes.add(DocNode.builder()
                .id(201L).parentId(0L).nodeType("DOC").slug("draft-post").title("草稿")
                .visibility("PUBLIC").category("草稿分类").tags("DraftTag")
                .excerpt("").depth(1).sortOrder(30)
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
        assertThat(anonHome.getRecentDocs().getFirst().getCategory()).isEqualTo("Docker");
        assertThat(anonHome.getRecentDocs().getFirst().getTags()).containsExactly("Java", "Spring");
        assertThat(anonHome.getRecentDocs().getFirst().getParentPath()).containsExactly("Java 专栏");

        // Anonymous taxonomy excludes private and draft categories/tags
        assertThat(anonHome.getArticleCategories())
                .containsExactly(
                        new TaxonomyCountVO("Java", 10),
                        new TaxonomyCountVO("Docker", 4)
                );
        // "Java" and "java" tied 7 vs 7; post-14 is newest and uses "Java", so first-seen casing wins
        assertThat(anonHome.getTagCloud())
                .containsExactly(
                        new TaxonomyCountVO("Java", 14),
                        new TaxonomyCountVO("Cloud", 7),
                        new TaxonomyCountVO("Spring", 7)
                );

        HomeVO ownerHome = siteHomeService.getHome(true);
        assertThat(ownerHome.getTotalPublishedDocs()).isEqualTo(15);
        assertThat(ownerHome.getTopCategories()).hasSize(2);
        assertThat(ownerHome.getRecentDocs()).extracting(RecentDocVO::getSlug).startsWith("private-post", "post-14");
        assertThat(ownerHome.getArticleCategories())
                .containsExactly(
                        new TaxonomyCountVO("Java", 10),
                        new TaxonomyCountVO("Docker", 4),
                        new TaxonomyCountVO("私密分类", 1)
                );
        assertThat(ownerHome.getTagCloud())
                .extracting(TaxonomyCountVO::getName, TaxonomyCountVO::getCount)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Java", 15),
                        org.assertj.core.groups.Tuple.tuple("Cloud", 7),
                        org.assertj.core.groups.Tuple.tuple("Spring", 7),
                        org.assertj.core.groups.Tuple.tuple("SecretTag", 1)
                );
    }

    @Test
    void tagCloudCapsAt40AndPicksMostFrequentCasing() {
        stubDefaultSiteConfig();
        LocalDateTime baseTime = LocalDateTime.of(2026, 12, 1, 10, 0);
        List<DocNode> nodes = new ArrayList<>();
        // 45 distinct tags across docs; plus casing frequency test (spring x2 > SPRING x1)
        List<String> tagList = new ArrayList<>();
        for (int i = 1; i <= 45; i++) {
            tagList.add("t" + i);
        }
        for (int i = 0; i < 45; i++) {
            nodes.add(DocNode.builder()
                    .id(300L + i).parentId(0L).nodeType("DOC").slug("doc-" + i).title("Doc " + i)
                    .visibility("PUBLIC").category("Cat").tags(tagList.get(i))
                    .depth(1).sortOrder(i).isPublished(true).wordCount(10)
                    .lastPublishedAt(baseTime.plusMinutes(i)).deletedTs(0L).build());
        }
        // 3 docs with Spring casing: newest has "SPRING", two older have "spring"
        nodes.add(DocNode.builder()
                .id(401L).parentId(0L).nodeType("DOC").slug("s-1").title("S1")
                .visibility("PUBLIC").category("Cat").tags("SPRING")
                .depth(1).sortOrder(100).isPublished(true).wordCount(10)
                .lastPublishedAt(baseTime.plusDays(5)).deletedTs(0L).build());
        nodes.add(DocNode.builder()
                .id(402L).parentId(0L).nodeType("DOC").slug("s-2").title("S2")
                .visibility("PUBLIC").category("Cat").tags("spring")
                .depth(1).sortOrder(101).isPublished(true).wordCount(10)
                .lastPublishedAt(baseTime.plusDays(4)).deletedTs(0L).build());
        nodes.add(DocNode.builder()
                .id(403L).parentId(0L).nodeType("DOC").slug("s-3").title("S3")
                .visibility("PUBLIC").category("Cat").tags("spring,spring")
                .depth(1).sortOrder(102).isPublished(true).wordCount(10)
                .lastPublishedAt(baseTime.plusDays(3)).deletedTs(0L).build());

        when(docNodeMapper.selectList(any())).thenReturn(nodes);

        HomeVO home = siteHomeService.getHome(false);
        assertThat(home.getTagCloud()).hasSize(40);
        assertThat(home.getTagCloud().getFirst()).isEqualTo(new TaxonomyCountVO("spring", 3));
    }

    @Test
    void anonymousHomeDoesNotLeakPrivatePublishedParentWithPublicChild() {
        stubDefaultSiteConfig();
        LocalDateTime now = LocalDateTime.of(2026, 12, 10, 10, 0);
        DocNode privateParent = DocNode.builder()
                .id(1L).parentId(0L).nodeType("DOC").slug("priv-parent").title("私密父节点")
                .visibility("PRIVATE").category("机密").tags("secret")
                .depth(1).sortOrder(0).isPublished(true).wordCount(50).lastPublishedAt(now.plusDays(1)).deletedTs(0L).build();
        DocNode publicChild = DocNode.builder()
                .id(2L).parentId(1L).nodeType("DOC").slug("pub-child").title("公开子节点")
                .visibility("PUBLIC").category("公开").tags("open")
                .depth(2).sortOrder(0).isPublished(true).wordCount(80).lastPublishedAt(now).deletedTs(0L).build();
        when(docNodeMapper.selectList(any())).thenReturn(List.of(privateParent, publicChild));

        HomeVO anonHome = siteHomeService.getHome(false);
        assertThat(anonHome.getTotalPublishedDocs()).isEqualTo(1);
        assertThat(anonHome.getArticleCategories()).containsExactly(new TaxonomyCountVO("公开", 1));
        assertThat(anonHome.getTagCloud()).containsExactly(new TaxonomyCountVO("open", 1));
        assertThat(anonHome.getRecentDocs()).extracting(RecentDocVO::getSlug).containsExactly("pub-child");

        PageVO<RecentDocVO> secretSearch = siteHomeService.listHomeArticles("机密", "secret", 1, 10, false);
        assertThat(secretSearch.getTotal()).isZero();
        assertThat(secretSearch.getRecords()).isEmpty();
    }

    @Test
    void listHomeArticlesFiltersPaginatesAndIsolatesVisibility() {
        LocalDateTime baseTime = LocalDateTime.of(2026, 12, 1, 10, 0);
        DocNode group = DocNode.builder()
                .id(1L).parentId(0L).nodeType("GROUP").slug("notes").title("笔记")
                .visibility("PUBLIC").depth(1).sortOrder(0).isPublished(false).deletedTs(0L).build();
        DocNode d1 = DocNode.builder()
                .id(10L).parentId(1L).nodeType("DOC").slug("a1").title("A1")
                .visibility("PUBLIC").category("后端").tags("Java,Spring")
                .excerpt("e1").depth(2).sortOrder(0).isPublished(true).wordCount(100)
                .lastPublishedAt(baseTime.plusDays(1)).deletedTs(0L).build();
        DocNode d2 = DocNode.builder()
                .id(11L).parentId(1L).nodeType("DOC").slug("a2").title("A2")
                .visibility("PUBLIC").category("后端").tags("java,Docker")
                .excerpt("e2").depth(2).sortOrder(10).isPublished(true).wordCount(120)
                .lastPublishedAt(baseTime.plusDays(2)).deletedTs(0L).build();
        DocNode d3 = DocNode.builder()
                .id(12L).parentId(1L).nodeType("DOC").slug("a3").title("A3")
                .visibility("PUBLIC").category("前端").tags("Vue,Java")
                .excerpt("e3").depth(2).sortOrder(20).isPublished(true).wordCount(90)
                .lastPublishedAt(baseTime.plusDays(3)).deletedTs(0L).build();
        DocNode priv = DocNode.builder()
                .id(13L).parentId(1L).nodeType("DOC").slug("priv").title("Priv")
                .visibility("PRIVATE").category("后端").tags("Java")
                .excerpt("ep").depth(2).sortOrder(30).isPublished(true).wordCount(60)
                .lastPublishedAt(baseTime.plusDays(4)).deletedTs(0L).build();
        when(docNodeMapper.selectList(any())).thenReturn(List.of(group, d1, d2, d3, priv));

        // Combined category + case-insensitive tag filter for anonymous
        PageVO<RecentDocVO> anonFiltered = siteHomeService.listHomeArticles("  后端  ", "JAVA", 1, 1, false);
        assertThat(anonFiltered.getTotal()).isEqualTo(2);
        assertThat(anonFiltered.getPage()).isEqualTo(1);
        assertThat(anonFiltered.getSize()).isEqualTo(1);
        assertThat(anonFiltered.getRecords()).extracting(RecentDocVO::getSlug).containsExactly("a2");
        assertThat(anonFiltered.getRecords().getFirst().getParentPath()).containsExactly("笔记");

        // Second page
        PageVO<RecentDocVO> anonPage2 = siteHomeService.listHomeArticles("后端", "java", 2, 1, false);
        assertThat(anonPage2.getTotal()).isEqualTo(2);
        assertThat(anonPage2.getRecords()).extracting(RecentDocVO::getSlug).containsExactly("a1");

        // Out-of-range page returns empty records while preserving total
        PageVO<RecentDocVO> outOfRange = siteHomeService.listHomeArticles("后端", "java", 5, 1, false);
        assertThat(outOfRange.getTotal()).isEqualTo(2);
        assertThat(outOfRange.getRecords()).isEmpty();

        // Authenticated includes private doc first & clamps size to [1, 50] and page >= 1
        PageVO<RecentDocVO> ownerPage = siteHomeService.listHomeArticles("后端", "java", 0, 100, true);
        assertThat(ownerPage.getPage()).isEqualTo(1);
        assertThat(ownerPage.getSize()).isEqualTo(50);
        assertThat(ownerPage.getTotal()).isEqualTo(3);
        assertThat(ownerPage.getRecords()).extracting(RecentDocVO::getSlug).containsExactly("priv", "a2", "a1");
    }

    private void stubDefaultSiteConfig() {
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_TITLE)).thenReturn(
                SysConfig.builder().configKey(SiteConfigService.KEY_SITE_TITLE).configValue("知阁").build());
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_TAGLINE)).thenReturn(
                SysConfig.builder().configKey(SiteConfigService.KEY_SITE_TAGLINE).configValue("技术笔记").build());
        when(sysConfigMapper.selectById(SiteConfigService.KEY_UPLOAD_MAX_IMAGE_MB)).thenReturn(
                SysConfig.builder().configKey(SiteConfigService.KEY_UPLOAD_MAX_IMAGE_MB).configValue("10").build());
        when(sysUserMapper.selectOne(any())).thenReturn(
                SysUser.builder().id(1L).nickname("作者").role("ADMIN").status(1).build());
    }
}
