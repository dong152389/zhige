package com.zhige.app.core.log

import android.util.Log

/**
 * 知阁统一中文日志工具类。
 *
 * 自动兼容纯 JVM 单元测试环境（当 `android.util.Log` 不可用时安全降级，避免单测抛出未 Mock 异常）。
 */
object ZhiGeLog {

    /**
     * 输出调试级中文日志。
     *
     * @param tag 日志模块标签
     * @param msg 中文日志正文
     */
    fun d(tag: String, msg: String) {
        try {
            Log.d(tag, msg)
        } catch (_: Throwable) {
            // 单元测试环境下忽略 Android Log 未实现异常
        }
    }

    /**
     * 输出信息级中文日志。
     *
     * @param tag 日志模块标签
     * @param msg 中文日志正文
     */
    fun i(tag: String, msg: String) {
        try {
            Log.i(tag, msg)
        } catch (_: Throwable) {
            // 单元测试环境下忽略 Android Log 未实现异常
        }
    }

    /**
     * 输出警告级中文日志。
     *
     * @param tag 日志模块标签
     * @param msg 中文日志正文
     * @param tr  可选异常堆栈
     */
    fun w(tag: String, msg: String, tr: Throwable? = null) {
        try {
            if (tr != null) Log.w(tag, msg, tr) else Log.w(tag, msg)
        } catch (_: Throwable) {
            // 单元测试环境下忽略 Android Log 未实现异常
        }
    }

    /**
     * 输出错误级中文日志。
     *
     * @param tag 日志模块标签
     * @param msg 中文日志正文
     * @param tr  可选异常堆栈
     */
    fun e(tag: String, msg: String, tr: Throwable? = null) {
        try {
            if (tr != null) Log.e(tag, msg, tr) else Log.e(tag, msg)
        } catch (_: Throwable) {
            // 单元测试环境下忽略 Android Log 未实现异常
        }
    }
}
