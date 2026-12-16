package com.course.selection.dao;

import com.course.selection.db.Db;

import java.sql.SQLException;
import java.util.List;

/** 排课管理：查询视图 v_schedule_detail，新增/删除 schedule 表；冲突由数据库唯一约束拦截 */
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

    public static void insert(int courseId, int roomId, int slotId, int teacherId) throws SQLException {
        Db.update("INSERT INTO schedule (course_id, room_id, slot_id, teacher_id) VALUES (?, ?, ?, ?)",
                courseId, roomId, slotId, teacherId);
    }

    public static int delete(int scheduleId) throws SQLException {
        return Db.update("DELETE FROM schedule WHERE schedule_id = ?", scheduleId);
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
}
