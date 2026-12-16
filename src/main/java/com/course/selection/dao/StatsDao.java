package com.course.selection.dao;

import com.course.selection.db.Db;

import java.sql.SQLException;
import java.util.List;

/** 统计报表：热门课程复用视图 v_hot_courses，其余用条件聚合/分组统计 */
public final class StatsDao {
    private StatsDao() {
    }

    /** 热门课程 Top N：课程编号、课程名称、已选、候补、容量、名次（RANK 窗口函数） */
    public static List<Object[]> hotCourses(int limit) throws SQLException {
        return Db.query("""
                SELECT course_id, course_name, enrolled_count, waitlist_count, capacity, hot_rank
                FROM v_hot_courses
                ORDER BY hot_rank, course_id
                LIMIT ?
                """, limit);
    }

    /** 选课率分档：档位、课程数 */
    public static List<Object[]> enrollRateBands() throws SQLException {
        return Db.query("""
                SELECT band, COUNT(*) AS course_count FROM (
                  SELECT CASE
                           WHEN cs.enrolled_count / c.capacity < 0.3 THEN 'A 低于30%'
                           WHEN cs.enrolled_count / c.capacity < 0.6 THEN 'B 30%-60%'
                           WHEN cs.enrolled_count / c.capacity < 0.9 THEN 'C 60%-90%'
                           ELSE 'D 90%及以上'
                         END AS band
                  FROM course c JOIN course_stats cs ON cs.course_id = c.course_id
                ) t
                GROUP BY band
                ORDER BY band
                """);
    }

    /** 教师工作量：教师编号、姓名、开课数、选课总人数 */
    public static List<Object[]> teacherWorkload() throws SQLException {
        return Db.query("""
                SELECT t.teacher_id, t.name, COUNT(DISTINCT c.course_id) AS course_count,
                       COALESCE(SUM(cs.enrolled_count), 0) AS total_enrolled
                FROM teacher t
                LEFT JOIN course c ON c.teacher_id = t.teacher_id
                LEFT JOIN course_stats cs ON cs.course_id = c.course_id
                GROUP BY t.teacher_id, t.name
                ORDER BY total_enrolled DESC, t.teacher_id
                """);
    }

    /** 教室利用率：教室编号、教学楼、座位数、已排时段数、总时段数、利用率(%) */
    public static List<Object[]> roomUsage() throws SQLException {
        return Db.query("""
                SELECT r.room_id, r.building, r.capacity,
                       COUNT(s.schedule_id) AS used_slots,
                       (SELECT COUNT(*) FROM timeslot) AS total_slots,
                       ROUND(COUNT(s.schedule_id) / (SELECT COUNT(*) FROM timeslot) * 100, 1) AS usage_pct
                FROM classroom r
                LEFT JOIN schedule s ON s.room_id = r.room_id
                GROUP BY r.room_id, r.building, r.capacity
                ORDER BY r.room_id
                """);
    }

    /** 总览：学生数、教师数、课程数、排课数、已选记录数、候补人数 */
    public static Object[] overview() throws SQLException {
        List<Object[]> rows = Db.query("""
                SELECT (SELECT COUNT(*) FROM student),
                       (SELECT COUNT(*) FROM teacher),
                       (SELECT COUNT(*) FROM course),
                       (SELECT COUNT(*) FROM schedule),
                       (SELECT COUNT(*) FROM enrollment WHERE status = 'enrolled'),
                       (SELECT COUNT(*) FROM waitlist)
                """);
        return rows.get(0);
    }
}
