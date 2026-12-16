package com.course.selection.dao;

import com.course.selection.db.Db;

import java.sql.SQLException;
import java.util.List;

/**
 * 排课管理：查询视图 v_schedule_detail，新增/调整/删除 schedule 表。
 * 冲突检测（同一教室 / 同一教师 / 同一课程在同一时段）只做“提前告知 + 推荐可用时段”，
 * 最终兜底仍是 schedule 表的三条 UNIQUE 约束：uk_schedule_room_slot / course / teacher。
 */
public final class ScheduleDao {
    private ScheduleDao() {
    }

    /** 排课列表：排课编号、课程编号、课程名称、教师、教室、星期、开始、结束（全部教师） */
    public static List<Object[]> list(String keyword) throws SQLException {
        return list(keyword, null);
    }

    /**
     * 排课列表，teacherId 不为空时只返回该教师自己的排课（教师角色只能看自己的课）。
     * 参数为 null 时 ? IS NULL 成立，等价于不过滤。
     */
    public static List<Object[]> list(String keyword, Integer teacherId) throws SQLException {
        String like = "%" + (keyword == null ? "" : keyword.trim()) + "%";
        return Db.query("""
                SELECT schedule_id, course_id, course_name, teacher_name, building,
                       day_of_week, start_time, end_time
                FROM v_schedule_detail
                WHERE (course_name LIKE ? OR teacher_name LIKE ? OR building LIKE ?)
                  AND (? IS NULL OR teacher_id = ?)
                ORDER BY day_of_week, start_time, schedule_id
                """, like, like, like, teacherId, teacherId);
    }

    /** 单条排课（调整排课弹窗预填）：0 课程编号, 1 课程名称, 2 教师编号, 3 教师姓名, 4 教室编号, 5 时间段编号 */
    public static List<Object[]> findById(int scheduleId) throws SQLException {
        return Db.query("""
                SELECT course_id, course_name, teacher_id, teacher_name, room_id, slot_id
                FROM v_schedule_detail
                WHERE schedule_id = ?
                """, scheduleId);
    }

    public static void insert(int courseId, int roomId, int slotId, int teacherId) throws SQLException {
        Db.update("INSERT INTO schedule (course_id, room_id, slot_id, teacher_id) VALUES (?, ?, ?, ?)",
                courseId, roomId, slotId, teacherId);
    }

    /** 调整排课：只改教室与时间段（课程与主讲教师绑定，不在这里改），冲突仍由唯一约束兜底 */
    public static int update(int scheduleId, int roomId, int slotId, int teacherId) throws SQLException {
        return Db.update("UPDATE schedule SET room_id = ?, slot_id = ?, teacher_id = ? WHERE schedule_id = ?",
                roomId, slotId, teacherId, scheduleId);
    }

    public static int delete(int scheduleId) throws SQLException {
        return Db.update("DELETE FROM schedule WHERE schedule_id = ?", scheduleId);
    }

    /** 该课程当前已选人数：删除排课前提示影响范围 */
    public static int enrolledCount(int courseId) throws SQLException {
        List<Object[]> rows = Db.query(
                "SELECT COUNT(*) FROM enrollment WHERE course_id = ? AND status = 'enrolled'", courseId);
        return ((Number) rows.get(0)[0]).intValue();
    }

    /**
     * 冲突检测：目标时段里是否已有排课占用了同一教室 / 同一教师 / 同一课程。
     * excludeScheduleId 不为空时忽略该条排课自身（用于“调整排课”：原来的位置不算与自己冲突）。
     * 返回 null 表示无冲突；否则返回中文冲突说明（含冲突的课程、教师、教室、时段）。
     */
    public static String findConflict(int courseId, int teacherId, int roomId, int slotId,
                                      Integer excludeScheduleId) throws SQLException {
        List<Object[]> rows = Db.query("""
                SELECT s.room_id, s.teacher_id, s.course_id, c.name, t.name, rm.building,
                       ts.day_of_week, ts.start_time, ts.end_time
                FROM schedule s
                JOIN course c ON c.course_id = s.course_id
                JOIN teacher t ON t.teacher_id = s.teacher_id
                JOIN classroom rm ON rm.room_id = s.room_id
                JOIN timeslot ts ON ts.slot_id = s.slot_id
                WHERE s.slot_id = ? AND (s.room_id = ? OR s.teacher_id = ? OR s.course_id = ?)
                  AND (? IS NULL OR s.schedule_id <> ?)
                ORDER BY s.schedule_id
                LIMIT 1
                """, slotId, roomId, teacherId, courseId, excludeScheduleId, excludeScheduleId);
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
     * excludeScheduleId 不为空时忽略该条排课自身（调整排课时原来的位置重新变为可用）。
     * 返回列：0 教室编号, 1 教学楼, 2 时间段编号, 3 星期, 4 开始, 5 结束
     */
    public static List<Object[]> suggestFree(int courseId, int teacherId, Integer excludeScheduleId,
                                             int limit) throws SQLException {
        return Db.query("""
                SELECT rm.room_id, rm.building, ts.slot_id, ts.day_of_week, ts.start_time, ts.end_time
                FROM classroom rm CROSS JOIN timeslot ts
                WHERE NOT EXISTS (
                    SELECT 1 FROM schedule s
                    WHERE s.slot_id = ts.slot_id
                      AND (s.room_id = rm.room_id OR s.teacher_id = ? OR s.course_id = ?)
                      AND (? IS NULL OR s.schedule_id <> ?)
                )
                ORDER BY ts.day_of_week, ts.start_time, rm.room_id
                LIMIT ?
                """, teacherId, courseId, excludeScheduleId, excludeScheduleId, limit);
    }

    /**
     * 周课表矩阵数据：0 时间段编号, 1 星期, 2 开始, 3 结束, 4 教室编号, 5 教学楼, 6 课程名, 7 教师名。
     * teacherId 为空查全部（管理员视角），否则只查该教师（教师视角）。
     */
    public static List<Object[]> timetableRows(Integer teacherId) throws SQLException {
        return Db.query("""
                SELECT s.slot_id, ts.day_of_week, ts.start_time, ts.end_time,
                       s.room_id, r.building, c.name, t.name
                FROM schedule s
                JOIN timeslot ts ON ts.slot_id = s.slot_id
                JOIN classroom r ON r.room_id = s.room_id
                JOIN course c ON c.course_id = s.course_id
                JOIN teacher t ON t.teacher_id = s.teacher_id
                WHERE (? IS NULL OR s.teacher_id = ?)
                ORDER BY ts.day_of_week, ts.start_time, r.room_id
                """, teacherId, teacherId);
    }

    /** 新增排课对话框的下拉数据：课程编号、课程名称、主讲教师编号、主讲教师姓名 */
    public static List<Object[]> courseOptions() throws SQLException {
        return Db.query("""
                SELECT c.course_id, c.name, c.teacher_id, t.name
                FROM course c JOIN teacher t ON t.teacher_id = c.teacher_id
                ORDER BY c.course_id
                """);
    }

    /** 教室下拉：教室编号、教学楼、座位数 */
    public static List<Object[]> roomOptions() throws SQLException {
        return Db.query("SELECT room_id, building, capacity FROM classroom ORDER BY room_id");
    }

    /** 时间段下拉：时间段编号、星期、开始时间、结束时间 */
    public static List<Object[]> slotOptions() throws SQLException {
        return Db.query("SELECT slot_id, day_of_week, start_time, end_time FROM timeslot ORDER BY day_of_week, start_time");
    }

    /** 把 星期 + 起止时间 拼成“周一 08:00-09:40”（冲突说明里用） */
    private static String slotLabel(int day, Object start, Object end) {
        return weekday(day) + " " + hhmm(start) + "-" + hhmm(end);
    }

    private static String weekday(int day) {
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

    private static String hhmm(Object t) {
        if (t == null) return "";
        String s = t.toString();
        return s.length() >= 5 ? s.substring(0, 5) : s;
    }
}
