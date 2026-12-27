package com.zhige.module.kb.service;

import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.kb.constant.KbConstants;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.mapper.KbBookMapper;
import com.zhige.security.JwtTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbAccessServiceTest {

    @Mock
    private KbBookMapper kbBookMapper;

    private JwtTokenService jwtTokenService;
    private KbAccessService kbAccessService;

    @BeforeEach
    void setUp() {
        ZhigeProperties props = new ZhigeProperties();
        props.getJwt().setSecret("zhige-test-secret-key-at-least-32-bytes-long-12345");
        props.getJwt().setBookAccessTokenExpireHours(24);
        jwtTokenService = new JwtTokenService(props);
        kbAccessService = new KbAccessService(kbBookMapper, jwtTokenService);
    }

    @Test
    void requireActiveBookReturnsBookWhenActiveAndThrowsWhenDeletedOrMissing() {
        KbBook active = baseBook(100L, 1L, KbConstants.VISIBILITY_PUBLIC, KbConstants.AUDIT_STATUS_NORMAL, 0L);
        when(kbBookMapper.selectById(100L)).thenReturn(active);
        assertThat(kbAccessService.requireActiveBook(100L)).isSameAs(active);

        when(kbBookMapper.selectById(101L)).thenReturn(null);
        assertThatThrownBy(() -> kbAccessService.requireActiveBook(101L))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);

        KbBook deleted = baseBook(102L, 1L, KbConstants.VISIBILITY_PUBLIC, KbConstants.AUDIT_STATUS_NORMAL, 1700000L);
        when(kbBookMapper.selectById(102L)).thenReturn(deleted);
        assertThatThrownBy(() -> kbAccessService.requireActiveBook(102L))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void assertCanWriteAllowsOwnerOnly() {
        KbBook book = baseBook(100L, 1L, KbConstants.VISIBILITY_PUBLIC, KbConstants.AUDIT_STATUS_NORMAL, 0L);

        assertThatCode(() -> kbAccessService.assertCanWrite(1L, book)).doesNotThrowAnyException();

        assertThatThrownBy(() -> kbAccessService.assertCanWrite(2L, book))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        assertThatThrownBy(() -> kbAccessService.assertCanWrite(null, book))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void ownerCanAlwaysReadEvenWhenPrivatePasswordOrTakedown() {
        KbBook privateBook = baseBook(100L, 1L, KbConstants.VISIBILITY_PRIVATE, KbConstants.AUDIT_STATUS_NORMAL, 0L);
        KbBook takedownBook = baseBook(101L, 1L, KbConstants.VISIBILITY_PUBLIC, KbConstants.AUDIT_STATUS_TAKEDOWN, 0L);
        KbBook passwordBook = baseBook(102L, 1L, KbConstants.VISIBILITY_PASSWORD, KbConstants.AUDIT_STATUS_TAKEDOWN, 0L);

        assertThatCode(() -> kbAccessService.assertCanRead(1L, privateBook, null)).doesNotThrowAnyException();
        assertThatCode(() -> kbAccessService.assertCanRead(1L, takedownBook, null)).doesNotThrowAnyException();
        assertThatCode(() -> kbAccessService.assertCanRead(1L, passwordBook, null)).doesNotThrowAnyException();
    }

    @Test
    void publicBookAllowedForNonOwnerAndAnonymousWhileTakedownRejected() {
        KbBook publicBook = baseBook(100L, 1L, KbConstants.VISIBILITY_PUBLIC, KbConstants.AUDIT_STATUS_NORMAL, 0L);
        KbBook takedownBook = baseBook(101L, 1L, KbConstants.VISIBILITY_PUBLIC, KbConstants.AUDIT_STATUS_TAKEDOWN, 0L);

        assertThatCode(() -> kbAccessService.assertCanRead(2L, publicBook, null)).doesNotThrowAnyException();
        assertThatCode(() -> kbAccessService.assertCanRead(null, publicBook, null)).doesNotThrowAnyException();

        assertThatThrownBy(() -> kbAccessService.assertCanRead(2L, takedownBook, null))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void privateBookRejectedForOthers() {
        KbBook privateBook = baseBook(100L, 1L, KbConstants.VISIBILITY_PRIVATE, KbConstants.AUDIT_STATUS_NORMAL, 0L);

        assertThatThrownBy(() -> kbAccessService.assertCanRead(2L, privateBook, null))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void passwordBookRequiresMatchingBookIdAndPasswordVersionToken() {
        KbBook passwordBook = baseBook(100L, 1L, KbConstants.VISIBILITY_PASSWORD, KbConstants.AUDIT_STATUS_NORMAL, 0L);
        passwordBook.setPasswordVersion(2);

        // Missing token -> 40302
        assertThatThrownBy(() -> kbAccessService.assertCanRead(2L, passwordBook, null))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BOOK_PASSWORD_REQUIRED);

        assertThatThrownBy(() -> kbAccessService.assertCanRead(2L, passwordBook, "   "))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BOOK_PASSWORD_REQUIRED);

        // Valid token -> passes
        String validToken = jwtTokenService.createBookAccessToken(100L, 2);
        assertThatCode(() -> kbAccessService.assertCanRead(2L, passwordBook, validToken)).doesNotThrowAnyException();

        // Wrong bookId -> 40302
        String wrongBookToken = jwtTokenService.createBookAccessToken(999L, 2);
        assertThatThrownBy(() -> kbAccessService.assertCanRead(2L, passwordBook, wrongBookToken))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BOOK_PASSWORD_REQUIRED);

        // Stale passwordVersion -> 40302
        String staleToken = jwtTokenService.createBookAccessToken(100L, 1);
        assertThatThrownBy(() -> kbAccessService.assertCanRead(2L, passwordBook, staleToken))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BOOK_PASSWORD_REQUIRED);

        // Malformed token -> 40302
        assertThatThrownBy(() -> kbAccessService.assertCanRead(2L, passwordBook, "not-a-jwt"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BOOK_PASSWORD_REQUIRED);
    }

    private KbBook baseBook(Long id, Long ownerId, String visibility, String auditStatus, Long deletedTs) {
        return KbBook.builder()
                .id(id)
                .ownerId(ownerId)
                .slug("demo-book")
                .name("Demo")
                .visibility(visibility)
                .auditStatus(auditStatus)
                .passwordVersion(0)
                .deletedTs(deletedTs)
                .build();
    }
}
