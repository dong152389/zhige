package com.zhige.module.recycle.constant;

/**
 * 回收站相关业务常量定义。
 */
public final class RecycleConstants {

    /** 回收站条目默认保留天数。 */
    public static final int RETENTION_DAYS = 30;
    /** 回收站条目默认保留时长（毫秒）。 */
    public static final long RETENTION_MILLIS = 30L * 24 * 60 * 60 * 1000L;

    /**
     * 私有构造器，禁止实例化常量类。
     */
    private RecycleConstants() {
    }
}
