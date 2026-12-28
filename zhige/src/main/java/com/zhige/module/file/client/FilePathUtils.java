package com.zhige.module.file.client;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Paths;

/**
 * 文件相对路径安全校验与 URL 路径编解码工具类。
 * <p>
 * 负责拦截绝对路径、Windows 盘符、反斜杠、空路径段、空字符以及目录穿越（{@code .} / {@code ..}），
 * 并提供按路径段编码与安全解码的辅助方法。
 */
public final class FilePathUtils {

    /**
     * 私有构造函数，禁止实例化工具类。
     */
    private FilePathUtils() {
    }

    /**
     * 校验并规范化存储对象的相对路径，非法路径直接抛出业务异常。
     *
     * @param path 原始相对路径
     * @return 校验通过且去除首尾空白的相对路径
     * @throws BizException 当路径为空或存在目录穿越、绝对路径等安全风险时抛出
     */
    public static String validatePath(String path) {
        if (StrUtil.isBlank(path)) {
            throw new BizException(ErrorCodeConstants.STORAGE_OBJECT_KEY_REQUIRED);
        }
        String trimmed = path.trim();
        if (!isPathValid(trimmed)) {
            throw new BizException(ErrorCodeConstants.STORAGE_ILLEGAL_PATH);
        }
        return trimmed;
    }

    /**
     * 判断给定路径是否为安全的相对路径。
     *
     * @param path 待校验路径
     * @return 路径安全时返回 {@code true}
     */
    public static boolean isPathValid(String path) {
        if (StrUtil.isEmpty(path)) {
            return false;
        }
        if (StrUtil.startWithAny(path, "/", "\\")) {
            return false;
        }
        if (StrUtil.contains(path, "\\") || path.indexOf('\0') >= 0) {
            return false;
        }
        if (path.length() >= 2 && Character.isLetter(path.charAt(0)) && path.charAt(1) == ':') {
            return false;
        }
        try {
            if (Paths.get(path).isAbsolute()) {
                return false;
            }
        } catch (InvalidPathException ex) {
            return false;
        }
        for (String segment : path.split("/", -1)) {
            if (StrUtil.isEmpty(segment) || ".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 按路径段进行 UTF-8 URL 编码，保留斜杠分隔符并将空格编码为 {@code %20}。
     *
     * @param path 原始相对路径
     * @return URL 编码后的路径字符串
     */
    public static String encodeUrlPath(String path) {
        if (StrUtil.isEmpty(path)) {
            return "";
        }
        String[] segments = path.split("/", -1);
        StringBuilder encoded = new StringBuilder(path.length());
        for (int i = 0; i < segments.length; i++) {
            if (i > 0) {
                encoded.append('/');
            }
            encoded.append(URLEncoder.encode(segments[i], StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return encoded.toString();
    }

    /**
     * 对 URL 路径执行 UTF-8 解码，并将 {@code +} 保留为字面量加号以匹配 RFC 3986 路径语义。
     *
     * @param encodedPath 已编码的 URL 路径
     * @return 解码后的原始路径
     * @throws BizException 当编码序列非法时抛出
     */
    public static String decodeUrlPath(String encodedPath) {
        if (StrUtil.isEmpty(encodedPath)) {
            return "";
        }
        try {
            return URLDecoder.decode(encodedPath.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw new BizException(ErrorCodeConstants.STORAGE_ILLEGAL_PATH);
        }
    }

    /**
     * 去除 URL 路径中可能附带的查询参数与锚点片段。
     *
     * @param path 原始路径或 URL 片段
     * @return 去除 {@code ?...} 与 {@code #...} 后的路径
     */
    public static String removeQueryAndFragment(String path) {
        if (StrUtil.isEmpty(path)) {
            return "";
        }
        String result = path;
        int queryIdx = result.indexOf('?');
        if (queryIdx >= 0) {
            result = result.substring(0, queryIdx);
        }
        int hashIdx = result.indexOf('#');
        if (hashIdx >= 0) {
            result = result.substring(0, hashIdx);
        }
        return result;
    }

    /**
     * 移除字符串首尾空白及末尾所有斜杠字符。
     *
     * @param value 原始 URL 或目录路径
     * @return 规范化后的字符串
     */
    public static String stripTrailingSlashes(String value) {
        if (value == null) {
            return "";
        }
        String result = value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    /**
     * 校验可选自定义域名：允许留空；非空时必须为合法的 {@code http://} 或 {@code https://} URL。
     *
     * @param domain 待校验域名
     * @return 留空或为合法 HTTP(S) URL 时返回 {@code true}
     */
    public static boolean isOptionalHttpUrlValid(String domain) {
        if (StrUtil.isBlank(domain)) {
            return true;
        }
        String trimmed = domain.trim();
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return false;
        }
        try {
            URI uri = URI.create(trimmed);
            return StrUtil.isNotBlank(uri.getHost());
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
