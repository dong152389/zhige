package com.zhige.module.ai.enums;

/**
 * AI 调用与 Token 消耗业务场景枚举。
 */
public enum AiScene {

    /**
     * 知识库对话生成。
     */
    CHAT("知识库对话"),

    /**
     * 多轮追问查询改写。
     */
    REWRITE("问题改写"),

    /**
     * 文档切片向量化。
     */
    EMBEDDING("文档向量化"),

    /**
     * 检索提问向量化。
     */
    QUERY_EMBEDDING("检索向量化"),

    /**
     * 检索分块语义重排。
     */
    RERANK("结果重排"),

    /**
     * 管理后台连通性测试。
     */
    TEST("连通性测试");

    private final String label;

    /**
     * 构造场景枚举并绑定中文展示标签。
     *
     * @param label 场景中文名称
     */
    AiScene(String label) {
        this.label = label;
    }

    /**
     * 获取场景中文展示标签。
     *
     * @return 中文标签
     */
    public String getLabel() {
        return label;
    }

    /**
     * 根据场景编码查找对应的中文展示标签，未知场景回退原编码。
     *
     * @param sceneCode 场景编码
     * @return 中文标签
     */
    public static String labelOf(String sceneCode) {
        if (sceneCode == null) {
            return "未知场景";
        }
        try {
            return AiScene.valueOf(sceneCode.trim().toUpperCase()).getLabel();
        } catch (IllegalArgumentException ex) {
            return sceneCode;
        }
    }
}
