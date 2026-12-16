package com.course.selection.ui;

import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import java.awt.BorderLayout;

/** 模块 2：基础数据管理。六个页签复用同一个 CrudPanel，各自传入查询与增删改 SQL */
public class BaseDataPanel extends JPanel {
    public BaseDataPanel() {
        setLayout(new BorderLayout());
        JTabbedPane tabs = new JTabbedPane();

        tabs.addTab("院系", new CrudPanel(
                "SELECT dept_id, name FROM dept ORDER BY dept_id",
                new String[]{"院系编号", "院系名称"},
                "INSERT INTO dept (name) VALUES (?)",
                "UPDATE dept SET name = ? WHERE dept_id = ?",
                "DELETE FROM dept WHERE dept_id = ?",
                true));

        tabs.addTab("学生", new CrudPanel(
                "SELECT student_id, name, dept_id, grade FROM student ORDER BY student_id",
                new String[]{"学号", "姓名", "院系编号", "年级"},
                "INSERT INTO student (student_id, name, dept_id, grade) VALUES (?, ?, ?, ?)",
                "UPDATE student SET name = ?, dept_id = ?, grade = ? WHERE student_id = ?",
                "DELETE FROM student WHERE student_id = ?",
                false));

        tabs.addTab("教师", new CrudPanel(
                "SELECT teacher_id, name, dept_id, title FROM teacher ORDER BY teacher_id",
                new String[]{"教师编号", "姓名", "院系编号", "职称"},
                "INSERT INTO teacher (name, dept_id, title) VALUES (?, ?, ?)",
                "UPDATE teacher SET name = ?, dept_id = ?, title = ? WHERE teacher_id = ?",
                "DELETE FROM teacher WHERE teacher_id = ?",
                true));

        tabs.addTab("课程", new CrudPanel(
                "SELECT course_id, name, credits, capacity, teacher_id, dept_id, course_type, term FROM course ORDER BY course_id",
                new String[]{"课程编号", "课程名称", "学分", "容量", "主讲教师编号", "开课院系编号", "课程类型(REQUIRED/ELECTIVE)", "开课学期"},
                "INSERT INTO course (name, credits, capacity, teacher_id, dept_id, course_type, term) VALUES (?, ?, ?, ?, ?, ?, ?)",
                "UPDATE course SET name = ?, credits = ?, capacity = ?, teacher_id = ?, dept_id = ?, course_type = ?, term = ? WHERE course_id = ?",
                "DELETE FROM course WHERE course_id = ?",
                true));

        tabs.addTab("教室", new CrudPanel(
                "SELECT room_id, building, capacity FROM classroom ORDER BY room_id",
                new String[]{"教室编号", "教学楼", "座位数"},
                "INSERT INTO classroom (building, capacity) VALUES (?, ?)",
                "UPDATE classroom SET building = ?, capacity = ? WHERE room_id = ?",
                "DELETE FROM classroom WHERE room_id = ?",
                true));

        tabs.addTab("时间段", new CrudPanel(
                "SELECT slot_id, day_of_week, start_time, end_time FROM timeslot ORDER BY slot_id",
                new String[]{"时间段编号", "星期(1-7)", "开始时间", "结束时间"},
                "INSERT INTO timeslot (day_of_week, start_time, end_time) VALUES (?, ?, ?)",
                "UPDATE timeslot SET day_of_week = ?, start_time = ?, end_time = ? WHERE slot_id = ?",
                "DELETE FROM timeslot WHERE slot_id = ?",
                true));

        add(tabs, BorderLayout.CENTER);
    }
}
