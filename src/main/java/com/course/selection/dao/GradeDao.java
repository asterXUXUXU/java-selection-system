package com.course.selection.dao;

import com.course.selection.db.Db;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

/** 课表与成绩：课表/成绩单查视图，成绩录入直接 UPDATE enrollment（0—100 由 CHECK 约束兜底） */
public final class GradeDao {
    private GradeDao() {
    }

    /** 某课程已选学生及成绩：学号、姓名、成绩 */
    public static List<Object[]> listEnrolledStudents(int courseId) throws SQLException {
        return Db.query("""
                SELECT e.student_id, s.name, e.score
                FROM enrollment e JOIN student s ON s.student_id = e.student_id
                WHERE e.course_id = ? AND e.status = 'enrolled'
                ORDER BY e.student_id
                """, courseId);
    }

    public static int saveScore(String studentId, int courseId, BigDecimal score) throws SQLException {
        return Db.update("""
                UPDATE enrollment SET score = ?
                WHERE student_id = ? AND course_id = ? AND status = 'enrolled'
                """, score, studentId, courseId);
    }

    /** 成绩单：课程编号、课程名称、学分、成绩、是否通过、绩点 */
    public static List<Object[]> transcript(String studentId) throws SQLException {
        return Db.query("""
                SELECT course_id, course_name, credits, score, pass_status, grade_point
                FROM v_transcript
                WHERE student_id = ?
                ORDER BY course_id
                """, studentId);
    }

    /** 课表：星期、开始、结束、课程编号、课程名称、教师、教室 */
    public static List<Object[]> timetable(String studentId) throws SQLException {
        return Db.query("""
                SELECT day_of_week, start_time, end_time, course_id, course_name, teacher_name, building
                FROM v_student_timetable
                WHERE student_id = ?
                ORDER BY day_of_week, start_time, course_id
                """, studentId);
    }

    /** 成绩录入的课程下拉：课程编号、课程名称；teacherId 不为空时只列该教师主讲的课程 */
    public static List<Object[]> courseOptions(Integer teacherId) throws SQLException {
        return Db.query("""
                SELECT course_id, name FROM course
                WHERE (? IS NULL OR teacher_id = ?)
                ORDER BY course_id
                """, teacherId, teacherId);
    }
}
