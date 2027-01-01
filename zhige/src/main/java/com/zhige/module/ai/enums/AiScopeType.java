package com.zhige.module.ai.enums;

import cn.hutool.core.util.StrUtil;

/**
 * AI 问答作用域类型枚举。
 */
public enum AiScopeType {

    /**
     * 当前文章模式，仅围绕指定单篇文档进行问答。
     */
    DOC,

    /**
     * 全部知识库模式，通过 ReAct Agent 调用工具跨文档检索作答。
     */
    ALL;

    /**
     * 解析问答作用域枚举；为空时默认回退为 {@link #ALL}，非法值返回 {@code null}。
     *
     * @param raw 原始作用域字符串
     * @return 对应的作用域枚举，非法值返回 {@code null}
     */
    public static AiScopeType parseOrDefault(String raw) {
        if (StrUtil.isBlank(raw)) {
            return ALL;
        }
        try {
            return AiScopeType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
