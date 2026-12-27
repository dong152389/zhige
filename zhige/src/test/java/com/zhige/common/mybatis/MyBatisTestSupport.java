package com.zhige.common.mybatis;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;

/**
 * MyBatis-Plus 单元测试辅助类，用于初始化实体的 TableInfo 与 Lambda 字段列缓存。
 */
final class MyBatisTestSupport {

    /**
     * 私有构造方法，防止工具类被实例化。
     */
    private MyBatisTestSupport() {
    }

    /**
     * 为指定实体类初始化 MyBatis-Plus 的 TableInfo 与 Lambda 字段列缓存。
     *
     * @param entityClasses 需要初始化缓存的实体类
     */
    static void initTableInfo(Class<?>... entityClasses) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        for (Class<?> entityClass : entityClasses) {
            TableInfoHelper.initTableInfo(assistant, entityClass);
        }
    }
}
