# 选课与排课管理系统（Java Swing + MySQL）

一个基于 Java Swing 与 MySQL 的 C/S 桌面选课与排课管理系统：三种角色（管理员 / 教师 / 学生）、七个功能模块，业务规则（选课校验、排课冲突、候补递补、容量控制、成绩范围）全部落在数据库层，Java 端只负责界面与调用。

## 技术栈

| 项 | 选型 |
|---|---|
| 语言 / JDK | Java 17 |
| 界面 | Java Swing（`JFrame` + 左侧模块导航 + `CardLayout` + `JTabbedPane` + `JTable` + `JDialog` 表单） |
| 数据库访问 | JDBC（`Connection` / `PreparedStatement` / `CallableStatement`），无 ORM、无 Spring |
| 数据库 | MySQL 8.0，演示库 `course_selection_dev`（轻量演示数据），可切换到 20 万行的大数据量库 |
| 构建 | Maven 3.9，`com.mysql:mysql-connector-j:8.0.33`，IDEA 可直接打开根目录 |
| 入口 | `com.course.selection.App`（图形界面）；`com.course.selection.tools.SmokeTest`（无界面自检） |

## 功能模块

| # | 模块 | 使用角色 | 主要功能 | 依赖的数据库对象 |
|---|---|---|---|---|
| 1 | 登录与角色 | 全部 | 账号密码登录（SHA-256 比对，库中不存明文）；按角色显示模块：管理员 6 个（全部）；教师 4 个（排课管理、排课申请、课表与成绩、统计报表）；学生 3 个（选课与候补、课表与成绩、统计报表） | `app_user` |
| 2 | 基础数据管理 | 管理员 | 院系、学生、教师、课程、教室、时间段的新增/修改/删除/搜索；约束报错中文提示；新增课程自动建统计行 | 6 张基础表 + 触发器 `trg_course_after_insert` / `trg_course_before_delete` |
| 3 | 排课管理 | 管理员（新增/调整/删除）/ 教师（只读本人排课） | 新增或调整排课时先做冲突预检（教室/教师/课程），冲突时列明原因并推荐 5 个可用「教室+时段」，选中即自动应用；「周课表总览」以矩阵展示“时间段 × 教室”，蓝色格=已占用、空白=空闲；删除排课前提示该课程已选人数；教师只列本人排课且不显示增删改按钮 | `schedule` 三条唯一约束 + `v_schedule_detail` |
| 3.5 | 排课申请 | 教师（提交/撤回申请）/ 管理员（审批） | 教师选本人课程+教室+时间段提交申请；冲突时系统列明冲突原因并推荐 5 个可用「教室+时段」，选中即自动提交（不用反复试错）；可撤回本人待审批申请；管理员审批前先做冲突预检，通过后同事务写入 `schedule`，驳回填写意见 | `schedule_request` 申请表 + `schedule` 三条唯一约束兜底 |
| 4 | 选课 / 退课 / 候补 | 学生 / 管理员代操作（教师不可见） | 课程分**必修/选修**：必修课无需抢课（不占容量、不受选课时间限制，可在“本学期上课任务”一键确认）；选修课容量有限，须在管理员发布的选课开放时间内抢，满员可候补；支持选课、退课、候补、按类型筛选；管理员可发布/修改选课时间（学期 + 起止时间 + 是否开放 + 说明）；“本学期上课任务”按学期列出必修/选修及已选/已退/未选、学分统计 | `sp_enroll` / `sp_drop` / `sp_waitlist` + `enroll_window` + `v_course_overview` + `v_semester_task` |
| 5 | 课表与成绩 | 学生 / 管理员 / 教师 | 学生：我的课表（**星期 × 时间段的方框网格**，蓝框=必修、橙框=选修）、成绩单与 GPA；管理员：上述代查 + 全部课程成绩录入；教师：我的授课课表（同样方框网格）+ 仅成绩录入，且课程下拉只含本人主讲课程 | `v_student_timetable`、`v_transcript`、`enrollment` |
| 6 | 统计报表 | 全部 | 热门课程 Top N（`RANK()`）、选课率分档、教师工作量、教室利用率 | `v_hot_courses` + 分组统计 SQL |

## 分层与业务规则

- **业务规则放在数据库层**：选课/退课/候补通过 JDBC 调用存储过程 `sp_enroll` / `sp_drop` / `sp_waitlist`，报错直接把数据库通过 `SIGNAL` 抛出的中文信息（如“课程已满”“时间冲突”“先修课未通过”“不在选课开放时间内”）弹给用户；Java 端不重复写判断。
- **查询复用视图**：`v_hot_courses`（热门课程）、`v_schedule_detail`（排课明细）、`v_student_timetable`（课表）、`v_transcript`（成绩单）、`v_course_overview`（课程总览）、`v_semester_task`（学期上课任务）。
- **约束兜底**：排课冲突由 `schedule` 的三条唯一约束拦截；成绩范围由 `chk_enrollment_score` 拦截；选课时间由 `chk_enroll_window_time` 拦截；外键/检查约束错误由 `DBUtil.friendlyMessage()` 按约束名翻译成中文。
- **防超选**：`sp_enroll` 用 `SELECT ... FOR UPDATE` 锁学生行 + `UPDATE course_stats ... WHERE enrolled_count < capacity` 条件更新，并发下也只有一个请求成功。
- **最小权限**：应用账号只需 `SELECT / INSERT / UPDATE / DELETE / EXECUTE`，不能修改表结构。

## 数据库设计

- 11 张业务表：`dept`、`student`、`teacher`、`course`、`classroom`、`timeslot`、`schedule`、`enrollment`、`prerequisite`、`waitlist`、`course_stats`，与配套的数据库工程保持同一套结构。
- 演示库额外有三张应用支撑表：`app_user`（登录账号与角色）、`schedule_request`（排课申请单）、`enroll_window`（按学期发布的选课开放时间）；`course` 表扩展了 `course_type`（必修/选修）与 `term`（开课学期）两列。
- 3 个存储过程、6 个视图、2 个触发器，建库脚本见 `sql/10-dev-database.sql`（可重复执行）。

## 快速开始

按下面 5 步即可从零跑起来。每一步的预期输出、报错排查和 10 分钟演示路线见 [`docs/QUICKSTART.md`](docs/QUICKSTART.md)。

### 1. 初始化演示库并创建应用账号

用 root 执行（可重复执行；重复执行会把演示数据还原到初始状态）：

```bash
mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 < sql/10-dev-database.sql
mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 < sql/12-create-app-user.sql
```

第一条成功时会输出 `demo_data` 自检行：`enrolled=18, waitlisted=3, mismatch_rows=0`；第二条静默成功即可。
Windows 也可直接运行 `scripts\init-db.cmd`，macOS/Linux 运行 `bash scripts/init-db.sh`（默认端口 3306，其他端口在后面加端口号，如 `scripts\init-db.cmd 3307`）。

> `java_app` 是本地演示账号，默认密码 `JavaApp@2026`，仅允许本机登录，权限只有增删改查和调用存储过程。

### 2. 复制本机连接配置

```bash
cp src/main/resources/db.local.properties.example src/main/resources/db.local.properties
```

默认配置已与上一步的账号、密码、端口对应；如果 MySQL 不在 3306 端口，改 `db.port` 即可（该文件不入 git）。

### 3. 构建

```bash
mvn -q -DskipTests package
```

构建后依赖驱动会复制到 `target/lib/`，命令行运行不再需要手找 jar 路径；离线环境可在 `mvn` 后加 `-o`。

### 4. 无界面自检（可选，先验证环境）

```bash
# Windows
java -cp "target/classes;target/lib/*" com.course.selection.tools.SmokeTest
# macOS / Linux 用冒号：java -cp "target/classes:target/lib/*" ...
```

成功时最后一行输出 `自检结果：通过 90 项，失败 0 项`。自检会改动数据，跑完重新执行第 1 步即可还原。

### 5. 启动图形界面

```bash
# Windows
java -cp "target/classes;target/lib/*" com.course.selection.App
```

macOS/Linux 把分号换成冒号；Windows 也可运行 `scripts\run.cmd`，或直接用 IDEA 打开根目录的 `pom.xml` 运行 `com.course.selection.App`。
登录账号见下方“演示账号”。

## 演示账号

| 账号 | 密码 | 角色 | 关联 |
|---|---|---|---|
| `admin` | `admin123` | 管理员 | — |
| `teacher1` | `123456` | 教师 | 教师编号 1（张伟） |
| `student1` | `123456` | 学生 | 学号 2025000001 |
| `student4` | `123456` | 学生 | 学号 2025000004（候补队列中） |

## 演示数据里的固定场景

- **课程类型**：必修 4 门（2 数据结构、3 操作系统、5 大学英语、7 软件工程）；选修 4 门（1 数据库原理、4 高等数学、6 计算机网络、8 人工智能导论）；均为 2026-2027-1 学期。
- **选课开放时间**：`enroll_window` 预置 2026-2027-1 学期开放中（2026-09-01 ~ 2027-01-31）；管理员可在“选课与候补 → 选课时间发布”修改或关闭。
- **课程 1 数据库原理**（选修）：容量 3，已选 3 人（满员）；候补 0004、0005；2025000003 已选但未录成绩。
- **课程 2 数据结构**（必修）：与课程 1 同在周一 08:00（时间冲突场景）；不设容量竞争。
- **课程 6 计算机网络**（选修）：容量 2，已选 0006、0007（满员）；候补 0008（退课递补场景）。
- **课程 8 人工智能导论**（选修）：先修课为课程 2（数据结构）；0004 未通过先修课（先修课未通过场景）。
- 学生 2025000001：已选课程 1（92 分）、3（85 分）、7（未录）→ 成绩单可算 GPA；不再选课程 2（与课程 1 同时间段，保证课表不冲突）。

## 目录结构

```text
java-selection-system/
├── pom.xml
├── README.md
├── docs/
│   ├── QUICKSTART.md                # 手把手运行指南（含每步预期输出、演示路线、常见问题）
│   └── 01-模块与界面设计.md
├── sql/
│   ├── 10-dev-database.sql          # 演示库：建库建表 + 演示数据 + 触发器 + 存储过程 + 视图
│   ├── 11-showcase.sql              # 数据库层展示脚本（表/约束/视图/存储过程/触发器/执行计划/对账）
│   └── 12-create-app-user.sql       # 本地演示账号 java_app（最小权限）
├── scripts/
│   ├── init-db.cmd / init-db.sh     # 一键初始化演示库 + 应用账号
│   ├── run.cmd / run.sh             # 一键构建并启动界面
│   └── smoke.cmd / smoke.sh         # 一键运行无界面自检
└── src/main/
    ├── java/com/course/selection/
    │   ├── App.java                 # 入口
    │   ├── config/AppConfig.java    # 读取 db.local.properties
    │   ├── db/DBUtil.java           # 连接 + 异常翻译（1062/3819/1451/1452/1644…）
    │   ├── db/Db.java               # query / update / call 三个 JDBC 工具方法
    │   ├── model/User.java          # 登录用户
    │   ├── service/AuthService.java # 登录（SHA-256 比对）
    │   ├── dao/                     # ScheduleDao / ScheduleRequestDao / EnrollDao / GradeDao / StatsDao
    │   ├── ui/                      # LoginFrame / MainFrame / CrudPanel / 各模块面板 /
    │   │                            # TimetableGrid（方框课表）/ EnrollWindowPanel / SemesterTaskPanel / UiTheme
    │   └── tools/SmokeTest.java     # 无界面自检（90 项）
    └── resources/
        ├── db.local.properties.example
        └── db.local.properties      # 本机配置（不提交）
```

## 配套文档

- `docs/QUICKSTART.md`：手把手运行指南（环境检查、逐步命令与成功标志、10 分钟演示路线、常见问题）
- `docs/01-模块与界面设计.md`：各模块界面、交互、对应 SQL 与演示脚本
