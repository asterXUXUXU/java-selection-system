package com.course.selection.ui;

import com.course.selection.dao.GradeDao;
import com.course.selection.dao.ScheduleDao;
import com.course.selection.db.DBUtil;
import com.course.selection.model.User;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

/**
 * 模块 5：课表与成绩。
 * 学生看“我的课表”（周课表方框网格：行=时间段、列=星期，蓝框必修 / 橙框选修）与“我的成绩/GPA”；
 * 教师看“我的授课课表”与“成绩录入（我的课程）”；
 * 管理员可查任意学生课表/成绩单，并多一个“成绩录入”页签。
 * 成绩直接 UPDATE enrollment，0—100 由 CHECK 约束 chk_enrollment_score 兜底。
 */
public class GradePanel extends JPanel {
    public GradePanel(User user) {
        setLayout(new BorderLayout());
        setBackground(UiTheme.BG);
        JTabbedPane tabs = new JTabbedPane();
        if (user.isTeacher()) {
            // 教师：只看本人授课课表与本人主讲课程的成绩录入
            tabs.addTab("我的授课课表", new TeacherTimetableTab(Integer.valueOf(user.refId())));
            tabs.addTab("成绩录入（我的课程）", new ScoreEntryTab(Integer.valueOf(user.refId())));
        } else {
            tabs.addTab(user.isStudent() ? "我的课表" : "学生课表", new TimetableTab(user));
            tabs.addTab(user.isStudent() ? "我的成绩 / GPA" : "学生成绩 / GPA", new TranscriptTab(user));
            if (user.isAdmin()) {
                tabs.addTab("成绩录入", new ScoreEntryTab(null));
            }
        }
        add(tabs, BorderLayout.CENTER);
    }

    /** 学生课表：查视图 v_student_timetable，用方框网格按“星期 × 时间段”展示 */
    static class TimetableTab extends JPanel {
        private final JTextField studentField = new JTextField(11);
        private final JPanel gridHolder = new JPanel(new BorderLayout());
        private final JLabel summary = new JLabel(" ");

        TimetableTab(User user) {
            setLayout(new BorderLayout(8, 8));
            setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
            top.add(new JLabel("学号："));
            top.add(studentField);
            if (user.refId() != null) studentField.setText(user.refId());
            if (user.isStudent()) studentField.setEditable(false);
            JButton btn = new JButton("查询课表");
            btn.addActionListener(e -> load());
            top.add(btn);
            add(top, BorderLayout.NORTH);
            add(gridHolder, BorderLayout.CENTER);
            summary.setBorder(BorderFactory.createEmptyBorder(2, 8, 4, 8));
            summary.setForeground(java.awt.Color.DARK_GRAY);
            add(summary, BorderLayout.SOUTH);
            load();
        }

        private void load() {
            String sid = studentField.getText().trim();
            try {
                List<Object[]> rows = GradeDao.timetable(sid);
                List<Object[]> slots = ScheduleDao.slotOptions();
                gridHolder.removeAll();
                gridHolder.add(new TimetableGrid(slots, rows, true), BorderLayout.CENTER);
                gridHolder.revalidate();
                gridHolder.repaint();
                summary.setText("学号 " + sid + " 本学期共 " + rows.size() + " 门课（课表按“星期 × 时间段”方框展示，蓝框=必修，橙框=选修）");
            } catch (SQLException e) {
                UiTheme.error(this, DBUtil.friendlyMessage(e));
            }
        }
    }

    /** 教师授课课表：查本人排课（v_schedule_detail），用方框网格展示 */
    static class TeacherTimetableTab extends JPanel {
        private final JPanel gridHolder = new JPanel(new BorderLayout());
        private final JLabel summary = new JLabel(" ");

        TeacherTimetableTab(int teacherId) {
            setLayout(new BorderLayout(8, 8));
            setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            add(gridHolder, BorderLayout.CENTER);
            summary.setBorder(BorderFactory.createEmptyBorder(2, 8, 4, 8));
            summary.setForeground(java.awt.Color.DARK_GRAY);
            add(summary, BorderLayout.SOUTH);
            load(teacherId);
        }

        private void load(int teacherId) {
            try {
                List<Object[]> rows = GradeDao.teacherTimetable(teacherId);
                List<Object[]> slots = ScheduleDao.slotOptions();
                gridHolder.removeAll();
                gridHolder.add(new TimetableGrid(slots, rows, false), BorderLayout.CENTER);
                gridHolder.revalidate();
                gridHolder.repaint();
                summary.setText("本人共 " + rows.size() + " 条授课排课（课表按“星期 × 时间段”方框展示，蓝框=必修，橙框=选修）");
            } catch (SQLException e) {
                UiTheme.error(this, DBUtil.friendlyMessage(e));
            }
        }
    }

    /** 我的成绩 / GPA：查视图 v_transcript，Java 汇总已修学分、加权平均分、GPA */
    static class TranscriptTab extends JPanel {
        private final DefaultTableModel model = UiTheme.readOnlyModel(
                "课程编号", "课程名称", "学分", "成绩", "是否通过", "绩点");
        private final JTable table = UiTheme.table(model);
        private final JTextField studentField = new JTextField(11);
        private final JLabel summary = new JLabel(" ");

        TranscriptTab(User user) {
            setLayout(new BorderLayout(8, 8));
            setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
            top.add(new JLabel("学号："));
            top.add(studentField);
            if (user.refId() != null) studentField.setText(user.refId());
            if (user.isStudent()) studentField.setEditable(false);
            JButton btn = new JButton("查询成绩单");
            btn.addActionListener(e -> load());
            top.add(btn);
            add(top, BorderLayout.NORTH);
            add(new JScrollPane(table), BorderLayout.CENTER);
            summary.setFont(UiTheme.FONT_BOLD);
            summary.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
            add(summary, BorderLayout.SOUTH);
            load();
        }

        private void load() {
            try {
                List<Object[]> rows = GradeDao.transcript(studentField.getText().trim());
                double credits = 0, passedCredits = 0, scoreWeighted = 0, gpWeighted = 0;
                for (Object[] r : rows) {
                    if (r[3] == null || r[2] == null) continue;
                    double score = ((BigDecimal) r[3]).doubleValue();
                    double credit = ((BigDecimal) r[2]).doubleValue();
                    double gp = r[5] == null ? 0 : ((BigDecimal) r[5]).doubleValue();
                    credits += credit;
                    if (score >= 60) passedCredits += credit;
                    scoreWeighted += score * credit;
                    gpWeighted += gp * credit;
                }
                UiTheme.fill(model, rows);
                String avg = credits == 0 ? "-" : String.format("%.2f", scoreWeighted / credits);
                String gpa = credits == 0 ? "-" : String.format("%.2f", gpWeighted / credits);
                summary.setText(String.format("已修学分（≥60 分）：%.1f · 加权平均分：%s · 平均绩点 GPA：%s（4.0 制）",
                        passedCredits, avg, gpa));
            } catch (SQLException e) {
                UiTheme.error(this, DBUtil.friendlyMessage(e));
            }
        }
    }

    /** 成绩录入（管理员 / 教师）：按课程列出已选学生，选中后录入 0—100 的成绩 */
    static class ScoreEntryTab extends JPanel {
        private final DefaultTableModel model = UiTheme.readOnlyModel("学号", "姓名", "成绩");
        private final JTable table = UiTheme.table(model);
        private final JComboBox<String> courseBox = new JComboBox<>();
        private final JTextField scoreField = new JTextField(6);
        private final JLabel footer = new JLabel(" ");
        private List<Object[]> courses = List.of();
        /** 教师角色只列自己主讲的课程；管理员为 null（全部课程） */
        private final Integer teacherId;

        ScoreEntryTab(Integer teacherId) {
            this.teacherId = teacherId;
            setLayout(new BorderLayout(8, 8));
            setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
            top.add(new JLabel("课程："));
            top.add(courseBox);
            JButton loadBtn = new JButton("查询选课学生");
            loadBtn.addActionListener(e -> load());
            top.add(loadBtn);
            add(top, BorderLayout.NORTH);
            add(new JScrollPane(table), BorderLayout.CENTER);

            JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT));
            bottom.add(new JLabel("选中学生成绩（0—100）："));
            bottom.add(scoreField);
            JButton saveBtn = UiTheme.primaryButton("保存成绩");
            saveBtn.addActionListener(e -> save());
            bottom.add(saveBtn);
            bottom.add(footer);
            add(bottom, BorderLayout.SOUTH);

            table.getSelectionModel().addListSelectionListener(e -> {
                if (e.getValueIsAdjusting()) return;
                int row = table.getSelectedRow();
                if (row < 0) return;
                Object v = model.getValueAt(table.convertRowIndexToModel(row), 2);
                scoreField.setText(v == null ? "" : v.toString());
            });
            loadCourses();
        }

        private void loadCourses() {
            try {
                courses = GradeDao.courseOptions(teacherId);
                courseBox.removeAllItems();
                for (Object[] r : courses) {
                    courseBox.addItem(r[0] + " " + r[1]);
                }
                if (!courses.isEmpty()) load();
            } catch (SQLException e) {
                UiTheme.error(this, DBUtil.friendlyMessage(e));
            }
        }

        private int selectedCourseId() {
            int idx = courseBox.getSelectedIndex();
            if (idx < 0 || idx >= courses.size()) return -1;
            return ((Number) courses.get(idx)[0]).intValue();
        }

        private void load() {
            int cid = selectedCourseId();
            if (cid < 0) return;
            try {
                UiTheme.fill(model, GradeDao.listEnrolledStudents(cid));
                footer.setText("共 " + model.getRowCount() + " 名学生");
            } catch (SQLException e) {
                UiTheme.error(this, DBUtil.friendlyMessage(e));
            }
        }

        private void save() {
            int viewRow = table.getSelectedRow();
            if (viewRow < 0) {
                UiTheme.info(this, "请先选中一名学生");
                return;
            }
            int modelRow = table.convertRowIndexToModel(viewRow);
            String sid = String.valueOf(model.getValueAt(modelRow, 0));
            int cid = selectedCourseId();
            String text = scoreField.getText().trim();
            if (text.isEmpty()) {
                UiTheme.info(this, "请输入成绩（0—100）");
                return;
            }
            try {
                BigDecimal score = new BigDecimal(text);
                GradeDao.saveScore(sid, cid, score);
                load();
                UiTheme.info(this, "成绩已保存：" + sid + " → " + score);
            } catch (NumberFormatException ex) {
                UiTheme.error(this, "成绩必须是数字");
            } catch (SQLException ex) {
                UiTheme.error(this, DBUtil.friendlyMessage(ex));
            }
        }
    }
}
