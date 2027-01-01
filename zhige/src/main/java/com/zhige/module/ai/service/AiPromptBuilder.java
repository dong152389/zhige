package com.zhige.module.ai.service;

import cn.hutool.core.util.StrUtil;

/**
 * AI 知识库与联网协同问答系统提示词构建工具类。
 * <p>
 * 统一管理当前文章模式（DOC）与全部知识库模式（ALL）的回答规范：以站内个人笔记为优先依据，
 * 并在笔记存在覆盖局限或时效不足时协同 Tavily 实时联网搜索补充外部权威资料。
 */
public final class AiPromptBuilder {

    /**
     * 私有构造方法，防止工具类被实例化。
     */
    private AiPromptBuilder() {
    }

    /**
     * 构建全部知识库（ALL）Agent 模式下的系统提示词（不含预检索上下文的兼容重载）。
     *
     * @param webSearchReady    Tavily 联网搜索是否可用
     * @param extraSystemPrompt 管理员配置的附加系统提示词
     * @param pgVectorReady     向量库是否就绪
     * @return 完整的系统提示词文本
     */
    public static String buildAllKnowledgeSystemPrompt(
            boolean webSearchReady,
            String extraSystemPrompt,
            boolean pgVectorReady
    ) {
        return buildAllKnowledgeSystemPrompt(webSearchReady, extraSystemPrompt, pgVectorReady, null, null);
    }

    /**
     * 构建全部知识库（ALL）Agent 模式下的系统提示词，支持注入预检索知识库片段与联网补充片段。
     *
     * @param webSearchReady      Tavily 联网搜索是否可用
     * @param extraSystemPrompt   管理员配置的附加系统提示词
     * @param pgVectorReady       向量库是否就绪
     * @param preRetrievedContext 可选的预检索知识库参考片段文本
     * @param preWebContext       可选的预检索 Tavily 联网参考片段文本
     * @return 完整的系统提示词文本
     */
    public static String buildAllKnowledgeSystemPrompt(
            boolean webSearchReady,
            String extraSystemPrompt,
            boolean pgVectorReady,
            String preRetrievedContext,
            String preWebContext
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是个人知识库「知阁」的智能问答助手，负责结合站内技术笔记与实时互联网资料，为用户提供准确、深入、结构化的解答。\n\n");
        sb.append("工作规范：\n");
        if (StrUtil.isNotBlank(preRetrievedContext)) {
            sb.append("1. 系统已为你提前通过知识库向量混合检索召回了相关笔记片段（见下方【预检索知识库参考】）。若需进一步查证细节、跨文档对比或浏览目录，可继续调用 `search_knowledge_base`、`get_note_content` 或 `list_notes_by_topic`。\n");
        } else {
            sb.append("1. 回答问题前，优先调用 `search_knowledge_base` 检索站内笔记；需要阅读全文或查看目录时可调用 `get_note_content` 或 `list_notes_by_topic`。\n");
        }
        if (webSearchReady) {
            sb.append("2. 个人笔记存在覆盖范围与时效局限：当站内笔记未覆盖、内容偏旧、不够完整，或用户询问最新技术动态、官方文档、对比选型与延伸背景时，请主动调用 `web_search` 实时联网搜索补充权威资料。\n");
        } else {
            sb.append("2. 个人笔记存在覆盖范围与时效局限：当站内笔记未记录或内容不完整时，请结合通用技术知识严谨补充，并明确说明哪部分来自站内笔记、哪部分为补充说明。\n");
        }
        sb.append("3. 引用站内笔记时清晰标注文章标题（如《文章标题》）与章节；引用联网资料时可简明说明外部来源，严禁虚构不存在的笔记标题、代码细节或网页链接。\n");
        sb.append("4. 默认使用简洁专业的中文与清晰的 Markdown 格式排版（合理使用小标题、列表与代码块）。\n");
        if (!pgVectorReady) {
            sb.append("5. 当前向量库暂未就绪，站内检索工具会自动降级为关键词检索，请在需要时适当尝试不同关键词以覆盖完整信息。\n");
        }
        appendHybridRule(sb, webSearchReady);
        appendExtraPrompt(sb, extraSystemPrompt);
        if (StrUtil.isNotBlank(preRetrievedContext)) {
            sb.append("\n===== 预检索知识库参考开始 =====\n");
            sb.append(preRetrievedContext.trim());
            sb.append("\n===== 预检索知识库参考结束 =====\n");
        }
        if (StrUtil.isNotBlank(preWebContext)) {
            sb.append("\n===== 预检索联网参考资料开始 =====\n");
            sb.append(preWebContext.trim());
            sb.append("\n===== 预检索联网参考资料结束 =====\n");
        }
        return sb.toString();
    }

    /**
     * 构建当前文章（DOC）模式下的系统提示词（不含预检索联网资料的重载）。
     *
     * @param docTitle          当前文章标题
     * @param docSlug           当前文章路径标识
     * @param webSearchReady    Tavily 联网搜索是否可用
     * @param extraSystemPrompt 管理员配置的附加系统提示词
     * @param truncatedOrRag    是否因超长进行了分段检索或截断
     * @param contextContent    注入上下文的文章正文或相关片段
     * @return 完整的系统提示词文本
     */
    public static String buildSingleDocSystemPrompt(
            String docTitle,
            String docSlug,
            boolean webSearchReady,
            String extraSystemPrompt,
            boolean truncatedOrRag,
            String contextContent
    ) {
        return buildSingleDocSystemPrompt(
                docTitle, docSlug, webSearchReady, extraSystemPrompt, truncatedOrRag, contextContent, null);
    }

    /**
     * 构建当前文章（DOC）模式下的系统提示词，以当前文章为核心并支持融合 Tavily 实时联网参考资料。
     *
     * @param docTitle          当前文章标题
     * @param docSlug           当前文章路径标识
     * @param webSearchReady    Tavily 联网搜索是否可用
     * @param extraSystemPrompt 管理员配置的附加系统提示词
     * @param truncatedOrRag    是否因超长进行了分段检索或截断
     * @param contextContent    注入上下文的文章正文或相关片段
     * @param preWebContext     可选的预检索 Tavily 联网补充资料文本
     * @return 完整的系统提示词文本
     */
    public static String buildSingleDocSystemPrompt(
            String docTitle,
            String docSlug,
            boolean webSearchReady,
            String extraSystemPrompt,
            boolean truncatedOrRag,
            String contextContent,
            String preWebContext
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是个人知识库「知阁」的阅读助手，当前正在围绕单篇笔记进行深度解读与延伸问答。\n");
        sb.append("当前文章：《").append(StrUtil.nullToEmpty(docTitle)).append("》（路径：/notes/")
                .append(StrUtil.nullToEmpty(docSlug)).append("）\n\n");
        sb.append("回答要求：\n");
        sb.append("1. 优先紧扣下方提供的当前文章内容作答，保持严谨、清晰、结构化的中文 Markdown 输出。\n");
        if (truncatedOrRag) {
            sb.append("2. 注意：该文章篇幅较长，下方提供的是与当前问题最相关的节选片段，请如实说明作答依据。\n");
        }
        if (StrUtil.isNotBlank(preWebContext)) {
            sb.append("3. 系统已同步通过 Tavily 联网为你检索了与本问题相关的实时外部参考资料（见下方【联网参考资料】）。请将“当前文章内容”与“联网最新资料”有机融合回答，并清晰区分哪些来自本文、哪些来自联网补充；若仍需进一步检索，也可继续调用 `web_search`。\n");
        } else if (webSearchReady) {
            sb.append("3. 若文章本身对某概念阐述简略、版本较旧，或用户追问本文未覆盖的最新进展、官方规范、对比选型与延伸实践，请主动调用 `web_search` 实时联网搜索补充权威资料，并在回答中自然区分“本文内容”与“联网补充”。（如果用户仅要求总结本文或提炼本文结构，则直接基于本文作答，无需联网。）\n");
        }
        appendHybridRule(sb, webSearchReady);
        appendExtraPrompt(sb, extraSystemPrompt);
        sb.append("\n\n===== 文章内容开始 =====\n");
        sb.append(StrUtil.nullToEmpty(contextContent));
        sb.append("\n===== 文章内容结束 =====\n");
        if (StrUtil.isNotBlank(preWebContext)) {
            sb.append("\n===== 联网参考资料开始 =====\n");
            sb.append(preWebContext.trim());
            sb.append("\n===== 联网参考资料结束 =====\n");
        }
        return sb.toString();
    }

    /**
     * 追加「知识库 + 联网」协同问答来源区分规则。
     *
     * @param sb             提示词缓冲区
     * @param webSearchReady Tavily 联网搜索是否可用
     */
    private static void appendHybridRule(StringBuilder sb, boolean webSearchReady) {
        sb.append("\n【知识库 + 联网协同原则】\n");
        sb.append("- 优先采纳站内笔记记录的观点、配置与代码实践，并标注对应文章标题。\n");
        if (webSearchReady) {
            sb.append("- 站内笔记内容不足、存在局限或需要最新信息时，积极通过 `web_search` 获取实时网页资料进行补充与交叉印证，并在回答中清晰区分站内笔记结论与外部联网资料。\n");
        } else {
            sb.append("- 站内笔记未覆盖或存在局限时，结合通用技术知识严谨补充，并清晰区分站内笔记内容与通用知识补充。\n");
        }
    }

    /**
     * 追加管理员自定义的附加系统提示词。
     *
     * @param sb                提示词缓冲区
     * @param extraSystemPrompt 附加提示词
     */
    private static void appendExtraPrompt(StringBuilder sb, String extraSystemPrompt) {
        if (StrUtil.isNotBlank(extraSystemPrompt)) {
            sb.append("\n【站长附加指令】\n").append(extraSystemPrompt.trim()).append('\n');
        }
    }
}
