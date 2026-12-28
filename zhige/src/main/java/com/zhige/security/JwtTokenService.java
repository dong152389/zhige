package com.zhige.security;

import cn.hutool.core.util.StrUtil;
import cn.hutool.jwt.JWT;
import cn.hutool.jwt.JWTPayload;
import cn.hutool.jwt.JWTValidator;
import cn.hutool.jwt.signers.JWTSigner;
import cn.hutool.jwt.signers.JWTSignerUtil;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

/**
 * JWT 令牌签发与解析校验服务。
 * <p>
 * 基于 HS256 签名算法管理用户访问令牌及受密码保护文档的访问凭证令牌。
 */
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
    private static final String CLAIM_MUST_CHANGE_CREDENTIALS = "mcc";
    private static final String CLAIM_BOOK_ID = "bookId";
    private static final String CLAIM_PASSWORD_VERSION = "pwdVer";

    private final ZhigeProperties zhigeProperties;

    /**
     * 文档访问密码凭证解析后的声明载体。
     *
     * @param bookId          目标文档集合 ID
     * @param passwordVersion 凭证签发时的密码版本号
     */
    public record BookAccessClaims(Long bookId, int passwordVersion) {
    }

    /**
     * 按配置的有效期签发用户访问令牌（默认已完成首次凭证初始化）。
     *
     * @param userId   用户 ID
     * @param username 用户名
     * @param role     用户角色标识
     * @return 签名后的 JWT 访问令牌字符串
     */
    public String createAccessToken(Long userId, String username, String role) {
        return createAccessToken(userId, username, role, false);
    }

    /**
     * 按配置的有效期签发用户访问令牌，并写入首次强制改密/改账号状态声明。
     *
     * @param userId                用户 ID
     * @param username              用户名
     * @param role                  用户角色标识
     * @param mustChangeCredentials 是否需要首次登录后强制修改账号、邮箱与密码
     * @return 签名后的 JWT 访问令牌字符串
     */
    public String createAccessToken(Long userId, String username, String role, boolean mustChangeCredentials) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(zhigeProperties.getJwt().getAccessTokenExpireMinutes(), ChronoUnit.MINUTES);
        return createAccessToken(userId, username, role, mustChangeCredentials, now, expiresAt);
    }

    /**
     * 按指定的签发时间与过期时间创建用户访问令牌（便于测试精确控制时间窗）。
     *
     * @param userId    用户 ID
     * @param username  用户名
     * @param role      用户角色标识
     * @param issuedAt  签发时间
     * @param expiresAt 过期时间
     * @return 签名后的 JWT 访问令牌字符串
     */
    String createAccessToken(Long userId, String username, String role, Instant issuedAt, Instant expiresAt) {
        return createAccessToken(userId, username, role, false, issuedAt, expiresAt);
    }

    /**
     * 按指定的签发时间、过期时间与初始化状态创建用户访问令牌。
     *
     * @param userId                用户 ID
     * @param username              用户名
     * @param role                  用户角色标识
     * @param mustChangeCredentials 是否需要首次登录后强制修改账号、邮箱与密码
     * @param issuedAt              签发时间
     * @param expiresAt             过期时间
     * @return 签名后的 JWT 访问令牌字符串
     */
    String createAccessToken(Long userId,
                             String username,
                             String role,
                             boolean mustChangeCredentials,
                             Instant issuedAt,
                             Instant expiresAt) {
        return JWT.create()
                .setPayload(CLAIM_TYPE, TOKEN_TYPE_ACCESS)
                .setPayload(JWTPayload.SUBJECT, String.valueOf(userId))
                .setPayload(CLAIM_USER_ID, String.valueOf(userId))
                .setPayload(CLAIM_USERNAME, username)
                .setPayload(CLAIM_ROLE, role)
                .setPayload(CLAIM_MUST_CHANGE_CREDENTIALS, mustChangeCredentials)
                .setIssuedAt(Date.from(issuedAt))
                .setExpiresAt(Date.from(expiresAt))
                .setSigner(hs256Signer())
                .sign();
    }

    /**
     * 校验并解析用户访问令牌，还原用户身份主体。
     *
     * @param token 待校验的 JWT 访问令牌
     * @return 解析出的用户身份主体
     * @throws BizException 当令牌为空、签名不合法、已过期或关键声明缺失/格式错误时抛出
     */
    public UserPrincipal parseAccessToken(String token) {
        JWT jwt = validateAndParse(token, TOKEN_TYPE_ACCESS, ErrorCodeConstants.UNAUTHORIZED);
        try {
            String uidStr = StrUtil.toStringOrNull(jwt.getPayload(CLAIM_USER_ID));
            String username = StrUtil.toStringOrNull(jwt.getPayload(CLAIM_USERNAME));
            String role = StrUtil.toStringOrNull(jwt.getPayload(CLAIM_ROLE));
            boolean mustChangeCredentials = Boolean.parseBoolean(
                    StrUtil.blankToDefault(StrUtil.toStringOrNull(jwt.getPayload(CLAIM_MUST_CHANGE_CREDENTIALS)), "false"));
            if (StrUtil.isBlank(uidStr) || StrUtil.isBlank(username) || StrUtil.isBlank(role)) {
                throw new BizException(ErrorCodeConstants.UNAUTHORIZED);
            }
            return new UserPrincipal(Long.parseLong(uidStr), username, role, mustChangeCredentials);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.debug("从访问令牌中解析用户声明失败: {}", ex.getMessage());
            throw new BizException(ErrorCodeConstants.UNAUTHORIZED);
        }
    }

    /**
     * 按配置的有效期签发访问密码凭证令牌。
     *
     * @param bookId          目标文档集合 ID
     * @param passwordVersion 当前密码版本号
     * @return 签名后的 JWT 访问凭证令牌
     */
    public String createBookAccessToken(Long bookId, int passwordVersion) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(zhigeProperties.getJwt().getBookAccessTokenExpireHours(), ChronoUnit.HOURS);
        return createBookAccessToken(bookId, passwordVersion, now, expiresAt);
    }

    /**
     * 按指定的签发时间与过期时间创建访问密码凭证令牌。
     *
     * @param bookId          目标文档集合 ID
     * @param passwordVersion 当前密码版本号
     * @param issuedAt        签发时间
     * @param expiresAt       过期时间
     * @return 签名后的 JWT 访问凭证令牌
     */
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

    /**
     * 校验并解析访问密码凭证令牌。
     *
     * @param token 待校验的 JWT 访问凭证令牌
     * @return 解析后的文档访问声明
     * @throws BizException 当凭证无效、过期或声明格式错误时抛出
     */
    public BookAccessClaims parseBookAccessToken(String token) {
        JWT jwt = validateAndParse(token, TOKEN_TYPE_BOOK_ACCESS, ErrorCodeConstants.BOOK_PASSWORD_REQUIRED);
        try {
            String bookIdStr = StrUtil.toStringOrNull(jwt.getPayload(CLAIM_BOOK_ID));
            Object pwdVerObj = jwt.getPayload(CLAIM_PASSWORD_VERSION);
            if (StrUtil.isBlank(bookIdStr) || pwdVerObj == null) {
                throw new BizException(ErrorCodeConstants.BOOK_PASSWORD_REQUIRED);
            }
            int passwordVersion = Integer.parseInt(String.valueOf(pwdVerObj));
            return new BookAccessClaims(Long.parseLong(bookIdStr), passwordVersion);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.debug("解析文档访问密码凭证声明失败: {}", ex.getMessage());
            throw new BizException(ErrorCodeConstants.BOOK_PASSWORD_REQUIRED);
        }
    }

    /**
     * 获取访问令牌的有效期秒数。
     *
     * @return 访问令牌 TTL（单位：秒）
     */
    public long getAccessTokenExpiresInSeconds() {
        return zhigeProperties.getJwt().getAccessTokenExpireMinutes() * 60L;
    }

    /**
     * 获取访问密码凭证令牌的有效期秒数。
     *
     * @return 访问密码凭证 TTL（单位：秒）
     */
    public long getBookAccessTokenExpiresInSeconds() {
        return zhigeProperties.getJwt().getBookAccessTokenExpireHours() * 3600L;
    }

    /**
     * 校验 JWT 算法签名、有效期及令牌类型声明。
     *
     * @param token        原始 JWT 字符串
     * @param expectedType 期望的 {@code typ} 声明值
     * @param errorCode    校验失败时抛出的错误码对象
     * @return 通过校验的 {@link JWT} 对象
     * @throws BizException 当令牌为空、验签/过期校验失败或类型不匹配时抛出
     */
    private JWT validateAndParse(String token, String expectedType, ErrorCode errorCode) {
        if (StrUtil.isBlank(token)) {
            throw new BizException(errorCode);
        }
        try {
            JWT jwt = JWT.of(token);
            JWTValidator.of(jwt)
                    .validateAlgorithm(hs256Signer())
                    .validateDate(new Date(), 0L);

            String tokenType = StrUtil.toStringOrNull(jwt.getPayload(CLAIM_TYPE));
            if (!expectedType.equals(tokenType)) {
                throw new BizException(errorCode);
            }
            return jwt;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.debug("JWT 校验失败，令牌类型 {}: {}", expectedType, ex.getMessage());
            throw new BizException(errorCode);
        }
    }

    /**
     * 基于配置密钥创建 HS256 JWT 签名器。
     *
     * @return HS256 签名器实例
     * @throws IllegalStateException 当 {@code zhige.jwt.secret} 为空时抛出
     */
    private JWTSigner hs256Signer() {
        String secret = zhigeProperties.getJwt().getSecret();
        if (StrUtil.isBlank(secret)) {
            throw new IllegalStateException("zhige.jwt.secret must not be blank");
        }
        return JWTSignerUtil.hs256(secret.getBytes(StandardCharsets.UTF_8));
    }
}
