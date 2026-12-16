package com.course.selection.ui;

import com.course.selection.dao.EnrollDao;
import com.course.selection.db.DBUtil;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 本学期上课任务：按学期列出“必修课（应修、无需抢）+ 选修课（可选、需抢）”及选课状态。
 * 支持“确认本学期必修课”：把尚未选的必修课逐门调用 sp_enroll 选上，
 * 时间冲突 / 先修课未通过等失败原因由数据库返回并逐条汇报。
 */
public class SemesterTaskPanel extends JPanel {
    private final Supplier<String> studentIdSupplier;
    private final JComboBox<String> termBox = new JComboBox<>();
    private final DefaultTableModel model = UiTheme.readOnlyModel(
            "课程编号", "课程名称", "类型", "学分", "已选人数", "容量", "我的状态", "成绩");
    private final JTable table = UiTheme.table(model);
    private final JLabel summary = new JLabel(" ");
    private final JLabel studentLabel = new JLabel("学号：-");
    private boolean loadingTerms = false;

    public SemesterTaskPanel(Supplier<String> studentIdSupplier) {
        this.studentIdSupplier = studentIdSupplier;
        setLayout(new BorderLayout(8, 8));
        setBackground(UiTheme.BG);
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        studentLabel.setFont(UiTheme.FONT_BOLD);
        // 固定宽度，避免文本从“学号：-”变长后按旧首选宽度被截断
        studentLabel.setPreferredSize(new java.awt.Dimension(150, 26));
        top.add(studentLabel);
        top.add(new JLabel("  学期："));
        top.add(termBox);
        JButton refreshBtn = new JButton("刷新任务");
        refreshBtn.addActionListener(e -> refresh());
        top.add(refreshBtn);
        JButton confirmBtn = UiTheme.primaryButton("确认本学期必修课");
        confirmBtn.addActionListener(e -> confirmRequired());
        top.add(confirmBtn);
        add(top, BorderLayout.NORTH);

        add(new JScrollPane(table), BorderLayout.CENTER);
        summary.setFont(UiTheme.FONT_BOLD);
        summary.setBorder(BorderFactory.createEmptyBorder(4, 6, 2, 6));
        add(summary, BorderLayout.SOUTH);

        termBox.addActionListener(e -> {
            if (!loadingTerms) loadTasks();
        });
        refresh();
    }

    /** 重新读取学期列表并刷新当前学期的任务 */
    public void refresh() {
        String sid = studentIdSupplier.get();
        studentLabel.setText("学号：" + (sid == null || sid.isEmpty() ? "-" : sid));
        studentLabel.revalidate();
        try {
            List<Object[]> terms = EnrollDao.terms();
            String old = (String) termBox.getSelectedItem();
            loadingTerms = true;
            termBox.removeAllItems();
            for (Object[] t : terms) termBox.addItem(String.valueOf(t[0]));
            if (old != null && terms.stream().anyMatch(t -> old.equals(String.valueOf(t[0])))) {
                termBox.setSelectedItem(old);
            }
            loadingTerms = false;
            if (termBox.getItemCount() == 0) {
                model.setRowCount(0);
                summary.setText("暂无课程数据，请先在基础数据中维护课程");
                return;
            }
        } catch (SQLException e) {
            loadingTerms = false;
            UiTheme.error(this, DBUtil.friendlyMessage(e));
            return;
        }
        loadTasks();
    }

    private void loadTasks() {
        String sid = studentIdSupplier.get();
        String term = (String) termBox.getSelectedItem();
        if (term == null) return;
        try {
            List<Object[]> rows = EnrollDao.semesterTasks(sid, term);
            int reqTotal = 0, reqDone = 0, elecTotal = 0, elecDone = 0;
            double creditsEnrolled = 0, creditsPassed = 0;
            for (Object[] r : rows) {
                boolean required = "REQUIRED".equals(String.valueOf(r[2]));
                String status = String.valueOf(r[6]);
                r[2] = required ? "必修" : "选修";
                r[6] = switch (status) {
                    case "enrolled" -> "已选";
                    case "dropped" -> "已退";
                    default -> "未选";
                };
                if (required) {
                    reqTotal++;
                    if ("enrolled".equals(status)) reqDone++;
                    r[5] = "不限";
                } else {
                    elecTotal++;
                    if ("enrolled".equals(status)) elecDone++;
                }
                if ("enrolled".equals(status)) {
                    double cr = r[3] == null ? 0 : ((Number) r[3]).doubleValue();
                    creditsEnrolled += cr;
                    if (r[7] != null && ((Number) r[7]).doubleValue() >= 60) creditsPassed += cr;
                }
            }
            UiTheme.fill(model, rows);
            summary.setText(String.format(
                    "必修 %d 门（已选 %d） · 选修 %d 门（已选 %d） · 本学期已选学分 %.1f · 已通过（≥60 分）学分 %.1f",
                    reqTotal, reqDone, elecTotal, elecDone, creditsEnrolled, creditsPassed));
        } catch (SQLException e) {
            UiTheme.error(this, DBUtil.friendlyMessage(e));
        }
    }

    /** 一键确认本学期必修课：逐门调用 sp_enroll，失败的课程把数据库给的中文原因原样列出 */
    private void confirmRequired() {
        String sid = studentIdSupplier.get();
        String term = (String) termBox.getSelectedItem();
        if (term == null) return;
        if (sid == null || !sid.matches("\\d{10}")) {
            UiTheme.error(this, "学号必须是 10 位数字");
            return;
        }
        try {
            List<Object[]> rows = EnrollDao.semesterTasks(sid, term);
            List<String> ok = new ArrayList<>();
            List<String> fail = new ArrayList<>();
            for (Object[] r : rows) {
                if (!"REQUIRED".equals(String.valueOf(r[2]))) continue;
                if ("enrolled".equals(String.valueOf(r[6]))) continue;
                String name = String.valueOf(r[1]);
                int courseId = ((Number) r[0]).intValue();
                try {
                    EnrollDao.enroll(sid, courseId);
                    ok.add(name);
                } catch (SQLException e) {
                    fail.add(name + "（" + DBUtil.friendlyMessage(e) + "）");
                }
            }
            loadTasks();
            if (ok.isEmpty() && fail.isEmpty()) {
                UiTheme.info(this, "本学期必修课已全部选上，无需确认");
                return;
            }
            StringBuilder sb = new StringBuilder();
            if (!ok.isEmpty()) {
                sb.append("已选上必修课 ").append(ok.size()).append(" 门：").append(String.join("、", ok));
            }
            if (!fail.isEmpty()) {
                if (sb.length() > 0) sb.append("\n\n");
                sb.append("未能选上 ").append(fail.size()).append(" 门：\n").append(String.join("\n", fail));
            }
            UiTheme.info(this, sb.toString());
        } catch (SQLException e) {
            UiTheme.error(this, DBUtil.friendlyMessage(e));
        }
    }
}
