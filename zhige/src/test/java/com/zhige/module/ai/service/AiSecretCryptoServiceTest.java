package com.zhige.module.ai.service;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * AI 模型 API Key AES-256-GCM 加解密与脱敏服务单元测试。
 */
class AiSecretCryptoServiceTest {

    private ZhigeProperties properties;
    private AiSecretCryptoService cryptoService;

    /**
     * 初始化测试配置与加密服务实例。
     */
    @BeforeEach
    void setUp() {
        properties = new ZhigeProperties();
        properties.getAi().setEncryptSecret("zhige-unit-test-ai-encrypt-secret-2026");
        cryptoService = new AiSecretCryptoService(properties);
    }

    /**
     * 验证明文密钥经过 AES-GCM 加密与解密后可无损还原，且每次加密使用随机 IV 产生不同密文。
     */
    @Test
    void encryptDecryptRoundTripAndRandomIv() {
        String plain = "sk-1234567890abcdefXYZ";
        String cipher1 = cryptoService.encrypt(plain);
        String cipher2 = cryptoService.encrypt(plain);

        assertThat(cipher1).startsWith("v1:");
        assertThat(cipher2).startsWith("v1:");
        assertThat(cipher1).isNotEqualTo(cipher2);
        assertThat(cryptoService.decrypt(cipher1)).isEqualTo(plain);
        assertThat(cryptoService.decrypt(cipher2)).isEqualTo(plain);
    }

    /**
     * 验证空值与纯空白密钥加解密及脱敏均返回空字符串。
     */
    @Test
    void blankValuesHandledGracefully() {
        assertThat(cryptoService.encrypt("")).isEmpty();
        assertThat(cryptoService.encrypt("   ")).isEmpty();
        assertThat(cryptoService.encrypt(null)).isEmpty();
        assertThat(cryptoService.decrypt("")).isEmpty();
        assertThat(cryptoService.decrypt(null)).isEmpty();
        assertThat(cryptoService.mask("")).isEmpty();
        assertThat(cryptoService.mask(null)).isEmpty();
    }

    /**
     * 验证 API Key 脱敏格式正确掩盖中间敏感字符。
     */
    @Test
    void maskFormatsKeySafely() {
        assertThat(cryptoService.mask("sk-1234567890abcd")).isEqualTo("sk-****abcd");
        assertThat(cryptoService.mask("abc")).isEqualTo("****");
        assertThat(cryptoService.mask("123456")).isEqualTo("1****6");
        assertThat(cryptoService.mask("tok_abcdefghij9876")).isEqualTo("tok****9876");
    }

    /**
     * 验证未显式设置 encryptSecret 时可回退至 jwt.secret 派生密钥完成加解密。
     */
    @Test
    void fallsBackToJwtSecretWhenEncryptSecretBlank() {
        properties.getAi().setEncryptSecret("");
        properties.getJwt().setSecret("fallback-jwt-secret-value-for-ai-crypto");
        AiSecretCryptoService fallbackService = new AiSecretCryptoService(properties);

        String cipher = fallbackService.encrypt("sk-fallback-key-9999");
        assertThat(fallbackService.decrypt(cipher)).isEqualTo("sk-fallback-key-9999");
    }

    /**
     * 验证篡改密文或使用错误格式会触发解密失败业务异常。
     */
    @Test
    void tamperedOrInvalidCipherThrowsBizException() {
        assertThatThrownBy(() -> cryptoService.decrypt("invalid-prefix-abc"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.AI_SECRET_CRYPTO_FAILED);

        String cipher = cryptoService.encrypt("sk-secure-key-1234");
        String corrupted = cipher.substring(0, cipher.length() - 2) + "AA";
        assertThatThrownBy(() -> cryptoService.decrypt(corrupted))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.AI_SECRET_CRYPTO_FAILED);
    }
}
