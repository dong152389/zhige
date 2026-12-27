package com.zhige.module.kb.service;

import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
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
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbBookServiceTest {

    @Mock
    private KbBookMapper kbBookMapper;

    @Mock
    private KbInteractionMapper kbInteractionMapper;

    @Mock
    private DocNodeMapper docNodeMapper;

    @Mock
    private SysUserMapper sysUserMapper;

    @Mock
    private KbAccessService kbAccessService;

    @Mock
    private AfterCommitExecutor afterCommitExecutor;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private KbBookService kbBookService;

    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), KbBook.class);
    }

    @BeforeEach
    void setUp() {
        lenient().doAnswer(inv -> {
            Runnable action = inv.getArgument(0);
            action.run();
            return null;
        }).when(afterCommitExecutor).execute(any(Runnable.class));
    }

    @Test
    void createBookRejectsDuplicateSlug() {
        CreateBookRequest req = new CreateBookRequest(
                "Spring Notes", "spring-notes", "desc", "", "TECH", "PUBLIC", true, null
        );
        when(kbBookMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> kbBookService.createBook(1L, req))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(kbBookMapper, never()).insert(any(KbBook.class));
    }

    @Test
    void createPasswordBookHashesPasswordSetsVersionOneAndForcesHideFromPlaza() {
        CreateBookRequest req = new CreateBookRequest(
                "Secret Notes", "secret-notes", "desc", "/uploads/2026/12/c.png",
                null, "PASSWORD", true, "pass1234"
        );
        when(kbBookMapper.selectCount(any())).thenReturn(0L);
        doAnswer(inv -> {
            KbBook book = inv.getArgument(0);
            book.setId(200L);
            return 1;
        }).when(kbBookMapper).insert(any(KbBook.class));
        when(sysUserMapper.selectById(1L)).thenReturn(SysUser.builder().id(1L).username("alice").nickname("Alice").build());

        KbBookVO vo = kbBookService.createBook(1L, req);

        ArgumentCaptor<KbBook> captor = ArgumentCaptor.forClass(KbBook.class);
        verify(kbBookMapper).insert(captor.capture());
        KbBook saved = captor.getValue();

        assertThat(saved.getCategory()).isEqualTo(KbConstants.CATEGORY_TECH);
        assertThat(saved.getPasswordVersion()).isEqualTo(1);
        assertThat(saved.getShowInPlaza()).isFalse();
        assertThat(saved.getAccessPasswordHash()).isNotEqualTo("pass1234");
        assertThat(BCrypt.checkpw("pass1234", saved.getAccessPasswordHash())).isTrue();

        assertThat(vo.getId()).isEqualTo("200");
        assertThat(vo.isHasAccessPassword()).isTrue();
        assertThat(vo.isShowInPlaza()).isFalse();
        assertThat(vo.getOwnerUsername()).isEqualTo("alice");
    }

    @Test
    void createPrivateBookForcesShowInPlazaFalseAndRejectsShortPasswordForPasswordBook() {
        CreateBookRequest privateReq = new CreateBookRequest(
                "Private", "private-kb", "", "", "AI", "PRIVATE", true, null
        );
        when(kbBookMapper.selectCount(any())).thenReturn(0L);
        doAnswer(inv -> {
            KbBook book = inv.getArgument(0);
            book.setId(201L);
            return 1;
        }).when(kbBookMapper).insert(any(KbBook.class));
        when(sysUserMapper.selectById(1L)).thenReturn(SysUser.builder().id(1L).username("alice").nickname("Alice").build());

        KbBookVO vo = kbBookService.createBook(1L, privateReq);
        assertThat(vo.isShowInPlaza()).isFalse();
        assertThat(vo.isHasAccessPassword()).isFalse();

        CreateBookRequest badPwdReq = new CreateBookRequest(
                "Pwd", "pwd-kb", "", "", "TECH", "PASSWORD", false, "123"
        );
        assertThatThrownBy(() -> kbBookService.createBook(1L, badPwdReq))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void updateBookChangingPasswordIncrementsPasswordVersion() {
        KbBook existing = KbBook.builder()
                .id(200L)
                .ownerId(1L)
                .slug("secret-kb")
                .name("Old")
                .category("TECH")
                .visibility(KbConstants.VISIBILITY_PASSWORD)
                .showInPlaza(false)
                .accessPasswordHash(BCrypt.hashpw("oldpass"))
                .passwordVersion(1)
                .auditStatus(KbConstants.AUDIT_STATUS_NORMAL)
                .deletedTs(0L)
                .build();
        when(kbAccessService.requireActiveBook(200L)).thenReturn(existing);
        doNothing().when(kbAccessService).assertCanWrite(1L, existing);
        when(sysUserMapper.selectByIds(any())).thenReturn(List.of(SysUser.builder().id(1L).username("alice").nickname("Alice").build()));
        when(docNodeMapper.countActiveDocsByBookIds(any())).thenReturn(List.of());
        when(kbInteractionMapper.selectList(any())).thenReturn(List.of());

        UpdateBookRequest req = new UpdateBookRequest(
                "New Name", "secret-kb", "updated", "", "TECH", "PASSWORD", true, "newpass123"
        );

        KbBookVO vo = kbBookService.updateBook(1L, 200L, req);

        assertThat(existing.getPasswordVersion()).isEqualTo(2);
        assertThat(BCrypt.checkpw("newpass123", existing.getAccessPasswordHash())).isTrue();
        assertThat(vo.isShowInPlaza()).isFalse();
        assertThat(vo.isHasAccessPassword()).isTrue();
        verify(kbBookMapper).update(any(), any(LambdaUpdateWrapper.class));
        verify(eventPublisher).publishEvent(new BookTreeChangedEvent(200L));
        verify(eventPublisher).publishEvent(new BookSearchSyncEvent(200L, false));
    }

    @Test
    void updateBookSwitchingFromPasswordToPublicClearsHashAndIncrementsVersion() {
        KbBook existing = KbBook.builder()
                .id(200L)
                .ownerId(1L)
                .slug("secret-kb")
                .name("Secret")
                .category("TECH")
                .visibility(KbConstants.VISIBILITY_PASSWORD)
                .showInPlaza(false)
                .accessPasswordHash(BCrypt.hashpw("oldpass"))
                .passwordVersion(3)
                .auditStatus(KbConstants.AUDIT_STATUS_NORMAL)
                .deletedTs(0L)
                .build();
        when(kbAccessService.requireActiveBook(200L)).thenReturn(existing);
        doNothing().when(kbAccessService).assertCanWrite(1L, existing);
        when(sysUserMapper.selectByIds(any())).thenReturn(List.of(SysUser.builder().id(1L).username("alice").nickname("Alice").build()));
        when(docNodeMapper.countActiveDocsByBookIds(any())).thenReturn(List.of());
        when(kbInteractionMapper.selectList(any())).thenReturn(List.of());

        UpdateBookRequest req = new UpdateBookRequest(
                "Public Now", "secret-kb", "desc", "", "TECH", "PUBLIC", true, null
        );

        KbBookVO vo = kbBookService.updateBook(1L, 200L, req);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<KbBook>> wrapperCaptor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(kbBookMapper).update(any(), wrapperCaptor.capture());
        assertThat(wrapperCaptor.getValue().getSqlSet()).contains("access_password_hash=");
        assertThat(wrapperCaptor.getValue().getParamNameValuePairs().values()).containsNull();

        assertThat(existing.getAccessPasswordHash()).isNull();
        assertThat(existing.getPasswordVersion()).isEqualTo(4);
        assertThat(vo.isHasAccessPassword()).isFalse();
        assertThat(vo.isShowInPlaza()).isTrue();
    }

    @Test
    void updateBookRejectsSwitchingToPasswordWithoutAnyPassword() {
        KbBook existing = KbBook.builder()
                .id(200L)
                .ownerId(1L)
                .slug("pub-kb")
                .name("Pub")
                .category("TECH")
                .visibility(KbConstants.VISIBILITY_PUBLIC)
                .accessPasswordHash(null)
                .passwordVersion(0)
                .deletedTs(0L)
                .build();
        when(kbAccessService.requireActiveBook(200L)).thenReturn(existing);

        UpdateBookRequest req = new UpdateBookRequest(
                "Pub", "pub-kb", "", "", "TECH", "PASSWORD", false, "  "
        );
        assertThatThrownBy(() -> kbBookService.updateBook(1L, 200L, req))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void deleteBookSetsDeletedTs() {
        KbBook existing = KbBook.builder().id(200L).ownerId(1L).deletedTs(0L).build();
        when(kbAccessService.requireActiveBook(200L)).thenReturn(existing);

        long before = System.currentTimeMillis();
        kbBookService.deleteBook(1L, 200L);
        long after = System.currentTimeMillis();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<KbBook>> wrapperCaptor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(kbBookMapper).update(any(), wrapperCaptor.capture());
        boolean hasValidTs = wrapperCaptor.getValue().getParamNameValuePairs().values().stream()
                .filter(Long.class::isInstance)
                .map(Long.class::cast)
                .anyMatch(ts -> ts >= before && ts <= after);
        assertThat(hasValidTs).isTrue();
        verify(eventPublisher).publishEvent(new BookTreeChangedEvent(200L));
        verify(eventPublisher).publishEvent(new BookSearchSyncEvent(200L, true));
    }

    @Test
    void toggleLikeAddsThenRemovesAtomicallyAndIsIdempotentOnDuplicate() {
        KbBook book = KbBook.builder()
                .id(300L)
                .ownerId(9L)
                .visibility(KbConstants.VISIBILITY_PUBLIC)
                .auditStatus(KbConstants.AUDIT_STATUS_NORMAL)
                .likeCount(1)
                .starCount(0)
                .deletedTs(0L)
                .build();
        when(kbAccessService.requireActiveBook(300L)).thenReturn(book);
        when(kbBookMapper.selectById(300L)).thenReturn(book);

        // First toggle: not liked yet -> insert + increment
        when(kbInteractionMapper.selectOne(any())).thenReturn(null);
        when(kbInteractionMapper.selectList(any())).thenReturn(List.of(
                KbInteraction.builder().userId(2L).bookId(300L).actionType(KbConstants.ACTION_LIKE).build()
        ));
        InteractionStatusVO added = kbBookService.toggleLike(2L, 300L, null);
        verify(kbInteractionMapper).insert(any(KbInteraction.class));
        verify(kbBookMapper).incrementLikeCount(300L);
        assertThat(added.isLiked()).isTrue();
        assertThat(added.getLikeCount()).isEqualTo(1);

        // Second toggle: already liked -> delete(1) + decrement
        KbInteraction existing = KbInteraction.builder().id(50L).userId(2L).bookId(300L).actionType(KbConstants.ACTION_LIKE).build();
        when(kbInteractionMapper.selectOne(any())).thenReturn(existing);
        when(kbInteractionMapper.deleteById(50L)).thenReturn(1);
        book.setLikeCount(0);
        when(kbInteractionMapper.selectList(any())).thenReturn(List.of());

        InteractionStatusVO removed = kbBookService.toggleLike(2L, 300L, null);
        verify(kbBookMapper).decrementLikeCount(300L);
        assertThat(removed.isLiked()).isFalse();
        assertThat(removed.getLikeCount()).isZero();
    }

    @Test
    void toggleStarHandlesDuplicateKeyWithoutDoubleIncrement() {
        KbBook book = KbBook.builder()
                .id(301L)
                .ownerId(9L)
                .visibility(KbConstants.VISIBILITY_PUBLIC)
                .auditStatus(KbConstants.AUDIT_STATUS_NORMAL)
                .likeCount(0)
                .starCount(1)
                .deletedTs(0L)
                .build();
        when(kbAccessService.requireActiveBook(301L)).thenReturn(book);
        when(kbInteractionMapper.selectOne(any())).thenReturn(null);
        when(kbInteractionMapper.insert(any(KbInteraction.class))).thenThrow(new DuplicateKeyException("dup"));
        when(kbBookMapper.selectById(301L)).thenReturn(book);
        when(kbInteractionMapper.selectList(any())).thenReturn(List.of(
                KbInteraction.builder().userId(2L).bookId(301L).actionType(KbConstants.ACTION_STAR).build()
        ));

        InteractionStatusVO status = kbBookService.toggleStar(2L, 301L, null);

        verify(kbBookMapper, never()).incrementStarCount(any());
        assertThat(status.isStarred()).isTrue();
        assertThat(status.getStarCount()).isEqualTo(1);
    }

    @Test
    void listMyBooksSerializesIsFeaturedProperlyAndExcludesSensitiveFields() {
        KbBook book = KbBook.builder()
                .id(1882900001234567891L)
                .ownerId(1L)
                .slug("my-kb")
                .name("My KB")
                .category("TECH")
                .visibility(KbConstants.VISIBILITY_PASSWORD)
                .accessPasswordHash("$2a$10$secretHash")
                .isFeatured(true)
                .auditStatus(KbConstants.AUDIT_STATUS_NORMAL)
                .deletedTs(0L)
                .build();
        when(kbBookMapper.selectList(any())).thenReturn(List.of(book));
        when(sysUserMapper.selectByIds(any())).thenReturn(List.of(SysUser.builder().id(1L).username("alice").nickname("Alice").build()));
        when(docNodeMapper.countActiveDocsByBookIds(any())).thenReturn(List.of(new DocNodeMapper.BookDocCount(book.getId(), 7L)));
        when(kbInteractionMapper.selectList(any())).thenReturn(List.of());

        List<KbBookVO> result = kbBookService.listMyBooks(1L);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().getDocCount()).isEqualTo(7L);
        assertThat(result.getFirst().isFeatured()).isTrue();
        assertThat(result.getFirst().isHasAccessPassword()).isTrue();

        String json = JsonMapper.builder().build().writeValueAsString(result.getFirst());
        assertThat(json).contains("\"isFeatured\":true");
        assertThat(json).contains("\"id\":\"1882900001234567891\"");
        assertThat(json).doesNotContain("accessPasswordHash");
        assertThat(json).doesNotContain("$2a$10$secretHash");
    }

    @Test
    void listStarredBooksFiltersOutUnreadableBooksAndPreservesOrder() {
        KbInteraction star1 = KbInteraction.builder().userId(2L).bookId(10L).actionType(KbConstants.ACTION_STAR).build();
        KbInteraction star2 = KbInteraction.builder().userId(2L).bookId(20L).actionType(KbConstants.ACTION_STAR).build();
        KbInteraction star3 = KbInteraction.builder().userId(2L).bookId(30L).actionType(KbConstants.ACTION_STAR).build();
        when(kbInteractionMapper.selectList(any()))
                .thenReturn(List.of(star1, star2, star3))
                .thenReturn(List.of(star1, star3));

        KbBook readable1 = KbBook.builder().id(10L).ownerId(9L).name("First").visibility(KbConstants.VISIBILITY_PUBLIC).auditStatus(KbConstants.AUDIT_STATUS_NORMAL).deletedTs(0L).build();
        KbBook privateBook = KbBook.builder().id(20L).ownerId(9L).name("Hidden").visibility(KbConstants.VISIBILITY_PRIVATE).auditStatus(KbConstants.AUDIT_STATUS_NORMAL).deletedTs(0L).build();
        KbBook readable2 = KbBook.builder().id(30L).ownerId(9L).name("Second").visibility(KbConstants.VISIBILITY_PUBLIC).auditStatus(KbConstants.AUDIT_STATUS_NORMAL).deletedTs(0L).build();

        when(kbBookMapper.selectList(any())).thenReturn(List.of(readable2, privateBook, readable1));
        doNothing().when(kbAccessService).assertCanRead(2L, readable1, null);
        doNothing().when(kbAccessService).assertCanRead(2L, readable2, null);
        doThrow(new BizException(ErrorCode.FORBIDDEN)).when(kbAccessService).assertCanRead(2L, privateBook, null);
        when(sysUserMapper.selectByIds(any())).thenReturn(List.of(SysUser.builder().id(9L).username("bob").nickname("Bob").build()));
        when(docNodeMapper.countActiveDocsByBookIds(any())).thenReturn(List.of());

        List<KbBookVO> starred = kbBookService.listStarredBooks(2L);

        assertThat(starred).extracting(KbBookVO::getId).containsExactly("10", "30");
    }
}
