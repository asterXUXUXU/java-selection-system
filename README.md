# 选课与排课管理系统（Java Swing + MySQL）

> 题目：选课与排课系统（C/S 桌面窗口程序，MySQL 数据库，7 个功能模块）

## 技术栈

| 项 | 选型 |
|---|---|
| 语言 / JDK | Java 17 |
| 界面 | Java Swing（`JFrame` + 左侧模块按钮 + `CardLayout` + `JTabbedPane` + `JTable` + `JDialog` 表单） |
| 数据库访问 | JDBC（`Connection` / `PreparedStatement` / `CallableStatement`），无 ORM、无 Spring |
| 数据库 | MySQL 8.0.45，开发/演示库 `course_selection_dev`（轻量演示数据），联调时可切 `course_selection`（20 万行全量数据） |
| 构建 | Maven 3.9，`com.mysql:mysql-connector-j:8.0.33`，IDEA 直接打开根目录 |
| 运行入口 | `com.course.selection.App`（图形界面）；`com.course.selection.tools.SmokeTest`（无界面自检） |


- 两个项目共用**同一套 11 张表的结构**（来源：数据库仓库 `db-selection-system/sql/01-schema.sql`）。
- Java 不重复写选课规则：选课/退课/候补通过 JDBC 调用数据库存储过程 `sp_enroll` / `sp_drop` / `sp_waitlist`；报错直接把数据库通过 `SIGNAL` 抛出的中文信息（如“课程已满”“时间冲突”“先修课未通过”）弹给用户。
- 查询复用数据库视图：`v_hot_courses`（热门课程）、`v_schedule_detail`（排课明细）、`v_student_timetable`（课表）、`v_transcript`（成绩单）、`v_course_overview`（课程总览）。
- 排课冲突由 `schedule` 的三条唯一约束拦截；成绩范围由 `chk_enrollment_score` 拦截；外键/检查约束错误由 `DBUtil.friendlyMessage()` 按约束名翻译成中文。
- 演示库额外有两张**应用支撑表**：`app_user`（登录账号与角色，SHA-256 存口令）和 `schedule_request`（排课申请单：教师申请→管理员审批→生成排课），不属于 11 张业务表。
- 本地连接信息放 `src/main/resources/db.local.properties`（已在 `.gitignore` 中，不提交）；仓库只提交 `db.local.properties.example`。

## 七个功能模块

| # | 模块 | 使用角色 | 主要功能 | 依赖的数据库对象 |
|---|---|---|---|---|
| 1 | 登录与角色 | 全部 | 账号口令登录（SHA-256 比对）；按角色显示模块：管理员 6 个（全部）；教师 4 个（排课管理、排课申请、课表与成绩、统计报表）；学生 3 个（选课与候补、课表与成绩、统计报表） | `app_user` |
| 2 | 基础数据管理 | 管理员 | 院系、学生、教师、课程、教室、时间段的新增/修改/删除/搜索；约束报错中文提示；新增课程自动建统计行 | 6 张基础表 + 触发器 `trg_course_after_insert` / `trg_course_before_delete` |
| 3 | 排课管理 | 管理员（新增/调整/删除）/ 教师（只读本人排课） | 新增或调整排课时先做冲突预检（教室/教师/课程），冲突时列明原因并推荐 5 个可用「教室+时段」，选中即自动应用；「周课表总览」以矩阵展示“时间段 × 教室”，蓝色格=已占用、空白=空闲；删除排课前提示该课程已选人数；教师只列本人排课且不显示增删改按钮 | `schedule` 三条唯一约束 + `v_schedule_detail` |
| 3.5 | 排课申请 | 教师（提交/撤回申请）/ 管理员（审批） | 教师选本人课程+教室+时间段提交申请；冲突时系统列明冲突原因并推荐 5 个可用「教室+时段」，选中即自动提交（不用反复试错）；可撤回本人待审批申请；管理员审批前先做冲突预检，通过后同事务写入 `schedule`，驳回填写意见 | `schedule_request` 申请表 + `schedule` 三条唯一约束兜底 |
| 4 | 选课 / 退课 / 候补 | 学生 / 管理员代操作（教师不可见） | 浏览课程余量与先修课；选课、退课、加入候补；查看当前学号选课明细与全部候补队列 | `sp_enroll` / `sp_drop` / `sp_waitlist` + `v_course_overview` |
| 5 | 课表与成绩 | 学生 / 管理员 / 教师 | 学生：我的课表、成绩单与 GPA；管理员：上述代查 + 全部课程成绩录入；教师：仅成绩录入，且课程下拉只含本人主讲课程 | `v_student_timetable`、`v_transcript`、`enrollment` |
| 6 | 统计报表 | 全部 | 热门课程 Top N（`RANK()`）、选课率分档、教师工作量、教室利用率 | `v_hot_courses` + 分组统计 SQL |

## 快速开始

### 1. 初始化演示库（用 root 执行一次，可重复执行）

```bash
mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 < sql/10-dev-database.sql
```

脚本会创建 `course_selection_dev` 库、11 张业务表、`app_user`、触发器、演示数据、三个存储过程和五个视图，末尾打印 `demo_data` 自检行（`enrolled=18, waitlisted=3, mismatch_rows=0`）。

### 2. 创建 Java 应用账号（最小权限：只能增删改查 + 调用存储过程，不能改表结构）

```sql
CREATE USER IF NOT EXISTS 'java_app'@'127.0.0.1' IDENTIFIED BY '你的应用口令';
GRANT SELECT, INSERT, UPDATE, DELETE, EXECUTE ON course_selection_dev.* TO 'java_app'@'127.0.0.1';
```

### 3. 配置本机连接

```bash
cp src/main/resources/db.local.properties.example src/main/resources/db.local.properties
# 修改 db.port / db.password 为本机实际值（该文件不入 git）
```

### 4. 运行

- IDEA：直接运行 `com.course.selection.App`；
- 命令行：

```bash
mvn -o -q -DskipTests compile
java -cp "target/classes;<mysql-connector-j-8.0.33.jar 的路径>" com.course.selection.App
```


```bash
java -cp "target/classes;<mysql-connector-j-8.0.33.jar 的路径>" com.course.selection.tools.SmokeTest
```

会按七个模块依次验证登录、约束、排课三类冲突、排课调整（冲突预检/排除自身/可用时段推荐/周课表矩阵）、排课申请（冲突检测/推荐/撤回/审批/重复审批）、五类选课报错、退课递补、成绩 CHECK 与统计视图（共 74 项）。自检会改动数据，跑完重跑一次 `sql/10-dev-database.sql` 即可还原演示数据。

## 演示账号（`app_user`，口令以 SHA-256 存库）

| 账号 | 口令 | 角色 | 关联 |
|---|---|---|---|
| `admin` | `admin123` | 管理员 | — |
| `teacher1` | `123456` | 教师 | 教师编号 1（张伟） |
| `student1` | `123456` | 学生 | 学号 2025000001 |
| `student4` | `123456` | 学生 | 学号 2025000004（候补队列中） |

## 演示数据里的固定场景

- **课程 1 数据库原理**：容量 3，已选 3 人（满员）；候补 0004、0005；2025000003 已选但未录成绩（先修课未通过场景）。
- **课程 2 数据结构**：与课程 1 同在周一 08:00（时间冲突场景）。
- **课程 6 计算机网络**：容量 2，已选 0006、0007（满员）；候补 0008（退课递补场景）。
- **课程 7 软件工程**：先修课为课程 1；0004 未修课程 1（先修课未通过）。
- **课程 8 人工智能导论**：先修课为课程 2；0005 已通过先修课并已选。
- 学生 2025000001：已选课程 1（92 分）、3（85 分）、7（未录）→ 成绩单可算 GPA；不再选课程 2（与课程 1 同时间段，保证课表不冲突）。

## 目录结构

```text
java-selection-system/
├── pom.xml
├── README.md
├── docs/
│   └── 01-模块与界面设计.md
├── sql/
│   └── 10-dev-database.sql          # 轻量演示库：建库建表 + 账号 + 演示数据 + 触发器 + 存储过程 + 视图
└── src/main/
    ├── java/com/course/selection/
    │   ├── App.java                 # 入口
    │   ├── config/AppConfig.java    # 读取 db.local.properties
    │   ├── db/DBUtil.java           # 连接 + 异常翻译（1062/3819/1451/1452/1644…）
    │   ├── db/Db.java               # query / update / call 三个 JDBC 工具方法
    │   ├── model/User.java          # 登录用户
    │   ├── service/AuthService.java # 登录（SHA-256 比对）
    │   ├── dao/                     # ScheduleDao / ScheduleRequestDao / EnrollDao / GradeDao / StatsDao
    │   ├── ui/                      # LoginFrame / MainFrame / CrudPanel / 五个模块面板 / UiTheme
    │   └── tools/SmokeTest.java     # 无界面自检（74 项）
    └── resources/
        ├── db.local.properties.example
        └── db.local.properties      # 本机配置（不提交）
```

