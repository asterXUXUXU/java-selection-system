package com.course.selection.ui;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;
import javax.swing.border.Border;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 周课表方框网格：
 *   行 = 时间段（08:00-09:40、10:00-11:40 …，取自 timeslot 表去重后的起止时间）
 *   列 = 星期（周一 ~ 周五 / 周日，按实际排到的最大星期）
 *   每个格子是一个方框：有课显示 课程名 + 教师/教室 + 必修/选修；无课是空白方框。
 *   蓝色方框 = 必修课（无需抢课），橙色方框 = 选修课（容量有限需抢）。
 */
public class TimetableGrid extends JPanel {
    private static final Color REQUIRED_BG = new Color(0xE3EEF9);
    private static final Color REQUIRED_BORDER = new Color(0x7FA8D0);
    private static final Color ELECTIVE_BG = new Color(0xFFF3E0);
    private static final Color ELECTIVE_BORDER = new Color(0xE0A050);
    private static final Color EMPTY_BORDER = new Color(0xD5DDE6);

    /**
     * @param slots   时间段列表（ScheduleDao.slotOptions）：0 slot_id, 1 星期, 2 开始, 3 结束
     * @param entries 课表条目：0 星期, 1 开始, 2 结束, 3 课程编号, 4 课程名称, 5 教师, 6 教室, 7 课程类型
     * @param showTeacher 格子第二行是否显示教师（学生课表显示“教师 · 教室”，教师课表只显示教室）
     */
    public TimetableGrid(List<Object[]> slots, List<Object[]> entries, boolean showTeacher) {
        setLayout(new BorderLayout());
        setBackground(UiTheme.BG);

        // 行：按开始时间去重、升序
        Map<String, String> rowLabels = new LinkedHashMap<>();
        int maxDay = 5;
        for (Object[] s : slots) {
            int day = ((Number) s[1]).intValue();
            if (day >= 1 && day <= 7) maxDay = Math.max(maxDay, day);
            String start = UiTheme.time(s[2]);
            String end = UiTheme.time(s[3]);
            rowLabels.putIfAbsent(start, start + "-" + end);
        }
        List<String> starts = new ArrayList<>(rowLabels.keySet());
        starts.sort(String::compareTo);

        // 条目索引：星期|开始时间 -> 行
        Map<String, Object[]> cell = new LinkedHashMap<>();
        for (Object[] e : entries) {
            cell.put(((Number) e[0]).intValue() + "|" + UiTheme.time(e[1]), e);
        }

        JPanel grid = new JPanel(new GridBagLayout());
        grid.setBackground(UiTheme.BG);
        grid.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        GridBagConstraints gc = new GridBagConstraints();
        gc.fill = GridBagConstraints.BOTH;
        gc.insets = new Insets(4, 4, 4, 4);

        // 表头行
        gc.gridy = 0;
        gc.gridx = 0;
        gc.weightx = 0;
        gc.weighty = 0;
        grid.add(header("时间 \\ 星期", 110, 34), gc);
        for (int d = 1; d <= maxDay; d++) {
            gc.gridx = d;
            gc.weightx = 1;
            grid.add(header(UiTheme.weekday(d), 150, 34), gc);
        }

        // 每个时间段一行
        for (int i = 0; i < starts.size(); i++) {
            gc.gridy = i + 1;
            gc.gridx = 0;
            gc.weightx = 0;
            grid.add(header(rowLabels.get(starts.get(i)), 110, 86), gc);
            for (int d = 1; d <= maxDay; d++) {
                gc.gridx = d;
                gc.weightx = 1;
                grid.add(box(cell.get(d + "|" + starts.get(i)), showTeacher), gc);
            }
        }

        JScrollPane scroll = new JScrollPane(grid);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);

        JLabel legend = new JLabel("蓝色方框 = 必修课（无需抢课）    橙色方框 = 选修课（容量有限需抢）    空白方框 = 该时段无课"
                + "    共 " + entries.size() + " 门课");
        legend.setFont(new java.awt.Font("微软雅黑", java.awt.Font.PLAIN, 12));
        legend.setForeground(Color.DARK_GRAY);
        legend.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        add(legend, BorderLayout.SOUTH);
    }

    private static JLabel header(String text, int width, int height) {
        JLabel label = new JLabel(text, SwingConstants.CENTER);
        label.setOpaque(true);
        label.setBackground(new Color(0xE8EEF6));
        label.setForeground(UiTheme.PRIMARY);
        label.setFont(UiTheme.FONT_BOLD);
        label.setPreferredSize(new Dimension(width, height));
        label.setBorder(BorderFactory.createLineBorder(new Color(0xC5D2E0)));
        return label;
    }

    private static JPanel box(Object[] e, boolean showTeacher) {
        JPanel p = new JPanel(new BorderLayout());
        p.setPreferredSize(new Dimension(150, 86));
        if (e == null) {
            p.setBackground(Color.WHITE);
            p.setBorder(BorderFactory.createLineBorder(EMPTY_BORDER));
            return p;
        }
        boolean required = "REQUIRED".equals(String.valueOf(e[7]));
        Color bg = required ? REQUIRED_BG : ELECTIVE_BG;
        Border line = BorderFactory.createLineBorder(required ? REQUIRED_BORDER : ELECTIVE_BORDER, 1);
        p.setBackground(bg);
        p.setBorder(BorderFactory.createCompoundBorder(line, BorderFactory.createEmptyBorder(4, 4, 4, 4)));

        String second = showTeacher ? e[5] + " · " + e[6] : String.valueOf(e[6]);
        String tag = required ? "必修" : "选修";
        JLabel label = new JLabel("<html><div style='text-align:center'><b>" + escape(String.valueOf(e[4]))
                + "</b><br><span style='font-size:9px;color:#444444'>" + escape(second)
                + "</span><br><span style='font-size:9px;color:#1F4E79'>" + tag + "</span></div></html>",
                SwingConstants.CENTER);
        label.setFont(UiTheme.FONT);
        p.add(label, BorderLayout.CENTER);
        return p;
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
