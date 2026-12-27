-- ZhiGe (知阁) 初始管理员账号脚本（手动执行）
-- 账号: admin / 密码: admin（生产环境登录后请立即在账号设置中修改密码！）

USE zhige;

INSERT INTO sys_user (id, username, email, password_hash, nickname, avatar_url, bio, role, status)
VALUES (1, 'admin', 'admin@zhige.local', '$2a$10$gYHm7tHWE8u7shajuEKjHuhE/tfiP6H.sSI7qtBEsZNp2pVqOExIa', '管理员', '', '知阁平台管理员', 'ADMIN', 1)
ON DUPLICATE KEY UPDATE
    password_hash = VALUES(password_hash),
    role = 'ADMIN',
    status = 1;