package com.zhige.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.zhige.common.mybatis.core.util.JdbcUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

/**
 * MyBatis-Plus 核心插件配置类。
 */
@Configuration
@RequiredArgsConstructor
public class MyBatisPlusConfig implements InitializingBean {

    /**
     * 应用数据源，用于初始化 JDBC 工具类的数据库类型识别能力。
     */
    private final DataSource dataSource;

    /**
     * 在配置类属性装配完成后，将应用数据源注入 {@link JdbcUtils}。
     */
    @Override
    public void afterPropertiesSet() {
        JdbcUtils.init(dataSource);
    }

    /**
     * 注册 MyBatis-Plus 拦截器链，并配置基于 MySQL 的分页插件（单页最大 200 条）。
     *
     * @return 配置完成的 MyBatis-Plus 拦截器实例
     */
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        PaginationInnerInterceptor paginationInterceptor = new PaginationInnerInterceptor(DbType.MYSQL);
        paginationInterceptor.setMaxLimit(200L);
        interceptor.addInnerInterceptor(paginationInterceptor);
        return interceptor;
    }
}
