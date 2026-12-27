package com.zhige.module.doc.constant;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * 文档模块常量定义，集中管理节点类型、可见性、删除来源及目录树约束。
 */
public final class DocConstants {

    /**
     * 文档节点类型：普通文章文档。
     */
    public static final String NODE_TYPE_DOC = "DOC";

    /**
     * 文档节点类型：目录分组容器。
     */
    public static final String NODE_TYPE_GROUP = "GROUP";

    /**
     * 文档节点类型：外部链接节点。
     */
    public static final String NODE_TYPE_LINK = "LINK";

    /**
     * 允许创建的全部目录节点类型集合。
     */
    public static final Set<String> ALLOWED_NODE_TYPES = Set.of(
            NODE_TYPE_DOC,
            NODE_TYPE_GROUP,
            NODE_TYPE_LINK
    );

    /**
     * 可见性：公开可见（访客在文档已发布后可访问）。
     */
    public static final String VISIBILITY_PUBLIC = "PUBLIC";

    /**
     * 可见性：私密可见（仅登录后的站长可访问）。
     */
    public static final String VISIBILITY_PRIVATE = "PRIVATE";

    /**
     * 允许设置的全部可见性枚举集合。
     */
    public static final Set<String> ALLOWED_VISIBILITIES = Set.of(
            VISIBILITY_PUBLIC,
            VISIBILITY_PRIVATE
    );

    /**
     * 删除来源：主动删除节点。
     */
    public static final String DELETE_SOURCE_DIRECT = "DIRECT";

    /**
     * 删除来源：因父级删除而被连带级联删除。
     */
    public static final String DELETE_SOURCE_CASCADE = "CASCADE";

    /**
     * 顶层根节点的父节点 ID。
     */
    public static final long ROOT_PARENT_ID = 0L;

    /**
     * 目录树允许的最大层级深度。
     */
    public static final int MAX_DEPTH = 4;

    /**
     * 同级节点排序序号的默认步长。
     */
    public static final int SORT_STEP = 10;

    /**
     * 单篇文档最多保留的历史版本快照数量。
     */
    public static final int MAX_VERSION_COUNT = 50;

    /**
     * 导入单个 Markdown 文件的最大字节限制（5MB）。
     */
    public static final long MAX_MARKDOWN_IMPORT_BYTES = 5L * 1024 * 1024;

    /**
     * 自动提取文章摘要时的目标默认长度。
     */
    public static final int DEFAULT_EXCERPT_LENGTH = 160;

    /**
     * 文章摘要允许的最大字符长度。
     */
    public static final int MAX_EXCERPT_LENGTH = 280;

    /**
     * 节点路径标识（slug）格式校验正则，仅允许 1-64 位字母、数字、下划线和短横线。
     */
    public static final Pattern SLUG_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    /**
     * 私有构造函数，防止常量工具类被实例化。
     */
    private DocConstants() {
    }
}
