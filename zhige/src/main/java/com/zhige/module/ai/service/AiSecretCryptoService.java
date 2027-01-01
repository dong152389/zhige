package com.zhige.module.ai.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AI 模型 API Key 加解密与脱敏服务。
 * <p>
 * 基于 AES-256-GCM 认证加密算法保护数据库中的模型密钥；主密钥优先取自
 * {@code zhige.ai.encrypt-secret}，未配置时回退使用 {@code zhige.jwt.secret} 经 SHA-256 派生。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiSecretCryptoService {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final String KEY_ALGORITHM = "AES";
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;
    private static final String CIPHER_PREFIX = "v1:";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final ZhigeProperties zhigeProperties;

    /**
     * 使用 AES-256-GCM 加密明文 API Key。
     *
     * @param plainText 待加密的明文密钥，空值或纯空白时返回空字符串
     * @return 带版本前缀的 Base64 密文字符串
     * @throws BizException 加密过程发生异常时抛出
     */
    public String encrypt(String plainText) {
        if (StrUtil.isBlank(plainText)) {
            return "";
        }
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            SECURE_RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, deriveKey(), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] encrypted = cipher.doFinal(plainText.trim().getBytes(StandardCharsets.UTF_8));
            byte[] payload = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, payload, 0, iv.length);
            System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
            return CIPHER_PREFIX + Base64.getEncoder().encodeToString(payload);
        } catch (Exception ex) {
            log.error("加密 AI 模型 API Key 失败：{}", ex.getMessage());
            throw new BizException(ErrorCodeConstants.AI_SECRET_CRYPTO_FAILED);
        }
    }

    /**
     * 解密 AES-256-GCM 密文恢复明文 API Key。
     *
     * @param cipherText 待解密的密文字符串，为空时返回空字符串
     * @return 解密后的明文密钥
     * @throws BizException 密文损坏或密钥不匹配导致解密失败时抛出
     */
    public String decrypt(String cipherText) {
        if (StrUtil.isBlank(cipherText)) {
            return "";
        }
        String trimmed = cipherText.trim();
        if (!trimmed.startsWith(CIPHER_PREFIX)) {
            log.error("检测到不支持的 AI 密钥密文格式");
            throw new BizException(ErrorCodeConstants.AI_SECRET_CRYPTO_FAILED);
        }
        try {
            byte[] payload = Base64.getDecoder().decode(trimmed.substring(CIPHER_PREFIX.length()));
            if (payload.length <= IV_LENGTH_BYTES) {
                throw new IllegalArgumentException("密文长度不足");
            }
            byte[] iv = new byte[IV_LENGTH_BYTES];
            byte[] encrypted = new byte[payload.length - IV_LENGTH_BYTES];
            System.arraycopy(payload, 0, iv, 0, IV_LENGTH_BYTES);
            System.arraycopy(payload, IV_LENGTH_BYTES, encrypted, 0, encrypted.length);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("解密 AI 模型 API Key 失败：{}", ex.getMessage());
            throw new BizException(ErrorCodeConstants.AI_SECRET_CRYPTO_FAILED);
        }
    }

    /**
     * 生成用于前端安全展示的 API Key 脱敏字符串（例如 {@code sk-****abcd}）。
     *
     * @param plainText 原始明文 API Key
     * @return 脱敏后的掩码文本；输入为空时返回空字符串
     */
    public String mask(String plainText) {
        if (StrUtil.isBlank(plainText)) {
            return "";
        }
        String trimmed = plainText.trim();
        int len = trimmed.length();
        if (len <= 4) {
            return "****";
        }
        if (len <= 8) {
            return trimmed.charAt(0) + "****" + trimmed.charAt(len - 1);
        }
        String prefix = trimmed.startsWith("sk-") && len > 10
                ? "sk-"
                : trimmed.substring(0, 3);
        String suffix = trimmed.substring(len - 4);
        return prefix + "****" + suffix;
    }

    /**
     * 从配置密钥经 SHA-256 摘要派生 256 位 AES 对称密钥。
     *
     * @return AES 密钥规范对象
     * @throws Exception 摘要算法不可用时抛出
     */
    private SecretKeySpec deriveKey() throws Exception {
        String configuredSecret = zhigeProperties.getAi() != null
                ? zhigeProperties.getAi().getEncryptSecret()
                : "";
        String sourceSecret = StrUtil.isNotBlank(configuredSecret)
                ? configuredSecret.trim()
                : StrUtil.nullToEmpty(zhigeProperties.getJwt().getSecret());
        if (StrUtil.isBlank(sourceSecret)) {
            sourceSecret = "zhige-ai-default-fallback-secret";
        }
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        byte[] keyBytes = sha256.digest(sourceSecret.getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(keyBytes, KEY_ALGORITHM);
    }
}
