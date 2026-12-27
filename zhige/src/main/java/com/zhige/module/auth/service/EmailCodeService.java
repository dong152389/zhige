package com.zhige.module.auth.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailCodeService {

    static final String CODE_KEY_PREFIX = "auth:email_code:";

    private final SecureRandom secureRandom = new SecureRandom();
    private final StringRedisTemplate redisTemplate;
    private final ZhigeProperties zhigeProperties;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;

    public void generateAndSend(String rawEmail) {
        String email = normalizeEmail(rawEmail);
        String code = String.format("%06d", secureRandom.nextInt(1_000_000));
        long ttlSeconds = zhigeProperties.getMail().getCodeTtlSeconds();

        redisTemplate.opsForValue().set(codeKey(email), code, Duration.ofSeconds(ttlSeconds));

        if (zhigeProperties.getMail().isEnabled()) {
            sendRealEmail(email, code, ttlSeconds);
        } else {
            log.info("[DEV MAIL] Verification code for {} is: {}", email, code);
        }
    }

    public void verifyAndConsume(String rawEmail, String rawCode) {
        String email = normalizeEmail(rawEmail);
        String code = StrUtil.trim(rawCode);
        String key = codeKey(email);
        String stored = redisTemplate.opsForValue().get(key);
        if (StrUtil.isBlank(stored) || !stored.equals(code)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "邮箱验证码错误或已过期");
        }
        redisTemplate.delete(key);
    }

    private void sendRealEmail(String email, String code, long ttlSeconds) {
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.error("zhige.mail.enabled=true but no JavaMailSender bean is available");
            throw new BizException(ErrorCode.INTERNAL_ERROR, "邮件服务暂不可用");
        }
        long minutes = Math.max(1L, ttlSeconds / 60L);
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(zhigeProperties.getMail().getFrom());
        message.setTo(email);
        message.setSubject("知阁注册验证码");
        message.setText("您好，您正在注册知阁账号，验证码为：" + code + "，有效期 " + minutes + " 分钟。如非本人操作请忽略。");
        mailSender.send(message);
    }

    private String normalizeEmail(String email) {
        return StrUtil.trim(email).toLowerCase(Locale.ROOT);
    }

    static String codeKey(String normalizedEmail) {
        return CODE_KEY_PREFIX + normalizedEmail;
    }
}
