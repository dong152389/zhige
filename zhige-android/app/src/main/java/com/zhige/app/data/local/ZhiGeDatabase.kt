package com.zhige.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * 知阁离线持久化 Room 数据库，承载首页/目录快照、文章离线缓存、离线阅读进度队列与 AI 历史消息。
 */
@Database(
    entities = [
        SnapshotCacheEntity::class,
        NoteCacheEntity::class,
        LocalReadProgressEntity::class,
        AiSessionCacheEntity::class,
        AiMessagesCacheEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class ZhiGeDatabase : RoomDatabase() {

    /**
     * 获取通用快照缓存 DAO。
     */
    abstract fun snapshotCacheDao(): SnapshotCacheDao

    /**
     * 获取文章离线缓存 DAO。
     */
    abstract fun noteCacheDao(): NoteCacheDao

    /**
     * 获取本地阅读进度 DAO。
     */
    abstract fun localReadProgressDao(): LocalReadProgressDao

    /**
     * 获取 AI 会话与消息缓存 DAO。
     */
    abstract fun aiCacheDao(): AiCacheDao

    companion object {
        /** 数据库文件名。 */
        const val DB_NAME = "zhige_offline.db"
    }
}
