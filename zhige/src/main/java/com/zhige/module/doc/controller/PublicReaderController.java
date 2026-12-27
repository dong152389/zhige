package com.zhige.module.doc.controller;

import com.zhige.common.api.Result;
import com.zhige.module.doc.dto.VerifyBookPasswordRequest;
import com.zhige.module.doc.service.PublicReaderService;
import com.zhige.module.doc.vo.PublicBookReaderVO;
import com.zhige.module.doc.vo.PublicDocDetailVO;
import com.zhige.module.doc.vo.VerifyBookPasswordVO;
import com.zhige.module.kb.constant.KbConstants;
import com.zhige.security.RateLimitService;
import com.zhige.security.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/books/{username}/{bookSlug}")
@RequiredArgsConstructor
public class PublicReaderController {

    private final PublicReaderService publicReaderService;
    private final RateLimitService rateLimitService;

    @GetMapping
    public Result<PublicBookReaderVO> getBookReader(
            @PathVariable String username,
            @PathVariable String bookSlug,
            @RequestHeader(value = KbConstants.BOOK_ACCESS_TOKEN_HEADER, required = false) String bookAccessToken
    ) {
        return Result.ok(publicReaderService.getBookReader(
                username,
                bookSlug,
                UserContext.getUserId(),
                bookAccessToken
        ));
    }

    @PostMapping("/verify-password")
    public Result<VerifyBookPasswordVO> verifyPassword(
            @PathVariable String username,
            @PathVariable String bookSlug,
            @Valid @RequestBody VerifyBookPasswordRequest request,
            HttpServletRequest httpRequest
    ) {
        String clientIp = rateLimitService.resolveClientIp(httpRequest);
        return Result.ok(publicReaderService.verifyPassword(username, bookSlug, request, clientIp));
    }

    @GetMapping("/docs/{docSlug}")
    public Result<PublicDocDetailVO> getDocDetail(
            @PathVariable String username,
            @PathVariable String bookSlug,
            @PathVariable String docSlug,
            @RequestHeader(value = KbConstants.BOOK_ACCESS_TOKEN_HEADER, required = false) String bookAccessToken
    ) {
        return Result.ok(publicReaderService.getDocDetail(
                username,
                bookSlug,
                docSlug,
                UserContext.getUserId(),
                bookAccessToken
        ));
    }
}
