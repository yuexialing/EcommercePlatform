-- ============================================================
-- 已有数据库的增量迁移（2026-12-07）
-- 用法:mysql -u root -p learn_backend < sql/migration_20261207.sql
-- 执行前建议先备份:mysqldump -u root -p learn_backend > backup.sql
-- ============================================================

-- 1) 用户名统一为 varchar(50)，并加唯一约束
--    若库中已有重名用户，先执行下面这条查询人工处理，否则加唯一约束会失败：
--    SELECT username, COUNT(*) FROM users GROUP BY username HAVING COUNT(*) > 1;
ALTER TABLE users MODIFY COLUMN username VARCHAR(50) NOT NULL;
ALTER TABLE users ADD UNIQUE KEY uk_username (username);

-- 2) 若你的库还没有截止时间字段/索引（更早版本），再执行下面两条：
-- ALTER TABLE todos ADD COLUMN due_at DATETIME NULL COMMENT '截止时间,可为空' AFTER status;
-- ALTER TABLE todos ADD KEY idx_user_due (user_id, due_at);

-- 3) 若还没有创建时间索引（更早版本）：
-- ALTER TABLE todos ADD KEY idx_user_created (user_id, created_at);