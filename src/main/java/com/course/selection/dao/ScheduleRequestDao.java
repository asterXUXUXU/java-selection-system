package com.course.selection.dao;

import com.course.selection.db.DBUtil;
import com.course.selection.db.Db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * 排课申请（教师申请 → 系统检测冲突并推荐可用时段 → 管理员审批 → 生成正式排课）。
 * 审批落库仍由 schedule 的三条唯一约束兜底，冲突检测只是提前给用户友好提示。
 */
public final class ScheduleRequestDao {
    private ScheduleRequestDao() {
    }

    /** 教师可申请的课程（只列本人主讲的课程）：课程编号、名称、教师编号、教师姓名、容量、已选人数 */
    public static List<Object[]> myCourses(Integer teacherId) throws SQLException {
        return Db.query("""
                SELECT c.course_id, c.name, c.teacher_id, t.name, c.capacity, cs.enrolled_count
                FROM course c
                JOIN teacher t ON t.teacher_id = c.teacher_id
                JOIN course_stats cs ON cs.course_id = c.course_id
                WHERE (? IS NULL OR c.teacher_id = ?)
                ORDER BY c.course_id
                """, teacherId, teacherId);
    }

    /** 教室下拉：教室编号、教学楼、座位数 */
    public static List<Object[]> rooms() throws SQLException {
        return Db.query("SELECT room_id, building, capacity FROM classroom ORDER BY room_id");
    }

    /** 时间段下拉：时间段编号、星期、开始时间、结束时间 */
    public static List<Object[]> slots() throws SQLException {
        return Db.query("SELECT slot_id, day_of_week, start_time, end_time FROM timeslot ORDER BY day_of_week, start_time");
    }

    /**
     * 申请列表（管理员可看全部 / 按状态筛选；教师只看到自己的申请）。
     * 列：0 申请编号, 1 课程名称, 2 教师姓名, 3 教室, 4 星期, 5 开始, 6 结束,
     *     7 申请说明, 8 状态代码, 9 申请时间, 10 审批人, 11 审批意见, 12 审批时间
     */
    public static List<Object[]> listRequests(Integer teacherId, String status) throws SQLException {
        String st = status == null ? "" : status;
        return Db.query("""
                SELECT r.req_id, c.name, t.name, rm.building, ts.day_of_week, ts.start_time, ts.end_time,
                       r.reason, r.status, r.created_at, r.reviewed_by, r.review_note, r.reviewed_at
                FROM schedule_request r
                JOIN course c ON c.course_id = r.course_id
                JOIN teacher t ON t.teacher_id = r.teacher_id
                JOIN classroom rm ON rm.room_id = r.room_id
                JOIN timeslot ts ON ts.slot_id = r.slot_id
                WHERE (? IS NULL OR r.teacher_id = ?)
                  AND (? = '' OR r.status = ?)
                ORDER BY FIELD(r.status, 'pending', 'approved', 'rejected'), r.req_id DESC
                """, teacherId, teacherId, st, st);
    }

    /** 冲突检测：委托给 ScheduleDao（排课冲突检测只有一份实现），申请场景不存在“排除自身” */
    public static String findConflict(int courseId, int teacherId, int roomId, int slotId) throws SQLException {
        return ScheduleDao.findConflict(courseId, teacherId, roomId, slotId, null);
    }

    /** 可用时段推荐：委托给 ScheduleDao */
    public static List<Object[]> suggestFree(int courseId, int teacherId, int limit) throws SQLException {
        return ScheduleDao.suggestFree(courseId, teacherId, null, limit);
    }

    /** 审批前的冲突预检：按申请单里的课程/教师/教室/时段检查，返回 null 表示当前可通过 */
    public static String conflictOfRequest(int reqId) throws SQLException {
        List<Object[]> rows = Db.query(
                "SELECT course_id, teacher_id, room_id, slot_id FROM schedule_request WHERE req_id = ?", reqId);
        if (rows.isEmpty()) return "申请不存在";
        Object[] r = rows.get(0);
        return ScheduleDao.findConflict(((Number) r[0]).intValue(), ((Number) r[1]).intValue(),
                ((Number) r[2]).intValue(), ((Number) r[3]).intValue(), null);
    }

    /** 教师撤回本人的待审批申请（删除申请单）；已处理或非本人则提示失败 */
    public static void cancel(int reqId, int teacherId) throws SQLException {
        int n = Db.update("DELETE FROM schedule_request WHERE req_id = ? AND teacher_id = ? AND status = 'pending'",
                reqId, teacherId);
        if (n == 0) {
            throw new SQLException("只能撤回本人「待审批」的申请");
        }
    }

    /** 提交排课申请，状态 pending */
    public static void apply(int courseId, int teacherId, int roomId, int slotId, String reason) throws SQLException {
        Db.update("""
                INSERT INTO schedule_request (course_id, teacher_id, room_id, slot_id, reason, status)
                VALUES (?, ?, ?, ?, ?, 'pending')
                """, courseId, teacherId, roomId, slotId, reason == null ? "" : reason.trim());
    }

    /**
     * 审批通过：同一事务内把申请单状态改为 approved，并写入正式 schedule。
     * 若目标时段已被占用（并发/数据变化），INSERT 触发唯一约束，事务回滚并返回中文冲突提示。
     */
    public static void approve(int reqId, String reviewer) throws SQLException {
        try (Connection conn = DBUtil.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int courseId, teacherId, roomId, slotId;
                String status;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT course_id, teacher_id, room_id, slot_id, status FROM schedule_request WHERE req_id = ? FOR UPDATE")) {
                    ps.setInt(1, reqId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            throw new SQLException("申请不存在");
                        }
                        courseId = rs.getInt(1);
                        teacherId = rs.getInt(2);
                        roomId = rs.getInt(3);
                        slotId = rs.getInt(4);
                        status = rs.getString(5);
                    }
                }
                if (!"pending".equals(status)) {
                    conn.rollback();
                    throw new SQLException("该申请已处理，不能重复审批");
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO schedule (course_id, room_id, slot_id, teacher_id) VALUES (?, ?, ?, ?)")) {
                    ps.setInt(1, courseId);
                    ps.setInt(2, roomId);
                    ps.setInt(3, slotId);
                    ps.setInt(4, teacherId);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE schedule_request SET status = 'approved', reviewed_by = ?, review_note = ?, reviewed_at = NOW() WHERE req_id = ?")) {
                    ps.setString(1, reviewer);
                    ps.setString(2, "审批通过，已生成正式排课");
                    ps.setInt(3, reqId);
                    ps.executeUpdate();
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                if (e.getErrorCode() == 0) throw e; // 本方法自己抛的业务提示
                throw new SQLException(DBUtil.friendlyMessage(e), e.getSQLState(), e.getErrorCode());
            }
        }
    }

    /** 审批驳回：记录驳回意见 */
    public static void reject(int reqId, String reviewer, String note) throws SQLException {
        int n = Db.update("""
                UPDATE schedule_request
                SET status = 'rejected', reviewed_by = ?, review_note = ?, reviewed_at = NOW()
                WHERE req_id = ? AND status = 'pending'
                """, reviewer, note == null || note.isBlank() ? "条件不符，驳回申请" : note.trim(), reqId);
        if (n == 0) {
            throw new SQLException("该申请已处理，不能重复审批");
        }
    }

    /** 把 星期 + 起止时间 拼成“周一 08:00-09:40” */
    public static String slotLabel(int day, Object start, Object end) {
        return weekday(day) + " " + hhmm(start) + "-" + hhmm(end);
    }

    public static String weekday(int day) {
        return switch (day) {
            case 1 -> "周一";
            case 2 -> "周二";
            case 3 -> "周三";
            case 4 -> "周四";
            case 5 -> "周五";
            case 6 -> "周六";
            case 7 -> "周日";
            default -> "周" + day;
        };
    }

    public static String hhmm(Object t) {
        if (t == null) return "";
        String s = t.toString();
        return s.length() >= 5 ? s.substring(0, 5) : s;
    }

    /** 状态代码转中文 */
    public static String statusLabel(String status) {
        if (status == null) return "";
        return switch (status) {
            case "pending" -> "待审批";
            case "approved" -> "已通过";
            case "rejected" -> "已驳回";
            default -> status;
        };
    }

    /** 辅助：把 ResultSet 行对象转成便于调试的字符串（暂未使用，保留给测试） */
    static List<String> toStrings(List<Object[]> rows) {
        List<String> out = new ArrayList<>();
        for (Object[] r : rows) out.add(java.util.Arrays.toString(r));
        return out;
    }
}
