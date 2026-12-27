package com.zhige.module.admin.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.api.PageVO;
import com.zhige.common.exception.BizException;
import com.zhige.common.util.SqlLikeUtils;
import com.zhige.module.admin.dto.UpdateBookGovernanceRequest;
import com.zhige.module.admin.vo.AdminBookVO;
import com.zhige.module.admin.vo.AdminUserVO;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.doc.event.BookTreeChangedEvent;
import com.zhige.module.kb.constant.KbConstants;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.mapper.KbBookMapper;
import com.zhige.module.search.event.BookSearchSyncEvent;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import com.zhige.security.BanService;
import com.zhige.security.RefreshTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminService {

    private final SysUserMapper sysUserMapper;
    private final KbBookMapper kbBookMapper;
    private final BanService banService;
    private final RefreshTokenService refreshTokenService;
    private final AfterCommitExecutor afterCommitExecutor;
    private final ApplicationEventPublisher eventPublisher;

    public PageVO<AdminUserVO> listUsers(long page, long size, String keyword, Integer status) {
        long safePage = Math.max(page, 1L);
        long safeSize = Math.min(Math.max(size, 1L), 100L);

        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<SysUser>()
                .orderByDesc(SysUser::getCreatedAt);
        if (StrUtil.isNotBlank(keyword)) {
            String trimmed = keyword.trim();
            wrapper.and(w -> w.like(SysUser::getUsername, trimmed)
                    .or()
                    .like(SysUser::getEmail, trimmed)
                    .or()
                    .like(SysUser::getNickname, trimmed));
        }
        if (status != null) {
            wrapper.eq(SysUser::getStatus, status);
        }

        Page<SysUser> resultPage = sysUserMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        List<AdminUserVO> records = resultPage.getRecords().stream()
                .map(AdminUserVO::fromEntity)
                .toList();
        return PageVO.of(records, resultPage.getTotal(), safePage, safeSize);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateUserStatus(Long operatorId, Long targetUserId, Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "status 只能为 0 或 1");
        }
        if (Objects.equals(operatorId, targetUserId) && status == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不能封禁当前登录账号");
        }
        SysUser user = sysUserMapper.selectById(targetUserId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }

        SysUser update = new SysUser();
        update.setId(targetUserId);
        update.setStatus(status);
        sysUserMapper.updateById(update);

        if (status == 0) {
            banService.ban(targetUserId);
            refreshTokenService.revokeAllForUser(targetUserId);
        } else {
            banService.unban(targetUserId);
        }
    }

    public PageVO<AdminBookVO> listBooks(
            long page,
            long size,
            String keyword,
            String auditStatus,
            String visibility
    ) {
        long safePage = Math.max(page, 1L);
        long safeSize = Math.min(Math.max(size, 1L), 100L);
        String escapedKeyword = StrUtil.isBlank(keyword) ? null : SqlLikeUtils.escape(keyword.trim());
        String normalizedAudit = normalizeAuditStatus(auditStatus, false);
        String normalizedVisibility = normalizeVisibility(visibility);

        Page<KbBook> resultPage = kbBookMapper.selectAdminBooks(
                new Page<>(safePage, safeSize),
                escapedKeyword,
                normalizedAudit,
                normalizedVisibility
        );
        List<KbBook> books = resultPage.getRecords();
        if (CollUtil.isEmpty(books)) {
            return PageVO.of(List.of(), resultPage.getTotal(), safePage, safeSize);
        }

        Set<Long> ownerIds = books.stream()
                .map(KbBook::getOwnerId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, SysUser> ownerMap = loadOwners(ownerIds);

        List<AdminBookVO> records = books.stream()
                .map(book -> AdminBookVO.fromEntity(book, ownerMap.get(book.getOwnerId())))
                .toList();
        return PageVO.of(records, resultPage.getTotal(), safePage, safeSize);
    }

    @Transactional(rollbackFor = Exception.class)
    public AdminBookVO updateBookGovernance(Long bookId, UpdateBookGovernanceRequest request) {
        if (bookId == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在");
        }
        if (request == null || (request.getIsFeatured() == null && StrUtil.isBlank(request.getAuditStatus()))) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请至少指定一项治理设置");
        }

        KbBook book = kbBookMapper.selectById(bookId);
        if (book == null || !Long.valueOf(0L).equals(book.getDeletedTs())) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在");
        }

        LambdaUpdateWrapper<KbBook> wrapper = new LambdaUpdateWrapper<KbBook>()
                .eq(KbBook::getId, bookId)
                .eq(KbBook::getDeletedTs, 0L);

        if (request.getIsFeatured() != null) {
            wrapper.set(KbBook::getIsFeatured, request.getIsFeatured());
            book.setIsFeatured(request.getIsFeatured());
        }
        String normalizedAudit = normalizeAuditStatus(request.getAuditStatus(), true);
        if (normalizedAudit != null) {
            wrapper.set(KbBook::getAuditStatus, normalizedAudit);
            book.setAuditStatus(normalizedAudit);
        }

        kbBookMapper.update(null, wrapper);

        afterCommitExecutor.execute(() -> {
            eventPublisher.publishEvent(new BookTreeChangedEvent(bookId));
            eventPublisher.publishEvent(new BookSearchSyncEvent(bookId, false));
        });

        SysUser owner = book.getOwnerId() == null ? null : sysUserMapper.selectById(book.getOwnerId());
        return AdminBookVO.fromEntity(book, owner);
    }

    private String normalizeAuditStatus(String rawAuditStatus, boolean forMutation) {
        if (StrUtil.isBlank(rawAuditStatus)) {
            return null;
        }
        String normalized = rawAuditStatus.trim().toUpperCase(Locale.ROOT);
        if (!KbConstants.AUDIT_STATUS_NORMAL.equals(normalized)
                && !KbConstants.AUDIT_STATUS_TAKEDOWN.equals(normalized)) {
            throw new BizException(
                    ErrorCode.BAD_REQUEST,
                    forMutation ? "auditStatus 只能为 NORMAL 或 TAKEDOWN" : "不支持的审核状态筛选"
            );
        }
        return normalized;
    }

    private String normalizeVisibility(String rawVisibility) {
        if (StrUtil.isBlank(rawVisibility)) {
            return null;
        }
        String normalized = rawVisibility.trim().toUpperCase(Locale.ROOT);
        if (!KbConstants.ALLOWED_VISIBILITIES.contains(normalized)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的可见性筛选");
        }
        return normalized;
    }

    private Map<Long, SysUser> loadOwners(Set<Long> ownerIds) {
        if (CollUtil.isEmpty(ownerIds)) {
            return Map.of();
        }
        List<SysUser> owners = sysUserMapper.selectByIds(ownerIds);
        if (CollUtil.isEmpty(owners)) {
            return Map.of();
        }
        return owners.stream().collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
    }
}
