package com.zhige.module.plaza.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.api.PageVO;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.kb.constant.KbConstants;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.entity.KbInteraction;
import com.zhige.module.kb.mapper.KbBookMapper;
import com.zhige.module.kb.mapper.KbInteractionMapper;
import com.zhige.module.plaza.vo.PlazaBookVO;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlazaServiceTest {

    @Mock
    private KbBookMapper kbBookMapper;
    @Mock
    private KbInteractionMapper kbInteractionMapper;
    @Mock
    private DocNodeMapper docNodeMapper;
    @Mock
    private SysUserMapper sysUserMapper;

    @InjectMocks
    private PlazaService plazaService;

    @Test
    void plazaQuerySqlEnforcesPublicShowInPlazaNormalAndActiveOwner() throws Exception {
        Method method = KbBookMapper.class.getMethod(
                "selectPlazaBooks", Page.class, String.class, String.class, String.class
        );
        Select select = method.getAnnotation(Select.class);
        assertThat(select).isNotNull();
        String sql = String.join(" ", select.value());
        assertThat(sql)
                .contains("b.visibility = 'PUBLIC'")
                .contains("b.show_in_plaza = 1")
                .contains("b.audit_status = 'NORMAL'")
                .contains("b.deleted_ts = 0")
                .contains("u.status = 1");
    }

    @Test
    void listBooksHydratesPublishedDocCountInteractionsAndOwnerFields() {
        KbBook book = KbBook.builder()
                .id(1882900001234567891L)
                .ownerId(9L)
                .slug("spring-notes")
                .name("Spring Notes")
                .description("Deep dive")
                .coverUrl("/uploads/2026/12/c.png")
                .category("TECH")
                .visibility(KbConstants.VISIBILITY_PUBLIC)
                .showInPlaza(true)
                .isFeatured(true)
                .auditStatus(KbConstants.AUDIT_STATUS_NORMAL)
                .likeCount(12)
                .starCount(5)
                .viewCount(100L)
                .deletedTs(0L)
                .build();
        Page<KbBook> page = new Page<>(1, 12);
        page.setRecords(List.of(book));
        page.setTotal(1);

        when(kbBookMapper.selectPlazaBooks(any(Page.class), eq("TECH"), eq("hot"), eq("Spring!%")))
                .thenReturn(page);
        when(sysUserMapper.selectByIds(any())).thenReturn(List.of(
                SysUser.builder().id(9L).username("alice").nickname("Alice").avatarUrl("/uploads/a.png").build()
        ));
        when(docNodeMapper.countPublishedDocsByBookIds(any())).thenReturn(List.of(
                new DocNodeMapper.BookDocCount(book.getId(), 8L)
        ));
        when(kbInteractionMapper.selectList(any())).thenReturn(List.of(
                KbInteraction.builder().userId(2L).bookId(book.getId()).actionType(KbConstants.ACTION_LIKE).build()
        ));

        PageVO<PlazaBookVO> result = plazaService.listBooks(1, 12, "tech", "HOT", "Spring%", 2L);

        assertThat(result.getTotal()).isEqualTo(1L);
        assertThat(result.getRecords()).hasSize(1);
        PlazaBookVO vo = result.getRecords().getFirst();
        assertThat(vo.getId()).isEqualTo("1882900001234567891");
        assertThat(vo.getDocCount()).isEqualTo(8L);
        assertThat(vo.isLiked()).isTrue();
        assertThat(vo.isStarred()).isFalse();
        assertThat(vo.isFeatured()).isTrue();
        assertThat(vo.getOwnerUsername()).isEqualTo("alice");
        assertThat(vo.getOwnerAvatarUrl()).isEqualTo("/uploads/a.png");

        String json = JsonMapper.builder().build().writeValueAsString(vo);
        assertThat(json).contains("\"isFeatured\":true");
    }

    @Test
    void listBooksRejectsInvalidCategoryFilter() {
        assertThatThrownBy(() -> plazaService.listBooks(1, 12, "UNKNOWN_CAT", "featured", null, null))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }
}
