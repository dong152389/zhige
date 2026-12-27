package com.zhige.common.mybatis;

import com.baomidou.mybatisplus.annotation.DbType;
import com.zhige.common.mybatis.core.util.JdbcUtils;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link JdbcUtils} 数据库类型识别辅助逻辑的单元测试。
 */
class JdbcUtilsTest {

    @Test
    void isSqlServerRecognizesSqlServerDbTypes() {
        assertThat(JdbcUtils.isSQLServer(DbType.SQL_SERVER)).isTrue();
        assertThat(JdbcUtils.isSQLServer(DbType.SQL_SERVER2005)).isTrue();
        assertThat(JdbcUtils.isSQLServer(DbType.MYSQL)).isFalse();
    }

    @Test
    void getDbTypeFailsFastWhenDataSourceNotInitialized() {
        JdbcUtils.init(null);

        assertThatThrownBy(JdbcUtils::getDbType)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("数据源尚未初始化");
    }
}
