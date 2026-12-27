package com.zhige.module.admin.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.api.PageVO;
import com.zhige.common.exception.BizException;
import com.zhige.module.admin.dto.UpdateBookGovernanceRequest;
import com.zhige.module.admin.dto.UpdateConfigRequest;
import com.zhige.module.admin.entity.SysConfig;
import com.zhige.module.admin.mapper.SysConfigMapper;
import com.zhige.module.admin.vo.AdminBookVO;
import com.zhige.module.admin.vo.AdminUserVO;
import com.zhige.module.admin.vo.SysConfigVO;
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
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private KbBookMapper kbBookMapper;
    @Mock
    private BanService banService;
    @Mock
    private RefreshTokenService refreshTokenService;
    @Mock
    private AfterCommitExecutor afterCommitExecutor;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private SysConfigMapper sysConfigMapper;

    @InjectMocks
    private AdminService adminService;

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
    void banUserSetsRedisBanAndRevokesAllRefreshTokens() {
        SysUser target = SysUser.builder().id(200L).username("bob").status(1).build();
        when(sysUserMapper.selectById(200L)).thenReturn(target);

        adminService.updateUserStatus(1L, 200L, 0);

        ArgumentCaptor<SysUser> captor = ArgumentCaptor.forClass(SysUser.class);
        verify(sysUserMapper).updateById(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo(200L);
        assertThat(captor.getValue().getStatus()).isEqualTo(0);
        verify(banService).ban(200L);
        verify(refreshTokenService).revokeAllForUser(200L);
    }

    @Test
    void unbanUserClearsRedisBan() {
        SysUser target = SysUser.builder().id(200L).username("bob").status(0).build();
        when(sysUserMapper.selectById(200L)).thenReturn(target);

        adminService.updateUserStatus(1L, 200L, 1);

        verify(banService).unban(200L);
        verify(refreshTokenService, never()).revokeAllForUser(any());
    }

    @Test
    void adminCannotBanSelf() {
        assertThatThrownBy(() -> adminService.updateUserStatus(1L, 1L, 0))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(sysUserMapper, never()).updateById(any(SysUser.class));
        verify(banService, never()).ban(any());
    }

    @Test
    void updateStatusThrowsNotFoundForMissingUser() {
        when(sysUserMapper.selectById(999L)).thenReturn(null);

        assertThatThrownBy(() -> adminService.updateUserStatus(1L, 999L, 0))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void listUsersConvertsEntitiesToVOWithStringId() {
        SysUser user = SysUser.builder()
                .id(1882900001234567891L)
                .username("alice")
                .email("alice@example.com")
                .passwordHash("$2a$10$secret")
                .nickname("Alice")
                .role("USER")
                .status(1)
                .build();
        Page<SysUser> page = new Page<>(1, 20);
        page.setRecords(List.of(user));
        page.setTotal(1);
        when(sysUserMapper.selectPage(any(Page.class), any())).thenReturn(page);

        PageVO<AdminUserVO> result = adminService.listUsers(1, 20, "alice", 1);

        assertThat(result.getTotal()).isEqualTo(1);
        assertThat(result.getRecords()).hasSize(1);
        assertThat(result.getRecords().get(0).getId()).isEqualTo("1882900001234567891");
        assertThat(result.getRecords().get(0).getUsername()).isEqualTo("alice");
    }

    @Test
    void configUpdateValidatesAllowedKeysAndValues() {
        SysConfigService configService = new SysConfigService(sysConfigMapper);
        SysConfig existingReg = SysConfig.builder()
                .configKey("registration.enabled")
                .configValue("true")
                .description("是否开放新用户注册")
                .build();
        when(sysConfigMapper.selectById("registration.enabled")).thenReturn(existingReg);
        when(sysConfigMapper.selectById("upload.max_image_mb")).thenReturn(null);
        when(sysConfigMapper.selectList(any())).thenReturn(List.of(
                SysConfig.builder().configKey("registration.enabled").configValue("false").description("是否开放新用户注册").build(),
                SysConfig.builder().configKey("upload.max_image_mb").configValue("15").description("单张图片最大上传体积(MB)").build()
        ));

        UpdateConfigRequest validReq = new UpdateConfigRequest(List.of(
                new UpdateConfigRequest.ConfigItem("registration.enabled", "FALSE"),
                new UpdateConfigRequest.ConfigItem("upload.max_image_mb", "15")
        ));
        List<SysConfigVO> updated = configService.updateConfigs(validReq);

        assertThat(updated).hasSize(2);
        verify(sysConfigMapper).updateById(any(SysConfig.class));
        verify(sysConfigMapper).insert(any(SysConfig.class));

        UpdateConfigRequest unknownKeyReq = new UpdateConfigRequest(List.of(
                new UpdateConfigRequest.ConfigItem("unknown.key", "abc")
        ));
        assertThatThrownBy(() -> configService.updateConfigs(unknownKeyReq))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        UpdateConfigRequest badBoolReq = new UpdateConfigRequest(List.of(
                new UpdateConfigRequest.ConfigItem("registration.enabled", "maybe")
        ));
        assertThatThrownBy(() -> configService.updateConfigs(badBoolReq))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        UpdateConfigRequest badMbReq = new UpdateConfigRequest(List.of(
                new UpdateConfigRequest.ConfigItem("upload.max_image_mb", "500")
        ));
        assertThatThrownBy(() -> configService.updateConfigs(badMbReq))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void listBooksReturnsAdminBookVOsWithStringIdsAndOwners() {
        KbBook book = KbBook.builder()
                .id(1882900001234567892L)
                .ownerId(1882900001234567891L)
                .slug("guide")
                .name("Guide")
                .category("TECH")
                .visibility(KbConstants.VISIBILITY_PUBLIC)
                .showInPlaza(true)
                .isFeatured(true)
                .auditStatus(KbConstants.AUDIT_STATUS_NORMAL)
                .deletedTs(0L)
                .build();
        Page<KbBook> page = new Page<>(1, 20);
        page.setRecords(List.of(book));
        page.setTotal(1);
        when(kbBookMapper.selectAdminBooks(any(Page.class), eq("guide"), eq("NORMAL"), eq("PUBLIC")))
                .thenReturn(page);
        when(sysUserMapper.selectByIds(any())).thenReturn(List.of(
                SysUser.builder().id(1882900001234567891L).username("alice").nickname("Alice").build()
        ));

        PageVO<AdminBookVO> result = adminService.listBooks(1, 20, "guide", "normal", "public");

        assertThat(result.getTotal()).isEqualTo(1L);
        AdminBookVO vo = result.getRecords().getFirst();
        assertThat(vo.getId()).isEqualTo("1882900001234567892");
        assertThat(vo.getOwnerId()).isEqualTo("1882900001234567891");
        assertThat(vo.getOwnerUsername()).isEqualTo("alice");
        assertThat(vo.isFeatured()).isTrue();
        assertThat(JsonMapper.builder().build().writeValueAsString(vo)).contains("\"isFeatured\":true");
    }

    @Test
    void updateBookGovernanceUpdatesFieldsEmitsEventsAndRejectsInvalidAuditStatus() {
        KbBook book = KbBook.builder()
                .id(500L)
                .ownerId(9L)
                .slug("demo")
                .name("Demo")
                .category("TECH")
                .visibility(KbConstants.VISIBILITY_PUBLIC)
                .showInPlaza(true)
                .isFeatured(false)
                .auditStatus(KbConstants.AUDIT_STATUS_NORMAL)
                .deletedTs(0L)
                .build();
        when(kbBookMapper.selectById(500L)).thenReturn(book);
        when(sysUserMapper.selectById(9L)).thenReturn(SysUser.builder().id(9L).username("alice").nickname("Alice").build());

        AdminBookVO updated = adminService.updateBookGovernance(
                500L, new UpdateBookGovernanceRequest(true, "TAKEDOWN")
        );

        verify(kbBookMapper).update(isNull(), any(LambdaUpdateWrapper.class));
        assertThat(updated.isFeatured()).isTrue();
        assertThat(updated.getAuditStatus()).isEqualTo(KbConstants.AUDIT_STATUS_TAKEDOWN);
        verify(eventPublisher).publishEvent(new BookTreeChangedEvent(500L));
        verify(eventPublisher).publishEvent(new BookSearchSyncEvent(500L, false));

        assertThatThrownBy(() -> adminService.updateBookGovernance(
                500L, new UpdateBookGovernanceRequest(null, "INVALID")
        ))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        assertThatThrownBy(() -> adminService.updateBookGovernance(
                500L, new UpdateBookGovernanceRequest(null, " ")
        ))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }
}
