package com.course.selection.ui;

import com.course.selection.dao.EnrollDao;
import com.course.selection.db.DBUtil;
import com.course.selection.model.User;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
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
 * 三个操作分别调用数据库存储过程 sp_enroll / sp_drop / sp_waitlist，成功刷新列表；
 * 失败把存储过程 SIGNAL 的中文原因（课程已满、时间冲突、先修课未通过、不在选课开放时间内……）直接弹出来。
 *
 * 课程分必修 / 选修：
 *  - 必修课无需抢课（不检查容量、不受选课时间限制），可在“本学期上课任务”里一键确认；
 *  - 选修课容量有限，必须在管理员发布的选课开放时间内抢，满员可加入候补。
 */
public class EnrollPanel extends JPanel {
    private final JTextField studentField = new JTextField(11);
    private final JTextField searchField = new JTextField(10);
    private final JComboBox<String> typeBox = new JComboBox<>(new String[]{"全部类型", "必修课", "选修课"});
    private final JSpinner prioritySpinner = new JSpinner(new SpinnerNumberModel(1, 1, 3, 1));

    private final DefaultTableModel courseModel = UiTheme.readOnlyModel(
            "编号", "课程名称", "类型", "学分", "容量", "已选", "候补", "余量", "教师", "上课时间地点", "先修课", "我的状态", "候补中");
    private final JTable courseTable = UiTheme.table(courseModel);

    private final DefaultTableModel myModel = UiTheme.readOnlyModel("课程编号", "课程名称", "状态", "成绩", "选课时间");
    private final JTable myTable = UiTheme.table(myModel);

    private final DefaultTableModel waitModel = UiTheme.readOnlyModel(
            "课程编号", "课程名称", "候补学号", "姓名", "优先级", "加入时间");
    private final JTable waitTable = UiTheme.table(waitModel);

    private final JLabel windowLabel = new JLabel(" ");
    private final JLabel statusLabel = new JLabel(" ");

    private final SemesterTaskPanel taskPanel;
    private EnrollWindowPanel windowPanel;

    public EnrollPanel(User user) {
        // 列宽：上课时间地点内容较长，默认 75px 会被截断成“周1 08:00-…”
        courseTable.getColumnModel().getColumn(9).setPreferredWidth(170);
        courseTable.getColumnModel().getColumn(1).setPreferredWidth(110);
        courseTable.getColumnModel().getColumn(2).setPreferredWidth(48);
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

        JPanel top = new JPanel(new GridLayout(3, 1));
        // 第 1 行：选课开放时间状态（管理员发布后在这里实时显示）
        JPanel row0 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        windowLabel.setFont(UiTheme.FONT_BOLD);
        row0.add(windowLabel);

        // 第 2 行：学号 + 搜索 + 类型筛选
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
        row1.add(new JLabel("  类型："));
        typeBox.addActionListener(e -> refresh());
        row1.add(typeBox);

        // 第 3 行：操作按钮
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

        top.add(row0);
        top.add(row1);
        top.add(row2);
        add(top, BorderLayout.NORTH);

        // 下方页签：学生看自己的；管理员/教师看上方“学生学号”对应学生，管理员另有“选课时间发布”
        taskPanel = new SemesterTaskPanel(() -> studentField.getText().trim());
        JTabbedPane bottomTabs = new JTabbedPane();
        if (user.isStudent()) {
            bottomTabs.addTab("我的选课", new JScrollPane(myTable));
        } else {
            bottomTabs.addTab("当前学号选课明细", new JScrollPane(myTable));
        }
        bottomTabs.addTab("本学期上课任务", taskPanel);
        bottomTabs.addTab("候补队列（全部课程）", new JScrollPane(waitTable));
        if (user.isAdmin()) {
            windowPanel = new EnrollWindowPanel(this::onWindowChanged);
            bottomTabs.addTab("选课时间发布", windowPanel);
        }

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                new JScrollPane(courseTable), bottomTabs);
        split.setResizeWeight(0.52);
        add(split, BorderLayout.CENTER);

        statusLabel.setBorder(BorderFactory.createEmptyBorder(0, 4, 2, 4));
        add(statusLabel, BorderLayout.SOUTH);
        refresh();
    }

    public void refresh() {
        String sid = studentField.getText().trim();
        String type = switch (typeBox.getSelectedIndex()) {
            case 1 -> "REQUIRED";
            case 2 -> "ELECTIVE";
            default -> "";
        };
        try {
            List<Object[]> courses = EnrollDao.listCourses(sid, searchField.getText(), type);
            for (Object[] r : courses) {
                boolean required = "REQUIRED".equals(String.valueOf(r[2]));
                r[2] = required ? "必修" : "选修";
                if (required) {
                    r[4] = "不限";
                    r[7] = "—";
                }
                String status = String.valueOf(r[11]);
                r[11] = switch (status) {
                    case "enrolled" -> "已选";
                    case "dropped" -> "已退";
                    default -> "未选";
                };
                r[12] = UiTheme.flag(r[12]) ? "是" : "";
            }
            UiTheme.fill(courseModel, courses);
            List<Object[]> mine = EnrollDao.myEnrollments(sid);
            for (Object[] r : mine) {
                r[2] = "enrolled".equals(String.valueOf(r[2])) ? "已选" : "已退";
            }
            UiTheme.fill(myModel, mine);
            UiTheme.fill(waitModel, EnrollDao.allWaitlist());
            refreshWindowLabel();
            taskPanel.refresh();
            statusLabel.setForeground(Color.DARK_GRAY);
            statusLabel.setText("课程 " + courses.size() + " 门 · 先在上表选中一门课，再点选课/退课/加入候补"
                    + "（必修课无需抢课；选修课需在开放时间内选课，满员可候补）");
        } catch (Exception e) {
            showError(msgOf(e));
        }
    }

    private void refreshWindowLabel() {
        try {
            Object[] w = EnrollDao.currentWindow();
            if (w == null) {
                windowLabel.setForeground(new Color(0xC0392B));
                windowLabel.setText("尚未发布选课时间：选修课暂不可选；必修课无需抢课，可直接选课"
                        + "（管理员可在下方「选课时间发布」设置）");
                return;
            }
            String term = String.valueOf(w[0]);
            String start = String.valueOf(UiTheme.display(w[1]));
            String end = String.valueOf(UiTheme.display(w[2]));
            boolean open = UiTheme.flag(w[3]);
            boolean inWindow = UiTheme.flag(w[4]);
            if (inWindow) {
                windowLabel.setForeground(new Color(0x1E7E34));
                windowLabel.setText("当前学期 " + term + " · 选课开放中：" + start + " ~ " + end
                        + "（仅选修课需在此时段内抢课；必修课无需抢课，随时可选）");
            } else {
                windowLabel.setForeground(new Color(0xC0392B));
                String why = !open ? "选课已关闭" : "不在开放时段";
                windowLabel.setText("当前学期 " + term + " · " + why + "（开放时间：" + start + " ~ " + end
                        + "）· 选修课暂不可选，必修课仍可选");
            }
        } catch (SQLException e) {
            windowLabel.setForeground(new Color(0xC0392B));
            windowLabel.setText("读取选课时间失败：" + DBUtil.friendlyMessage(e));
        }
    }

    /** 管理员发布/更新选课时间后：刷新顶部状态、任务页与课程列表 */
    private void onWindowChanged() {
        refreshWindowLabel();
        refresh();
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
