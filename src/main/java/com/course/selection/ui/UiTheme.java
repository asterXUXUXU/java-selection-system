package com.course.selection.ui;

import javax.swing.JButton;
import javax.swing.JOptionPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.sql.Time;
import java.sql.Timestamp;
import java.util.List;

/** 统一的字体、颜色、表格模型与提示框，保证六个模块界面风格一致 */
public final class UiTheme {
    public static final Color PRIMARY = new Color(0x1F4E79);
    public static final Color BG = new Color(0xF5F7FA);
    public static final Font FONT = new Font("微软雅黑", Font.PLAIN, 14);
    public static final Font FONT_BOLD = new Font("微软雅黑", Font.BOLD, 14);
    public static final Font TITLE = new Font("微软雅黑", Font.BOLD, 22);

    private UiTheme() {
    }

    public static void apply() {
        UIManager.put("Label.font", FONT);
        UIManager.put("Button.font", FONT);
        UIManager.put("TextField.font", FONT);
        UIManager.put("PasswordField.font", FONT);
        UIManager.put("ComboBox.font", FONT);
        UIManager.put("Table.font", FONT);
        UIManager.put("TableHeader.font", FONT_BOLD);
        UIManager.put("TabbedPane.font", FONT);
        UIManager.put("Spinner.font", FONT);
        UIManager.put("OptionPane.messageFont", FONT);
        UIManager.put("OptionPane.buttonFont", FONT);
        UIManager.put("TitledBorder.font", FONT_BOLD);
    }

    /**
     * 主按钮（深蓝底白字）。
     * 注意：Windows 外观下 JButton 会忽略 setBackground，直接把前景设成白色会变成
     * “白字+浅灰底”导致文字看不见；因此关闭 LAF 自带填充，自己画圆角背景再交给
     * super.paintComponent 只画文字与图标，保证任何系统外观下都可见。
     */
    public static JButton primaryButton(String text) {
        JButton b = new JButton(text) {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                javax.swing.ButtonModel m = getModel();
                Color fill = m.isPressed() ? new Color(0x173C5E)
                        : m.isRollover() ? new Color(0x2A639A) : PRIMARY;
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setOpaque(false);
        b.setForeground(Color.WHITE);
        b.setFont(FONT_BOLD);
        b.setFocusPainted(false);
        b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        b.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 18, 6, 18));
        return b;
    }

    /** 只读表格模型（所有模块统一，编辑走弹窗/按钮，避免误改单元格） */
    public static DefaultTableModel readOnlyModel(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    public static JTable table(DefaultTableModel model) {
        JTable t = new JTable(model);
        t.setRowHeight(26);
        t.setAutoCreateRowSorter(true);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.setFillsViewportHeight(true);
        t.getTableHeader().setReorderingAllowed(false);
        return t;
    }

    /** 用查询结果刷新表格（值统一经 display() 转成适合展示的字符串） */
    public static void fill(DefaultTableModel model, List<Object[]> rows) {
        model.setRowCount(0);
        for (Object[] row : rows) {
            Object[] cells = new Object[row.length];
            for (int i = 0; i < row.length; i++) {
                cells[i] = display(row[i]);
            }
            model.addRow(cells);
        }
    }

    /**
     * 取表格单元格的整数值。
     * 注意：表格里存的是 display() 转过的字符串（如 "5"），不能直接 (Number) 强转，
     * 否则会抛 ClassCastException；这里统一用字符串解析，兼容两种类型。
     */
    public static int intAt(DefaultTableModel model, int row, int col) {
        Object v = model.getValueAt(row, col);
        if (v instanceof Number n) return n.intValue();
        String s = v == null ? "" : v.toString().trim();
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("第 " + (row + 1) + " 行不是有效的编号：" + s);
        }
    }

    /**
     * 读取布尔标记（如 TINYINT(1) 字段或 `is_open = 1 AND ...` 表达式）。
     * MySQL 驱动对 TINYINT(1) 会返回 Boolean、对表达式返回 Long，不能直接 (Number) 强转。
     */
    public static boolean flag(Object v) {
        if (v == null) return false;
        if (v instanceof Boolean b) return b;
        if (v instanceof Number n) return n.intValue() != 0;
        String s = v.toString().trim();
        return "1".equals(s) || "true".equalsIgnoreCase(s) || "是".equals(s);
    }

    public static Object display(Object v) {
        if (v == null) return "";
        if (v instanceof Time t) return time(t);
        if (v instanceof Timestamp ts) {
            String s = ts.toString();
            return s.length() >= 19 ? s.substring(0, 19) : s;
        }
        if (v instanceof java.time.LocalDateTime ldt) {
            return ldt.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        }
        return String.valueOf(v);
    }

    public static String time(Object v) {
        if (v == null) return "";
        String s = v.toString();
        return s.length() >= 5 ? s.substring(0, 5) : s;
    }

    public static String weekday(int day) {
        return switch (day) {
            case 1 -> "周一";
            case 2 -> "周二";
            case 3 -> "周三";
            case 4 -> "周四";
            case 5 -> "周五";
            case 6 -> "周六";
            case 7 -> "周日";
            default -> "周" + day;
        };
    }

    public static void info(Component parent, String msg) {
        JOptionPane.showMessageDialog(parent, msg, "提示", JOptionPane.INFORMATION_MESSAGE);
    }

    public static void error(Component parent, String msg) {
        JOptionPane.showMessageDialog(parent, msg, "操作失败", JOptionPane.ERROR_MESSAGE);
    }
}
