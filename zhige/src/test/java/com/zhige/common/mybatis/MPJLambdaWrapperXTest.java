package com.zhige.common.mybatis;

import com.zhige.common.mybatis.core.query.MPJLambdaWrapperX;
import com.zhige.module.user.entity.SysUser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link MPJLambdaWrapperX} 连表查询包装器条件跳过与链式返回的单元测试。
 */
class MPJLambdaWrapperXTest {

    @BeforeAll
    static void initTableInfo() {
        MyBatisTestSupport.initTableInfo(SysUser.class);
    }

    @Test
    void ifPresentMethodsKeepMpjLambdaWrapperXTypeAndSkipEmptyValues() {
        MPJLambdaWrapperX<SysUser> wrapper = new MPJLambdaWrapperX<>();

        assertThat(wrapper.eqIfPresent(SysUser::getUsername, "admin")).isSameAs(wrapper);
        assertThat(wrapper.eqIfPresent(SysUser::getNickname, "")).isSameAs(wrapper);
        assertThat(wrapper.likeIfPresent(SysUser::getBio, "  ")).isSameAs(wrapper);
        assertThat(wrapper.inIfPresent(SysUser::getRole, List.of())).isSameAs(wrapper);
        assertThat(wrapper.orderByDesc(SysUser::getId)).isSameAs(wrapper);
    }

    @Test
    void conditionMethodsAppendExpectedColumnConditions() {
        MPJLambdaWrapperX<SysUser> wrapper = new MPJLambdaWrapperX<SysUser>()
                .eqIfPresent(SysUser::getUsername, "admin")
                .eqIfPresent(SysUser::getNickname, null)
                .likeIfPresent(SysUser::getBio, "  ");

        String sql = wrapper.getSqlSegment();
        assertThat(sql).contains("username");
        assertThat(sql).doesNotContain("nickname");
        assertThat(sql).doesNotContain("bio");
    }
}
