package com.zhige.module.plaza.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.api.PageVO;
import com.zhige.common.exception.BizException;
import com.zhige.common.util.SqlLikeUtils;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.kb.constant.KbConstants;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.entity.KbInteraction;
import com.zhige.module.kb.mapper.KbBookMapper;
import com.zhige.module.kb.mapper.KbInteractionMapper;
import com.zhige.module.plaza.vo.PlazaBookVO;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PlazaService {

    private static final String SORT_FEATURED = "featured";
    private static final String SORT_HOT = "hot";
    private static final String SORT_LATEST = "latest";

    private final KbBookMapper kbBookMapper;
    private final KbInteractionMapper kbInteractionMapper;
    private final DocNodeMapper docNodeMapper;
    private final SysUserMapper sysUserMapper;

    public PageVO<PlazaBookVO> listBooks(
            long page,
            long size,
            String category,
            String sort,
            String keyword,
            Long viewerUserId
    ) {
        long safePage = Math.max(page, 1L);
        long safeSize = Math.min(Math.max(size, 1L), 100L);
        String normalizedCategory = normalizeCategoryFilter(category);
        String normalizedSort = normalizeSort(sort);
        String escapedKeyword = StrUtil.isBlank(keyword) ? null : SqlLikeUtils.escape(keyword.trim());

        Page<KbBook> resultPage = kbBookMapper.selectPlazaBooks(
                new Page<>(safePage, safeSize),
                normalizedCategory,
                normalizedSort,
                escapedKeyword
        );

        List<KbBook> books = resultPage.getRecords();
        if (CollUtil.isEmpty(books)) {
            return PageVO.of(List.of(), resultPage.getTotal(), safePage, safeSize);
        }

        List<Long> bookIds = books.stream().map(KbBook::getId).filter(Objects::nonNull).toList();
        Set<Long> ownerIds = books.stream().map(KbBook::getOwnerId).filter(Objects::nonNull).collect(Collectors.toSet());

        Map<Long, SysUser> ownerMap = loadOwners(ownerIds);
        Map<Long, Long> docCountMap = loadPublishedDocCounts(bookIds);
        Map<Long, Set<String>> interactionMap = loadViewerActions(viewerUserId, bookIds);

        List<PlazaBookVO> records = new ArrayList<>(books.size());
        for (KbBook book : books) {
            SysUser owner = ownerMap.get(book.getOwnerId());
            long docCount = docCountMap.getOrDefault(book.getId(), 0L);
            Set<String> actions = interactionMap.getOrDefault(book.getId(), Set.of());
            records.add(PlazaBookVO.fromEntity(
                    book,
                    owner,
                    docCount,
                    actions.contains(KbConstants.ACTION_LIKE),
                    actions.contains(KbConstants.ACTION_STAR)
            ));
        }
        return PageVO.of(records, resultPage.getTotal(), safePage, safeSize);
    }

    private String normalizeCategoryFilter(String rawCategory) {
        if (StrUtil.isBlank(rawCategory)) {
            return null;
        }
        String normalized = rawCategory.trim().toUpperCase(Locale.ROOT);
        if (!KbConstants.ALLOWED_CATEGORIES.contains(normalized)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的知识库分类");
        }
        return normalized;
    }

    private String normalizeSort(String rawSort) {
        if (StrUtil.isBlank(rawSort)) {
            return SORT_FEATURED;
        }
        String normalized = rawSort.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case SORT_HOT -> SORT_HOT;
            case SORT_LATEST -> SORT_LATEST;
            default -> SORT_FEATURED;
        };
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

    private Map<Long, Long> loadPublishedDocCounts(Collection<Long> bookIds) {
        if (CollUtil.isEmpty(bookIds)) {
            return Map.of();
        }
        List<DocNodeMapper.BookDocCount> counts = docNodeMapper.countPublishedDocsByBookIds(bookIds);
        if (CollUtil.isEmpty(counts)) {
            return Map.of();
        }
        Map<Long, Long> map = new HashMap<>(counts.size());
        for (DocNodeMapper.BookDocCount item : counts) {
            if (item != null && item.getBookId() != null) {
                map.put(item.getBookId(), item.getDocCount() == null ? 0L : item.getDocCount());
            }
        }
        return map;
    }

    private Map<Long, Set<String>> loadViewerActions(Long viewerUserId, Collection<Long> bookIds) {
        if (viewerUserId == null || CollUtil.isEmpty(bookIds)) {
            return Map.of();
        }
        List<KbInteraction> interactions = kbInteractionMapper.selectList(new LambdaQueryWrapper<KbInteraction>()
                .eq(KbInteraction::getUserId, viewerUserId)
                .in(KbInteraction::getBookId, bookIds));
        if (CollUtil.isEmpty(interactions)) {
            return Map.of();
        }
        Map<Long, Set<String>> map = new HashMap<>();
        for (KbInteraction interaction : interactions) {
            map.computeIfAbsent(interaction.getBookId(), ignored -> new HashSet<>())
                    .add(interaction.getActionType());
        }
        return map;
    }
}
