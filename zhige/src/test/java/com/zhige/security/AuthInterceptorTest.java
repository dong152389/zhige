package com.zhige.security;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import com.zhige.security.annotation.AllowPendingCredentialsChange;
import com.zhige.security.annotation.RateLimit;
import com.zhige.security.annotation.RequireAdmin;
import com.zhige.security.annotation.RequireAuth;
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

import jakarta.servlet.DispatcherType;
import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthInterceptorTest {

    @Mock
    private BanService banService;

    @Mock
    private RateLimitService rateLimitService;

    private JwtTokenService jwtTokenService;
    private AuthInterceptor interceptor;
    private SampleController controller;

    @BeforeEach
    void setUp() {
        ZhigeProperties properties = new ZhigeProperties();
        properties.getJwt().setSecret("interceptor-test-secret-key-at-least-32-bytes");
        jwtTokenService = new JwtTokenService(properties);
        interceptor = new AuthInterceptor(jwtTokenService, banService, rateLimitService);
        controller = new SampleController();
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void anonymousAllowedOnPublicRoute() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/public/users/alice");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        HandlerMethod hm = handlerMethod("publicEndpoint");

        boolean allowed = interceptor.preHandle(req, resp, hm);

        assertThat(allowed).isTrue();
        assertThat(UserContext.get()).isNull();
    }

    @Test
    void invalidOptionalTokenIgnoredOnPublicRoute() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/auth/refresh");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer expired-or-invalid-token");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(req, resp, handlerMethod("publicEndpoint"));

        assertThat(allowed).isTrue();
        assertThat(UserContext.get()).isNull();
    }

    @Test
    void requireAuthRejectsMissingTokenWith40101() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/users/me");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        HandlerMethod hm = handlerMethod("authEndpoint");

        assertThatThrownBy(() -> interceptor.preHandle(req, resp, hm))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.UNAUTHORIZED);
    }

    @Test
    void requireAuthRejectsInvalidTokenWith40101() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/users/me");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer not-a-valid-jwt");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        HandlerMethod hm = handlerMethod("authEndpoint");

        assertThatThrownBy(() -> interceptor.preHandle(req, resp, hm))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.UNAUTHORIZED);
    }

    @Test
    void requireAuthAllowsValidActiveUserAndClearsContextAfterCompletion() throws Exception {
        String token = jwtTokenService.createAccessToken(1001L, "alice", "USER");
        when(banService.isBanned(1001L)).thenReturn(false);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/users/me");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        HandlerMethod hm = handlerMethod("authEndpoint");

        boolean allowed = interceptor.preHandle(req, resp, hm);

        assertThat(allowed).isTrue();
        assertThat(UserContext.get()).isEqualTo(new UserPrincipal(1001L, "alice", "USER"));

        interceptor.afterCompletion(req, resp, hm, null);
        assertThat(UserContext.get()).isNull();
    }

    @Test
    void bannedUserRejectedWithAccountBanned() throws Exception {
        String token = jwtTokenService.createAccessToken(1002L, "bannedUser", "USER");
        when(banService.isBanned(1002L)).thenReturn(true);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/users/me");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        HandlerMethod hm = handlerMethod("authEndpoint");

        assertThatThrownBy(() -> interceptor.preHandle(req, resp, hm))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ACCOUNT_BANNED);
        assertThat(UserContext.get()).isNull();
    }

    @Test
    void requireAdminRejectsRegularUserWithAdminPermissionRequiredAndClearsContext() throws Exception {
        String token = jwtTokenService.createAccessToken(1003L, "bob", "USER");
        when(banService.isBanned(1003L)).thenReturn(false);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/admin/users");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        HandlerMethod hm = handlerMethod("adminEndpoint");

        assertThatThrownBy(() -> interceptor.preHandle(req, resp, hm))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ADMIN_PERMISSION_REQUIRED);
        assertThat(UserContext.get()).isNull();
    }

    @Test
    void requireAdminAllowsAdminUser() throws Exception {
        String token = jwtTokenService.createAccessToken(1004L, "root", "ADMIN");
        when(banService.isBanned(1004L)).thenReturn(false);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/admin/users");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        HandlerMethod hm = handlerMethod("adminEndpoint");

        boolean allowed = interceptor.preHandle(req, resp, hm);

        assertThat(allowed).isTrue();
        assertThat(UserContext.get()).isNotNull();
        assertThat(UserContext.get().isAdmin()).isTrue();
    }

    @Test
    void rateLimitAnnotationDelegatesToRateLimitService() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        when(rateLimitService.resolveClientIp(req)).thenReturn("127.0.0.1");
        doThrow(new BizException(ErrorCodeConstants.TOO_MANY_REQUESTS))
                .when(rateLimitService).checkAndConsume(anyString(), anyInt(), anyInt());

        assertThatThrownBy(() -> interceptor.preHandle(req, resp, handlerMethod("rateLimitedEndpoint")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.TOO_MANY_REQUESTS);
        verify(rateLimitService).checkAndConsume("test:limit:127.0.0.1", 5, 60);
    }

    @Test
    void pendingCredentialsChangeBlocksNormalProtectedEndpointsWith40306() throws Exception {
        String token = jwtTokenService.createAccessToken(1L, "admin", "ADMIN", true);
        when(banService.isBanned(1L)).thenReturn(false);

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/notes");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        MockHttpServletResponse resp = new MockHttpServletResponse();

        assertThatThrownBy(() -> interceptor.preHandle(req, resp, handlerMethod("adminEndpoint")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.CREDENTIALS_CHANGE_REQUIRED);
        assertThat(UserContext.get()).isNull();
    }

    @Test
    void pendingCredentialsChangeAllowsExplicitlyAnnotatedEndpoints() throws Exception {
        String token = jwtTokenService.createAccessToken(1L, "admin", "ADMIN", true);
        when(banService.isBanned(1L)).thenReturn(false);

        MockHttpServletRequest req = new MockHttpServletRequest("PUT", "/api/users/me/initial-credentials");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        MockHttpServletResponse resp = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(req, resp, handlerMethod("pendingSetupEndpoint"));

        assertThat(allowed).isTrue();
        assertThat(UserContext.get()).isEqualTo(new UserPrincipal(1L, "admin", "ADMIN", true));
    }

    @Test
    void asyncDispatchBypassesAuthAndRateLimitRecheck() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/ai/chat/stream");
        req.setDispatcherType(DispatcherType.ASYNC);
        MockHttpServletResponse resp = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(req, resp, handlerMethod("authEndpoint"));

        assertThat(allowed).isTrue();
        assertThat(UserContext.get()).isNull();
    }

    private HandlerMethod handlerMethod(String methodName) throws NoSuchMethodException {
        Method method = SampleController.class.getDeclaredMethod(methodName);
        return new HandlerMethod(controller, method);
    }

    static class SampleController {
        public void publicEndpoint() {
        }

        @RequireAuth
        public void authEndpoint() {
        }

        @RequireAdmin
        public void adminEndpoint() {
        }

        @RequireAuth
        @AllowPendingCredentialsChange
        public void pendingSetupEndpoint() {
        }

        @RateLimit(key = "test:limit", maxRequests = 5, windowSeconds = 60)
        public void rateLimitedEndpoint() {
        }
    }
}
