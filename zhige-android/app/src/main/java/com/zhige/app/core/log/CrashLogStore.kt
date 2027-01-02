package com.zhige.app.core.log

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 本地最近一次未捕获异常记录器，便于真机排查偶发闪退（仅发生异常后才写入本地文件，平时零开销）。
 */
object CrashLogStore {

    private const val FILE_NAME = "zhige_last_crash.txt"

    /**
     * 安装全局未捕获异常拦截器，在系统默认崩溃处理前将精简堆栈落盘至应用私有目录。
     *
     * @param context 应用级上下文
     */
    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())
                val report = buildString {
                    appendLine("时间：$time")
                    appendLine("线程：${thread.name}")
                    appendLine("异常：${throwable::class.java.name}: ${throwable.message}")
                    appendLine("---")
                    append(sw.toString().take(6000))
                }
                File(appContext.filesDir, FILE_NAME).writeText(report, Charsets.UTF_8)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /**
     * 读取最近一次保存的崩溃日志内容。
     *
     * @param context 上下文
     * @return 若存在崩溃日志则返回文本，否则返回 `null`
     */
    fun readLastCrash(context: Context): String? {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists()) return null
        return runCatching { file.readText(Charsets.UTF_8).takeIf { it.isNotBlank() } }.getOrNull()
    }

    /**
     * 清除本地崩溃日志文件。
     *
     * @param context 上下文
     */
    fun clear(context: Context) {
        runCatching { File(context.applicationContext.filesDir, FILE_NAME).delete() }
    }
}
