# 手把手运行指南

> 目标：拿到仓库后照着顺序做，从零把系统跑起来，并完成一轮功能演示。
> 每一步都写清楚 **做什么 → 命令 → 成功标志**；卡住了直接看最后一节"常见问题"。
> 命令默认 MySQL 端口是 `3306`；如果你的 MySQL 是别的端口（例如 `3307`），把命令里的 `-P 3306` 和配置文件里的 `db.port` 一起改掉即可。

## 0. 环境清单

| 软件 | 要求 | 检查命令 | 期望看到 |
|---|---|---|---|
| JDK | 17 | `java -version` | `17.x` |
| Maven | 3.9+ | `mvn -v` | `Apache Maven 3.9.x` |
| MySQL | 8.0.16+，服务已启动，知道 root 密码 | `mysql --version` | `Ver 8.0.x` |

- 数据库客户端可选装 DBeaver，后面第 8 步会用到；不装也不影响运行。
- Windows 如果提示 `'mysql' 不是内部或外部命令`，把 MySQL 的 `bin` 目录加入 PATH（默认在 `C:\Program Files\MySQL\MySQL Server 8.0\bin`）；或者直接用 DBeaver 以 root 连接执行第 2、3 步的 SQL 文件。

## 1. 获取代码

```bash
git clone https://github.com/asterXUXUXU/java-selection-system.git
cd java-selection-system
```

也可以直接下载 ZIP 解压，然后进入项目根目录。

**成功标志**：当前目录能看到 `README.md`、`pom.xml`、`sql/`、`src/`。

## 2. 初始化演示库

```bash
mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 < sql/10-dev-database.sql
```

按提示输入 MySQL root 密码。

**成功标志**：执行过程中出现 `demo_data` 一行，数值为 `enrolled=18`、`waitlisted=3`、`mismatch_rows=0`。如果输出太多没看到，用下面的查询核对：

```bash
mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 -e "SELECT (SELECT COUNT(*) FROM course_selection_dev.enrollment WHERE status='enrolled') AS enrolled, (SELECT COUNT(*) FROM course_selection_dev.waitlist) AS waitlisted;"
```

期望输出：

```text
enrolled  waitlisted
18        3
```

说明：脚本可重复执行；重复执行会重建表并把演示数据还原到初始状态。

## 3. 创建应用账号

应用本身不用 root 连接数据库，而是用一个只有增删改查和调用存储过程权限的 `java_app` 账号：

```bash
mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 < sql/12-create-app-user.sql
```

**成功标志**：没有报错（该脚本本身没有查询输出）。

脚本里给本地演示账号设的默认密码是 `JavaApp@2026`，仅限本机 `127.0.0.1` 登录。想换密码就改 `sql/12-create-app-user.sql` 再执行一次，并同步修改下一步的 `db.password`。

验证账号可用：

```bash
mysql -h 127.0.0.1 -P 3306 -u java_app -pJavaApp@2026 --default-character-set=utf8mb4 course_selection_dev -e "SELECT COUNT(*) AS course_count FROM course;"
```

期望输出 `course_count = 8`（命令行若提示 `Using a password on the command line interface can be insecure`，是正常警告，可忽略）。

## 4. 复制本机连接配置

```bash
# macOS / Linux / Git Bash
cp src/main/resources/db.local.properties.example src/main/resources/db.local.properties
```

Windows cmd 用 `copy src\main\resources\db.local.properties.example src\main\resources\db.local.properties`，PowerShell 用 `Copy-Item` 即可。

如果 MySQL 不在 `3306` 端口，打开新复制出来的 `db.local.properties`，把 `db.port` 改成实际端口；其余项默认值和第 2、3 步一致。

**成功标志**：`src/main/resources/db.local.properties` 存在（该文件在 `.gitignore` 中，不会被提交）。

## 5. 构建

```bash
mvn -q -DskipTests package
```

首次执行需要联网下载 Maven 插件和 MySQL 驱动；如果本机仓库已有依赖但网络受限，可以加 `-o` 离线构建：`mvn -o -q -DskipTests package`。

**成功标志**：quiet 模式下没有输出、退出码为 0，并生成：

- `target/classes/`
- `target/lib/mysql-connector-j-8.0.33.jar`
- `target/java-selection-system.jar`

## 6. 先跑无界面自检

不打开窗口，先把连接、数据和核心业务规则验证一遍：

```bash
# Windows
java -cp "target/classes;target/lib/*" com.course.selection.tools.SmokeTest
```

```bash
# macOS / Linux / Git Bash（把分号换成冒号）
java -cp "target/classes:target/lib/*" com.course.selection.tools.SmokeTest
```

**成功标志**：最后一行是

```text
========== 自检结果：通过 90 项，失败 0 项 ==========
```

如果有失败，上方 `[FAIL]` 行会写明失败项和原因。常见原因是数据库没初始化或连接配置不对，按"常见问题"排查后重跑第 2 步还原数据再试。

> 自检会修改演示数据；跑完之后要演示界面的话，重新执行一次第 2 步即可还原。

## 7. 启动图形界面

```bash
# Windows
java -cp "target/classes;target/lib/*" com.course.selection.App
```

```bash
# macOS / Linux / Git Bash
java -cp "target/classes:target/lib/*" com.course.selection.App
```

也可以直接运行脚本：Windows 双击或在命令行执行 `scripts\run.cmd`，macOS/Linux 执行 `bash scripts/run.sh`（脚本会自动执行一次构建再启动）。

用 IDEA 的话：打开项目根目录的 `pom.xml` 作为 Maven 项目，等依赖加载完，运行 `com.course.selection.App`。

**成功标志**：弹出登录窗口（只有账号、密码和登录按钮），用下面的账号登录：

| 账号 | 密码 | 角色 | 登录后左侧模块数 |
|---|---|---|---|
| `admin` | `admin123` | 管理员 | 6 |
| `teacher1` | `123456` | 教师（张伟） | 4 |
| `student1` | `123456` | 学生（2025000001） | 3 |
| `student4` | `123456` | 学生（2025000004） | 3 |

## 8. 可选：用 DBeaver 看数据库

1. 新建 MySQL 连接，填：Host `127.0.0.1`、Port 你的 MySQL 端口、Database `course_selection_dev`、Username `java_app`、Password `JavaApp@2026`（或你自己改后的密码）。
2. 驱动属性里确认 `allowPublicKeyRetrieval=true`、`useSSL=false`，时区 `Asia/Shanghai`，点"测试连接"。
3. 连接成功后展开 `course_selection_dev` 能看到 14 张表、6 个视图、3 个存储过程。
4. 想直接看数据库层效果，可以打开 `sql/11-showcase.sql`，按注释逐段选中执行（表清单、约束拦截、存储过程报错、视图结果、执行计划、对账查询）。

## 9. 十分钟演示路线

演示前先重新执行一次第 2 步，保证数据是初始状态。

| 步骤 | 登录账号 | 操作 | 预期结果 |
|---|---|---|---|
| 1 | `admin` | 查看左侧模块；退出后分别用 `student1`、`teacher1` 登录 | 管理员 6 个模块、学生 3 个、教师 4 个；教师"排课管理"只看到张伟的 2 条排课、成绩录入只列出本人两门课 |
| 2 | `admin` | 选课与候补 → 选课时间发布 | 看到 2026-2027-1 学期状态为"开放中"；可修改起止时间、关闭或重新开放 |
| 3 | `student1` | 选课与候补：对"数据库原理"（选修，已满）点选课；对"数据结构"（必修，与已选课程时间冲突）点选课；切到"本学期上课任务" | 分别弹出"课程已满""时间冲突"；学期任务列出必修/选修、已选状态与学分汇总 |
| 4 | `student4` | 选课与候补：对"人工智能导论"（选修）点选课 | 弹出"先修课未通过" |
| 5 | `admin` | 选课与候补：学号填 `2025000001` → 选中"数据库原理" → 退课 | 候补队首 `2025000004` 自动递补为已选；已选人数仍为 3，候补人数 2 → 1 |
| 6 | `admin` | 选课与候补 → 选课时间发布：把窗口关闭（取消"发布并开放"）→ 用 `student1` 登录选一门选修课 | 选修课被拒并提示"不在选课开放时间内"；必修课仍可选；演示完记得把窗口重新打开 |
| 7 | `admin` | 排课管理 → 新增排课：选"操作系统 + 教一-101 + 周一 08:00-09:40" | 弹出"教室时间冲突"并推荐 5 个可用「教室+时段」，点第一个推荐即自动排课成功；点"周课表总览"看到矩阵中该格已占用 |
| 8 | `teacher1` | 排课申请：选"数据库原理 + 教一-101 + 周一 08:00-09:40"提交 | 冲突弹窗给出 5 个推荐，点选即自动提交为"待审批"；可撤回本人待审批申请 |
| 9 | `admin` | 排课申请 → 通过张伟"周四 08:00"的待审批申请 → 切到排课管理 | 申请状态变为"已通过"；排课从 8 条变为 9 条 |
| 10 | `teacher1` | 课表与成绩 → 成绩录入（我的课程）→ 选"数据库原理" → 给 `2025000003` 录 88 分保存 | 保存成功；输入 120 会被数据库 CHECK 约束拒绝并提示"成绩必须在 0—100 之间" |
| 11 | `student1` | 课表与成绩 | "我的课表"以星期 × 时间段的方框网格展示（蓝框必修、橙框选修）；成绩单与 GPA 正常显示 |
| 12 | 任意角色 | 统计报表 | 热门课程 Top N（并列名次）、选课率分档、教师工作量、教室利用率四个页签都有数据 |

更详细的模块说明与 SQL 对应关系见 `docs/01-模块与界面设计.md`。

## 10. 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| `'mysql' 不是内部或外部命令` / `command not found` | MySQL 的 `bin` 目录不在 PATH | 把 `C:\Program Files\MySQL\MySQL Server 8.0\bin` 加入 PATH 后重开终端；或改用 DBeaver 以 root 执行 `sql/10-dev-database.sql`、`sql/12-create-app-user.sql` |
| `Access denied for user 'root'@'localhost'` | root 密码输错 | 重新执行，确认使用的是本机 MySQL 的 root 密码 |
| `Unknown database 'course_selection_dev'` | 没执行第 2 步，或连到了别的端口 | 先执行第 2 步；核对 `-P` 与 `db.port` 一致 |
| `Access denied for user 'java_app'@'127.0.0.1'` | 没执行第 3 步，或配置里的密码与账号不一致 | 重跑第 3 步（会把密码重置为 `JavaApp@2026`），并确认 `db.local.properties` 的 `db.user` / `db.password` 一致 |
| `Communications link failure` / `Connection refused` | MySQL 服务没启动，或端口不对 | 启动 MySQL 服务；确认端口（3306 还是 3307），同步改 `-P` 与 `db.local.properties` 的 `db.port` |
| `未找到 src/main/resources/db.local.properties` | 没执行第 4 步 | 复制示例文件为 `db.local.properties` |
| `Public Key Retrieval is not allowed` | DBeaver / 客户端连接参数缺少允许公钥检索 | 在连接驱动属性中加 `allowPublicKeyRetrieval=true`（程序里的 JDBC URL 已自带该参数） |
| 导入 SQL 后中文乱码 | 客户端字符集不是 utf8mb4 | 命令加上 `--default-character-set=utf8mb4` |
| `mvn` 不是内部或外部命令 | 没装 Maven 或没配 PATH | 安装 Maven 并把 `bin` 加入 PATH；或直接用 IDEA 打开 `pom.xml` 构建运行 |
| Maven 离线构建失败 | 本地仓库缺少插件/驱动，或网络受限 | 联网执行一次 `mvn -q -DskipTests package`；已缓存依赖后再加 `-o` |
| 自检出现 `[FAIL]` | 数据不是初始状态，或连接/账号不对 | 重新执行第 2 步还原数据，再跑第 6 步；仍失败就看 `[FAIL]` 行给出的异常信息 |
| 界面中文显示为方块 | 系统缺少"微软雅黑"字体（多见于非中文系统） | 不影响功能，可忽略或安装中文字体 |
