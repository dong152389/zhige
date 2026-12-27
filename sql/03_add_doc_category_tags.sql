-- ZhiGe (知阁) V2 增量变更脚本：为 doc_node 新增文章分类（category）与标签（tags）字段（手动执行）
-- 用法：Get-Content sql/03_add_doc_category_tags.sql -Raw -Encoding UTF8 | mysql -u root -p --default-character-set=utf8mb4 zhige

USE zhige;

ALTER TABLE doc_node
    ADD COLUMN category VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '文章分类' AFTER visibility,
    ADD COLUMN tags     VARCHAR(512) NOT NULL DEFAULT '' COMMENT '文章标签（英文逗号分隔，最多10个）' AFTER category,
    ADD KEY idx_category_pub (deleted_ts, node_type, is_published, visibility, category);

-- 为预置欢迎笔记补充默认分类与标签，便于首页立刻预览分类与标签云效果
UPDATE doc_node
SET category = '使用指南',
    tags     = '知阁,Markdown,效率工具,技术博客'
WHERE id = 1002 AND slug = 'welcome' AND category = '' AND tags = '';
