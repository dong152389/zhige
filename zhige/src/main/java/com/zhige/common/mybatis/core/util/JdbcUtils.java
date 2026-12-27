package com.zhige.common.mybatis.core.util;

import com.baomidou.mybatisplus.annotation.DbType;
import lombok.extern.slf4j.Slf4j;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * JDBC 工具类，用于识别当前应用数据源的数据库类型。
 * <p>
 * 由 {@link com.zhige.config.MyBatisPlusConfig} 在应用启动时注入数据源，识别结果会缓存以避免重复获取连接。
 */
@Slf4j
public final class JdbcUtils {

    /**
     * 当前应用使用的数据源引用。
     */
    private static volatile DataSource dataSource;

    /**
     * 已识别并缓存的数据库类型。
     */
    private static volatile DbType cachedDbType;

    /**
     * 私有构造方法，防止工具类被实例化。
     */
    private JdbcUtils() {
    }

    /**
     * 初始化全局数据源引用并清空已缓存的数据库类型。
     *
     * @param dataSource 应用数据源
     */
    public static void init(DataSource dataSource) {
        JdbcUtils.dataSource = dataSource;
        JdbcUtils.cachedDbType = null;
    }

    /**
     * 获取当前数据源对应的数据库类型，识别结果会被缓存。
     *
     * @return 数据库类型
     * @throws IllegalStateException 数据源尚未初始化、获取连接失败或无法识别数据库类型时抛出
     */
    public static DbType getDbType() {
        DbType dbType = cachedDbType;
        if (dbType != null) {
            return dbType;
        }
        DataSource current = dataSource;
        if (current == null) {
            throw new IllegalStateException("JDBC 数据源尚未初始化，无法识别数据库类型");
        }
        try (Connection connection = current.getConnection()) {
            String url = connection.getMetaData().getURL();
            DbType detected = com.baomidou.mybatisplus.extension.toolkit.JdbcUtils.getDbType(url);
            if (detected == null) {
                log.warn("无法根据 JDBC 连接地址识别数据库类型，连接地址：{}", url);
                throw new IllegalStateException("无法识别数据库类型");
            }
            cachedDbType = detected;
            return detected;
        } catch (SQLException e) {
            throw new IllegalStateException("获取数据库连接并识别数据库类型失败", e);
        }
    }

    /**
     * 判断指定数据库类型是否属于 SQL Server 系列。
     *
     * @param dbType 数据库类型
     * @return 是否为 SQL Server 或 SQL Server 2005
     */
    public static boolean isSQLServer(DbType dbType) {
        return dbType == DbType.SQL_SERVER || dbType == DbType.SQL_SERVER2005;
    }
}
