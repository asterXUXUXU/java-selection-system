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

    /**
     * 冲突检测：检查教室、教师、课程在目标时间段是否已被 schedule 占用。
     * 返回 null 表示无冲突；否则返回具体冲突说明（含冲突课程/教师/教室/时段）。
     */
    public static String findConflict(int courseId, int teacherId, int roomId, int slotId) throws SQLException {
        List<Object[]> rows = Db.query("""
                SELECT s.room_id, s.teacher_id, s.course_id, c.name, t.name, rm.building,
                       ts.day_of_week, ts.start_time, ts.end_time
                FROM schedule s
                JOIN course c ON c.course_id = s.course_id
                JOIN teacher t ON t.teacher_id = s.teacher_id
                JOIN classroom rm ON rm.room_id = s.room_id
                JOIN timeslot ts ON ts.slot_id = s.slot_id
                WHERE s.slot_id = ? AND (s.room_id = ? OR s.teacher_id = ? OR s.course_id = ?)
                ORDER BY s.schedule_id
                LIMIT 1
                """, slotId, roomId, teacherId, courseId);
        if (rows.isEmpty()) return null;
        Object[] r = rows.get(0);
        String slotText = slotLabel(((Number) r[6]).intValue(), r[7], r[8]);
        String occupied = "《" + r[3] + "》" + r[4] + "老师 " + r[5] + " " + slotText;
        if (((Number) r[0]).intValue() == roomId) {
            return "教室时间冲突：" + ((String) r[5]) + " 在 " + slotText + " 已有课 " + occupied;
        }
        if (((Number) r[1]).intValue() == teacherId) {
            return "教师时间冲突：" + r[4] + " 老师在 " + slotText + " 已有课 " + occupied;
        }
        return "课程时间冲突：《" + r[3] + "》在 " + slotText + " 已有排课（" + r[5] + "）";
    }

    /**
     * 可用时段推荐：找出该课程（连同其主讲教师）在哪些「教室 + 时间段」组合下没有冲突。
     * 返回列：0 教室编号, 1 教学楼, 2 时间段编号, 3 星期, 4 开始, 5 结束
     */
    public static List<Object[]> suggestFree(int courseId, int teacherId, int limit) throws SQLException {
        return Db.query("""
                SELECT rm.room_id, rm.building, ts.slot_id, ts.day_of_week, ts.start_time, ts.end_time
                FROM classroom rm CROSS JOIN timeslot ts
                WHERE NOT EXISTS (
                    SELECT 1 FROM schedule s
                    WHERE s.slot_id = ts.slot_id
                      AND (s.room_id = rm.room_id OR s.teacher_id = ? OR s.course_id = ?)
                )
                ORDER BY ts.day_of_week, ts.start_time, rm.room_id
                LIMIT ?
                """, teacherId, courseId, limit);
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
