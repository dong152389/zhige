package com.zhige.common.mybatis;

import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.user.entity.SysUser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link LambdaQueryWrapperX} 条件自动跳过语义的单元测试。
 */
class LambdaQueryWrapperXTest {

    @BeforeAll
    static void initTableInfo() {
        MyBatisTestSupport.initTableInfo(SysUser.class);
    }

    @Test
    void eqIfPresentSkipsNullAndAppliesNonNullValue() {
        LambdaQueryWrapperX<SysUser> wrapper = new LambdaQueryWrapperX<SysUser>()
                .eqIfPresent(SysUser::getUsername, null)
                .eqIfPresent(SysUser::getNickname, "站长");

        String sql = wrapper.getSqlSegment();
        assertThat(sql).doesNotContain("username");
        assertThat(sql).contains("nickname");
    }

    @Test
    void likeIfPresentSkipsBlankStrings() {
        LambdaQueryWrapperX<SysUser> wrapper = new LambdaQueryWrapperX<SysUser>()
                .likeIfPresent(SysUser::getNickname, "   ")
                .likeIfPresent(SysUser::getBio, "笔记");

        String sql = wrapper.getSqlSegment();
        assertThat(sql).doesNotContain("nickname");
        assertThat(sql).contains("bio");
    }

    @Test
    void inIfPresentSkipsEmptyCollectionAndAppliesNonEmptyCollection() {
        LambdaQueryWrapperX<SysUser> wrapper = new LambdaQueryWrapperX<SysUser>()
                .inIfPresent(SysUser::getId, List.of())
                .inIfPresent(SysUser::getRole, List.of("ADMIN", "EDITOR"));

        String sql = wrapper.getSqlSegment();
        assertThat(sql).doesNotContain("id IN");
        assertThat(sql).contains("role IN");
    }

    @Test
    void eqIfPresentSkipsEmptyString() {
        LambdaQueryWrapperX<SysUser> wrapper = new LambdaQueryWrapperX<SysUser>()
                .eqIfPresent(SysUser::getUsername, "");

        assertThat(wrapper.getSqlSegment()).isEmpty();
    }

    @Test
    void betweenIfPresentDegradesToOneSidedRangeWhenOnlyOneBoundPresent() {
        LambdaQueryWrapperX<SysUser> wrapper = new LambdaQueryWrapperX<SysUser>()
                .betweenIfPresent(SysUser::getCreatedAt, null, 10)
                .betweenIfPresent(SysUser::getUpdatedAt, new Object[]{1, null});

        String sql = wrapper.getSqlSegment();
        assertThat(sql).contains("created_at <=");
        assertThat(sql).contains("updated_at >=");
    }

    @Test
    void inIfPresentSupportsVarargsValues() {
        LambdaQueryWrapperX<SysUser> wrapper = new LambdaQueryWrapperX<SysUser>()
                .inIfPresent(SysUser::getRole, "ADMIN", "EDITOR")
                .inIfPresent(SysUser::getStatus, new Object[0]);

        String sql = wrapper.getSqlSegment();
        assertThat(sql).contains("role IN");
        assertThat(sql).doesNotContain("status");
    }

    @Test
    void chainedCallsReturnSameWrapperInstance() {
        LambdaQueryWrapperX<SysUser> wrapper = new LambdaQueryWrapperX<>();

        assertThat(wrapper.eqIfPresent(SysUser::getUsername, "admin")).isSameAs(wrapper);
        assertThat(wrapper.gtIfPresent(SysUser::getId, 1L)).isSameAs(wrapper);
        assertThat(wrapper.neIfPresent(SysUser::getRole, null)).isSameAs(wrapper);
        assertThat(wrapper.notIn(SysUser::getRole, "GUEST")).isSameAs(wrapper);
        assertThat(wrapper.orderByDesc(SysUser::getId)).isSameAs(wrapper);
    }
}
