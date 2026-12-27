package com.zhige.common.util;

public final class SqlLikeUtils {

    private SqlLikeUtils() {
    }

    /**
     * Escapes LIKE wildcards using '!' as the escape character (safe across all MySQL SQL modes).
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
