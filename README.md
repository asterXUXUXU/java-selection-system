# 选课与排课管理系统（Java Swing + MySQL）

> 题目：选课与排课系统（C/S 桌面窗口程序，MySQL 数据库，6 个功能模块）

## 技术栈

| 项 | 选型 |
|---|---|
| 语言 / JDK | Java 17 |
| 界面 | Java Swing（`JFrame` + 侧边栏按钮 + `CardLayout` + `JTable` + `JDialog` 表单） |
| 数据库访问 | JDBC（`Connection` / `PreparedStatement` / `CallableStatement`） |
| 构建 | Maven 3.9，`com.mysql:mysql-connector-j:8.0.33`，IDEA 打开根目录即可 |
| 运行入口 | `com.course.selection.App` |


- 两个项目共用**同一套 11 张表的结构**（来源：数据库仓库 `db-selection-system/sql/01-schema.sql`）。
- Java 不重复写选课规则：选课/退课/候补通过 JDBC 调用数据库存储过程 `sp_enroll` / `sp_drop` / `sp_waitlist`；报错直接把数据库通过 `SIGNAL` 抛出的中文信息弹给用户。
- 统计与查询复用数据库视图：`v_hot_courses`、课表视图、课程余量视图、成绩单视图。
- 本地连接信息放 `src/main/resources/db.local.properties`（已在 `.gitignore` 中，不提交）；仓库只提交 `db.local.properties.example`。

## 六个功能模块（对应要求"至少 5—6 个不同功能模块"）

| # | 模块 | 使用角色 | 主要功能 | 依赖的数据库对象 |
|---|---|---|---|---|
| 1 | 登录与角色 | 学生 / 管理员 | 学生输入 10 位学号校验身份；管理员账号登录；按角色加载菜单 | `student` |
| 2 | 基础数据管理 | 管理员 | 院系、学生、教师、课程、教室、时间段的新增/修改/删除/搜索；约束报错中文提示 | 六张基础表 + 触发器自动建 `course_stats` |
| 3 | 排课管理 | 管理员 | 为课程选教室与时间段；按课程/教师/教室筛选课表；三类冲突友好提示 | `schedule` 三条唯一约束 + 若干视图 |
| 4 | 选课 / 退课 / 候补 | 学生 | 浏览课程余量；选课、退课、加入候补；实时看到"课程已满/时间冲突/先修课未通过"等提示 | `sp_enroll` / `sp_drop` / `sp_waitlist` |
| 5 | 课表与成绩 | 学生 / 管理员 | 学生查我的课表（按星期、节次排序）与成绩单/GPA；管理员录入/修改 0—100 成绩 | `enrollment`、课表视图、成绩单视图 |
| 6 | 统计报表 | 管理员 / 查询用户 | 热门课程 Top N（`v_hot_courses`）、选课率分档、教师工作量、教室利用率 | `v_hot_courses` 及统计 SQL |

> 详细界面与字段设计见 `docs/01-模块与界面设计.md`。

## 目录结构（增量搭建中）

```text
java-selection-system/
├── pom.xml
├── README.md
├── docs/
│   ├── 01-模块与界面设计.md
│   └── 02-数据库设计与表结构.md      
├── sql/
│   └── dev-seed.sql                  
└── src/main/
    ├── java/com/course/selection/    
    └── resources/
        └── db.local.properties.example
```

