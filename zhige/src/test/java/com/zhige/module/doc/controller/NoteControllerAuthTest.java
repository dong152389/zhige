package com.zhige.module.doc.controller;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.doc.service.NoteEditService;
import com.zhige.module.doc.service.NoteReaderService;
import com.zhige.module.doc.service.NoteTreeService;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * {@link NoteController} 接口访问鉴权边界测试，验证文章阅读详情需登录后访问且目录树仍支持首页公开导览。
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
    private BanService banService;

    @Mock
    private RateLimitService rateLimitService;

    private JwtTokenService jwtTokenService;
    private AuthInterceptor authInterceptor;
    private NoteController noteController;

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
    }

    /**
     * 每次测试结束后清理线程用户上下文，避免用例间污染。
     */
    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 验证未登录访客请求文章详情接口时会被拦截器拒绝并返回未认证错误码。
     *
     * @throws Exception 反射定位控制器方法失败时抛出
     */
    @Test
    void anonymousBlockedFromNoteDetailEndpoint() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/notes/by-slug/welcome");
        MockHttpServletResponse response = new MockHttpServletResponse();
        Method method = NoteController.class.getDeclaredMethod("getBySlug", String.class);
        HandlerMethod handlerMethod = new HandlerMethod(noteController, method);

        assertThatThrownBy(() -> authInterceptor.preHandle(request, response, handlerMethod))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.UNAUTHORIZED);
    }

    /**
     * 验证已登录用户携带有效令牌请求文章详情接口时可以通过拦截器放行。
     *
     * @throws Exception 反射定位控制器方法失败时抛出
     */
    @Test
    void authenticatedAllowedOnNoteDetailEndpoint() throws Exception {
        String token = jwtTokenService.createAccessToken(1001L, "admin", "ADMIN");
        when(banService.isBanned(1001L)).thenReturn(false);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/notes/by-slug/welcome");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        Method method = NoteController.class.getDeclaredMethod("getBySlug", String.class);
        HandlerMethod handlerMethod = new HandlerMethod(noteController, method);

        boolean allowed = authInterceptor.preHandle(request, response, handlerMethod);

        assertThat(allowed).isTrue();
        assertThat(UserContext.getUserId()).isEqualTo(1001L);
    }

    /**
     * 验证未登录访客仍可请求目录树接口以支撑首页顶部专题导览。
     *
     * @throws Exception 反射定位控制器方法失败时抛出
     */
    @Test
    void anonymousAllowedOnNoteTreeEndpointForHomepageNav() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/notes/tree");
        MockHttpServletResponse response = new MockHttpServletResponse();
        Method method = NoteController.class.getDeclaredMethod("getTree");
        HandlerMethod handlerMethod = new HandlerMethod(noteController, method);

        boolean allowed = authInterceptor.preHandle(request, response, handlerMethod);

        assertThat(allowed).isTrue();
        assertThat(UserContext.get()).isNull();
    }
}
