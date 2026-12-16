package com.course.selection.tools;

import com.course.selection.dao.EnrollDao;
import com.course.selection.dao.GradeDao;
import com.course.selection.dao.ScheduleDao;
import com.course.selection.dao.ScheduleRequestDao;
import com.course.selection.dao.StatsDao;
import com.course.selection.db.DBUtil;
import com.course.selection.db.Db;
import com.course.selection.model.User;
import com.course.selection.service.AuthService;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;

/**
 * 无界面自检程序：按七个模块依次调用 DAO 与存储过程，验证：
 * 登录与角色、基础数据约束与触发器、排课三类冲突与排课申请、选课五类报错、退课递补、
 * 必修/选修与选课开放时间、学期上课任务、成绩 CHECK、统计视图。
 * 运行前请确保演示库是刚初始化过的（自检会改动数据，跑完可重跑 sql/10-dev-database.sql 还原）。
 */
public class SmokeTest {
    private static int pass = 0;
    private static int fail = 0;

    @FunctionalInterface
    interface Action {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        // ---------- 1. 登录与角色 ----------
        User admin = AuthService.login("admin", "admin123");
        check("登录-管理员 admin/admin123", admin.isAdmin() && "系统管理员".equals(admin.displayName()));
        User stu = AuthService.login("student1", "123456");
        check("登录-学生 student1/123456", stu.isStudent() && "2025000001".equals(stu.refId()));
        expectLoginFail("登录-口令错误被拒", "admin", "wrong-password");
        expectLoginFail("登录-账号不存在被拒", "nobody", "123456");

        // ---------- 2. 基础数据管理 ----------
        check("基础数据-院系 3 个", count("SELECT COUNT(*) FROM dept") == 3);
        check("基础数据-学生 12 人", count("SELECT COUNT(*) FROM student") == 12);
        check("基础数据-课程 8 门", count("SELECT COUNT(*) FROM course") == 8);
        check("基础数据-必修 4 门 / 选修 4 门",
                count("SELECT COUNT(*) FROM course WHERE course_type='REQUIRED'") == 4
                        && count("SELECT COUNT(*) FROM course WHERE course_type='ELECTIVE'") == 4);
        check("基础数据-排课 8 条", count("SELECT COUNT(*) FROM schedule") == 8);
        check("基础数据-选课 18 条", count("SELECT COUNT(*) FROM enrollment WHERE status='enrolled'") == 18);

        Db.update("INSERT INTO course (name, credits, capacity, teacher_id, dept_id) VALUES ('自检课程', 1.5, 10, 1, 1)");
        long newCourseId = count("SELECT MAX(course_id) FROM course");
        check("基础数据-新增课程触发器自动建统计行", count("SELECT COUNT(*) FROM course_stats WHERE course_id=" + newCourseId) == 1);
        Db.update("DELETE FROM course WHERE course_id = ?", newCourseId);
        check("基础数据-删除课程触发器清理统计行", count("SELECT COUNT(*) FROM course_stats WHERE course_id=" + newCourseId) == 0);
        expectDbError("基础数据-职称 CHECK 拦截",
                () -> Db.update("INSERT INTO teacher (name, dept_id, title) VALUES ('自检老师', 1, '院士')"), "职称只能是");
        expectDbError("基础数据-外键拦截不存在的院系",
                () -> Db.update("INSERT INTO student (student_id, name, dept_id, grade) VALUES ('2025000099', '自检', 999, 2025)"), "引用的数据不存在");
        expectDbError("基础数据-删除有学生的院系被外键拒绝",
                () -> Db.update("DELETE FROM dept WHERE dept_id = 1"), "存在关联数据");

        // ---------- 3. 排课管理 ----------
        check("排课-查询列表 8 条", ScheduleDao.list("").size() == 8);
        expectDbError("排课-教室时间冲突", () -> ScheduleDao.insert(3, 1, 1, 5), "教室时间冲突");
        expectDbError("排课-课程时间冲突", () -> ScheduleDao.insert(2, 3, 1, 3), "课程时间冲突");
        expectDbError("排课-教师时间冲突", () -> ScheduleDao.insert(3, 3, 1, 1), "教师时间冲突");
        ScheduleDao.insert(3, 3, 1, 5);
        check("排课-无冲突新增成功（9 条）", count("SELECT COUNT(*) FROM schedule") == 9);
        Db.update("DELETE FROM schedule WHERE course_id = 3 AND room_id = 3 AND slot_id = 1");
        check("排课-删除后恢复 8 条", count("SELECT COUNT(*) FROM schedule") == 8);

        // 排课增强：冲突预检（排除自身）、可用时段推荐、调整排课、删除前已选人数、周课表矩阵
        check("排课-冲突检测排除自身（原位置不算冲突）", ScheduleDao.findConflict(1, 1, 1, 1, 1) == null);
        check("排课-冲突检测仍能命中其他排课", ScheduleDao.findConflict(8, 2, 1, 1, 8) != null
                && ScheduleDao.findConflict(8, 2, 1, 1, 8).contains("教室时间冲突"));
        List<Object[]> freeSelf = ScheduleDao.suggestFree(1, 1, 1, 10);
        boolean hasOldPos = false;
        for (Object[] f : freeSelf) {
            if (((Number) f[0]).intValue() == 1 && ((Number) f[2]).intValue() == 1) hasOldPos = true;
        }
        check("排课-推荐时段排除自身后包含原教室原时段", hasOldPos);
        check("排课-已选人数统计（课程1 为 3 人）", ScheduleDao.enrolledCount(1) == 3);
        check("排课-周课表矩阵 8 条", ScheduleDao.timetableRows(null).size() == 8);
        check("排课-周课表矩阵按教师过滤（张伟 2 条）", ScheduleDao.timetableRows(1).size() == 2);
        ScheduleDao.update(8, 4, 6, 2);
        check("排课-调整排课成功（教室4 时段6）",
                count("SELECT COUNT(*) FROM schedule WHERE schedule_id = 8 AND room_id = 4 AND slot_id = 6") == 1);
        expectDbError("排课-调整到已占教室被唯一约束拒绝",
                () -> ScheduleDao.update(8, 1, 1, 2), "教室时间冲突");
        ScheduleDao.update(8, 2, 4, 2);
        check("排课-调整后还原（教室2 时段4）",
                count("SELECT COUNT(*) FROM schedule WHERE schedule_id = 8 AND room_id = 2 AND slot_id = 4") == 1);

        // ---------- 3.5 排课申请（教师申请 → 冲突检测/可用时段推荐 → 管理员审批） ----------
        check("排课申请-演示数据 1 条待审批", ScheduleRequestDao.listRequests(null, "pending").size() == 1);
        String conflictMsg = ScheduleRequestDao.findConflict(1, 1, 1, 1);
        check("排课申请-冲突检测命中教室时间冲突", conflictMsg != null && conflictMsg.contains("教室时间冲突"));
        check("排课申请-空闲时段检测为无冲突", ScheduleRequestDao.findConflict(1, 1, 1, 5) == null);
        check("排课申请-可用时段推荐非空", !ScheduleRequestDao.suggestFree(1, 1, 5).isEmpty());
        ScheduleRequestDao.apply(1, 1, 1, 5, "自检：新增周四班次");
        check("排课申请-提交成功待审批 2 条", ScheduleRequestDao.listRequests(null, "pending").size() == 2);
        ScheduleRequestDao.approve(1, "admin");
        check("排课申请-审批通过生成正式排课（9 条）", count("SELECT COUNT(*) FROM schedule") == 9
                && count("SELECT COUNT(*) FROM schedule_request WHERE req_id = 1 AND status = 'approved'") == 1);
        expectDbError("排课申请-重复审批被拒", () -> ScheduleRequestDao.approve(1, "admin"), "已处理");
        ScheduleRequestDao.apply(1, 1, 1, 2, "自检：冲突审批用例");
        int pendingReqId = (int) count("SELECT MAX(req_id) FROM schedule_request");
        check("排课申请-审批前冲突预检命中教室冲突",
                ScheduleRequestDao.conflictOfRequest(pendingReqId) != null
                        && ScheduleRequestDao.conflictOfRequest(pendingReqId).contains("教室时间冲突"));
        ScheduleRequestDao.apply(2, 2, 4, 6, "自检：撤回用例");
        int cancelReqId = (int) count("SELECT MAX(req_id) FROM schedule_request");
        ScheduleRequestDao.cancel(cancelReqId, 2);
        check("排课申请-教师撤回待审批申请",
                count("SELECT COUNT(*) FROM schedule_request WHERE req_id = " + cancelReqId) == 0);
        expectDbError("排课申请-撤回已处理的申请被拒",
                () -> ScheduleRequestDao.cancel(cancelReqId, 2), "只能撤回");
        expectDbError("排课申请-审批时冲突被唯一约束拒绝",
                () -> ScheduleRequestDao.approve(pendingReqId, "admin"), "冲突");
        check("排课申请-审批失败后保持 pending",
                count("SELECT COUNT(*) FROM schedule_request WHERE req_id = " + pendingReqId + " AND status = 'pending'") == 1);
        ScheduleRequestDao.reject(pendingReqId, "admin", "时段冲突");
        check("排课申请-驳回写入意见", count("SELECT COUNT(*) FROM schedule_request WHERE req_id = " + pendingReqId
                + " AND status = 'rejected' AND review_note = '时段冲突'") == 1);
        Db.update("DELETE FROM schedule_request WHERE req_id = " + pendingReqId);
        Db.update("DELETE FROM schedule WHERE course_id = 1 AND slot_id = 5");
        Db.update("UPDATE schedule_request SET status='pending', reviewed_by=NULL, review_note=NULL, reviewed_at=NULL WHERE req_id=1");
        check("排课申请-清理后恢复 8 条排课", count("SELECT COUNT(*) FROM schedule") == 8);

        // ---------- 4. 选课 / 退课 / 候补（存储过程） ----------
        expectDbError("选课-已选过", () -> EnrollDao.enroll("2025000001", 3), "已选过");
        expectDbError("选课-课程已满", () -> EnrollDao.enroll("2025000004", 1), "课程已满");
        expectDbError("选课-时间冲突", () -> EnrollDao.enroll("2025000003", 2), "时间冲突");
        expectDbError("选课-先修课未通过", () -> EnrollDao.enroll("2025000004", 8), "先修课未通过");
        expectDbError("选课-课程不存在", () -> EnrollDao.enroll("2025000001", 9999), "课程不存在");
        expectDbError("候补-已选过不能候补", () -> EnrollDao.waitlist("2025000001", 1, 1), "已选过");
        expectDbError("退课-没有可退记录", () -> EnrollDao.drop("2025000002", 2), "没有可退");

        EnrollDao.enroll("2025000010", 3);
        check("选课-成功写入 enrolled", count("SELECT COUNT(*) FROM enrollment WHERE student_id='2025000010' AND course_id=3 AND status='enrolled'") == 1);
        check("选课-统计 enrolled_count 变 3", count("SELECT enrolled_count FROM course_stats WHERE course_id=3") == 3);
        EnrollDao.drop("2025000010", 3);
        check("退课-记录改为 dropped", count("SELECT COUNT(*) FROM enrollment WHERE student_id='2025000010' AND course_id=3 AND status='dropped'") == 1);
        check("退课-统计还原为 2", count("SELECT enrolled_count FROM course_stats WHERE course_id=3") == 2);
        EnrollDao.enroll("2025000010", 3);
        check("退课后重选复用原行（仅 1 行）", count("SELECT COUNT(*) FROM enrollment WHERE student_id='2025000010' AND course_id=3") == 1);
        EnrollDao.drop("2025000010", 3);

        // 候补 + 退课递补：课程 6 已满（0006、0007），候补 0008；再让 0010 候补，退 0006 应由 0008 递补
        EnrollDao.waitlist("2025000010", 6, 1);
        check("候补-成功候补数变 2", count("SELECT waitlist_count FROM course_stats WHERE course_id=6") == 2);
        EnrollDao.drop("2025000006", 6);
        check("递补-队首 0008 转为 enrolled", count("SELECT COUNT(*) FROM enrollment WHERE student_id='2025000008' AND course_id=6 AND status='enrolled'") == 1);
        check("递补-0008 移出候补队列", count("SELECT COUNT(*) FROM waitlist WHERE student_id='2025000008' AND course_id=6") == 0);
        check("递补-已选人数仍为 2", count("SELECT enrolled_count FROM course_stats WHERE course_id=6") == 2);
        check("递补-候补人数剩 1", count("SELECT waitlist_count FROM course_stats WHERE course_id=6") == 1);
        check("选课列表-状态翻译数据源正确", EnrollDao.listCourses("2025000008", "").size() == 8);
        check("候补队列-查询有数据", !EnrollDao.allWaitlist().isEmpty());
        check("我的选课-2025000001 有 3 条", EnrollDao.myEnrollments("2025000001").size() == 3);

        // ---------- 4.5 选课开放时间 / 必修与选修 / 学期上课任务 ----------
        Object[] win = EnrollDao.currentWindow();
        check("选课时间-演示窗口存在且当前开放中",
                win != null && "2026-2027-1".equals(String.valueOf(win[0]))
                        && ((Number) win[4]).intValue() == 1);
        check("选课时间-窗口列表 1 条", EnrollDao.windows().size() == 1);
        check("学期任务-学期列表包含 2026-2027-1",
                EnrollDao.terms().stream().anyMatch(t -> "2026-2027-1".equals(String.valueOf(t[0]))));
        List<Object[]> tasks0001 = EnrollDao.semesterTasks("2025000001", "2026-2027-1");
        int req0001 = 0, elec0001 = 0, enrolled0001 = 0;
        for (Object[] r : tasks0001) {
            if ("REQUIRED".equals(String.valueOf(r[2]))) req0001++;
            if ("ELECTIVE".equals(String.valueOf(r[2]))) elec0001++;
            if ("enrolled".equals(String.valueOf(r[6]))) enrolled0001++;
        }
        check("学期任务-2025000001 共 8 门（必修 4 / 选修 4 / 已选 3）",
                tasks0001.size() == 8 && req0001 == 4 && elec0001 == 4 && enrolled0001 == 3);

        // 必修课不检查容量：把课程 2（数据结构，必修）容量临时压到已满的 4 人，再选仍应成功
        Db.update("UPDATE course SET capacity = 4 WHERE course_id = 2");
        EnrollDao.enroll("2025000004", 2);
        check("必修课-容量已满仍可选上（不设名额竞争）",
                count("SELECT COUNT(*) FROM enrollment WHERE student_id='2025000004' AND course_id=2 AND status='enrolled'") == 1);
        EnrollDao.drop("2025000004", 2);
        Db.update("UPDATE course SET capacity = 40 WHERE course_id = 2");
        check("必修课-退课后已选人数还原为 4",
                count("SELECT enrolled_count FROM course_stats WHERE course_id=2") == 4);
        expectDbError("必修课-加入候补被拒（无需候补）",
                () -> EnrollDao.waitlist("2025000004", 2, 1), "必修课无需候补");

        // 确认本学期必修课：2025000012 本学期 4 门必修全部未选，逐门 sp_enroll 应全部成功
        List<Object[]> tasks0012 = EnrollDao.semesterTasks("2025000012", "2026-2027-1");
        int pendingReq = 0;
        for (Object[] r : tasks0012) {
            if ("REQUIRED".equals(String.valueOf(r[2]))) {
                if ("none".equals(String.valueOf(r[6]))) pendingReq++;
                EnrollDao.enroll("2025000012", ((Number) r[0]).intValue());
            }
        }
        check("学期任务-2025000012 确认必修课后 4 门全部已选",
                pendingReq == 4
                        && count("SELECT COUNT(*) FROM enrollment WHERE student_id='2025000012' AND status='enrolled'") == 4);
        for (Object[] r : tasks0012) {
            if ("REQUIRED".equals(String.valueOf(r[2]))) {
                EnrollDao.drop("2025000012", ((Number) r[0]).intValue());
            }
        }
        check("学期任务-2025000012 退课后恢复 0 门已选",
                count("SELECT COUNT(*) FROM enrollment WHERE student_id='2025000012' AND status='enrolled'") == 0);

        // 关闭选课窗口：选修课选课/候补被拒，必修课仍可选
        Timestamp winStart = toTimestamp(win[1]);
        Timestamp winEnd = toTimestamp(win[2]);
        String winNote = win[5] == null ? "" : String.valueOf(win[5]);
        EnrollDao.saveWindow("2026-2027-1", winStart, winEnd, false, "自检：临时关闭选课");
        check("选课时间-关闭后当前窗口不再开放", ((Number) EnrollDao.currentWindow()[4]).intValue() == 0);
        expectDbError("选课时间-关闭后选修课选课被拒",
                () -> EnrollDao.enroll("2025000004", 1), "选课开放时间");
        expectDbError("选课时间-关闭后选修课候补被拒",
                () -> EnrollDao.waitlist("2025000004", 4, 1), "选课开放时间");
        EnrollDao.enroll("2025000004", 3);
        check("选课时间-关闭后必修课仍可选",
                count("SELECT COUNT(*) FROM enrollment WHERE student_id='2025000004' AND course_id=3 AND status='enrolled'") == 1);
        EnrollDao.drop("2025000004", 3);
        expectDbError("选课时间-结束时间早于开始时间被 CHECK 拒绝",
                () -> EnrollDao.saveWindow("2026-2027-1", winEnd, winStart, true, "自检：非法时间"), "晚于");
        EnrollDao.saveWindow("2026-2027-1", winStart, winEnd, true, winNote);
        check("选课时间-恢复演示窗口后重新开放", ((Number) EnrollDao.currentWindow()[4]).intValue() == 1);

        // ---------- 5. 课表与成绩 ----------
        check("课表-2025000001 有 3 条", GradeDao.timetable("2025000001").size() == 3);
        check("成绩单-2025000001 有 3 条", GradeDao.transcript("2025000001").size() == 3);
        GradeDao.saveScore("2025000003", 1, new BigDecimal("88"));
        check("成绩录入-2025000003 数据库原理=88", count("SELECT score FROM enrollment WHERE student_id='2025000003' AND course_id=1 AND status='enrolled'") == 88);
        expectDbError("成绩录入-150 分被 CHECK 拒绝",
                () -> GradeDao.saveScore("2025000003", 1, new BigDecimal("150")), "0—100");
        check("成绩录入-课程 1 已选学生 3 人", GradeDao.listEnrolledStudents(1).size() == 3);

        // ---------- 6. 统计报表 ----------
        check("统计-热门课程 8 门", StatsDao.hotCourses(10).size() == 8);
        check("统计-热门课程 Top5", StatsDao.hotCourses(5).size() == 5);
        check("统计-选课率分档有数据", !StatsDao.enrollRateBands().isEmpty());
        check("统计-教师工作量 5 人", StatsDao.teacherWorkload().size() == 5);
        check("统计-教室利用率 4 间", StatsDao.roomUsage().size() == 4);
        Object[] ov = StatsDao.overview();
        check("统计-总览数据", ((Number) ov[0]).intValue() == 12 && ((Number) ov[2]).intValue() == 8
                && ((Number) ov[3]).intValue() == 8);

        System.out.println();
        System.out.println("========== 自检结果：通过 " + pass + " 项，失败 " + fail + " 项 ==========");
        System.exit(fail == 0 ? 0 : 1);
    }

    private static Timestamp toTimestamp(Object v) {
        if (v instanceof Timestamp ts) return ts;
        if (v instanceof java.time.LocalDateTime ldt) return Timestamp.valueOf(ldt);
        return Timestamp.valueOf(String.valueOf(v).replace('T', ' '));
    }

    private static long count(String sql) throws SQLException {
        List<Object[]> rows = Db.query(sql);
        return ((Number) rows.get(0)[0]).longValue();
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            pass++;
            System.out.println("[PASS] " + name);
        } else {
            fail++;
            System.out.println("[FAIL] " + name);
        }
    }

    private static void expectLoginFail(String name, String username, String password) {
        try {
            AuthService.login(username, password);
            check(name, false);
        } catch (SQLException e) {
            check(name + " → " + e.getMessage(), e.getMessage().contains("不正确"));
        }
    }

    private static void expectDbError(String name, Action action, String keyword) {
        try {
            action.run();
            fail++;
            System.out.println("[FAIL] " + name + " → 未抛出异常");
        } catch (SQLException e) {
            String msg = DBUtil.friendlyMessage(e);
            check(name + " → " + msg, msg.contains(keyword));
        } catch (Exception e) {
            fail++;
            System.out.println("[FAIL] " + name + " → " + e);
        }
    }
}
