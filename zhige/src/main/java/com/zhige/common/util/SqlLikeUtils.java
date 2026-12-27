package com.zhige.common.util;

/**
 * SQL LIKE 查询通配符转义工具类。
 */
public final class SqlLikeUtils {

    /**
     * 私有构造方法，防止工具类被实例化。
     */
    private SqlLikeUtils() {
    }

    /**
     * 使用 {@code !} 作为转义字符转义 LIKE 通配符，兼容所有 MySQL SQL 模式。
     *
     * @param value 待转义的原始查询字符串
     * @return 转义后的字符串；若入参为 {@code null} 或空串则原样返回
     */
    public static String escape(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        return value.replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
    }
}
