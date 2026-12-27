package com.zhige.security;

import cn.hutool.core.util.StrUtil;
import cn.hutool.jwt.JWT;
import cn.hutool.jwt.JWTPayload;
import cn.hutool.jwt.JWTValidator;
import cn.hutool.jwt.signers.JWTSigner;
import cn.hutool.jwt.signers.JWTSignerUtil;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Slf4j
@Service
@RequiredArgsConstructor
public class JwtTokenService {

    public static final String TOKEN_TYPE_ACCESS = "access";
    public static final String TOKEN_TYPE_BOOK_ACCESS = "book_access";

    private static final String CLAIM_TYPE = "typ";
    private static final String CLAIM_USER_ID = "uid";
    private static final String CLAIM_USERNAME = "username";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_BOOK_ID = "bookId";
    private static final String CLAIM_PASSWORD_VERSION = "pwdVer";

    private final ZhigeProperties zhigeProperties;

    public record BookAccessClaims(Long bookId, int passwordVersion) {
    }

    public String createAccessToken(Long userId, String username, String role) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(zhigeProperties.getJwt().getAccessTokenExpireMinutes(), ChronoUnit.MINUTES);
        return createAccessToken(userId, username, role, now, expiresAt);
    }

    String createAccessToken(Long userId, String username, String role, Instant issuedAt, Instant expiresAt) {
        return JWT.create()
                .setPayload(CLAIM_TYPE, TOKEN_TYPE_ACCESS)
                .setPayload(JWTPayload.SUBJECT, String.valueOf(userId))
                .setPayload(CLAIM_USER_ID, String.valueOf(userId))
                .setPayload(CLAIM_USERNAME, username)
                .setPayload(CLAIM_ROLE, role)
                .setIssuedAt(Date.from(issuedAt))
                .setExpiresAt(Date.from(expiresAt))
                .setSigner(hs256Signer())
                .sign();
    }

    public UserPrincipal parseAccessToken(String token) {
        JWT jwt = validateAndParse(token, TOKEN_TYPE_ACCESS, ErrorCode.UNAUTHORIZED, ErrorCode.UNAUTHORIZED.getMessage());
        try {
            String uidStr = StrUtil.toStringOrNull(jwt.getPayload(CLAIM_USER_ID));
            String username = StrUtil.toStringOrNull(jwt.getPayload(CLAIM_USERNAME));
            String role = StrUtil.toStringOrNull(jwt.getPayload(CLAIM_ROLE));
            if (StrUtil.isBlank(uidStr) || StrUtil.isBlank(username) || StrUtil.isBlank(role)) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
            return new UserPrincipal(Long.parseLong(uidStr), username, role);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.debug("Failed to extract user claims from access token: {}", ex.getMessage());
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
    }

    public String createBookAccessToken(Long bookId, int passwordVersion) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(zhigeProperties.getJwt().getBookAccessTokenExpireHours(), ChronoUnit.HOURS);
        return createBookAccessToken(bookId, passwordVersion, now, expiresAt);
    }

    String createBookAccessToken(Long bookId, int passwordVersion, Instant issuedAt, Instant expiresAt) {
        return JWT.create()
                .setPayload(CLAIM_TYPE, TOKEN_TYPE_BOOK_ACCESS)
                .setPayload(CLAIM_BOOK_ID, String.valueOf(bookId))
                .setPayload(CLAIM_PASSWORD_VERSION, passwordVersion)
                .setIssuedAt(Date.from(issuedAt))
                .setExpiresAt(Date.from(expiresAt))
                .setSigner(hs256Signer())
                .sign();
    }

    public BookAccessClaims parseBookAccessToken(String token) {
        JWT jwt = validateAndParse(token, TOKEN_TYPE_BOOK_ACCESS, ErrorCode.BOOK_PASSWORD_REQUIRED, "访问密码凭证无效或已过期");
        try {
            String bookIdStr = StrUtil.toStringOrNull(jwt.getPayload(CLAIM_BOOK_ID));
            Object pwdVerObj = jwt.getPayload(CLAIM_PASSWORD_VERSION);
            if (StrUtil.isBlank(bookIdStr) || pwdVerObj == null) {
                throw new BizException(ErrorCode.BOOK_PASSWORD_REQUIRED, "访问密码凭证无效或已过期");
            }
            int passwordVersion = Integer.parseInt(String.valueOf(pwdVerObj));
            return new BookAccessClaims(Long.parseLong(bookIdStr), passwordVersion);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.debug("Failed to extract book access claims: {}", ex.getMessage());
            throw new BizException(ErrorCode.BOOK_PASSWORD_REQUIRED, "访问密码凭证无效或已过期");
        }
    }

    public long getAccessTokenExpiresInSeconds() {
        return zhigeProperties.getJwt().getAccessTokenExpireMinutes() * 60L;
    }

    public long getBookAccessTokenExpiresInSeconds() {
        return zhigeProperties.getJwt().getBookAccessTokenExpireHours() * 3600L;
    }

    private JWT validateAndParse(String token, String expectedType, ErrorCode errorCode, String errorMessage) {
        if (StrUtil.isBlank(token)) {
            throw new BizException(errorCode, errorMessage);
        }
        try {
            JWT jwt = JWT.of(token);
            JWTValidator.of(jwt)
                    .validateAlgorithm(hs256Signer())
                    .validateDate(new Date(), 0L);

            String tokenType = StrUtil.toStringOrNull(jwt.getPayload(CLAIM_TYPE));
            if (!expectedType.equals(tokenType)) {
                throw new BizException(errorCode, errorMessage);
            }
            return jwt;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.debug("JWT validation failed for type {}: {}", expectedType, ex.getMessage());
            throw new BizException(errorCode, errorMessage);
        }
    }

    private JWTSigner hs256Signer() {
        String secret = zhigeProperties.getJwt().getSecret();
        if (StrUtil.isBlank(secret)) {
            throw new IllegalStateException("zhige.jwt.secret must not be blank");
        }
        return JWTSignerUtil.hs256(secret.getBytes(StandardCharsets.UTF_8));
    }
}
