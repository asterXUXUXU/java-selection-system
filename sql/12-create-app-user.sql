-- ============================================================
-- 本地演示用应用账号 java_app（最小权限）
-- 说明：
--   1) 仅本机 127.0.0.1 可登录，只能对 course_selection_dev 做
--      SELECT / INSERT / UPDATE / DELETE 和调用存储过程，不能修改表结构。
--   2) 下面的口令只用于本机演示，正式环境请改成自己的强口令；
--      如果修改，需同步修改 src/main/resources/db.local.properties 的 db.password。
--   3) 用 root 执行一次即可，可重复执行（重复执行会把口令重置为本文件中的值）。
-- 执行方式：
--   mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 < sql/12-create-app-user.sql
-- ============================================================
CREATE USER IF NOT EXISTS 'java_app'@'127.0.0.1' IDENTIFIED BY 'JavaApp@2026';
ALTER USER 'java_app'@'127.0.0.1' IDENTIFIED BY 'JavaApp@2026';
GRANT SELECT, INSERT, UPDATE, DELETE, EXECUTE ON course_selection_dev.* TO 'java_app'@'127.0.0.1';
FLUSH PRIVILEGES;
