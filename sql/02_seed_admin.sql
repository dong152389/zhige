-- ZhiGe (知阁) V2 初始管理员账号与默认欢迎笔记脚本（手动执行）
-- 账号: admin / 密码: admin（生产环境登录后请立即在设置中修改密码！）

USE zhige;

INSERT INTO sys_user (id, username, email, password_hash, nickname, avatar_url, bio, role, status)
VALUES (1, 'admin', 'admin@zhige.local', '$2a$10$gYHm7tHWE8u7shajuEKjHuhE/tfiP6H.sSI7qtBEsZNp2pVqOExIa', '管理员', '', '记录技术思考与学习沉淀', 'ADMIN', 1)
ON DUPLICATE KEY UPDATE
    password_hash = VALUES(password_hash),
    role = 'ADMIN',
    status = 1;

-- 预置一个示例分组与欢迎笔记（若尚不存在）
INSERT IGNORE INTO doc_node (
    id, parent_id, node_type, slug, title, visibility, category, tags, sort_order, depth,
    is_published, has_unpublished_changes, current_version_no, word_count, excerpt, last_published_at, deleted_ts
) VALUES
(1001, 0, 'GROUP', 'getting-started', '开始使用', 'PUBLIC', '', '', 0, 1, 0, 0, 0, 0, '', NULL, 0),
(1002, 1001, 'DOC', 'welcome', '欢迎来到知阁', 'PUBLIC', '使用指南', '知阁,Markdown,效率工具,技术博客', 0, 2, 1, 0, 1, 168,
 '欢迎使用知阁个人笔记与博客系统。左侧是多级可拖拽目录树，中间是正文与原地编辑器，右侧是自动高亮的章节大纲。',
 NOW(3), 0);

INSERT IGNORE INTO doc_content (doc_id, draft_content, published_content, published_toc_json) VALUES (
1002,
'# 欢迎来到知阁

欢迎来到 **知阁（ZhiGe）** —— 一套纯粹、现代、克制的个人笔记与技术博客系统。

## 阅读与写作一体化

点击页面右上角的 **账户** 登录后，你无需跳转到复杂后台：
- **左侧目录**：直接新建文档、分组、外链，支持拖拽排序与单篇 `.md` 导入；
- **当前正文**：点击右上角 **编辑** 即可原地切入 CodeMirror 6 分栏编辑器；
- **右侧大纲**：自动提取 `H2` / `H3` / `H4` 标题并随阅读进度高亮。

::: tip 小提示
默认管理员账号与密码均为 `admin`，登录后建议前往右上角「站点与账号设置」修改密码与站点名称。
:::

## 支持丰富的 Markdown 扩展语法

### 代码高亮与行聚焦

```java{2} [HelloZhiGe.java]
public class HelloZhiGe {
    public static void main(String[] args) {
        System.out.println("Hello, 知阁!");
    }
}
```

### 快捷键支持

- 按 `Ctrl + K`（macOS 为 `Cmd + K`）可随时唤起全站瞬时搜索；
- 在编辑器中输入 `/` 可呼出快捷语法面板，直接粘贴图片会自动上传。
',
'# 欢迎来到知阁

欢迎来到 **知阁（ZhiGe）** —— 一套纯粹、现代、克制的个人笔记与技术博客系统。

## 阅读与写作一体化

点击页面右上角的 **账户** 登录后，你无需跳转到复杂后台：
- **左侧目录**：直接新建文档、分组、外链，支持拖拽排序与单篇 `.md` 导入；
- **当前正文**：点击右上角 **编辑** 即可原地切入 CodeMirror 6 分栏编辑器；
- **右侧大纲**：自动提取 `H2` / `H3` / `H4` 标题并随阅读进度高亮。

::: tip 小提示
默认管理员账号与密码均为 `admin`，登录后建议前往右上角「站点与账号设置」修改密码与站点名称。
:::

## 支持丰富的 Markdown 扩展语法

### 代码高亮与行聚焦

```java{2} [HelloZhiGe.java]
public class HelloZhiGe {
    public static void main(String[] args) {
        System.out.println("Hello, 知阁!");
    }
}
```

### 快捷键支持

- 按 `Ctrl + K`（macOS 为 `Cmd + K`）可随时唤起全站瞬时搜索；
- 在编辑器中输入 `/` 可呼出快捷语法面板，直接粘贴图片会自动上传。
',
'[{"id":"阅读与写作一体化","title":"阅读与写作一体化","level":2},{"id":"支持丰富的-markdown-扩展语法","title":"支持丰富的 Markdown 扩展语法","level":2},{"id":"代码高亮与行聚焦","title":"代码高亮与行聚焦","level":3},{"id":"快捷键支持","title":"快捷键支持","level":3}]'
);
