package com.zhige.module.doc.controller;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.api.Result;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.doc.service.NoteEditService;
import com.zhige.module.doc.service.NoteReaderService;
import com.zhige.module.doc.service.NoteTreeService;
import com.zhige.module.search.controller.SearchController;
import com.zhige.module.search.service.SearchFacadeService;
import com.zhige.module.site.controller.SiteController;
import com.zhige.module.site.service.SiteConfigService;
import com.zhige.module.site.service.SiteHomeService;
import com.zhige.module.site.vo.SiteInfoVO;
import com.zhige.module.site.vo.SiteNavLinkVO;
import com.zhige.security.AuthInterceptor;
import com.zhige.security.BanService;
import com.zhige.security.JwtTokenService;
import com.zhige.security.RateLimitService;
import com.zhige.security.UserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * 门户内容接口全线登录鉴权边界测试。
 * <p>
 * 验证未登录状态无法通过首页、文章列表、目录树、搜索或详情接口获取任何文章标题、目录或摘要，
 * 仅允许登录页读取最小化站点品牌信息。
 */
@ExtendWith(MockitoExtension.class)
class NoteControllerAuthTest {

    @Mock
    private NoteReaderService noteReaderService;

    @Mock
    private NoteTreeService noteTreeService;

    @Mock
    private NoteEditService noteEditService;

    @Mock
    private SiteConfigService siteConfigService;

    @Mock
    private SiteHomeService siteHomeService;

    @Mock
    private SearchFacadeService searchFacadeService;

    @Mock
    private BanService banService;

    @Mock
    private RateLimitService rateLimitService;

    private JwtTokenService jwtTokenService;
    private AuthInterceptor authInterceptor;
    private NoteController noteController;
    private SiteController siteController;
    private SearchController searchController;

    /**
     * 初始化 JWT 服务、鉴权拦截器及目标控制器实例。
     */
    @BeforeEach
    void setUp() {
        ZhigeProperties properties = new ZhigeProperties();
        properties.getJwt().setSecret("note-controller-auth-test-secret-key-32-bytes");
        jwtTokenService = new JwtTokenService(properties);
        authInterceptor = new AuthInterceptor(jwtTokenService, banService, rateLimitService);
        noteController = new NoteController(noteReaderService, noteTreeService, noteEditService);
        siteController = new SiteController(siteConfigService, siteHomeService);
        searchController = new SearchController(searchFacadeService);
    }

    /**
     * 每次测试结束后清理线程用户上下文，避免用例间污染。
     */
    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 验证未登录访客请求文章详情、目录树、首页聚合、专题列表、文章分页与全文检索接口均被拒绝并返回 40101。
     *
     * @throws Exception 反射定位控制器方法失败时抛出
     */
    @Test
    void anonymousBlockedFromAllContentListingTreeAndSearchEndpoints() throws Exception {
        List<HandlerMethod> protectedHandlers = List.of(
                new HandlerMethod(noteController, NoteController.class.getDeclaredMethod("getBySlug", String.class)),
                new HandlerMethod(noteController, NoteController.class.getDeclaredMethod("getTree")),
                new HandlerMethod(siteController, SiteController.class.getDeclaredMethod("getHome")),
                new HandlerMethod(siteController, SiteController.class.getDeclaredMethod("listSectionDocs", Long.class, Long.class, int.class)),
                new HandlerMethod(siteController, SiteController.class.getDeclaredMethod("listHomeArticles", String.class, String.class, int.class, int.class)),
                new HandlerMethod(searchController, SearchController.class.getDeclaredMethod("search", String.class, int.class, int.class))
        );

        for (HandlerMethod handlerMethod : protectedHandlers) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/protected");
            MockHttpServletResponse response = new MockHttpServletResponse();

            assertThatThrownBy(() -> authInterceptor.preHandle(request, response, handlerMethod))
                    .isInstanceOf(BizException.class)
                    .extracting(ex -> ((BizException) ex).getErrorCode())
                    .isEqualTo(ErrorCodeConstants.UNAUTHORIZED);
        }
    }

    /**
     * 验证已登录用户携带有效令牌可正常访问文章详情、目录树、首页聚合及全文检索接口。
     *
     * @throws Exception 反射定位控制器方法失败时抛出
     */
    @Test
    void authenticatedAllowedOnProtectedContentEndpoints() throws Exception {
        String token = jwtTokenService.createAccessToken(1001L, "admin", "ADMIN");
        when(banService.isBanned(1001L)).thenReturn(false);

        List<HandlerMethod> protectedHandlers = List.of(
                new HandlerMethod(noteController, NoteController.class.getDeclaredMethod("getBySlug", String.class)),
                new HandlerMethod(noteController, NoteController.class.getDeclaredMethod("getTree")),
                new HandlerMethod(siteController, SiteController.class.getDeclaredMethod("getHome")),
                new HandlerMethod(searchController, SearchController.class.getDeclaredMethod("search", String.class, int.class, int.class))
        );

        for (HandlerMethod handlerMethod : protectedHandlers) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/protected");
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            MockHttpServletResponse response = new MockHttpServletResponse();

            boolean allowed = authInterceptor.preHandle(request, response, handlerMethod);
            assertThat(allowed).isTrue();
            assertThat(UserContext.getUserId()).isEqualTo(1001L);
            UserContext.clear();
        }
    }

    /**
     * 验证未登录状态访问站点基础信息接口仅返回登录页所需品牌名与标语，不泄露导航外链与自定义专题 ID。
     *
     * @throws Exception 反射定位控制器方法失败时抛出
     */
    @Test
    void anonymousSiteInfoReturnsMinimalBrandingWithoutNavMetadata() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/site/info");
        MockHttpServletResponse response = new MockHttpServletResponse();
        Method method = SiteController.class.getDeclaredMethod("getSiteInfo");
        HandlerMethod handlerMethod = new HandlerMethod(siteController, method);

        assertThat(authInterceptor.preHandle(request, response, handlerMethod)).isTrue();

        when(siteConfigService.getSiteInfo()).thenReturn(SiteInfoVO.builder()
                .title("知阁")
                .tagline("个人技术知识库")
                .navLinks(List.of(SiteNavLinkVO.builder().title("GitHub").url("https://github.com").build()))
                .navSectionIds(List.of("101", "102"))
                .build());

        Result<SiteInfoVO> result = siteController.getSiteInfo();
        assertThat(result.getData().getTitle()).isEqualTo("知阁");
        assertThat(result.getData().getNavLinks()).isEmpty();
        assertThat(result.getData().getNavSectionIds()).isNull();
    }
}
