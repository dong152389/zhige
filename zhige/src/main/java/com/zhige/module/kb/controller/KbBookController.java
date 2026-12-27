package com.zhige.module.kb.controller;

import com.zhige.common.api.Result;
import com.zhige.module.kb.constant.KbConstants;
import com.zhige.module.kb.dto.CreateBookRequest;
import com.zhige.module.kb.dto.UpdateBookRequest;
import com.zhige.module.kb.service.KbBookService;
import com.zhige.module.kb.vo.InteractionStatusVO;
import com.zhige.module.kb.vo.KbBookVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAuth;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/books")
@RequiredArgsConstructor
public class KbBookController {

    private final KbBookService kbBookService;

    @RequireAuth
    @GetMapping
    public Result<List<KbBookVO>> listMyBooks() {
        return Result.ok(kbBookService.listMyBooks(UserContext.requireUserId()));
    }

    @RequireAuth
    @GetMapping("/starred")
    public Result<List<KbBookVO>> listStarredBooks() {
        return Result.ok(kbBookService.listStarredBooks(UserContext.requireUserId()));
    }

    @RequireAuth
    @PostMapping
    public Result<KbBookVO> createBook(@Valid @RequestBody CreateBookRequest request) {
        return Result.ok(kbBookService.createBook(UserContext.requireUserId(), request));
    }

    @RequireAuth
    @GetMapping("/{bookId}")
    public Result<KbBookVO> getBook(@PathVariable Long bookId) {
        return Result.ok(kbBookService.getBook(UserContext.requireUserId(), bookId));
    }

    @RequireAuth
    @PutMapping("/{bookId}")
    public Result<KbBookVO> updateBook(
            @PathVariable Long bookId,
            @Valid @RequestBody UpdateBookRequest request
    ) {
        return Result.ok(kbBookService.updateBook(UserContext.requireUserId(), bookId, request));
    }

    @RequireAuth
    @DeleteMapping("/{bookId}")
    public Result<Void> deleteBook(@PathVariable Long bookId) {
        kbBookService.deleteBook(UserContext.requireUserId(), bookId);
        return Result.ok();
    }

    @RequireAuth
    @PostMapping("/{bookId}/like")
    public Result<InteractionStatusVO> toggleLike(
            @PathVariable Long bookId,
            @RequestHeader(value = KbConstants.BOOK_ACCESS_TOKEN_HEADER, required = false) String bookAccessToken
    ) {
        return Result.ok(kbBookService.toggleLike(UserContext.requireUserId(), bookId, bookAccessToken));
    }

    @RequireAuth
    @PostMapping("/{bookId}/star")
    public Result<InteractionStatusVO> toggleStar(
            @PathVariable Long bookId,
            @RequestHeader(value = KbConstants.BOOK_ACCESS_TOKEN_HEADER, required = false) String bookAccessToken
    ) {
        return Result.ok(kbBookService.toggleStar(UserContext.requireUserId(), bookId, bookAccessToken));
    }
}
