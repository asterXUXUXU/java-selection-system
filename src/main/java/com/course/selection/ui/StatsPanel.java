package com.course.selection.ui;

import com.course.selection.dao.StatsDao;
import com.course.selection.db.DBUtil;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.sql.SQLException;
import java.util.List;

/** 模块 6：统计报表。四个子页签都是只读表格，数据来自 v_hot_courses 与分组统计 SQL */
public class StatsPanel extends JPanel {
    @FunctionalInterface
    interface Query {
        List<Object[]> run() throws SQLException;
    }

    private final JLabel summary = new JLabel(" ");

    public StatsPanel() {
        setLayout(new BorderLayout(8, 8));
        setBackground(UiTheme.BG);
        summary.setFont(UiTheme.FONT_BOLD);
        summary.setBorder(BorderFactory.createEmptyBorder(10, 12, 4, 12));
        add(summary, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("热门课程 Top N", buildHotTab());
        tabs.addTab("选课率分档", buildTableTab(
                new String[]{"选课率档位", "课程数"}, StatsDao::enrollRateBands));
        tabs.addTab("教师工作量", buildTableTab(
                new String[]{"教师编号", "教师姓名", "开课数", "选课总人数"}, StatsDao::teacherWorkload));
        tabs.addTab("教室利用率", buildTableTab(
                new String[]{"教室编号", "教学楼", "座位数", "已排时段", "总时段", "利用率(%)"}, StatsDao::roomUsage));
        add(tabs, BorderLayout.CENTER);

        loadSummary();
    }

    private void loadSummary() {
        try {
            Object[] o = StatsDao.overview();
            summary.setText("学生 " + o[0] + " 人 · 教师 " + o[1] + " 人 · 课程 " + o[2] + " 门 · 排课 "
                    + o[3] + " 条 · 已选 " + o[4] + " 人次 · 候补 " + o[5] + " 人");
        } catch (SQLException e) {
            UiTheme.error(this, DBUtil.friendlyMessage(e));
        }
    }

    /** 热门课程：查询视图 v_hot_courses，Top N 用 LIMIT，名次由 RANK() 计算 */
    private JPanel buildHotTab() {
        DefaultTableModel model = UiTheme.readOnlyModel(
                "课程编号", "课程名称", "已选人数", "候补人数", "容量", "热门名次");
        JTable table = UiTheme.table(model);
        JComboBox<String> topBox = new JComboBox<>(new String[]{"5", "10", "20", "50"});
        topBox.setSelectedItem("10");
        JButton refreshBtn = new JButton("刷新");

        Runnable load = () -> {
            try {
                int limit = Integer.parseInt((String) topBox.getSelectedItem());
                UiTheme.fill(model, StatsDao.hotCourses(limit));
            } catch (SQLException e) {
                UiTheme.error(this, DBUtil.friendlyMessage(e));
            }
        };
        topBox.addActionListener(e -> load.run());
        refreshBtn.addActionListener(e -> load.run());

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.add(new JLabel("显示前 N 名："));
        top.add(topBox);
        top.add(refreshBtn);
        top.add(new JLabel("  名次由视图中的 RANK() 窗口函数计算，并列同名次、后续跳号"));

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        load.run();
        return panel;
    }

    private JPanel buildTableTab(String[] columns, Query query) {
        DefaultTableModel model = UiTheme.readOnlyModel(columns);
        JTable table = UiTheme.table(model);
        JButton refreshBtn = new JButton("刷新");

        Runnable load = () -> {
            try {
                UiTheme.fill(model, query.run());
            } catch (SQLException e) {
                UiTheme.error(this, DBUtil.friendlyMessage(e));
            }
        };
        refreshBtn.addActionListener(e -> load.run());

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.add(refreshBtn);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        load.run();
        return panel;
    }
}
