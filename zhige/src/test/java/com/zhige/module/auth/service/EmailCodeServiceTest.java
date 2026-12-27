package com.zhige.module.auth.service;

import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailCodeServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @Mock
    private ObjectProvider<JavaMailSender> mailSenderProvider;
    @Mock
    private JavaMailSender mailSender;

    @Test
    void generateAndSendStoresSixDigitCodeInRedisWithoutMailSenderWhenDisabled() {
        ZhigeProperties properties = new ZhigeProperties();
        properties.getMail().setEnabled(false);
        properties.getMail().setCodeTtlSeconds(300);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        EmailCodeService service = new EmailCodeService(redisTemplate, properties, mailSenderProvider);
        service.generateAndSend("Alice@Example.com");

        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(eq("auth:email_code:alice@example.com"), codeCaptor.capture(), eq(Duration.ofSeconds(300)));
        assertThat(codeCaptor.getValue()).matches("^\\d{6}$");
    }

    @Test
    void generateAndSendDispatchesEmailWhenEnabled() {
        ZhigeProperties properties = new ZhigeProperties();
        properties.getMail().setEnabled(true);
        properties.getMail().setFrom("noreply@zhige.test");
        properties.getMail().setCodeTtlSeconds(300);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);

        EmailCodeService service = new EmailCodeService(redisTemplate, properties, mailSenderProvider);
        service.generateAndSend("bob@example.com");

        verify(mailSender).send(org.mockito.ArgumentMatchers.any(SimpleMailMessage.class));
    }

    @Test
    void verifyAndConsumeDeletesCodeOnMatchAndRejectsMismatch() {
        ZhigeProperties properties = new ZhigeProperties();
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("auth:email_code:alice@example.com")).thenReturn("654321");

        EmailCodeService service = new EmailCodeService(redisTemplate, properties, mailSenderProvider);
        assertThatThrownBy(() -> service.verifyAndConsume("alice@example.com", "000000"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        service.verifyAndConsume("Alice@Example.com", "654321");
        verify(redisTemplate).delete("auth:email_code:alice@example.com");
    }
}
