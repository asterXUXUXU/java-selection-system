package com.course.selection.dao;

import com.course.selection.db.Db;

import java.sql.SQLException;
import java.util.List;

/**
 * 选课 / 退课 / 候补：
 * 业务规则全部在数据库存储过程 sp_enroll / sp_drop / sp_waitlist 里，
 * Java 只用 CallableStatement 调用，不重复写“满员/重复/冲突/先修”的判断。
 */
public final class EnrollDao {
    private EnrollDao() {
    }

    /**
     * 课程列表（选课中心）：课程基本信息 + 余量 + 上课时间地点 + 先修课 + 当前学生的状态
     * 列：0 course_id, 1 course_name, 2 credits, 3 capacity, 4 enrolled_count, 5 waitlist_count,
     *     6 remaining, 7 teacher_name, 8 schedule_text, 9 prereq_text, 10 my_status, 11 in_waitlist
     */
    public static List<Object[]> listCourses(String studentId, String keyword) throws SQLException {
        String like = "%" + (keyword == null ? "" : keyword.trim()) + "%";
        return Db.query("""
                SELECT v.course_id, v.course_name, v.credits, v.capacity, v.enrolled_count, v.waitlist_count,
                       v.remaining, v.teacher_name, v.schedule_text, v.prereq_text,
                       COALESCE((SELECT e.status FROM enrollment e
                                  WHERE e.student_id = ? AND e.course_id = v.course_id), 'none') AS my_status,
                       (SELECT COUNT(*) FROM waitlist w
                         WHERE w.student_id = ? AND w.course_id = v.course_id) AS in_waitlist
                FROM v_course_overview v
                WHERE v.course_name LIKE ?
                ORDER BY v.course_id
                """, studentId, studentId, like);
    }

    public static void enroll(String studentId, int courseId) throws SQLException {
        Db.call("{CALL sp_enroll(?, ?)}", studentId, courseId);
    }

    public static void drop(String studentId, int courseId) throws SQLException {
        Db.call("{CALL sp_drop(?, ?)}", studentId, courseId);
    }

    public static void waitlist(String studentId, int courseId, int priority) throws SQLException {
        Db.call("{CALL sp_waitlist(?, ?, ?)}", studentId, courseId, priority);
    }

    /** 我的选课：课程编号、课程名称、状态、成绩、选课时间 */
    public static List<Object[]> myEnrollments(String studentId) throws SQLException {
        return Db.query("""
                SELECT e.course_id, c.name, e.status, e.score, e.enroll_time
                FROM enrollment e JOIN course c ON c.course_id = e.course_id
                WHERE e.student_id = ?
                ORDER BY e.status, e.course_id
                """, studentId);
    }

    /** 全部候补队列（按课程、优先级、加入时间排序，便于观察退课递补） */
    public static List<Object[]> allWaitlist() throws SQLException {
        return Db.query("""
                SELECT w.course_id, c.name, w.student_id, s.name, w.priority, w.join_time
                FROM waitlist w
                JOIN course c ON c.course_id = w.course_id
                JOIN student s ON s.student_id = w.student_id
                ORDER BY w.course_id, w.priority, w.join_time, w.wait_id
                """);
    }
}
