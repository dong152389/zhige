package com.zhige.module.site.service;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.api.PageVO;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.service.NoteReaderService;
import com.zhige.module.doc.service.ReaderCacheService;
import com.zhige.module.site.dto.UpdateSiteSettingsRequest;
import com.zhige.module.site.entity.SysConfig;
import com.zhige.module.site.mapper.SysConfigMapper;
import com.zhige.module.site.vo.HomeShowcaseSectionVO;
import com.zhige.module.site.vo.HomeVO;
import com.zhige.module.site.vo.RecentDocVO;
import com.zhige.module.site.vo.ShowcaseDocVO;
import com.zhige.module.site.vo.ShowcaseSubGroupVO;
import com.zhige.module.site.vo.SiteInfoVO;
import com.zhige.module.site.vo.SiteNavLinkVO;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

    @Test
    void getHomeBuildsShowcaseSectionsWithSubPreviewAndRoundRobinFeaturedDocs() {
        stubDefaultSiteConfig();
        LocalDateTime now = LocalDateTime.of(2026, 12, 15, 10, 0);

        // Section 1: Java with 4 subGroups (Maven, Spring, MyBatis, Docker) + 1 hidden private subGroup
        DocNode javaRoot = DocNode.builder().id(1L).parentId(0L).nodeType("GROUP").slug("java").title("Java 体系")
                .visibility("PUBLIC").depth(1).sortOrder(10).isPublished(false).deletedTs(0L).build();
        DocNode maven = DocNode.builder().id(11L).parentId(1L).nodeType("GROUP").slug("maven").title("Maven")
                .visibility("PUBLIC").depth(2).sortOrder(10).isPublished(false).deletedTs(0L).build();
        DocNode spring = DocNode.builder().id(12L).parentId(1L).nodeType("GROUP").slug("spring").title("Spring")
                .visibility("PUBLIC").depth(2).sortOrder(20).isPublished(false).deletedTs(0L).build();
        DocNode mybatis = DocNode.builder().id(13L).parentId(1L).nodeType("GROUP").slug("mybatis").title("MyBatis")
                .visibility("PUBLIC").depth(2).sortOrder(30).isPublished(false).deletedTs(0L).build();
        DocNode docker = DocNode.builder().id(14L).parentId(1L).nodeType("GROUP").slug("docker").title("Docker")
                .visibility("PUBLIC").depth(2).sortOrder(40).isPublished(false).deletedTs(0L).build();
        DocNode privGroup = DocNode.builder().id(15L).parentId(1L).nodeType("GROUP").slug("internal").title("内部")
                .visibility("PUBLIC").depth(2).sortOrder(50).isPublished(false).deletedTs(0L).build();

        DocNode m1 = DocNode.builder().id(111L).parentId(11L).nodeType("DOC").slug("maven-1").title("Maven 1")
                .visibility("PUBLIC").category("构建").excerpt("em1").depth(3).sortOrder(10).isPublished(true).wordCount(100).lastPublishedAt(now).deletedTs(0L).build();
        DocNode m2 = DocNode.builder().id(112L).parentId(11L).nodeType("DOC").slug("maven-2").title("Maven 2")
                .visibility("PUBLIC").category("构建").excerpt("em2").depth(3).sortOrder(20).isPublished(true).wordCount(110).lastPublishedAt(now).deletedTs(0L).build();
        DocNode m3 = DocNode.builder().id(113L).parentId(11L).nodeType("DOC").slug("maven-3").title("Maven 3")
                .visibility("PUBLIC").category("构建").excerpt("em3").depth(3).sortOrder(30).isPublished(true).wordCount(120).lastPublishedAt(now).deletedTs(0L).build();
        DocNode s1 = DocNode.builder().id(121L).parentId(12L).nodeType("DOC").slug("spring-1").title("Spring 1")
                .visibility("PUBLIC").category("框架").excerpt("es1").depth(3).sortOrder(10).isPublished(true).wordCount(200).lastPublishedAt(now).deletedTs(0L).build();
        DocNode s2 = DocNode.builder().id(122L).parentId(12L).nodeType("DOC").slug("spring-2").title("Spring 2")
                .visibility("PUBLIC").category("框架").excerpt("es2").depth(3).sortOrder(20).isPublished(true).wordCount(210).lastPublishedAt(now).deletedTs(0L).build();
        DocNode mb1 = DocNode.builder().id(131L).parentId(13L).nodeType("DOC").slug("mybatis-1").title("MyBatis 1")
                .visibility("PUBLIC").category("ORM").excerpt("emb1").depth(3).sortOrder(10).isPublished(true).wordCount(150).lastPublishedAt(now).deletedTs(0L).build();
        DocNode dk1 = DocNode.builder().id(141L).parentId(14L).nodeType("DOC").slug("docker-1").title("Docker 1")
                .visibility("PUBLIC").category("容器").excerpt("edk1").depth(3).sortOrder(10).isPublished(true).wordCount(180).lastPublishedAt(now).deletedTs(0L).build();
        DocNode privDoc = DocNode.builder().id(151L).parentId(15L).nodeType("DOC").slug("priv-1").title("私密 1")
                .visibility("PRIVATE").category("内部").excerpt("ep1").depth(3).sortOrder(10).isPublished(true).wordCount(50).lastPublishedAt(now).deletedTs(0L).build();

        // Section 2: flat GROUP with direct published docs only (no subGroups)
        DocNode flatRoot = DocNode.builder().id(2L).parentId(0L).nodeType("GROUP").slug("essay").title("随笔")
                .visibility("PUBLIC").depth(1).sortOrder(20).isPublished(false).deletedTs(0L).build();
        DocNode e1 = DocNode.builder().id(201L).parentId(2L).nodeType("DOC").slug("e1").title("第一篇")
                .visibility("PUBLIC").depth(2).sortOrder(10).isPublished(true).wordCount(50).lastPublishedAt(now).deletedTs(0L).build();
        DocNode e2 = DocNode.builder().id(202L).parentId(2L).nodeType("DOC").slug("e2").title("第二篇")
                .visibility("PUBLIC").depth(2).sortOrder(20).isPublished(true).wordCount(50).lastPublishedAt(now).deletedTs(0L).build();
        DocNode e3 = DocNode.builder().id(203L).parentId(2L).nodeType("DOC").slug("e3").title("第三篇")
                .visibility("PUBLIC").depth(2).sortOrder(30).isPublished(true).wordCount(50).lastPublishedAt(now).deletedTs(0L).build();
        DocNode e4 = DocNode.builder().id(204L).parentId(2L).nodeType("DOC").slug("e4").title("第四篇")
                .visibility("PUBLIC").depth(2).sortOrder(40).isPublished(true).wordCount(50).lastPublishedAt(now).deletedTs(0L).build();

        when(docNodeMapper.selectList(any())).thenReturn(List.of(
                javaRoot, maven, spring, mybatis, docker, privGroup,
                m1, m2, m3, s1, s2, mb1, dk1, privDoc,
                flatRoot, e1, e2, e3, e4
        ));

        HomeVO anonHome = siteHomeService.getHome(false);
        assertThat(anonHome.getShowcaseSections()).hasSize(2);

        HomeShowcaseSectionVO javaSection = anonHome.getShowcaseSections().get(0);
        assertThat(javaSection.getId()).isEqualTo("1");
        assertThat(javaSection.getDocCount()).isEqualTo(7);
        assertThat(javaSection.getFirstDocSlug()).isEqualTo("maven-1");
        assertThat(javaSection.getSubPreview()).isEqualTo("Maven / Spring / MyBatis");
        assertThat(javaSection.getSubGroups())
                .extracting(ShowcaseSubGroupVO::getTitle, ShowcaseSubGroupVO::getDocCount, ShowcaseSubGroupVO::getFirstDocSlug)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Maven", 3, "maven-1"),
                        org.assertj.core.groups.Tuple.tuple("Spring", 2, "spring-1"),
                        org.assertj.core.groups.Tuple.tuple("MyBatis", 1, "mybatis-1"),
                        org.assertj.core.groups.Tuple.tuple("Docker", 1, "docker-1")
                );
        // Round-robin picks 1st from each subGroup, then 2nd round fills remaining 2 slots
        assertThat(javaSection.getFeaturedDocs())
                .extracting(ShowcaseDocVO::getSlug, ShowcaseDocVO::getSubGroupId, ShowcaseDocVO::getSubGroupTitle)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("maven-1", "11", "Maven"),
                        org.assertj.core.groups.Tuple.tuple("spring-1", "12", "Spring"),
                        org.assertj.core.groups.Tuple.tuple("mybatis-1", "13", "MyBatis"),
                        org.assertj.core.groups.Tuple.tuple("docker-1", "14", "Docker"),
                        org.assertj.core.groups.Tuple.tuple("maven-2", "11", "Maven"),
                        org.assertj.core.groups.Tuple.tuple("spring-2", "12", "Spring")
                );

        HomeShowcaseSectionVO flatSection = anonHome.getShowcaseSections().get(1);
        assertThat(flatSection.getSubGroups()).isEmpty();
        assertThat(flatSection.getSubPreview()).isEqualTo("第一篇 / 第二篇 / 第三篇");
        assertThat(flatSection.getFeaturedDocs())
                .extracting(ShowcaseDocVO::getSlug, ShowcaseDocVO::getSubGroupId, ShowcaseDocVO::getSubGroupTitle)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("e1", "", ""),
                        org.assertj.core.groups.Tuple.tuple("e2", "", ""),
                        org.assertj.core.groups.Tuple.tuple("e3", "", ""),
                        org.assertj.core.groups.Tuple.tuple("e4", "", "")
                );

        // Authenticated sees private subGroup too
        HomeVO ownerHome = siteHomeService.getHome(true);
        assertThat(ownerHome.getShowcaseSections().getFirst().getSubGroups()).hasSize(5);
    }

    @Test
    void listSectionDocsScopesBySubGroupRespectsDfsOrderAndClampsLimit() {
        DocNode section = DocNode.builder().id(1L).parentId(0L).nodeType("GROUP").slug("java").title("Java")
                .visibility("PUBLIC").depth(1).sortOrder(10).isPublished(false).deletedTs(0L).build();
        DocNode sg1 = DocNode.builder().id(11L).parentId(1L).nodeType("GROUP").slug("maven").title("Maven")
                .visibility("PUBLIC").depth(2).sortOrder(10).isPublished(false).deletedTs(0L).build();
        DocNode sg2 = DocNode.builder().id(12L).parentId(1L).nodeType("GROUP").slug("spring").title("Spring")
                .visibility("PUBLIC").depth(2).sortOrder(20).isPublished(false).deletedTs(0L).build();
        DocNode m1 = DocNode.builder().id(111L).parentId(11L).nodeType("DOC").slug("m1").title("M1")
                .visibility("PUBLIC").depth(3).sortOrder(10).isPublished(true).deletedTs(0L).build();
        DocNode m2 = DocNode.builder().id(112L).parentId(11L).nodeType("DOC").slug("m2").title("M2")
                .visibility("PUBLIC").depth(3).sortOrder(20).isPublished(true).deletedTs(0L).build();
        DocNode mPriv = DocNode.builder().id(113L).parentId(11L).nodeType("DOC").slug("m-priv").title("M Priv")
                .visibility("PRIVATE").depth(3).sortOrder(30).isPublished(true).deletedTs(0L).build();
        DocNode s1 = DocNode.builder().id(121L).parentId(12L).nodeType("DOC").slug("s1").title("S1")
                .visibility("PUBLIC").depth(3).sortOrder(10).isPublished(true).deletedTs(0L).build();

        when(docNodeMapper.selectList(any())).thenReturn(List.of(section, sg1, sg2, m1, m2, mPriv, s1));

        // DFS order across whole section (limit=3)
        List<ShowcaseDocVO> sectionAll = siteHomeService.listSectionDocs(1L, null, 3, false);
        assertThat(sectionAll).extracting(ShowcaseDocVO::getSlug).containsExactly("m1", "m2", "s1");

        // Scoped to subGroup 11 (anonymous hides m-priv)
        List<ShowcaseDocVO> sgAnon = siteHomeService.listSectionDocs(1L, 11L, 6, false);
        assertThat(sgAnon)
                .extracting(ShowcaseDocVO::getSlug, ShowcaseDocVO::getSubGroupId, ShowcaseDocVO::getSubGroupTitle)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("m1", "11", "Maven"),
                        org.assertj.core.groups.Tuple.tuple("m2", "11", "Maven")
                );

        // Authenticated includes private doc
        List<ShowcaseDocVO> sgOwner = siteHomeService.listSectionDocs(1L, 11L, 99, true);
        assertThat(sgOwner).extracting(ShowcaseDocVO::getSlug).containsExactly("m1", "m2", "m-priv");

        // limit < 1 clamps to 1
        List<ShowcaseDocVO> clampedLow = siteHomeService.listSectionDocs(1L, null, 0, false);
        assertThat(clampedLow).hasSize(1);
        assertThat(clampedLow.getFirst().getSlug()).isEqualTo("m1");

        // Missing section or unknown subGroup returns empty list
        assertThat(siteHomeService.listSectionDocs(999L, null, 6, false)).isEmpty();
        assertThat(siteHomeService.listSectionDocs(1L, 999L, 6, false)).isEmpty();
    }

    @Test
    void navLinksValidatePersistAndFallbackSafely() {
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_TITLE)).thenReturn(null);
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_TAGLINE)).thenReturn(null);
        when(sysConfigMapper.selectById(SiteConfigService.KEY_UPLOAD_MAX_IMAGE_MB)).thenReturn(null);
        when(sysUserMapper.selectOne(any())).thenReturn(null);

        // Malformed JSON falls back to empty list
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_NAV_LINKS)).thenReturn(
                SysConfig.builder().configKey(SiteConfigService.KEY_SITE_NAV_LINKS).configValue("{not-json").build());
        assertThat(siteConfigService.getNavLinks()).isEmpty();
        assertThat(siteConfigService.getSiteInfo().getNavLinks()).isEmpty();

        // Valid JSON parses cleanly and filters unsafe URLs
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_NAV_LINKS)).thenReturn(
                SysConfig.builder().configKey(SiteConfigService.KEY_SITE_NAV_LINKS)
                        .configValue("[{\"title\":\"GitHub\",\"url\":\"https://github.com/zhige\"},{\"title\":\"Bad\",\"url\":\"javascript:alert(1)\"}]")
                        .build());
        assertThat(siteConfigService.getNavLinks())
                .containsExactly(new SiteNavLinkVO("GitHub", "https://github.com/zhige"));

        // Persist valid links (max 6, trimmed)
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_NAV_LINKS)).thenReturn(null);
        siteConfigService.updateSiteSettings(new UpdateSiteSettingsRequest(
                "知阁",
                "笔记",
                10,
                List.of(
                        new SiteNavLinkVO("  Docs  ", "  https://docs.example.com/guide  "),
                        new SiteNavLinkVO("Blog", "http://blog.example.com")
                )
        ));
        org.mockito.ArgumentCaptor<SysConfig> captor = org.mockito.ArgumentCaptor.forClass(SysConfig.class);
        verify(sysConfigMapper, org.mockito.Mockito.atLeastOnce()).insert(captor.capture());
        assertThat(captor.getAllValues())
                .filteredOn(c -> SiteConfigService.KEY_SITE_NAV_LINKS.equals(c.getConfigKey()))
                .singleElement()
                .extracting(SysConfig::getConfigValue)
                .isEqualTo("[{\"title\":\"Docs\",\"url\":\"https://docs.example.com/guide\"},{\"title\":\"Blog\",\"url\":\"http://blog.example.com\"}]");

        // Reject javascript: URL
        assertThatThrownBy(() -> siteConfigService.updateSiteSettings(new UpdateSiteSettingsRequest(
                "知阁", "笔记", 10, List.of(new SiteNavLinkVO("XSS", "javascript:alert(1)"))
        )))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.SITE_NAV_LINK_URL_INVALID);

        // Reject > 6 links
        List<SiteNavLinkVO> sevenLinks = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            sevenLinks.add(new SiteNavLinkVO("Link" + i, "https://example.com/" + i));
        }
        assertThatThrownBy(() -> siteConfigService.updateSiteSettings(new UpdateSiteSettingsRequest(
                "知阁", "笔记", 10, sevenLinks
        )))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.SITE_NAV_LINKS_TOO_MANY);

        // Reject blank title, title > 24 chars, relative URL, empty host https://
        assertThatThrownBy(() -> siteConfigService.updateSiteSettings(new UpdateSiteSettingsRequest(
                "知阁", "笔记", 10, List.of(new SiteNavLinkVO("   ", "https://example.com"))
        ))).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> siteConfigService.updateSiteSettings(new UpdateSiteSettingsRequest(
                "知阁", "笔记", 10, List.of(new SiteNavLinkVO("a".repeat(25), "https://example.com"))
        ))).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> siteConfigService.updateSiteSettings(new UpdateSiteSettingsRequest(
                "知阁", "笔记", 10, List.of(new SiteNavLinkVO("Rel", "/notes/intro"))
        ))).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> siteConfigService.updateSiteSettings(new UpdateSiteSettingsRequest(
                "知阁", "笔记", 10, List.of(new SiteNavLinkVO("EmptyHost", "https://"))
        ))).isInstanceOf(BizException.class);
    }

    /**
     * 验证顶栏自定义专题列表的默认自动模式、保序去重持久化、空列表保存、恢复默认及非法校验逻辑。
     */
    @Test
    void navSectionsValidatePersistResetAndFallbackSafely() {
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_TITLE)).thenReturn(null);
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_TAGLINE)).thenReturn(null);
        when(sysConfigMapper.selectById(SiteConfigService.KEY_UPLOAD_MAX_IMAGE_MB)).thenReturn(null);
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_NAV_LINKS)).thenReturn(null);
        when(sysUserMapper.selectOne(any())).thenReturn(null);

        // 未配置时为 null（自动跟随目录树）
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_NAV_SECTIONS)).thenReturn(null);
        assertThat(siteConfigService.getNavSectionIds()).isNull();
        assertThat(siteConfigService.getSiteInfo().getNavSectionIds()).isNull();

        // 损坏 JSON 安全回退为 null
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_NAV_SECTIONS)).thenReturn(
                SysConfig.builder().configKey(SiteConfigService.KEY_SITE_NAV_SECTIONS).configValue("{broken").build());
        assertThat(siteConfigService.getNavSectionIds()).isNull();

        // 解析合法 JSON 并去重过滤非法值
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_NAV_SECTIONS)).thenReturn(
                SysConfig.builder()
                        .configKey(SiteConfigService.KEY_SITE_NAV_SECTIONS)
                        .configValue("[\"200\",\"100\",\"200\",\"abc\"]")
                        .build());
        assertThat(siteConfigService.getNavSectionIds()).containsExactly("200", "100");

        // 持久化自定义顺序并去重
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_NAV_SECTIONS)).thenReturn(null);
        siteConfigService.updateSiteSettings(new UpdateSiteSettingsRequest(
                "知阁", "笔记", 10, null, true, List.of(" 300 ", "100", "300")
        ));
        org.mockito.ArgumentCaptor<SysConfig> insertCaptor = org.mockito.ArgumentCaptor.forClass(SysConfig.class);
        verify(sysConfigMapper, org.mockito.Mockito.atLeastOnce()).insert(insertCaptor.capture());
        assertThat(insertCaptor.getAllValues())
                .filteredOn(c -> SiteConfigService.KEY_SITE_NAV_SECTIONS.equals(c.getConfigKey()))
                .singleElement()
                .extracting(SysConfig::getConfigValue)
                .isEqualTo("[\"300\",\"100\"]");

        // 恢复默认（useCustomNavSections = false）清空配置值
        when(sysConfigMapper.selectById(SiteConfigService.KEY_SITE_NAV_SECTIONS)).thenReturn(
                SysConfig.builder().configKey(SiteConfigService.KEY_SITE_NAV_SECTIONS).configValue("[\"300\"]").build());
        siteConfigService.updateSiteSettings(new UpdateSiteSettingsRequest(
                "知阁", "笔记", 10, null, false, null
        ));
        org.mockito.ArgumentCaptor<SysConfig> updateCaptor = org.mockito.ArgumentCaptor.forClass(SysConfig.class);
        verify(sysConfigMapper, org.mockito.Mockito.atLeastOnce()).updateById(updateCaptor.capture());
        assertThat(updateCaptor.getAllValues())
                .filteredOn(c -> SiteConfigService.KEY_SITE_NAV_SECTIONS.equals(c.getConfigKey()))
                .last()
                .extracting(SysConfig::getConfigValue)
                .isEqualTo("");

        // 非法 ID 被拒绝
        assertThatThrownBy(() -> siteConfigService.updateSiteSettings(new UpdateSiteSettingsRequest(
                "知阁", "笔记", 10, null, true, List.of("not-a-number")
        )))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.SITE_NAV_SECTION_ID_INVALID);

        // 超出上限（25 个）被拒绝
        List<String> twentyFive = new ArrayList<>();
        for (int i = 1; i <= 25; i++) {
            twentyFive.add(String.valueOf(i));
        }
        assertThatThrownBy(() -> siteConfigService.updateSiteSettings(new UpdateSiteSettingsRequest(
                "知阁", "笔记", 10, null, true, twentyFive
        )))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.SITE_NAV_SECTIONS_TOO_MANY);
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
