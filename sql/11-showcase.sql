-- ============================================================
-- 数据库层展示脚本：（11 张业务表 + 3 存储过程 + 5 视图 + 2 触发器）
-- 使用：DBeaver 连接 127.0.0.1:3307 的 course_selection_dev，
--       打开本文件，按段选中执行（Ctrl+Enter）或整份执行（Alt+X）。
-- 提示：第 5 段前 3 条 CALL 会按设计报错，属于“预期失败”，
--       可在 DBeaver 里逐条执行，报错信息即校验结果。
-- ============================================================
USE course_selection_dev;

-- 1. 表清单：11 张业务表 + 1 张应用账号表 app_user
SHOW FULL TABLES;

-- 2. 数据规模
SELECT '学生' AS item, COUNT(*) AS cnt FROM student
UNION ALL SELECT '教师', COUNT(*) FROM teacher
UNION ALL SELECT '课程', COUNT(*) FROM course
UNION ALL SELECT '排课', COUNT(*) FROM schedule
UNION ALL SELECT '已选记录', COUNT(*) FROM enrollment WHERE status = 'enrolled'
UNION ALL SELECT '候补', COUNT(*) FROM waitlist;

-- 3. 约束：同一教室 / 同一教师 / 同一课程在同一时段各只能排一门（三条 UNIQUE）
SHOW CREATE TABLE schedule;
-- 同一学生同一课程只能有一条选课记录（UNIQUE + CHECK）
SHOW CREATE TABLE enrollment;

-- 4. 视图
-- 4.1 学生课表
SELECT * FROM v_student_timetable WHERE student_id = '2025000001';
-- 4.2 热门课程排名（窗口函数 RANK）
SELECT * FROM v_hot_courses ORDER BY hot_rank, course_id;
-- 4.3 成绩单与绩点
SELECT * FROM v_transcript WHERE student_id = '2025000001';
-- 4.4 课程总览
SELECT course_id, course_name, capacity, enrolled_count, remaining,
       teacher_name, schedule_text, prereq_text
FROM v_course_overview ORDER BY course_id;

-- 5. 存储过程：选课校验（前三条会报错，第 4 条成功，第 5 条退课还原）
-- 5.1 时间冲突：0001 已选周一 08:00 数据库原理，再选同一时段的数据结构
CALL sp_enroll('2025000001', 2);
-- 5.2 课程已满：数据库原理容量 3，已选 3 人
CALL sp_enroll('2025000004', 1);
-- 5.3 先修课未通过：软件工程先修数据库原理，0004 未通过
CALL sp_enroll('2025000004', 7);
-- 5.4 成功选课：0010 选大学英语（不冲突、不满、无先修）
CALL sp_enroll('2025000010', 5);
SELECT enrolled_count AS after_enroll FROM course_stats WHERE course_id = 5;
-- 5.5 退课还原
CALL sp_drop('2025000010', 5);
SELECT enrolled_count AS after_drop FROM course_stats WHERE course_id = 5;

-- 6. 触发器：新增课程自动建统计行（course_stats 与 course 一对一）
INSERT INTO course (name, credits, capacity, teacher_id, dept_id)
VALUES ('展示用临时课程', 1.0, 10, 1, 1);
SELECT c.course_id, c.name, cs.enrolled_count, cs.waitlist_count
FROM course c JOIN course_stats cs ON cs.course_id = c.course_id
WHERE c.name = '展示用临时课程';
DELETE FROM course WHERE name = '展示用临时课程';

-- 7. 索引与执行计划：走 idx_enrollment_course_status
EXPLAIN SELECT * FROM enrollment WHERE course_id = 1 AND status = 'enrolled';

-- 8. 对账：course_stats 与明细一致（应返回 0 行）
SELECT cs.course_id FROM course_stats cs
WHERE cs.enrolled_count <> (SELECT COUNT(*) FROM enrollment e
                            WHERE e.course_id = cs.course_id AND e.status = 'enrolled')
   OR cs.waitlist_count <> (SELECT COUNT(*) FROM waitlist w WHERE w.course_id = cs.course_id);
