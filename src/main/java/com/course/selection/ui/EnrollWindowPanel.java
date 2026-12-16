package com.course.selection.ui;

import com.course.selection.dao.EnrollDao;
import com.course.selection.db.DBUtil;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 选课时间发布（仅管理员）：
 * 按学期发布 / 更新选课开放时间（开始时间、结束时间、是否开放、说明）。
 * 规则：只有选修课需要在开放时段内抢课；必修课不设名额竞争，不受该时间限制。
 * 时间先后由数据库 CHECK 约束 chk_enroll_window_time 兜底，重复发布同一学期会覆盖更新。
 */
public class EnrollWindowPanel extends JPanel {
    private final Runnable onChanged;
    private final JTextField termField = new JTextField("2026-2027-1", 10);
    private final JTextField startField = new JTextField("2026-09-01 00:00:00", 16);
    private final JTextField endField = new JTextField("2027-01-31 23:59:59", 16);
    private final JTextField noteField = new JTextField(20);
    private final JCheckBox openBox = new JCheckBox("发布并开放选课", true);
    private final DefaultTableModel model = UiTheme.readOnlyModel(
            "学期", "开始时间", "结束时间", "状态", "说明", "更新时间");
    private final JTable table = UiTheme.table(model);
    private final JLabel footer = new JLabel(" ");

    public EnrollWindowPanel(Runnable onChanged) {
        this.onChanged = onChanged;
        setLayout(new BorderLayout(8, 8));
        setBackground(UiTheme.BG);
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel form = new JPanel(new GridLayout(2, 1));
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        row1.add(new JLabel("学期："));
        row1.add(termField);
        row1.add(new JLabel("  开始时间："));
        row1.add(startField);
        row1.add(new JLabel("  结束时间："));
        row1.add(endField);
        row1.add(openBox);

        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        row2.add(new JLabel("说明："));
        row2.add(noteField);
        JButton publishBtn = UiTheme.primaryButton("发布 / 更新选课时间");
        publishBtn.addActionListener(e -> publish());
        row2.add(publishBtn);
        JButton refreshBtn = new JButton("刷新");
        refreshBtn.addActionListener(e -> load());
        row2.add(refreshBtn);

        form.add(row1);
        form.add(row2);
        add(form, BorderLayout.NORTH);

        add(new JScrollPane(table), BorderLayout.CENTER);
        footer.setText("时间格式：yyyy-MM-dd HH:mm:ss（如 2026-09-01 00:00:00）。"
                + "仅选修课受开放时间限制；必修课无需抢课、不受限制。选中表格一行可回填修改。");
        footer.setForeground(java.awt.Color.DARK_GRAY);
        footer.setBorder(BorderFactory.createEmptyBorder(0, 6, 2, 6));
        add(footer, BorderLayout.SOUTH);

        table.getSelectionModel().addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;
            int viewRow = table.getSelectedRow();
            if (viewRow < 0) return;
            int r = table.convertRowIndexToModel(viewRow);
            termField.setText(String.valueOf(model.getValueAt(r, 0)));
            startField.setText(String.valueOf(model.getValueAt(r, 1)));
            endField.setText(String.valueOf(model.getValueAt(r, 2)));
            openBox.setSelected("开放中".equals(String.valueOf(model.getValueAt(r, 3)))
                    || "未开始".equals(String.valueOf(model.getValueAt(r, 3)))
                    || "已结束".equals(String.valueOf(model.getValueAt(r, 3))));
            Object note = model.getValueAt(r, 4);
            noteField.setText(note == null ? "" : note.toString());
        });

        load();
    }

    private void load() {
        try {
            List<Object[]> rows = EnrollDao.windows();
            java.util.List<Object[]> view = new java.util.ArrayList<>();
            // DAO 列：0 term, 1 start, 2 end, 3 is_open, 4 状态文字, 5 note, 6 updated_at
            // 表格列：学期、开始时间、结束时间、状态、说明、更新时间
            for (Object[] r : rows) {
                view.add(new Object[]{r[0], r[1], r[2], r[4], r[5], r[6]});
            }
            UiTheme.fill(model, view);
        } catch (SQLException e) {
            UiTheme.error(this, DBUtil.friendlyMessage(e));
        }
    }

    private void publish() {
        String term = termField.getText().trim();
        if (term.isEmpty()) {
            UiTheme.error(this, "请填写学期，如 2026-2027-1");
            return;
        }
        Timestamp start = parseTime(startField.getText());
        Timestamp end = parseTime(endField.getText());
        if (start == null || end == null) {
            UiTheme.error(this, "时间格式不正确，请按 yyyy-MM-dd HH:mm:ss 填写（如 2026-09-01 00:00:00）");
            return;
        }
        if (!end.after(start)) {
            UiTheme.error(this, "结束时间必须晚于开始时间");
            return;
        }
        try {
            EnrollDao.saveWindow(term, start, end, openBox.isSelected(), noteField.getText());
            load();
            if (onChanged != null) onChanged.run();
            UiTheme.info(this, "选课时间已发布 / 更新：学期 " + term
                    + (openBox.isSelected() ? "（已开放）" : "（未开放）"));
        } catch (SQLException e) {
            UiTheme.error(this, DBUtil.friendlyMessage(e));
        }
    }

    private static Timestamp parseTime(String text) {
        String t = text == null ? "" : text.trim().replace('T', ' ');
        for (String pattern : new String[]{"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm"}) {
            try {
                LocalDateTime ldt = LocalDateTime.parse(t, DateTimeFormatter.ofPattern(pattern));
                return Timestamp.valueOf(ldt);
            } catch (Exception ignored) {
                // try next pattern
            }
        }
        return null;
    }
}
