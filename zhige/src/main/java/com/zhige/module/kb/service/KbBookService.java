package com.zhige.module.kb.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.doc.event.BookTreeChangedEvent;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.kb.constant.KbConstants;
import com.zhige.module.kb.dto.CreateBookRequest;
import com.zhige.module.kb.dto.UpdateBookRequest;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.entity.KbInteraction;
import com.zhige.module.kb.mapper.KbBookMapper;
import com.zhige.module.kb.mapper.KbInteractionMapper;
import com.zhige.module.kb.vo.InteractionStatusVO;
import com.zhige.module.kb.vo.KbBookVO;
import com.zhige.module.search.event.BookSearchSyncEvent;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class KbBookService {

    private final KbBookMapper kbBookMapper;
    private final KbInteractionMapper kbInteractionMapper;
    private final DocNodeMapper docNodeMapper;
    private final SysUserMapper sysUserMapper;
    private final KbAccessService kbAccessService;
    private final AfterCommitExecutor afterCommitExecutor;
    private final ApplicationEventPublisher eventPublisher;

    public List<KbBookVO> listMyBooks(Long userId) {
        List<KbBook> books = kbBookMapper.selectList(new LambdaQueryWrapper<KbBook>()
                .eq(KbBook::getOwnerId, userId)
                .eq(KbBook::getDeletedTs, 0L)
                .orderByDesc(KbBook::getUpdatedAt)
                .orderByDesc(KbBook::getId));
        return buildBookVOs(userId, books);
    }

    public List<KbBookVO> listStarredBooks(Long userId) {
        List<KbInteraction> stars = kbInteractionMapper.selectList(new LambdaQueryWrapper<KbInteraction>()
                .eq(KbInteraction::getUserId, userId)
                .eq(KbInteraction::getActionType, KbConstants.ACTION_STAR)
                .orderByDesc(KbInteraction::getCreatedAt)
                .orderByDesc(KbInteraction::getId));
        if (CollUtil.isEmpty(stars)) {
            return List.of();
        }

        List<Long> orderedBookIds = stars.stream()
                .map(KbInteraction::getBookId)
                .distinct()
                .toList();
        List<KbBook> activeBooks = kbBookMapper.selectList(new LambdaQueryWrapper<KbBook>()
                .in(KbBook::getId, orderedBookIds)
                .eq(KbBook::getDeletedTs, 0L));
        if (CollUtil.isEmpty(activeBooks)) {
            return List.of();
        }

        Map<Long, KbBook> bookMap = activeBooks.stream()
                .collect(Collectors.toMap(KbBook::getId, Function.identity(), (a, b) -> a));

        List<KbBook> readableOrderedBooks = new ArrayList<>();
        for (Long bookId : orderedBookIds) {
            KbBook book = bookMap.get(bookId);
            if (book == null) {
                continue;
            }
            if (isReadableWithoutBookToken(userId, book)) {
                readableOrderedBooks.add(book);
            }
        }
        return buildBookVOs(userId, readableOrderedBooks);
    }

    public KbBookVO getBook(Long userId, Long bookId) {
        KbBook book = kbAccessService.requireActiveBook(bookId);
        kbAccessService.assertCanWrite(userId, book);
        return buildBookVOs(userId, List.of(book)).getFirst();
    }

    @Transactional(rollbackFor = Exception.class)
    public KbBookVO createBook(Long userId, CreateBookRequest request) {
        String name = validateBookName(request.getName());
        String slug = validateSlug(request.getSlug());
        String description = normalizeDescription(request.getDescription());
        String coverUrl = validateCoverUrl(request.getCoverUrl());
        String category = normalizeCategory(request.getCategory(), KbConstants.CATEGORY_TECH);
        String visibility = normalizeVisibility(request.getVisibility());

        ensureSlugUnique(userId, slug, null);

        String accessPasswordHash = null;
        int passwordVersion = 0;
        boolean showInPlaza;

        if (KbConstants.VISIBILITY_PASSWORD.equals(visibility)) {
            String rawPassword = validateAccessPassword(request.getAccessPassword());
            accessPasswordHash = BCrypt.hashpw(rawPassword);
            passwordVersion = 1;
            showInPlaza = false;
        } else if (KbConstants.VISIBILITY_PRIVATE.equals(visibility)) {
            showInPlaza = false;
        } else {
            showInPlaza = Boolean.TRUE.equals(request.getShowInPlaza());
        }

        KbBook book = KbBook.builder()
                .ownerId(userId)
                .slug(slug)
                .name(name)
                .description(description)
                .coverUrl(coverUrl)
                .category(category)
                .visibility(visibility)
                .showInPlaza(showInPlaza)
                .accessPasswordHash(accessPasswordHash)
                .passwordVersion(passwordVersion)
                .isFeatured(false)
                .auditStatus(KbConstants.AUDIT_STATUS_NORMAL)
                .likeCount(0)
                .starCount(0)
                .viewCount(0L)
                .deletedTs(0L)
                .build();

        try {
            kbBookMapper.insert(book);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "知识库路径标识已存在");
        }

        SysUser owner = sysUserMapper.selectById(userId);
        return KbBookVO.fromEntity(book, owner, 0L, false, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public KbBookVO updateBook(Long userId, Long bookId, UpdateBookRequest request) {
        KbBook book = kbAccessService.requireActiveBook(bookId);
        kbAccessService.assertCanWrite(userId, book);

        String name = validateBookName(request.getName());
        String slug = validateSlug(request.getSlug());
        if (!slug.equals(book.getSlug())) {
            ensureSlugUnique(book.getOwnerId(), slug, book.getId());
        }

        String description = request.getDescription() == null
                ? StrUtil.nullToEmpty(book.getDescription())
                : normalizeDescription(request.getDescription());
        String coverUrl = request.getCoverUrl() == null
                ? StrUtil.nullToEmpty(book.getCoverUrl())
                : validateCoverUrl(request.getCoverUrl());
        String fallbackCategory = StrUtil.blankToDefault(book.getCategory(), KbConstants.CATEGORY_TECH);
        String category = normalizeCategory(request.getCategory(), fallbackCategory);
        String newVisibility = normalizeVisibility(request.getVisibility());

        int oldVersion = book.getPasswordVersion() == null ? 0 : book.getPasswordVersion();
        String oldHash = book.getAccessPasswordHash();
        String newHash;
        int newVersion;
        boolean showInPlaza;

        if (KbConstants.VISIBILITY_PASSWORD.equals(newVisibility)) {
            showInPlaza = false;
            if (StrUtil.isNotBlank(request.getAccessPassword())) {
                String rawPassword = validateAccessPassword(request.getAccessPassword());
                newHash = BCrypt.hashpw(rawPassword);
                newVersion = oldVersion + 1;
            } else {
                if (StrUtil.isBlank(oldHash)) {
                    throw new BizException(ErrorCode.BAD_REQUEST, "加密知识库必须设置访问密码");
                }
                newHash = oldHash;
                newVersion = oldVersion;
            }
        } else {
            if (StrUtil.isNotBlank(oldHash)) {
                newHash = null;
                newVersion = oldVersion + 1;
            } else {
                newHash = null;
                newVersion = oldVersion;
            }
            if (KbConstants.VISIBILITY_PRIVATE.equals(newVisibility)) {
                showInPlaza = false;
            } else {
                showInPlaza = Boolean.TRUE.equals(request.getShowInPlaza());
            }
        }

        // Use LambdaUpdateWrapper explicitly so clearing access_password_hash to NULL persists in MySQL.
        LambdaUpdateWrapper<KbBook> updateWrapper = new LambdaUpdateWrapper<KbBook>()
                .eq(KbBook::getId, bookId)
                .eq(KbBook::getDeletedTs, 0L)
                .set(KbBook::getName, name)
                .set(KbBook::getSlug, slug)
                .set(KbBook::getDescription, description)
                .set(KbBook::getCoverUrl, coverUrl)
                .set(KbBook::getCategory, category)
                .set(KbBook::getVisibility, newVisibility)
                .set(KbBook::getShowInPlaza, showInPlaza)
                .set(KbBook::getAccessPasswordHash, newHash)
                .set(KbBook::getPasswordVersion, newVersion);

        try {
            kbBookMapper.update(null, updateWrapper);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "知识库路径标识已存在");
        }

        book.setName(name);
        book.setSlug(slug);
        book.setDescription(description);
        book.setCoverUrl(coverUrl);
        book.setCategory(category);
        book.setVisibility(newVisibility);
        book.setShowInPlaza(showInPlaza);
        book.setAccessPasswordHash(newHash);
        book.setPasswordVersion(newVersion);

        afterCommitExecutor.execute(() -> {
            eventPublisher.publishEvent(new BookTreeChangedEvent(bookId));
            eventPublisher.publishEvent(new BookSearchSyncEvent(bookId, false));
        });
        return buildBookVOs(userId, List.of(book)).getFirst();
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteBook(Long userId, Long bookId) {
        KbBook book = kbAccessService.requireActiveBook(bookId);
        kbAccessService.assertCanWrite(userId, book);

        long now = System.currentTimeMillis();
        kbBookMapper.update(null, new LambdaUpdateWrapper<KbBook>()
                .eq(KbBook::getId, bookId)
                .eq(KbBook::getDeletedTs, 0L)
                .set(KbBook::getDeletedTs, now));
        afterCommitExecutor.execute(() -> {
            eventPublisher.publishEvent(new BookTreeChangedEvent(bookId));
            eventPublisher.publishEvent(new BookSearchSyncEvent(bookId, true));
        });
    }

    @Transactional(rollbackFor = Exception.class)
    public InteractionStatusVO toggleLike(Long userId, Long bookId, String bookAccessToken) {
        return toggleInteraction(userId, bookId, KbConstants.ACTION_LIKE, bookAccessToken);
    }

    @Transactional(rollbackFor = Exception.class)
    public InteractionStatusVO toggleStar(Long userId, Long bookId, String bookAccessToken) {
        return toggleInteraction(userId, bookId, KbConstants.ACTION_STAR, bookAccessToken);
    }

    private InteractionStatusVO toggleInteraction(Long userId, Long bookId, String actionType, String bookAccessToken) {
        KbBook book = kbAccessService.requireActiveBook(bookId);
        kbAccessService.assertCanRead(userId, book, bookAccessToken);

        KbInteraction existing = kbInteractionMapper.selectOne(new LambdaQueryWrapper<KbInteraction>()
                .eq(KbInteraction::getUserId, userId)
                .eq(KbInteraction::getBookId, bookId)
                .eq(KbInteraction::getActionType, actionType)
                .last("LIMIT 1"));

        if (existing != null) {
            int deleted = kbInteractionMapper.deleteById(existing.getId());
            if (deleted > 0) {
                adjustCount(bookId, actionType, false);
            }
        } else {
            KbInteraction interaction = KbInteraction.builder()
                    .userId(userId)
                    .bookId(bookId)
                    .actionType(actionType)
                    .build();
            boolean inserted = false;
            try {
                kbInteractionMapper.insert(interaction);
                inserted = true;
            } catch (DuplicateKeyException ignored) {
                // Concurrent duplicate click already recorded the interaction.
            }
            if (inserted) {
                adjustCount(bookId, actionType, true);
            }
        }

        KbBook latestBook = kbBookMapper.selectById(bookId);
        if (latestBook == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在");
        }
        Set<String> userActions = loadUserActionsForBook(userId, bookId);
        int likeCount = Math.max(0, latestBook.getLikeCount() == null ? 0 : latestBook.getLikeCount());
        int starCount = Math.max(0, latestBook.getStarCount() == null ? 0 : latestBook.getStarCount());
        return InteractionStatusVO.builder()
                .liked(userActions.contains(KbConstants.ACTION_LIKE))
                .starred(userActions.contains(KbConstants.ACTION_STAR))
                .likeCount(likeCount)
                .starCount(starCount)
                .build();
    }

    private void adjustCount(Long bookId, String actionType, boolean increment) {
        if (KbConstants.ACTION_LIKE.equals(actionType)) {
            if (increment) {
                kbBookMapper.incrementLikeCount(bookId);
            } else {
                kbBookMapper.decrementLikeCount(bookId);
            }
        } else if (KbConstants.ACTION_STAR.equals(actionType)) {
            if (increment) {
                kbBookMapper.incrementStarCount(bookId);
            } else {
                kbBookMapper.decrementStarCount(bookId);
            }
        }
    }

    private boolean isReadableWithoutBookToken(Long userId, KbBook book) {
        try {
            kbAccessService.assertCanRead(userId, book, null);
            return true;
        } catch (BizException ex) {
            return false;
        }
    }

    private List<KbBookVO> buildBookVOs(Long viewerId, List<KbBook> books) {
        if (CollUtil.isEmpty(books)) {
            return List.of();
        }
        List<Long> bookIds = books.stream().map(KbBook::getId).toList();
        Set<Long> ownerIds = books.stream()
                .map(KbBook::getOwnerId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());

        Map<Long, SysUser> ownerMap = loadOwners(ownerIds);
        Map<Long, Long> docCountMap = loadDocCounts(bookIds);
        Map<Long, Set<String>> interactionMap = loadUserActions(viewerId, bookIds);

        List<KbBookVO> result = new ArrayList<>(books.size());
        for (KbBook book : books) {
            SysUser owner = ownerMap.get(book.getOwnerId());
            long docCount = docCountMap.getOrDefault(book.getId(), 0L);
            Set<String> actions = interactionMap.getOrDefault(book.getId(), Set.of());
            result.add(KbBookVO.fromEntity(
                    book,
                    owner,
                    docCount,
                    actions.contains(KbConstants.ACTION_LIKE),
                    actions.contains(KbConstants.ACTION_STAR)
            ));
        }
        return result;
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

    private Map<Long, Long> loadDocCounts(Collection<Long> bookIds) {
        if (CollUtil.isEmpty(bookIds)) {
            return Map.of();
        }
        List<DocNodeMapper.BookDocCount> counts = docNodeMapper.countActiveDocsByBookIds(bookIds);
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

    private Map<Long, Set<String>> loadUserActions(Long userId, Collection<Long> bookIds) {
        if (userId == null || CollUtil.isEmpty(bookIds)) {
            return Map.of();
        }
        List<KbInteraction> interactions = kbInteractionMapper.selectList(new LambdaQueryWrapper<KbInteraction>()
                .eq(KbInteraction::getUserId, userId)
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

    private Set<String> loadUserActionsForBook(Long userId, Long bookId) {
        if (userId == null || bookId == null) {
            return Set.of();
        }
        List<KbInteraction> interactions = kbInteractionMapper.selectList(new LambdaQueryWrapper<KbInteraction>()
                .eq(KbInteraction::getUserId, userId)
                .eq(KbInteraction::getBookId, bookId));
        if (CollUtil.isEmpty(interactions)) {
            return Set.of();
        }
        Set<String> actions = new HashSet<>(interactions.size());
        for (KbInteraction interaction : interactions) {
            actions.add(interaction.getActionType());
        }
        return actions;
    }

    private void ensureSlugUnique(Long ownerId, String slug, Long excludeBookId) {
        LambdaQueryWrapper<KbBook> wrapper = new LambdaQueryWrapper<KbBook>()
                .eq(KbBook::getOwnerId, ownerId)
                .eq(KbBook::getSlug, slug)
                .eq(KbBook::getDeletedTs, 0L);
        if (excludeBookId != null) {
            wrapper.ne(KbBook::getId, excludeBookId);
        }
        Long count = kbBookMapper.selectCount(wrapper);
        if (count != null && count > 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "知识库路径标识已存在");
        }
    }

    private String validateBookName(String rawName) {
        String name = StrUtil.trim(rawName);
        if (StrUtil.isBlank(name) || name.length() > 100) {
            throw new BizException(ErrorCode.BAD_REQUEST, "知识库名称长度需在 1-100 个字符之间");
        }
        return name;
    }

    private String validateSlug(String rawSlug) {
        String slug = StrUtil.trim(rawSlug);
        if (StrUtil.isBlank(slug) || !KbConstants.SLUG_PATTERN.matcher(slug).matches()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "路径标识需为 2-64 位字母、数字、短横线或下划线");
        }
        return slug;
    }

    private String normalizeDescription(String rawDescription) {
        if (rawDescription == null) {
            return "";
        }
        String trimmed = rawDescription.trim();
        if (trimmed.length() > 500) {
            throw new BizException(ErrorCode.BAD_REQUEST, "知识库简介最多 500 个字符");
        }
        return trimmed;
    }

    private String normalizeCategory(String rawCategory, String fallback) {
        if (StrUtil.isBlank(rawCategory)) {
            return fallback;
        }
        String normalized = rawCategory.trim().toUpperCase(Locale.ROOT);
        if (!KbConstants.ALLOWED_CATEGORIES.contains(normalized)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的知识库分类");
        }
        return normalized;
    }

    private String normalizeVisibility(String rawVisibility) {
        if (StrUtil.isBlank(rawVisibility)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "可见性不能为空");
        }
        String normalized = rawVisibility.trim().toUpperCase(Locale.ROOT);
        if (!KbConstants.ALLOWED_VISIBILITIES.contains(normalized)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的知识库可见性");
        }
        return normalized;
    }

    private String validateAccessPassword(String rawPassword) {
        if (StrUtil.isBlank(rawPassword)
                || rawPassword.length() < KbConstants.ACCESS_PASSWORD_MIN_LEN
                || rawPassword.length() > KbConstants.ACCESS_PASSWORD_MAX_LEN) {
            throw new BizException(ErrorCode.BAD_REQUEST, "访问密码长度需在 4-32 位之间");
        }
        return rawPassword;
    }

    private String validateCoverUrl(String rawUrl) {
        if (StrUtil.isBlank(rawUrl)) {
            return "";
        }
        String url = rawUrl.trim();
        if (url.length() > 512) {
            throw new BizException(ErrorCode.BAD_REQUEST, "封面地址最多 512 个字符");
        }
        if (containsControlOrWhitespace(url)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "封面地址格式不合法");
        }
        if (url.startsWith("/uploads/")) {
            if (url.contains("..") || url.contains("\\")) {
                throw new BizException(ErrorCode.BAD_REQUEST, "封面地址格式不合法");
            }
            return url;
        }
        if (isValidHttpUrl(url)) {
            return url;
        }
        throw new BizException(ErrorCode.BAD_REQUEST, "封面地址仅支持 http://、https:// 或 /uploads/ 路径");
    }

    private boolean isValidHttpUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return false;
        }
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            return (scheme != null && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")))
                    && StrUtil.isNotBlank(uri.getHost());
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private boolean containsControlOrWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (Character.isWhitespace(ch) || Character.isISOControl(ch)) {
                return true;
            }
        }
        return false;
    }
}
