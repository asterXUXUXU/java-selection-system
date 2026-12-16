package com.course.selection.dao;

import com.course.selection.db.Db;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;

/**
 * 选课 / 退课 / 候补 / 选课开放时间 / 学期上课任务：
 * 业务规则全部在数据库层（sp_enroll / sp_drop / sp_waitlist + enroll_window + 视图），
 * Java 只用 CallableStatement 调用，不重复写“满员/重复/冲突/先修/选课时间”的判断。
 *
 * 选课规则：
 *  - 必修课（REQUIRED）：不需要抢，不检查容量、不受选课开放时间限制，可直接选或“确认必修课”批量选上；
 *  - 选修课（ELECTIVE）：需要在管理员发布的选课开放时间内选课，容量有限、满员可候补。
 */
public final class EnrollDao {
    private EnrollDao() {
    }

    /** 课程列表（全部类型） */
    public static List<Object[]> listCourses(String studentId, String keyword) throws SQLException {
        return listCourses(studentId, keyword, "");
    }

    /**
     * 课程列表（选课中心）：课程信息 + 类型（必修/选修）+ 余量 + 上课时间地点 + 先修课 + 当前学生状态。
     * courseType 为空查全部；"REQUIRED" 只查必修；"ELECTIVE" 只查选修。
     * 列：0 course_id, 1 course_name, 2 course_type, 3 credits, 4 capacity, 5 enrolled_count,
     *     6 waitlist_count, 7 remaining, 8 teacher_name, 9 schedule_text, 10 prereq_text,
     *     11 my_status, 12 in_waitlist, 13 term
     */
    public static List<Object[]> listCourses(String studentId, String keyword, String courseType) throws SQLException {
        String like = "%" + (keyword == null ? "" : keyword.trim()) + "%";
        String type = courseType == null ? "" : courseType.trim();
        return Db.query("""
                SELECT v.course_id, v.course_name, v.course_type, v.credits, v.capacity,
                       v.enrolled_count, v.waitlist_count, v.remaining, v.teacher_name,
                       v.schedule_text, v.prereq_text,
                       COALESCE((SELECT e.status FROM enrollment e
                                  WHERE e.student_id = ? AND e.course_id = v.course_id), 'none') AS my_status,
                       (SELECT COUNT(*) FROM waitlist w
                         WHERE w.student_id = ? AND w.course_id = v.course_id) AS in_waitlist,
                       v.term
                FROM v_course_overview v
                WHERE v.course_name LIKE ?
                  AND (? = '' OR v.course_type = ?)
                ORDER BY FIELD(v.course_type, 'REQUIRED', 'ELECTIVE'), v.course_id
                """, studentId, studentId, like, type, type);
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

    // ------------------------------------------------------------
    // 选课开放时间（管理员按学期发布）
    // ------------------------------------------------------------

    /**
     * 当前优先展示的选课窗口：
     * 0 term, 1 start_time, 2 end_time, 3 is_open, 4 in_window（1=当前正在开放时段内）, 5 note
     * 排序：正在开放中的优先，其次按学期倒序；没有发布过返回 null。
     */
    public static Object[] currentWindow() throws SQLException {
        List<Object[]> rows = Db.query("""
                SELECT term, start_time, end_time, is_open,
                       (is_open = 1 AND NOW() BETWEEN start_time AND end_time) AS in_window,
                       note
                FROM enroll_window
                ORDER BY (is_open = 1 AND NOW() BETWEEN start_time AND end_time) DESC, term DESC
                LIMIT 1
                """);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 全部选课窗口：0 term, 1 start_time, 2 end_time, 3 is_open, 4 状态文字, 5 note, 6 updated_at */
    public static List<Object[]> windows() throws SQLException {
        return Db.query("""
                SELECT term, start_time, end_time, is_open,
                       CASE WHEN is_open = 0 THEN '已关闭'
                            WHEN NOW() < start_time THEN '未开始'
                            WHEN NOW() > end_time THEN '已结束'
                            ELSE '开放中' END AS state,
                       note, updated_at
                FROM enroll_window
                ORDER BY term DESC
                """);
    }

    /**
     * 发布 / 更新某学期的选课时间（同一学期重复发布则覆盖）。
     * 时间先后由数据库 CHECK 约束 chk_enroll_window_time 兜底。
     */
    public static void saveWindow(String term, Timestamp start, Timestamp end, boolean open, String note)
            throws SQLException {
        Db.update("""
                INSERT INTO enroll_window (term, start_time, end_time, is_open, note)
                VALUES (?, ?, ?, ?, ?) AS nv
                ON DUPLICATE KEY UPDATE start_time = nv.start_time, end_time = nv.end_time,
                                        is_open = nv.is_open, note = nv.note
                """, term.trim(), start, end, open ? 1 : 0, note == null ? "" : note.trim());
    }

    // ------------------------------------------------------------
    // 学期上课任务
    // ------------------------------------------------------------

    /** 所有出现过的学期（课程 + 选课窗口），倒序 */
    public static List<Object[]> terms() throws SQLException {
        return Db.query("""
                SELECT term FROM course
                UNION
                SELECT term FROM enroll_window
                ORDER BY term DESC
                """);
    }

    /**
     * 某学生某学期的上课任务（查视图 v_semester_task）：
     * 0 course_id, 1 course_name, 2 course_type, 3 credits, 4 capacity,
     * 5 enrolled_count, 6 my_status（enrolled/dropped/none）, 7 score
     * 排序：必修在前，选修在后，同类型按课程编号。
     */
    public static List<Object[]> semesterTasks(String studentId, String term) throws SQLException {
        return Db.query("""
                SELECT course_id, course_name, course_type, credits, capacity,
                       enrolled_count, my_status, score
                FROM v_semester_task
                WHERE student_id = ? AND term = ?
                ORDER BY FIELD(course_type, 'REQUIRED', 'ELECTIVE'), course_id
                """, studentId, term);
    }
}
