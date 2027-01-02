package com.zhige.app.core.network

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 反爬签名头数据快照，包含后端 `AntiCrawlService` 校验所需的全部动态请求头。
 *
 * @property timestamp Unix 毫秒级时间戳（对应 `X-Zhige-Ts`）
 * @property nonce     单次随机防重放令牌（对应 `X-Zhige-Nonce`）
 * @property fingerprint 客户端环境指纹（对应 `X-Zhige-Fp`）
 * @property signature 64 位小写十六进制 HMAC-SHA256 签名（对应 `X-Zhige-Sign`）
 */
data class AntiCrawlHeaders(
    val timestamp: String,
    val nonce: String,
    val fingerprint: String,
    val signature: String,
)

/**
 * 知阁反爬虫动态请求签名器，严格对齐后端 `AntiCrawlService.java` 与前端 `antiCrawl.ts`。
 *
 * 签名原文格式：`{UPPER_METHOD}\n{CANONICAL_PATH}\n{X-Zhige-Ts}\n{X-Zhige-Nonce}\n{X-Zhige-Fp}`。
 * 注意：每次 HTTP 请求以及 401 刷新 Token 后的重试都必须调用 [sign] 重新生成一次性 Nonce 与时间戳。
 *
 * @property secret      HMAC-SHA256 签名密钥
 * @property fingerprint 稳定的客户端指纹字符串（禁止包含 `wd=1` 或 `bot=1`）
 * @property clock       毫秒时间戳提供器（默认系统时钟，可在单测中注入固定时钟）
 * @property nonceSource 随机 Nonce 提供器（默认 12 字节安全随机转 24 位小写十六进制）
 */
class AntiCrawlSigner(
    private val secret: String,
    private val fingerprint: String = buildDefaultFingerprint(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val nonceSource: () -> String = { generateRandomNonce() },
) {

    /**
     * 为指定 HTTP 方法与路径生成一整套全新的反爬签名头。
     *
     * @param method  HTTP 请求方法（如 `GET`、`POST`、`PUT`、`DELETE`）
     * @param rawPath 原始请求路径（可包含 `?query`、`#fragment` 与 URL 百分号编码字符）
     * @return 可直接写入 HTTP 请求头的 [AntiCrawlHeaders]
     */
    fun sign(method: String, rawPath: String): AntiCrawlHeaders {
        val upperMethod = method.trim().uppercase(Locale.ROOT)
        val canonicalPath = normalizePath(rawPath)
        val ts = clock().toString()
        val nonce = nonceSource()
        val payload = "$upperMethod\n$canonicalPath\n$ts\n$nonce\n$fingerprint"
        val signature = hmacSha256Hex(secret, payload)
        return AntiCrawlHeaders(
            timestamp = ts,
            nonce = nonce,
            fingerprint = fingerprint,
            signature = signature,
        )
    }

    companion object {
        /** 时间戳请求头键名。 */
        const val HEADER_TS = "X-Zhige-Ts"

        /** 防重放随机串请求头键名。 */
        const val HEADER_NONCE = "X-Zhige-Nonce"

        /** 客户端指纹请求头键名。 */
        const val HEADER_FP = "X-Zhige-Fp"

        /** HMAC 签名请求头键名。 */
        const val HEADER_SIGN = "X-Zhige-Sign"

        /** 后端默认的反爬签名密钥。 */
        const val DEFAULT_SIGN_SECRET = "zhige-ac-v2-default-sign-salt-2026"

        private val secureRandom = SecureRandom()
        private val hexChars = "0123456789abcdef".toCharArray()

        /**
         * 构造符合后端风控要求的原生 Android `User-Agent`。
         *
         * 严禁包含 `okhttp`、`java/`、`curl/` 等会被 `AntiCrawlService.BAD_BOT_UA_PATTERN` 拦截的关键词，
         * 且长度始终不低于 12 个字符。
         *
         * @param appVersion 应用版本号（如 `2.0.0`）
         * @param androidRelease 系统版本字符串（如 `14`）
         * @return 合规的 `User-Agent` 字符串
         */
        fun buildUserAgent(appVersion: String, androidRelease: String = "14"): String {
            val safeVer = appVersion.trim().ifEmpty { "2.0.0" }
            val safeOs = androidRelease.trim().ifEmpty { "14" }
            return "Mozilla/5.0 (Linux; Android $safeOs; Mobile) ZhiGeApp/$safeVer"
        }

        /**
         * 构造客户端指纹字符串（格式与 Web 端 `antiCrawl.ts` 保持一致）。
         *
         * @param screenWidthPx  屏幕宽度像素
         * @param screenHeightPx 屏幕高度像素
         * @return 不含自动化标记的指纹字符串
         */
        fun buildDefaultFingerprint(
            screenWidthPx: Int = 1080,
            screenHeightPx: Int = 2400,
        ): String {
            val lang = Locale.getDefault().toLanguageTag().ifBlank { "zh-CN" }
            val tz = TimeZone.getDefault().id.ifBlank { "Asia/Shanghai" }
            return "v2|wd=0|lang=$lang|tz=$tz|scr=${screenWidthPx}x${screenHeightPx}"
        }

        /**
         * 规范化签名路径，严格复刻后端 `AntiCrawlService.normalizePath`：
         * 去除 `?query` 与 `#fragment`、执行 UTF-8 URL 解码、折叠前导 `//` 并确保以 `/` 开头。
         *
         * @param rawPath 原始 URL 路径
         * @return 规范化后的签名路径
         */
        fun normalizePath(rawPath: String): String {
            var path = rawPath.trim()
            val hashIdx = path.indexOf('#')
            if (hashIdx >= 0) path = path.substring(0, hashIdx)
            val queryIdx = path.indexOf('?')
            if (queryIdx >= 0) path = path.substring(0, queryIdx)

            // 保护路径中的字面量 '+' 不被 URLDecoder 误转为空格，仅解码百分号序列
            val decoded = try {
                URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8.name())
            } catch (_: Exception) {
                path
            }
            var normalized = decoded
            while (normalized.startsWith("//")) {
                normalized = normalized.substring(1)
            }
            if (!normalized.startsWith("/")) {
                normalized = "/$normalized"
            }
            return normalized
        }

        /**
         * 生成 24 位小写十六进制安全随机防重放令牌（满足后端 `^[A-Za-z0-9_-]{16,64}$` 校验）。
         *
         * @return 24 字符随机十六进制字符串
         */
        fun generateRandomNonce(): String {
            val bytes = ByteArray(12)
            secureRandom.nextBytes(bytes)
            return bytesToLowerHex(bytes)
        }

        /**
         * 计算给定密钥与文本的 HMAC-SHA256 64 位小写十六进制摘要。
         *
         * @param secret  密钥
         * @param payload 待签名原文
         * @return 64 位小写十六进制签名
         */
        fun hmacSha256Hex(secret: String, payload: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            val keySpec = SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")
            mac.init(keySpec)
            val digest = mac.doFinal(payload.toByteArray(StandardCharsets.UTF_8))
            return bytesToLowerHex(digest)
        }

        /**
         * 将字节数组编码为小写十六进制字符串。
         *
         * @param bytes 原始字节数组
         * @return 小写十六进制字符串
         */
        private fun bytesToLowerHex(bytes: ByteArray): String {
            val out = CharArray(bytes.size * 2)
            for (i in bytes.indices) {
                val v = bytes[i].toInt() and 0xFF
                out[i * 2] = hexChars[v ushr 4]
                out[i * 2 + 1] = hexChars[v and 0x0F]
            }
            return String(out)
        }
    }
}
