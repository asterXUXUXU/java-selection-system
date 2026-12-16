package com.course.selection.ui;

import com.course.selection.dao.EnrollDao;
import com.course.selection.db.DBUtil;
import com.course.selection.model.User;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.sql.SQLException;
import java.util.List;

/**
 * 模块 4：选课 / 退课 / 候补（核心联动）。
 * 三个操作分别调用数据库存储过程 sp_enroll / sp_drop / sp_waitlist，
 * 成功刷新列表；失败把存储过程 SIGNAL 的中文原因（课程已满、时间冲突、先修课未通过……）直接弹出来。
 */
public class EnrollPanel extends JPanel {
    private final JTextField studentField = new JTextField(11);
    private final JTextField searchField = new JTextField(10);
    private final JSpinner prioritySpinner = new JSpinner(new SpinnerNumberModel(1, 1, 3, 1));

    private final DefaultTableModel courseModel = UiTheme.readOnlyModel(
            "编号", "课程名称", "学分", "容量", "已选", "候补", "余量", "教师", "上课时间地点", "先修课", "我的状态", "候补中");
    private final JTable courseTable = UiTheme.table(courseModel);

    private final DefaultTableModel myModel = UiTheme.readOnlyModel("课程编号", "课程名称", "状态", "成绩", "选课时间");
    private final JTable myTable = UiTheme.table(myModel);

    private final DefaultTableModel waitModel = UiTheme.readOnlyModel(
            "课程编号", "课程名称", "候补学号", "姓名", "优先级", "加入时间");
    private final JTable waitTable = UiTheme.table(waitModel);

    private final JLabel statusLabel = new JLabel(" ");

    public EnrollPanel(User user) {
        // 列宽：上课时间地点内容较长，默认 75px 会被截断成“周1 08:00-…”
        courseTable.getColumnModel().getColumn(8).setPreferredWidth(170);
        courseTable.getColumnModel().getColumn(1).setPreferredWidth(110);
        setLayout(new BorderLayout(8, 8));
        setBackground(UiTheme.BG);
        setBorder(BorderFactory.createEmptyBorder(10, 10, 6, 10));

        if (user.refId() != null) {
            studentField.setText(user.refId());
        } else {
            studentField.setText("2025000001");
        }
        if (user.isStudent()) {
            studentField.setEditable(false);
        }

        JPanel top = new JPanel(new GridLayout(2, 1));
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        row1.add(new JLabel("学生学号："));
        row1.add(studentField);
        JButton refreshBtn = new JButton("刷新");
        refreshBtn.addActionListener(e -> refresh());
        row1.add(refreshBtn);
        row1.add(new JLabel("  搜索课程："));
        row1.add(searchField);
        JButton searchBtn = new JButton("查询");
        searchBtn.addActionListener(e -> refresh());
        searchField.addActionListener(e -> refresh());
        row1.add(searchBtn);

        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        JButton enrollBtn = UiTheme.primaryButton("选 课");
        JButton dropBtn = new JButton("退 课");
        JButton waitBtn = new JButton("加入候补");
        enrollBtn.addActionListener(e -> doEnroll());
        dropBtn.addActionListener(e -> doDrop());
        waitBtn.addActionListener(e -> doWaitlist());
        row2.add(enrollBtn);
        row2.add(dropBtn);
        row2.add(new JLabel("候补优先级："));
        row2.add(prioritySpinner);
        row2.add(waitBtn);

        top.add(row1);
        top.add(row2);
        add(top, BorderLayout.NORTH);

        // 下方两个页签：学生登录时就是“我”的选课；管理员/教师登录时是上方“学生学号”那一位的选课明细
        JTabbedPane bottomTabs = new JTabbedPane();
        if (user.isStudent()) {
            bottomTabs.addTab("我的选课", new JScrollPane(myTable));
        } else {
            bottomTabs.addTab("当前学号选课明细", new JScrollPane(myTable));
        }
        bottomTabs.addTab("候补队列（全部课程）", new JScrollPane(waitTable));

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                new JScrollPane(courseTable), bottomTabs);
        split.setResizeWeight(0.62);
        add(split, BorderLayout.CENTER);

        statusLabel.setBorder(BorderFactory.createEmptyBorder(0, 4, 2, 4));
        add(statusLabel, BorderLayout.SOUTH);
        refresh();
    }

    public void refresh() {
        String sid = studentField.getText().trim();
        try {
            List<Object[]> courses = EnrollDao.listCourses(sid, searchField.getText());
            for (Object[] r : courses) {
                String status = String.valueOf(r[10]);
                r[10] = switch (status) {
                    case "enrolled" -> "已选";
                    case "dropped" -> "已退";
                    default -> "未选";
                };
                r[11] = ((Number) r[11]).intValue() > 0 ? "是" : "";
            }
            UiTheme.fill(courseModel, courses);
            UiTheme.fill(myModel, EnrollDao.myEnrollments(sid));
            UiTheme.fill(waitModel, EnrollDao.allWaitlist());
            statusLabel.setText("课程 " + courses.size() + " 门 · 先在上表选中一门课，再点选课/退课/加入候补");
        } catch (Exception e) {
            showError(msgOf(e));
        }
    }

    private boolean checkStudentId() {
        String sid = studentField.getText().trim();
        if (!sid.matches("\\d{10}")) {
            showError("学号必须是 10 位数字");
            return false;
        }
        return true;
    }

    private Integer selectedCourseId() {
        int viewRow = courseTable.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = courseTable.convertRowIndexToModel(viewRow);
        return UiTheme.intAt(courseModel, modelRow, 0);
    }

    private String selectedCourseName() {
        int viewRow = courseTable.getSelectedRow();
        if (viewRow < 0) return "";
        int modelRow = courseTable.convertRowIndexToModel(viewRow);
        return String.valueOf(courseModel.getValueAt(modelRow, 1));
    }

    private void doEnroll() {
        if (!checkStudentId()) return;
        Integer courseId = selectedCourseId();
        if (courseId == null) {
            showError("请先在课程列表选中一门课");
            return;
        }
        try {
            EnrollDao.enroll(studentField.getText().trim(), courseId);
            refresh();
            showOk("选课成功：" + selectedCourseName());
        } catch (Exception e) {
            showError(msgOf(e));
        }
    }

    private void doDrop() {
        if (!checkStudentId()) return;
        Integer courseId = selectedCourseId();
        if (courseId == null) {
            showError("请先在课程列表选中要退的课");
            return;
        }
        try {
            EnrollDao.drop(studentField.getText().trim(), courseId);
            refresh();
            showOk("退课成功：" + selectedCourseName() + "（如有候补，队首已自动递补）");
        } catch (Exception e) {
            showError(msgOf(e));
        }
    }

    private void doWaitlist() {
        if (!checkStudentId()) return;
        Integer courseId = selectedCourseId();
        if (courseId == null) {
            showError("请先在课程列表选中要候补的课");
            return;
        }
        try {
            int priority = ((Number) prioritySpinner.getValue()).intValue();
            EnrollDao.waitlist(studentField.getText().trim(), courseId, priority);
            refresh();
            showOk("已加入候补：" + selectedCourseName());
        } catch (Exception e) {
            showError(msgOf(e));
        }
    }

    /** 把 SQL 异常翻译成中文；其它运行时异常也弹出来，避免点了按钮毫无反应 */
    private static String msgOf(Exception e) {
        if (e instanceof SQLException se) return DBUtil.friendlyMessage(se);
        String m = e.getMessage();
        return "系统异常：" + (m == null ? e.getClass().getSimpleName() : m);
    }

    private void showOk(String msg) {
        statusLabel.setForeground(new Color(0x1E7E34));
        statusLabel.setText(msg);
        UiTheme.info(this, msg);
    }

    private void showError(String msg) {
        statusLabel.setForeground(new Color(0xC0392B));
        statusLabel.setText("操作失败：" + msg);
        UiTheme.error(this, msg);
    }
}
