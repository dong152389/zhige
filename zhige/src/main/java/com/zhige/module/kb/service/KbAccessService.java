package com.zhige.module.kb.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.kb.constant.KbConstants;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.mapper.KbBookMapper;
import com.zhige.security.JwtTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * Centralized knowledge base read/write access guard.
 * V2 collaborator extension point: query kb_member here without changing upper layers.
 */
@Service
@RequiredArgsConstructor
public class KbAccessService {

    private final KbBookMapper kbBookMapper;
    private final JwtTokenService jwtTokenService;

    public KbBook requireActiveBook(Long bookId) {
        if (bookId == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在");
        }
        KbBook book = kbBookMapper.selectById(bookId);
        if (book == null || !Long.valueOf(0L).equals(book.getDeletedTs())) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在");
        }
        return book;
    }

    public void assertCanWrite(Long userId, KbBook book) {
        if (book == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在");
        }
        // V2 extension point: allow kb_member with OWNER / EDITOR role to write this book.
        if (userId != null && userId.equals(book.getOwnerId())) {
            return;
        }
        throw new BizException(ErrorCode.FORBIDDEN, "无权操作该知识库");
    }

    public void assertCanRead(Long userId, KbBook book, String bookAccessToken) {
        if (book == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在");
        }
        // Owner can always read their own book even when PRIVATE or TAKEDOWN.
        // V2 extension point: check kb_member read membership here as well.
        if (userId != null && userId.equals(book.getOwnerId())) {
            return;
        }

        if (!KbConstants.AUDIT_STATUS_NORMAL.equals(book.getAuditStatus())) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在或已下架");
        }

        String visibility = book.getVisibility();
        if (KbConstants.VISIBILITY_PUBLIC.equals(visibility)) {
            return;
        }
        if (KbConstants.VISIBILITY_PRIVATE.equals(visibility)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该私有知识库");
        }
        if (KbConstants.VISIBILITY_PASSWORD.equals(visibility)) {
            if (StrUtil.isBlank(bookAccessToken)) {
                throw new BizException(ErrorCode.BOOK_PASSWORD_REQUIRED);
            }
            JwtTokenService.BookAccessClaims claims = jwtTokenService.parseBookAccessToken(bookAccessToken);
            int currentVersion = book.getPasswordVersion() == null ? 0 : book.getPasswordVersion();
            if (!Objects.equals(claims.bookId(), book.getId()) || claims.passwordVersion() != currentVersion) {
                throw new BizException(ErrorCode.BOOK_PASSWORD_REQUIRED, "访问密码凭证已失效，请重新验证");
            }
            return;
        }

        throw new BizException(ErrorCode.FORBIDDEN, "无权访问该知识库");
    }
}
