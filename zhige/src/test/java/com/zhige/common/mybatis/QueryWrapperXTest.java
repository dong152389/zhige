package com.zhige.common.mybatis;

import com.zhige.common.mybatis.core.query.QueryWrapperX;
import com.zhige.common.mybatis.core.util.JdbcUtils;
import com.zhige.module.user.entity.SysUser;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link QueryWrapperX} 条件跳过语义与数据库方言限制条数逻辑的单元测试。
 */
class QueryWrapperXTest {

    @Test
    void eqIfPresentSkipsNullAndAppliesNonNullValue() {
        QueryWrapperX<SysUser> wrapper = new QueryWrapperX<SysUser>()
                .eqIfPresent("nickname", null)
                .eqIfPresent("username", "admin");

        String sql = wrapper.getSqlSegment();
        assertThat(sql).doesNotContain("nickname");
        assertThat(sql).contains("username");
    }

    @Test
    void likeIfPresentSkipsBlankString() {
        QueryWrapperX<SysUser> wrapper = new QueryWrapperX<SysUser>()
                .likeIfPresent("nickname", "   ")
                .likeRightIfPresent("bio", "笔记");

        String sql = wrapper.getSqlSegment();
        assertThat(sql).doesNotContain("nickname");
        assertThat(sql).contains("bio");
    }

    @Test
    void inIfPresentSkipsEmptyValuesAndAppliesNonEmptyValues() {
        QueryWrapperX<SysUser> wrapper = new QueryWrapperX<SysUser>()
                .inIfPresent("id", List.of())
                .inIfPresent("role", List.of("ADMIN", "EDITOR"))
                .inIfPresent("status", new Object[0]);

        String sql = wrapper.getSqlSegment();
        assertThat(sql).doesNotContain("id IN");
        assertThat(sql).doesNotContain("status");
        assertThat(sql).contains("role IN");
    }

    @Test
    void betweenIfPresentDegradesToOneSidedRangeWhenOnlyOneBoundPresent() {
        QueryWrapperX<SysUser> wrapper = new QueryWrapperX<SysUser>()
                .betweenIfPresent("created_at", null, 10)
                .betweenIfPresent("updated_at", new Object[]{1, null});

        String sql = wrapper.getSqlSegment();
        assertThat(sql).contains("created_at <=");
        assertThat(sql).contains("updated_at >=");
    }

    @Test
    void overriddenMethodsKeepQueryWrapperXTypeForChaining() {
        QueryWrapperX<SysUser> wrapper = new QueryWrapperX<SysUser>()
                .eq("username", "admin")
                .in("role", List.of("ADMIN"))
                .orderByDesc("id")
                .last("LIMIT 1");

        assertThat(wrapper.eq(true, "status", 1)).isSameAs(wrapper);
        assertThat(wrapper.eqIfPresent("status", 1)).isSameAs(wrapper);
        assertThat(wrapper.getSqlSegment()).contains("ORDER BY id DESC");
    }

    @Test
    void limitNUsesLimitClauseOnMysql() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getURL()).thenReturn("jdbc:mysql://localhost:3306/zhige");
        JdbcUtils.init(dataSource);
        try {
            QueryWrapperX<SysUser> wrapper = new QueryWrapperX<SysUser>()
                    .eqIfPresent("status", 1)
                    .limitN(1);

            assertThat(wrapper.getSqlSegment()).contains("LIMIT 1");
        } finally {
            JdbcUtils.init(null);
        }
    }
}
