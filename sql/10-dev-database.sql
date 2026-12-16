-- ============================================================
-- 选课与排课系统  Java 演示库  course_selection_dev
-- 说明：
--   1) 表结构与配套数据库工程 01-schema.sql 基本一致（同一套 11 张业务表），
--      另加应用支撑表 app_user（登录账号）、schedule_request（排课申请）、
--      enroll_window（管理员发布的选课开放时间）；course 表扩展了
--      course_type（必修/选修）与 term（开课学期）两列用于演示选课规则。
--   2) 演示数据规模很小（3 院系 / 5 教师 / 12 学生 / 8 课程 / 4 教室 /
--      6 时间段 / 8 条排课 / 18 条选课 / 3 条候补），便于演示与测试；
--      配套数据库工程的 20 万行数据在另一个库 course_selection 中。
--   3) 存储过程 sp_enroll / sp_drop / sp_waitlist 与视图 v_hot_courses
--      与配套数据库工程 04-procedures.sql 完全相同，Java 只通过 JDBC 调用，
--      不在 Java 代码里重复实现业务规则。
--   4) 本脚本可重复执行（会重建表并清空演示库数据）。
-- ============================================================
-- ============================================================
-- 选课与排课系统  01-schema.sql  （建库建表）
-- 适用环境：MySQL 8.0.16+（CHECK 约束真正生效）  字符集 utf8mb4
--
-- 说明：
--   1) 本脚本可重复执行：先按外键逆序 DROP TABLE，再重新建表。
--   2) 重复执行会清空全部业务数据，只用于开发/测试阶段重建。
--   3) 表名、字段名均为自行设计；业务信息项与规则
--      均在下方约束中落地（对应关系见 docs/02-关系模式与规范化.md）。
--   4) 三个核心存储过程（sp_enroll / sp_drop / sp_waitlist）与视图
--      v_hot_courses 在 04-procedures.sql 中实现。
-- ============================================================
SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS course_selection_dev
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_0900_ai_ci;
USE course_selection_dev;

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS waitlist;
DROP TABLE IF EXISTS prerequisite;
DROP TABLE IF EXISTS enrollment;
DROP TABLE IF EXISTS schedule;
DROP TABLE IF EXISTS course_stats;
DROP TABLE IF EXISTS course;
DROP TABLE IF EXISTS timeslot;
DROP TABLE IF EXISTS classroom;
DROP TABLE IF EXISTS teacher;
DROP TABLE IF EXISTS student;
DROP TABLE IF EXISTS dept;
SET FOREIGN_KEY_CHECKS = 1;

-- ------------------------------------------------------------
-- 1. 院系：院系名称不得为空、全校唯一
-- ------------------------------------------------------------
CREATE TABLE dept (
  dept_id INT          NOT NULL AUTO_INCREMENT COMMENT '院系编号（代理主键）',
  name    VARCHAR(50)  NOT NULL                COMMENT '院系名称，全校唯一',
  PRIMARY KEY (dept_id),
  UNIQUE KEY uk_dept_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='院系';

-- ------------------------------------------------------------
-- 2. 学生：学号 10 位定长数字、主键；姓名非空；所属院系必须存在
--    （10 位定长由 CHAR(10) 保证，数字由 CHECK + REGEXP 保证）
-- ------------------------------------------------------------
CREATE TABLE student (
  student_id CHAR(10)    NOT NULL COMMENT '学号，10 位定长数字（不足前面补零）',
  name       VARCHAR(50) NOT NULL COMMENT '姓名',
  dept_id    INT         NOT NULL COMMENT '所属院系',
  grade      SMALLINT    NOT NULL COMMENT '年级（入学年份）',
  PRIMARY KEY (student_id),
  KEY idx_student_dept (dept_id),
  CONSTRAINT fk_student_dept FOREIGN KEY (dept_id) REFERENCES dept (dept_id),
  CONSTRAINT chk_student_id_format CHECK (student_id REGEXP '^[0-9]{10}$')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='学生';

-- ------------------------------------------------------------
-- 3. 教师：职称只能取 助教/讲师/副教授/教授；所属院系必须存在
-- ------------------------------------------------------------
CREATE TABLE teacher (
  teacher_id INT         NOT NULL AUTO_INCREMENT COMMENT '教师编号',
  name       VARCHAR(50) NOT NULL                COMMENT '姓名',
  dept_id    INT         NOT NULL                COMMENT '所属院系',
  title      VARCHAR(20) NOT NULL                COMMENT '职称：助教/讲师/副教授/教授',
  PRIMARY KEY (teacher_id),
  KEY idx_teacher_dept (dept_id),
  CONSTRAINT fk_teacher_dept FOREIGN KEY (dept_id) REFERENCES dept (dept_id),
  CONSTRAINT chk_teacher_title CHECK (title IN ('助教', '讲师', '副教授', '教授'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='教师';

-- ------------------------------------------------------------
-- 4. 课程：学分、容量必须为正数；主讲教师与开课院系必须存在
-- ------------------------------------------------------------
CREATE TABLE course (
  course_id  INT           NOT NULL AUTO_INCREMENT COMMENT '课程编号',
  name       VARCHAR(100)  NOT NULL                COMMENT '课程名称',
  credits    DECIMAL(3,1)  NOT NULL                COMMENT '学分，> 0',
  capacity   INT           NOT NULL                COMMENT '容量，> 0',
  teacher_id INT           NOT NULL                COMMENT '主讲教师（课程表冗余，决定排课默认授课教师）',
  dept_id    INT           NOT NULL                COMMENT '开课院系',
  course_type VARCHAR(10)  NOT NULL DEFAULT 'ELECTIVE' COMMENT '课程类型：REQUIRED=必修（无需抢课），ELECTIVE=选修（容量有限需抢课）',
  term        VARCHAR(20)  NOT NULL DEFAULT '2026-2027-1' COMMENT '开课学期，如 2026-2027-1',
  PRIMARY KEY (course_id),
  KEY idx_course_teacher (teacher_id),
  KEY idx_course_dept (dept_id),
  KEY idx_course_term (term),
  CONSTRAINT fk_course_teacher FOREIGN KEY (teacher_id) REFERENCES teacher (teacher_id),
  CONSTRAINT fk_course_dept FOREIGN KEY (dept_id) REFERENCES dept (dept_id),
  CONSTRAINT chk_course_credits CHECK (credits > 0),
  CONSTRAINT chk_course_capacity CHECK (capacity > 0),
  CONSTRAINT chk_course_type CHECK (course_type IN ('REQUIRED', 'ELECTIVE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='课程';

-- ------------------------------------------------------------
-- 5. 教室：座位数必须为正数
-- ------------------------------------------------------------
CREATE TABLE classroom (
  room_id  INT         NOT NULL AUTO_INCREMENT COMMENT '教室编号',
  building VARCHAR(30) NOT NULL                COMMENT '教学楼',
  capacity INT         NOT NULL                COMMENT '座位数，> 0',
  PRIMARY KEY (room_id),
  CONSTRAINT chk_classroom_capacity CHECK (capacity > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='教室';

-- ------------------------------------------------------------
-- 6. 时间段：星期 1—7；结束时间必须晚于开始时间
-- ------------------------------------------------------------
CREATE TABLE timeslot (
  slot_id     INT       NOT NULL AUTO_INCREMENT COMMENT '时间段编号',
  day_of_week TINYINT   NOT NULL                COMMENT '星期几（1=周一 … 7=周日）',
  start_time  TIME      NOT NULL                COMMENT '开始时间',
  end_time    TIME      NOT NULL                COMMENT '结束时间',
  PRIMARY KEY (slot_id),
  CONSTRAINT chk_timeslot_day CHECK (day_of_week BETWEEN 1 AND 7),
  CONSTRAINT chk_timeslot_time CHECK (end_time > start_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='时间段';

-- ------------------------------------------------------------
-- 7. 排课：课程 × 教室 × 时间段 的三元联系
--    teacher_id 为冗余列（取课程主讲教师），目的：
--      用三条 UNIQUE 约束在数据库层同时防住三类冲突：
--      (room_id, slot_id)    同一教室同一时间段只能排一门课
--      (course_id, slot_id)  同一课程同一时间段只能排一个班次
--      (teacher_id, slot_id) 同一教师同一时间段只能教一门课
--    冗余教师与课程主讲教师的一致性由 05-triggers.sql 的触发器兜底。
-- ------------------------------------------------------------
CREATE TABLE schedule (
  schedule_id INT NOT NULL AUTO_INCREMENT COMMENT '排课编号',
  course_id   INT NOT NULL                COMMENT '课程',
  room_id     INT NOT NULL                COMMENT '教室',
  slot_id     INT NOT NULL                COMMENT '时间段',
  teacher_id  INT NOT NULL                COMMENT '授课教师（冗余，默认=课程主讲教师，用于教师冲突唯一约束）',
  PRIMARY KEY (schedule_id),
  UNIQUE KEY uk_schedule_room_slot (room_id, slot_id),
  UNIQUE KEY uk_schedule_course_slot (course_id, slot_id),
  UNIQUE KEY uk_schedule_teacher_slot (teacher_id, slot_id),
  KEY idx_schedule_course (course_id),
  KEY idx_schedule_slot (slot_id),
  KEY idx_schedule_teacher (teacher_id),
  CONSTRAINT fk_schedule_course FOREIGN KEY (course_id) REFERENCES course (course_id),
  CONSTRAINT fk_schedule_room FOREIGN KEY (room_id) REFERENCES classroom (room_id),
  CONSTRAINT fk_schedule_slot FOREIGN KEY (slot_id) REFERENCES timeslot (slot_id),
  CONSTRAINT fk_schedule_teacher FOREIGN KEY (teacher_id) REFERENCES teacher (teacher_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='排课（课程安排）';

-- ------------------------------------------------------------
-- 8. 选课记录：学生 ↔ 课程 M:N 带属性（选课时间、状态、成绩）
--    * 代理主键 enroll_id + UNIQUE(student_id, course_id)：
--      同一学生对同一课程最多一条记录，从约束层守住"不重复选"红线。
--    * 退课不删行，只把 status 改为 dropped；重新选课时把同一行
--      改回 enrolled 并刷新选课时间（不保留多行历史，见设计论证）。
--    * 成绩允许为空；录入时必须在 0—100。
-- ------------------------------------------------------------
CREATE TABLE enrollment (
  enroll_id   BIGINT       NOT NULL AUTO_INCREMENT COMMENT '选课记录编号（代理主键）',
  student_id  CHAR(10)     NOT NULL                COMMENT '学生',
  course_id   INT          NOT NULL                COMMENT '课程',
  enroll_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '选课时间',
  status      VARCHAR(10)  NOT NULL DEFAULT 'enrolled' COMMENT '状态：enrolled=已选，dropped=已退',
  score       DECIMAL(5,2) NULL                    COMMENT '成绩 0—100，未录入为 NULL',
  PRIMARY KEY (enroll_id),
  UNIQUE KEY uk_enrollment_student_course (student_id, course_id),
  KEY idx_enrollment_course_status (course_id, status),
  CONSTRAINT fk_enrollment_student FOREIGN KEY (student_id) REFERENCES student (student_id),
  CONSTRAINT fk_enrollment_course FOREIGN KEY (course_id) REFERENCES course (course_id),
  CONSTRAINT chk_enrollment_status CHECK (status IN ('enrolled', 'dropped')),
  CONSTRAINT chk_enrollment_score CHECK (score IS NULL OR (score >= 0 AND score <= 100))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='选课记录';

-- ------------------------------------------------------------
-- 9. 先修关系：课程自反 M:N；不能以自己为先修；同一对不得重复
-- ------------------------------------------------------------
CREATE TABLE prerequisite (
  course_id INT NOT NULL COMMENT '目标课程',
  prereq_id INT NOT NULL COMMENT '必须先修完的课程',
  PRIMARY KEY (course_id, prereq_id),
  KEY idx_prereq_prereq (prereq_id),
  CONSTRAINT fk_prereq_course FOREIGN KEY (course_id) REFERENCES course (course_id),
  CONSTRAINT fk_prereq_prereq FOREIGN KEY (prereq_id) REFERENCES course (course_id),
  CONSTRAINT chk_prereq_not_self CHECK (course_id <> prereq_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='先修关系';

-- ------------------------------------------------------------
-- 10. 候补队列：同一学生对同一课程最多候补一次
--     priority 数值越小优先级越高，默认 1；递补排序：
--     priority ASC, join_time ASC, wait_id ASC（先来先得、不允许插队）
-- ------------------------------------------------------------
CREATE TABLE waitlist (
  wait_id    BIGINT   NOT NULL AUTO_INCREMENT COMMENT '候补编号',
  student_id CHAR(10) NOT NULL                COMMENT '学生',
  course_id  INT      NOT NULL                COMMENT '课程',
  join_time  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '加入候补时间',
  priority   INT      NOT NULL DEFAULT 1      COMMENT '优先级（数字越小越优先，默认 1）',
  PRIMARY KEY (wait_id),
  UNIQUE KEY uk_waitlist_student_course (student_id, course_id),
  KEY idx_waitlist_queue (course_id, priority, join_time, wait_id),
  CONSTRAINT fk_waitlist_student FOREIGN KEY (student_id) REFERENCES student (student_id),
  CONSTRAINT fk_waitlist_course FOREIGN KEY (course_id) REFERENCES course (course_id),
  CONSTRAINT chk_waitlist_priority CHECK (priority >= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='候补队列';

-- ------------------------------------------------------------
-- 11. 课程统计（反规范化计数表，与 course 一对一）
--     enrolled_count = 选课明细中 status='enrolled' 的行数
--     waitlist_count = 候补明细行数
--     计数与明细必须在选课/退课/候补的同一事务内保持一致；
--     对账 SQL 与修复方法见 docs/04-索引设计说明.md 与实验日志。
-- ------------------------------------------------------------
CREATE TABLE course_stats (
  course_id      INT NOT NULL COMMENT '课程（一对一）',
  enrolled_count INT NOT NULL DEFAULT 0 COMMENT '已选人数（状态为 enrolled 的记录数）',
  waitlist_count INT NOT NULL DEFAULT 0 COMMENT '候补人数（候补队列行数）',
  PRIMARY KEY (course_id),
  CONSTRAINT fk_stats_course FOREIGN KEY (course_id) REFERENCES course (course_id),
  CONSTRAINT chk_stats_enrolled CHECK (enrolled_count >= 0),
  CONSTRAINT chk_stats_waitlist CHECK (waitlist_count >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='课程统计（冗余计数表）';


-- ============================================================
-- 应用支撑表：登录账号与角色（不属于 11 张业务表）
-- 口令以 SHA-256 十六进制保存，Java 端同样计算后比对
-- ============================================================
DROP TABLE IF EXISTS app_user;
DROP TABLE IF EXISTS schedule_request;
DROP TABLE IF EXISTS enroll_window;
CREATE TABLE app_user (
  user_id         INT          NOT NULL AUTO_INCREMENT COMMENT '账号编号',
  username        VARCHAR(30)  NOT NULL                COMMENT '登录名',
  password_sha256 CHAR(64)     NOT NULL                COMMENT '口令 SHA-256 十六进制',
  role            VARCHAR(10)  NOT NULL                COMMENT '角色：ADMIN/TEACHER/STUDENT',
  ref_id          VARCHAR(10)  NULL                    COMMENT '关联编号：学生学号或教师编号',
  display_name    VARCHAR(50)  NOT NULL                COMMENT '显示姓名',
  PRIMARY KEY (user_id),
  UNIQUE KEY uk_app_user_username (username),
  CONSTRAINT chk_app_user_role CHECK (role IN ('ADMIN', 'TEACHER', 'STUDENT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='应用账号（登录与角色）';

-- ============================================================
-- 应用支撑表：排课申请单（教师申请 → 管理员审批 → 生成正式排课）
-- 不属于 11 张业务表；审批通过后写入 schedule，冲突仍由 schedule
-- 的三条唯一约束兜底。
-- ============================================================
CREATE TABLE schedule_request (
  req_id      INT          NOT NULL AUTO_INCREMENT COMMENT '申请编号',
  course_id   INT          NOT NULL                COMMENT '申请排课的课程',
  teacher_id  INT          NOT NULL                COMMENT '申请教师（= 课程主讲教师）',
  room_id     INT          NOT NULL                COMMENT '期望教室',
  slot_id     INT          NOT NULL                COMMENT '期望时间段',
  reason      VARCHAR(200) NULL                    COMMENT '申请说明',
  status      VARCHAR(10)  NOT NULL DEFAULT 'pending' COMMENT 'pending=待审批 approved=已通过 rejected=已驳回',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '申请时间',
  reviewed_by VARCHAR(30)  NULL                    COMMENT '审批人账号',
  review_note VARCHAR(200) NULL                    COMMENT '审批意见',
  reviewed_at DATETIME     NULL                    COMMENT '审批时间',
  PRIMARY KEY (req_id),
  KEY idx_req_status (status),
  KEY idx_req_teacher (teacher_id, status),
  CONSTRAINT fk_req_course  FOREIGN KEY (course_id)  REFERENCES course (course_id),
  CONSTRAINT fk_req_teacher FOREIGN KEY (teacher_id) REFERENCES teacher (teacher_id),
  CONSTRAINT fk_req_room    FOREIGN KEY (room_id)    REFERENCES classroom (room_id),
  CONSTRAINT fk_req_slot    FOREIGN KEY (slot_id)    REFERENCES timeslot (slot_id),
  CONSTRAINT chk_req_status CHECK (status IN ('pending', 'approved', 'rejected'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='排课申请单';

-- ============================================================
-- 应用支撑表：选课开放时间（管理员按学期发布，选修课只能在开放时段内抢）
-- 每个学期一条，重复发布覆盖更新；必修课不设名额竞争，不受该时间限制。
-- ============================================================
CREATE TABLE enroll_window (
  window_id  INT          NOT NULL AUTO_INCREMENT COMMENT '窗口编号',
  term       VARCHAR(20)  NOT NULL                COMMENT '学期，如 2026-2027-1',
  start_time DATETIME     NOT NULL                COMMENT '选课开始时间',
  end_time   DATETIME     NOT NULL                COMMENT '选课结束时间',
  is_open    TINYINT(1)   NOT NULL DEFAULT 1      COMMENT '是否发布开放：1=开放 0=关闭',
  note       VARCHAR(200) NULL                    COMMENT '说明（管理员填写）',
  updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '发布时间',
  PRIMARY KEY (window_id),
  UNIQUE KEY uk_enroll_window_term (term),
  CONSTRAINT chk_enroll_window_time CHECK (end_time > start_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='选课开放时间（按学期）';

INSERT INTO app_user (username, password_sha256, role, ref_id, display_name) VALUES
  ('admin',   '240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9',   'ADMIN',   NULL,       '系统管理员'),
  ('teacher1','8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', 'TEACHER', '1',        '张伟'),
  ('student1','8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', 'STUDENT', '2025000001', '学生0001'),
  ('student4','8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', 'STUDENT', '2025000004', '学生0004');

-- ============================================================
-- 触发器：新增课程自动建统计行；删除课程时清理统计行
-- （保证 course_stats 与 course 一对一，Java 新增课程无需手动插统计表）
-- ============================================================
DROP TRIGGER IF EXISTS trg_course_after_insert;
DROP TRIGGER IF EXISTS trg_course_before_delete;
DELIMITER //
CREATE TRIGGER trg_course_after_insert AFTER INSERT ON course
FOR EACH ROW
BEGIN
  INSERT IGNORE INTO course_stats (course_id, enrolled_count, waitlist_count)
  VALUES (NEW.course_id, 0, 0);
END//
-- 必须先删子表 course_stats 再删 course：外键检查发生在 AFTER DELETE 之前，
-- 因此这里用 BEFORE DELETE 触发器清理统计行
CREATE TRIGGER trg_course_before_delete BEFORE DELETE ON course
FOR EACH ROW
BEGIN
  DELETE FROM course_stats WHERE course_id = OLD.course_id;
END//
DELIMITER ;

-- ============================================================
-- 轻量演示数据（固定内容，不含随机数）
-- ============================================================
SET FOREIGN_KEY_CHECKS = 0;
TRUNCATE TABLE schedule_request;
TRUNCATE TABLE enroll_window;
TRUNCATE TABLE waitlist; TRUNCATE TABLE prerequisite; TRUNCATE TABLE enrollment;
TRUNCATE TABLE schedule; TRUNCATE TABLE course_stats; TRUNCATE TABLE course;
TRUNCATE TABLE timeslot; TRUNCATE TABLE classroom; TRUNCATE TABLE teacher;
TRUNCATE TABLE student; TRUNCATE TABLE dept;
SET FOREIGN_KEY_CHECKS = 1;

INSERT INTO dept (dept_id, name) VALUES
  (1, '计算机学院'), (2, '数学学院'), (3, '外国语学院');

INSERT INTO teacher (teacher_id, name, dept_id, title) VALUES
  (1, '张伟', 1, '教授'),
  (2, '李娜', 1, '副教授'),
  (3, '王强', 2, '讲师'),
  (4, '赵敏', 3, '副教授'),
  (5, '刘洋', 1, '助教');

INSERT INTO student (student_id, name, dept_id, grade) VALUES
  ('2025000001', '陈一', 1, 2025),
  ('2025000002', '林二', 1, 2025),
  ('2025000003', '周三', 1, 2025),
  ('2025000004', '吴四', 1, 2025),
  ('2025000005', '郑五', 1, 2025),
  ('2025000006', '王六', 1, 2025),
  ('2025000007', '冯七', 1, 2025),
  ('2025000008', '陈八', 2, 2025),
  ('2025000009', '褚九', 2, 2025),
  ('2025000010', '卫十', 2, 2025),
  ('2025000011', '蒋十一', 3, 2025),
  ('2025000012', '沈十二', 3, 2025);

-- 课程类型：选修课容量特意设小（1 号容量 3、6 号容量 2）用于演示抢课/满员/候补；
-- 必修课无需抢课：不检查容量、不受选课开放时间限制，可直接选或“确认必修课”批量选上。
INSERT INTO course (course_id, name, credits, capacity, teacher_id, dept_id, course_type, term) VALUES
  (1, '数据库原理',   3.0, 3,  1, 1, 'ELECTIVE', '2026-2027-1'),
  (2, '数据结构',     4.0, 40, 2, 1, 'REQUIRED', '2026-2027-1'),
  (3, '操作系统',     3.5, 40, 5, 1, 'REQUIRED', '2026-2027-1'),
  (4, '高等数学',     4.0, 60, 3, 2, 'ELECTIVE', '2026-2027-1'),
  (5, '大学英语',     2.0, 30, 4, 3, 'REQUIRED', '2026-2027-1'),
  (6, '计算机网络',   3.0, 2,  2, 1, 'ELECTIVE', '2026-2027-1'),
  (7, '软件工程',     2.5, 30, 1, 1, 'REQUIRED', '2026-2027-1'),
  (8, '人工智能导论', 2.0, 30, 2, 1, 'ELECTIVE', '2026-2027-1');

INSERT INTO classroom (room_id, building, capacity) VALUES
  (1, '教一-101', 60), (2, '教一-102', 60), (3, '教二-201', 40), (4, '教三-301', 30);

INSERT INTO timeslot (slot_id, day_of_week, start_time, end_time) VALUES
  (1, 1, '08:00:00', '09:40:00'),
  (2, 1, '10:00:00', '11:40:00'),
  (3, 2, '08:00:00', '09:40:00'),
  (4, 3, '14:00:00', '15:40:00'),
  (5, 4, '08:00:00', '09:40:00'),
  (6, 5, '10:00:00', '11:40:00');

-- 排课：1 号与 2 号同在时间段 1（周一 08:00-09:40，不同教师、不同教室）：
--   * 排课层面合法：两门不同课程面向不同学生，可同时在不同教室开课；
--     数据库只约束同一教室 / 同一教师 / 同一课程不能在同一时段冲突。
--   * 选课层面：同一学生不得同时选同一时段的两门课，由 sp_enroll 的
--     “时间冲突”校验拦截（student1 已选课程 1，再选课程 2 会被拒绝）。
INSERT INTO schedule (schedule_id, course_id, room_id, slot_id, teacher_id) VALUES
  (1, 1, 1, 1, 1),
  (2, 2, 2, 1, 2),
  (3, 3, 1, 2, 5),
  (4, 4, 2, 2, 3),
  (5, 5, 3, 3, 4),
  (6, 6, 4, 3, 2),
  (7, 7, 1, 4, 1),
  (8, 8, 2, 4, 2);

-- 先修关系：人工智能导论(8，选修) 需要 数据结构(2，必修)；必修课之间不设先修，便于“确认必修课”一次选上
INSERT INTO prerequisite (course_id, prereq_id) VALUES (8, 2);

-- 选课记录（含已录入成绩，用于成绩单/GPA 演示）
INSERT INTO enrollment (student_id, course_id, enroll_time, status, score) VALUES
  ('2025000001', 1, '2026-09-01 09:00:00', 'enrolled', 92.00),
  ('2025000002', 1, '2026-09-01 09:05:00', 'enrolled', 75.00),
  ('2025000003', 1, '2026-09-01 09:10:00', 'enrolled', NULL),
  -- 课程 2 由 2025000011 选：2025000001 已选同时间段的课程 1，
  -- 演示数据直接 INSERT，必须保证没有学生同时选冲突的两门课
  ('2025000011', 2, '2026-09-01 09:01:00', 'enrolled', NULL),
  ('2025000005', 2, '2026-09-01 09:06:00', 'enrolled', 85.00),
  ('2025000006', 2, '2026-09-01 09:11:00', 'enrolled', 78.00),
  ('2025000007', 2, '2026-09-01 09:16:00', 'enrolled', 66.00),
  ('2025000001', 3, '2026-09-01 09:02:00', 'enrolled', 85.00),
  ('2025000002', 3, '2026-09-01 09:07:00', 'enrolled', 78.00),
  ('2025000003', 4, '2026-09-01 09:12:00', 'enrolled', 90.00),
  ('2025000008', 4, '2026-09-01 09:17:00', 'enrolled', 72.00),
  ('2025000002', 5, '2026-09-01 09:08:00', 'enrolled', 90.00),
  ('2025000009', 5, '2026-09-01 09:18:00', 'enrolled', 88.00),
  ('2025000006', 6, '2026-09-01 09:13:00', 'enrolled', 81.00),
  ('2025000007', 6, '2026-09-01 09:19:00', 'enrolled', 95.00),
  ('2025000001', 7, '2026-09-01 09:03:00', 'enrolled', NULL),
  ('2025000002', 7, '2026-09-01 09:09:00', 'enrolled', NULL),
  ('2025000005', 8, '2026-09-01 09:14:00', 'enrolled', NULL);

-- 候补队列：课程 1（已满）有 0004、0005；课程 6（已满）有 0008
INSERT INTO waitlist (student_id, course_id, join_time, priority) VALUES
  ('2025000004', 1, '2026-09-02 08:00:00', 1),
  ('2025000005', 1, '2026-09-02 08:05:00', 1),
  ('2025000008', 6, '2026-09-02 08:10:00', 1);

-- 排课申请演示数据：张伟申请给数据库原理加一个周四班次（时段 5 空闲，待管理员审批）
INSERT INTO schedule_request (course_id, teacher_id, room_id, slot_id, reason, status, created_at) VALUES
  (1, 1, 1, 5, '申请新增周四班次，方便重修学生选课', 'pending', '2026-09-03 10:00:00');

-- 选课开放时间演示数据：2026-2027-1 学期当前处于开放中（2026-09-01 ~ 2027-01-31），
-- 选修课可在此时段内抢课；管理员可在“选课与候补 → 选课时间发布”里修改或关闭。
INSERT INTO enroll_window (term, start_time, end_time, is_open, note) VALUES
  ('2026-2027-1', '2026-09-01 00:00:00', '2027-01-31 23:59:59', 1, '2026-2027 学年第一学期选课（演示：当前开放中）');

-- 统计计数由明细一次性汇总（运行期由存储过程在同一事务内维护）
UPDATE course_stats cs
SET cs.enrolled_count = (SELECT COUNT(*) FROM enrollment e WHERE e.course_id = cs.course_id AND e.status = 'enrolled'),
    cs.waitlist_count = (SELECT COUNT(*) FROM waitlist w WHERE w.course_id = cs.course_id);

-- 演示数据自检
SELECT 'demo_data' AS item, (SELECT COUNT(*) FROM enrollment WHERE status='enrolled') AS enrolled,
       (SELECT COUNT(*) FROM waitlist) AS waitlisted,
       (SELECT COUNT(*) FROM course_stats cs WHERE cs.enrolled_count <> (SELECT COUNT(*) FROM enrollment e WHERE e.course_id=cs.course_id AND e.status='enrolled') OR cs.waitlist_count <> (SELECT COUNT(*) FROM waitlist w WHERE w.course_id=cs.course_id)) AS mismatch_rows;

-- ============================================================
-- 选课与排课系统  04-procedures.sql
-- 对外接口：sp_enroll / sp_drop / sp_waitlist / v_hot_courses
-- 依据：选课与排课业务规则约定
--
-- 约定：
--   * 每个过程用显式事务 START TRANSACTION ... COMMIT，任一校验
--     失败即 SIGNAL SQLSTATE '45000'，EXIT HANDLER 回滚后 RESIGNAL。
--   * 失败关键词严格保留：课程不存在 / 课程已满 / 已选过 /
--     时间冲突 / 先修课未通过 / 没有可退。
--   * 容量扣减使用"条件更新"（WHERE enrolled_count < capacity），
--     在 InnoDB 行锁下串行化同一课程的名额竞争，防止超选。
--   * course_stats 冗余计数与选课/退课/候补明细在同一事务内维护。
-- ============================================================
USE course_selection_dev;
SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS sp_enroll;
DROP PROCEDURE IF EXISTS sp_drop;
DROP PROCEDURE IF EXISTS sp_waitlist;

DELIMITER //

-- ------------------------------------------------------------
-- sp_enroll(p_student, p_course)
-- 五项校验顺序：课程存在 → 名额未满 → 未重复选 → 无时间冲突 → 先修通过
-- ------------------------------------------------------------
CREATE PROCEDURE sp_enroll(IN p_student CHAR(10), IN p_course INT)
proc: BEGIN
  DECLARE v_student          CHAR(10)     DEFAULT NULL;
  DECLARE v_capacity         INT          DEFAULT NULL;
  DECLARE v_course_type      VARCHAR(10)  DEFAULT 'ELECTIVE';
  DECLARE v_term             VARCHAR(20)  DEFAULT NULL;
  DECLARE v_window_cnt       INT          DEFAULT 0;
  DECLARE v_enrolled         INT          DEFAULT NULL;
  DECLARE v_enroll_id        BIGINT       DEFAULT NULL;
  DECLARE v_enroll_status    VARCHAR(10)  DEFAULT NULL;
  DECLARE v_conflict_cnt     INT          DEFAULT 0;
  DECLARE v_missing_prereq   INT          DEFAULT 0;
  DECLARE v_wait_id          BIGINT       DEFAULT NULL;
  DECLARE v_found            TINYINT      DEFAULT 1;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;
  DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_found = 0;

  START TRANSACTION;

  -- 0) 学生必须存在；锁住该学生行，串行化同一学生的并发操作
  SET v_found = 1;
  SELECT student_id INTO v_student
  FROM student WHERE student_id = p_student
  FOR UPDATE;
  IF v_found = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '学生不存在';
  END IF;

  -- 1) 课程必须存在，同时取出容量、类型（必修/选修）、开课学期
  SET v_found = 1;
  SELECT capacity, course_type, term INTO v_capacity, v_course_type, v_term
  FROM course WHERE course_id = p_course;
  IF v_found = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '课程不存在';
  END IF;

  -- 兼容直接 INSERT 课程但尚未建统计行的情况
  INSERT IGNORE INTO course_stats (course_id, enrolled_count, waitlist_count)
  VALUES (p_course, 0, 0);

  -- 1.5) 只有选修课需要“抢”：必须处于管理员发布的选课开放时间内；
  --      必修课不设名额竞争，也不受选课时间窗口限制。
  IF v_course_type = 'ELECTIVE' THEN
    SELECT COUNT(*) INTO v_window_cnt
    FROM enroll_window
    WHERE term = v_term AND is_open = 1
      AND NOW() BETWEEN start_time AND end_time;
    IF v_window_cnt = 0 THEN
      SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = '不在选课开放时间内（选修课需在管理员发布的选课时间内选课）';
    END IF;

    -- 2) 选修课容量校验（快照读，真正的并发兜底在下面条件更新）
    SELECT enrolled_count INTO v_enrolled
    FROM course_stats WHERE course_id = p_course;
    IF v_enrolled >= v_capacity THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '课程已满';
    END IF;
  END IF;

  -- 3) 已选过校验（已退记录允许重新选课，后面改回 enrolled）
  SET v_enroll_id = NULL;
  SET v_enroll_status = NULL;
  SET v_found = 1;
  SELECT enroll_id, status INTO v_enroll_id, v_enroll_status
  FROM enrollment
  WHERE student_id = p_student AND course_id = p_course
  FOR UPDATE;
  IF v_found = 1 AND v_enroll_status = 'enrolled' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '已选过该课程';
  END IF;

  -- 4) 时间冲突：目标课程任一班次与该生已选课程班次共享 slot_id 即冲突
  SET v_conflict_cnt = 0;
  SELECT COUNT(*) INTO v_conflict_cnt
  FROM schedule s_new
  JOIN schedule s_old ON s_old.slot_id = s_new.slot_id
  JOIN enrollment e   ON e.course_id = s_old.course_id
                     AND e.student_id = p_student
                     AND e.status = 'enrolled'
  WHERE s_new.course_id = p_course;
  IF v_conflict_cnt > 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '时间冲突：与已选课程上课时间重叠';
  END IF;

  -- 5) 先修课：每门先修课都必须已选且成绩 >= 60；没有成绩或未选均算未通过
  SET v_missing_prereq = 0;
  SELECT COUNT(*) INTO v_missing_prereq
  FROM prerequisite p
  WHERE p.course_id = p_course
    AND NOT EXISTS (
      SELECT 1 FROM enrollment e
      WHERE e.student_id = p_student
        AND e.course_id = p.prereq_id
        AND e.status = 'enrolled'
        AND e.score IS NOT NULL
        AND e.score >= 60
    );
  IF v_missing_prereq > 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '先修课未通过';
  END IF;

  -- 若该生原本在本课候补队列里，直接选课后应移出队列，避免重复占位
  SET v_wait_id = NULL;
  SET v_found = 1;
  SELECT wait_id INTO v_wait_id
  FROM waitlist
  WHERE student_id = p_student AND course_id = p_course
  FOR UPDATE;
  IF v_found = 1 THEN
    DELETE FROM waitlist WHERE wait_id = v_wait_id;
    UPDATE course_stats
    SET waitlist_count = GREATEST(waitlist_count - 1, 0)
    WHERE course_id = p_course;
  END IF;

  -- 6) 占名额：选修课用条件更新（只有 enrolled_count < capacity 才能 +1，防超选关键）；
  --    必修课不设容量竞争，直接 +1
  IF v_course_type = 'ELECTIVE' THEN
    UPDATE course_stats cs
    JOIN course c ON c.course_id = cs.course_id
    SET cs.enrolled_count = cs.enrolled_count + 1
    WHERE cs.course_id = p_course
      AND cs.enrolled_count < c.capacity;
    IF ROW_COUNT() = 0 THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '课程已满';
    END IF;
  ELSE
    UPDATE course_stats
    SET enrolled_count = enrolled_count + 1
    WHERE course_id = p_course;
  END IF;

  -- 7) 写选课明细：无记录则插入；曾退课则复用原行改回 enrolled
  IF v_enroll_id IS NOT NULL THEN
    UPDATE enrollment
    SET status = 'enrolled', score = NULL, enroll_time = NOW()
    WHERE enroll_id = v_enroll_id;
  ELSE
    INSERT INTO enrollment (student_id, course_id, enroll_time, status, score)
    VALUES (p_student, p_course, NOW(), 'enrolled', NULL);
  END IF;

  COMMIT;
END//

-- ------------------------------------------------------------
-- sp_drop(p_student, p_course)
-- 退课 + 同事务按 priority/join_time/wait_id 递补队首
-- ------------------------------------------------------------
CREATE PROCEDURE sp_drop(IN p_student CHAR(10), IN p_course INT)
proc: BEGIN
  DECLARE v_enroll_id        BIGINT       DEFAULT NULL;
  DECLARE v_wait_id          BIGINT       DEFAULT NULL;
  DECLARE v_next_student     CHAR(10)     DEFAULT NULL;
  DECLARE v_next_enroll_id   BIGINT       DEFAULT NULL;
  DECLARE v_found            TINYINT      DEFAULT 1;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;
  DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_found = 0;

  START TRANSACTION;

  -- 1) 必须有该生该课的"已选"记录可退
  SET v_found = 1;
  SELECT enroll_id INTO v_enroll_id
  FROM enrollment
  WHERE student_id = p_student AND course_id = p_course AND status = 'enrolled'
  FOR UPDATE;
  IF v_found = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '没有可退的选课记录';
  END IF;

  INSERT IGNORE INTO course_stats (course_id, enrolled_count, waitlist_count)
  VALUES (p_course, 0, 0);

  -- 2) 置为已退，已选人数减一
  UPDATE enrollment
  SET status = 'dropped', score = NULL
  WHERE enroll_id = v_enroll_id;

  UPDATE course_stats
  SET enrolled_count = GREATEST(enrolled_count - 1, 0)
  WHERE course_id = p_course;

  -- 3) 找候补队首（跳过已在读该课的学生），按优先级升序、加入时间升序、编号升序
  SET v_found = 1;
  SELECT w.wait_id, w.student_id INTO v_wait_id, v_next_student
  FROM waitlist w
  WHERE w.course_id = p_course
    AND NOT EXISTS (
      SELECT 1 FROM enrollment e
      WHERE e.student_id = w.student_id
        AND e.course_id = p_course
        AND e.status = 'enrolled'
    )
  ORDER BY w.priority ASC, w.join_time ASC, w.wait_id ASC
  LIMIT 1
  FOR UPDATE;

  -- 4) 有候补则同事务递补
  IF v_found = 1 THEN
    DELETE FROM waitlist WHERE wait_id = v_wait_id;
    UPDATE course_stats
    SET waitlist_count = GREATEST(waitlist_count - 1, 0)
    WHERE course_id = p_course;

    SET v_next_enroll_id = NULL;
    SET v_found = 1;
    SELECT enroll_id INTO v_next_enroll_id
    FROM enrollment
    WHERE student_id = v_next_student AND course_id = p_course
    FOR UPDATE;

    IF v_found = 1 THEN
      -- 曾经退过课，复用原行
      UPDATE enrollment
      SET status = 'enrolled', score = NULL, enroll_time = NOW()
      WHERE enroll_id = v_next_enroll_id;
    ELSE
      INSERT INTO enrollment (student_id, course_id, enroll_time, status, score)
      VALUES (v_next_student, p_course, NOW(), 'enrolled', NULL);
    END IF;

    -- 名额从退课者转给递补者，净变化为 0
    UPDATE course_stats
    SET enrolled_count = enrolled_count + 1
    WHERE course_id = p_course;
  END IF;

  COMMIT;
END//

-- ------------------------------------------------------------
-- sp_waitlist(p_student, p_course, p_priority)
-- 加入候补：已选过该课拒绝；同一学生对同一课程只能候补一次
-- ------------------------------------------------------------
CREATE PROCEDURE sp_waitlist(IN p_student CHAR(10), IN p_course INT, IN p_priority INT)
proc: BEGIN
  DECLARE v_student          CHAR(10)     DEFAULT NULL;
  DECLARE v_capacity         INT          DEFAULT NULL;
  DECLARE v_course_type      VARCHAR(10)  DEFAULT 'ELECTIVE';
  DECLARE v_term             VARCHAR(20)  DEFAULT NULL;
  DECLARE v_window_cnt       INT          DEFAULT 0;
  DECLARE v_enroll_status    VARCHAR(10)  DEFAULT NULL;
  DECLARE v_wait_id          BIGINT       DEFAULT NULL;
  DECLARE v_priority         INT          DEFAULT 1;
  DECLARE v_found            TINYINT      DEFAULT 1;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;
  DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_found = 0;

  -- 优先级为空按默认 1；小于 1 拒绝
  IF p_priority IS NULL THEN
    SET v_priority = 1;
  ELSE
    SET v_priority = p_priority;
  END IF;
  IF v_priority < 1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '优先级必须为大于等于 1 的整数';
  END IF;

  START TRANSACTION;

  SET v_found = 1;
  SELECT student_id INTO v_student
  FROM student WHERE student_id = p_student
  FOR UPDATE;
  IF v_found = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '学生不存在';
  END IF;

  SET v_found = 1;
  SELECT capacity, course_type, term INTO v_capacity, v_course_type, v_term
  FROM course WHERE course_id = p_course;
  IF v_found = 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '课程不存在';
  END IF;

  -- 必修课无需抢课，不需要候补（直接选课即可）
  IF v_course_type = 'REQUIRED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '必修课无需候补，可直接选课';
  END IF;

  -- 选修课候补同样必须在选课开放时间内
  SELECT COUNT(*) INTO v_window_cnt
  FROM enroll_window
  WHERE term = v_term AND is_open = 1
    AND NOW() BETWEEN start_time AND end_time;
  IF v_window_cnt = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = '不在选课开放时间内（选修课需在管理员发布的选课时间内选课）';
  END IF;

  INSERT IGNORE INTO course_stats (course_id, enrolled_count, waitlist_count)
  VALUES (p_course, 0, 0);

  -- 已选过该课的学生不能进候补（关键词：已选过）
  SET v_found = 1;
  SELECT status INTO v_enroll_status
  FROM enrollment
  WHERE student_id = p_student AND course_id = p_course
  FOR UPDATE;
  IF v_found = 1 AND v_enroll_status = 'enrolled' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '已选过该课程，不能加入候补';
  END IF;

  -- 同一学生对同一课程只能候补一次
  SET v_found = 1;
  SELECT wait_id INTO v_wait_id
  FROM waitlist
  WHERE student_id = p_student AND course_id = p_course
  FOR UPDATE;
  IF v_found = 1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '已在候补队列中';
  END IF;

  INSERT INTO waitlist (student_id, course_id, join_time, priority)
  VALUES (p_student, p_course, NOW(), v_priority);

  UPDATE course_stats
  SET waitlist_count = waitlist_count + 1
  WHERE course_id = p_course;

  COMMIT;
END//

DELIMITER ;

-- ------------------------------------------------------------
-- 视图 v_hot_courses：热门课程实时排名
-- 必备列：course_id / course_name / enrolled_count / hot_rank
-- hot_rank 用窗口函数 RANK() 按已选人数降序；额外附候补/容量列便于展示
-- ------------------------------------------------------------
CREATE OR REPLACE VIEW v_hot_courses AS
SELECT
  c.course_id,
  c.name            AS course_name,
  cs.enrolled_count AS enrolled_count,
  cs.waitlist_count AS waitlist_count,
  c.capacity        AS capacity,
  RANK() OVER (ORDER BY cs.enrolled_count DESC) AS hot_rank
FROM course c
JOIN course_stats cs ON cs.course_id = c.course_id;

-- 接口创建结果自检
SELECT ROUTINE_NAME AS procedure_name
FROM information_schema.ROUTINES
WHERE ROUTINE_SCHEMA = 'course_selection_dev' AND ROUTINE_TYPE = 'PROCEDURE'
ORDER BY ROUTINE_NAME;

-- ============================================================
-- 应用视图（Java 界面直接查询，不在 Java 里拼复杂 SQL）
-- ============================================================

-- 排课明细：排课 + 课程 + 教师 + 教室 + 时间段
CREATE OR REPLACE VIEW v_schedule_detail AS
SELECT s.schedule_id, s.course_id, c.name AS course_name,
       s.teacher_id, t.name AS teacher_name,
       s.room_id, r.building, s.slot_id,
       ts.day_of_week, ts.start_time, ts.end_time
FROM schedule s
JOIN course c    ON c.course_id = s.course_id
JOIN teacher t   ON t.teacher_id = s.teacher_id
JOIN classroom r ON r.room_id = s.room_id
JOIN timeslot ts ON ts.slot_id = s.slot_id;

-- 学生课表：只含 status='enrolled' 的选课，按星期与开始时间排序
CREATE OR REPLACE VIEW v_student_timetable AS
SELECT e.student_id, ts.day_of_week, ts.start_time, ts.end_time,
       c.course_id, c.name AS course_name, t.name AS teacher_name,
       r.building, r.room_id, ts.slot_id, c.course_type
FROM enrollment e
JOIN schedule s  ON s.course_id = e.course_id
JOIN timeslot ts ON ts.slot_id = s.slot_id
JOIN course c    ON c.course_id = e.course_id
JOIN teacher t   ON t.teacher_id = s.teacher_id
JOIN classroom r ON r.room_id = s.room_id
WHERE e.status = 'enrolled';

-- 成绩单：课程、学分、成绩、是否通过、绩点（4.0 制）
CREATE OR REPLACE VIEW v_transcript AS
SELECT e.student_id, c.course_id, c.name AS course_name, c.credits, e.score,
       CASE WHEN e.score IS NULL THEN NULL
            WHEN e.score >= 60 THEN '通过' ELSE '未通过' END AS pass_status,
       CASE WHEN e.score IS NULL THEN NULL
            WHEN e.score >= 90 THEN 4.0
            WHEN e.score >= 85 THEN 3.7
            WHEN e.score >= 82 THEN 3.3
            WHEN e.score >= 78 THEN 3.0
            WHEN e.score >= 75 THEN 2.7
            WHEN e.score >= 72 THEN 2.3
            WHEN e.score >= 68 THEN 2.0
            WHEN e.score >= 64 THEN 1.5
            WHEN e.score >= 60 THEN 1.0
            ELSE 0.0 END AS grade_point
FROM enrollment e
JOIN course c ON c.course_id = e.course_id
WHERE e.status = 'enrolled';

-- 课程总览：容量、已选、候补、余量、教师、开课院系、上课时间地点、先修课
CREATE OR REPLACE VIEW v_course_overview AS
SELECT c.course_id, c.name AS course_name, c.credits, c.capacity,
       cs.enrolled_count, cs.waitlist_count,
       (c.capacity - cs.enrolled_count) AS remaining,
       t.name AS teacher_name, d.name AS dept_name,
       (SELECT GROUP_CONCAT(CONCAT('周', ts.day_of_week, ' ',
                DATE_FORMAT(ts.start_time, '%H:%i'), '-', DATE_FORMAT(ts.end_time, '%H:%i'),
                ' ', r.building) ORDER BY ts.day_of_week, ts.start_time SEPARATOR '；')
          FROM schedule s
          JOIN timeslot ts ON ts.slot_id = s.slot_id
          JOIN classroom r ON r.room_id = s.room_id
         WHERE s.course_id = c.course_id) AS schedule_text,
       (SELECT GROUP_CONCAT(p.name ORDER BY p.course_id SEPARATOR '、')
          FROM prerequisite pr JOIN course p ON p.course_id = pr.prereq_id
         WHERE pr.course_id = c.course_id) AS prereq_text,
       c.course_type, c.term
FROM course c
JOIN course_stats cs ON cs.course_id = c.course_id
JOIN teacher t ON t.teacher_id = c.teacher_id
JOIN dept d ON d.dept_id = c.dept_id;


-- 学期上课任务：每个学生 × 每门课程（按学期）的应修/可选状态
-- REQUIRED=必修（培养计划内，无需抢课）；ELECTIVE=选修（需在选课开放时间内抢）
-- my_status：enrolled=已选 dropped=已退 none=未选；score 为已录入成绩
CREATE OR REPLACE VIEW v_semester_task AS
SELECT s.student_id, c.term, c.course_id, c.name AS course_name, c.course_type,
       c.credits, c.capacity, cs.enrolled_count,
       COALESCE(e.status, 'none') AS my_status, e.score
FROM student s
CROSS JOIN course c
JOIN course_stats cs ON cs.course_id = c.course_id
LEFT JOIN enrollment e ON e.student_id = s.student_id AND e.course_id = c.course_id;
