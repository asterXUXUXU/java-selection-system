package com.course.selection.ui;

import com.course.selection.dao.ScheduleDao;
import com.course.selection.db.DBUtil;
import com.course.selection.model.User;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 模块 3：排课管理。
 * 管理员：新增 / 调整 / 删除排课，全部先做冲突预检（教室 / 教师 / 课程），
 *        冲突时直接列出冲突原因并推荐可用「教室 + 时间段」，选中即自动应用，不用反复试错；
 *        落库仍由 schedule 表的三条唯一约束兜底，出错后 DBUtil 把约束名翻译成中文。
 * 教师：只读本人排课，可用“周课表总览”查看自己的课表（只显示本人排课）。
 */
public class SchedulePanel extends JPanel {
    private final DefaultTableModel model = UiTheme.readOnlyModel(
            "排课编号", "课程编号", "课程名称", "教师", "教室", "星期", "开始", "结束");
    private final JTable table = UiTheme.table(model);
    private final JTextField searchField = new JTextField(12);
    private final JLabel footer = new JLabel(" ");
    /** 教师角色只看自己的排课（teacher_id 过滤）；管理员为 null，看全部并可增删改 */
    private final Integer teacherFilter;

    public SchedulePanel(User user) {
        this.teacherFilter = user.isTeacher() ? Integer.valueOf(user.refId()) : null;
        boolean canEdit = user.isAdmin();
        setLayout(new BorderLayout(8, 8));
        setBackground(UiTheme.BG);
        setBorder(BorderFactory.createEmptyBorder(10, 10, 6, 10));

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        toolbar.add(new JLabel("筛选（课程/教师/教室）："));
        toolbar.add(searchField);
        JButton searchBtn = new JButton("查询");
        JButton refreshBtn = new JButton("刷新");
        JButton timetableBtn = new JButton("周课表总览");
        searchBtn.addActionListener(e -> refresh());
        searchField.addActionListener(e -> refresh());
        refreshBtn.addActionListener(e -> refresh());
        timetableBtn.addActionListener(e -> openTimetable());
        toolbar.add(searchBtn);
        if (canEdit) {
            // 只有管理员能排课/调课/删排课；教师只能查看自己的排课
            JButton addBtn = new JButton("新增排课");
            JButton editBtn = new JButton("调整排课");
            JButton delBtn = new JButton("删除排课");
            addBtn.addActionListener(e -> openAddDialog());
            editBtn.addActionListener(e -> openEditDialog());
            delBtn.addActionListener(e -> onDelete());
            toolbar.add(addBtn);
            toolbar.add(editBtn);
            toolbar.add(delBtn);
        }
        toolbar.add(timetableBtn);
        toolbar.add(refreshBtn);

        add(toolbar, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        footer.setBorder(BorderFactory.createEmptyBorder(0, 4, 2, 4));
        add(footer, BorderLayout.SOUTH);
        refresh();
    }

    public void refresh() {
        try {
            List<Object[]> rows = ScheduleDao.list(searchField.getText(), teacherFilter);
            for (Object[] r : rows) {
                r[5] = UiTheme.weekday(((Number) r[5]).intValue());
            }
            UiTheme.fill(model, rows);
            if (teacherFilter != null) {
                footer.setText("共 " + rows.size() + " 条我的排课（只读；新增排课请到「排课申请」提交，由管理员审批）");
            } else {
                footer.setText("共 " + rows.size() + " 条排课 · 同一教室 / 同一课程 / 同一教师在同一时间段只能有一条"
                        + "（数据库三条唯一约束；新增与调整会先做冲突预检并推荐可用时段）");
            }
        } catch (SQLException e) {
            UiTheme.error(this, DBUtil.friendlyMessage(e));
        }
    }

    /** 新增排课：无冲突直接写入；有冲突则列出原因并推荐可用「教室 + 时间段」，选中即自动排课 */
    private void openAddDialog() {
        try {
            List<Object[]> courses = ScheduleDao.courseOptions();
            List<Object[]> rooms = ScheduleDao.roomOptions();
            List<Object[]> slots = ScheduleDao.slotOptions();
            if (courses.isEmpty() || rooms.isEmpty() || slots.isEmpty()) {
                UiTheme.info(this, "请先在基础数据中维护课程、教室、时间段");
                return;
            }
            JComboBox<String> courseBox = new JComboBox<>();
            for (Object[] r : courses) {
                courseBox.addItem(r[0] + " " + r[1] + "（" + r[3] + "）");
            }
            JComboBox<String> roomBox = new JComboBox<>();
            for (Object[] r : rooms) {
                roomBox.addItem(r[0] + " " + r[1] + "（" + r[2] + "座）");
            }
            JComboBox<String> slotBox = new JComboBox<>();
            for (Object[] r : slots) {
                slotBox.addItem(r[0] + " " + UiTheme.weekday(((Number) r[1]).intValue())
                        + " " + UiTheme.time(r[2]) + "-" + UiTheme.time(r[3]));
            }
            JPanel form = new JPanel(new GridLayout(3, 2, 8, 8));
            form.add(new JLabel("课程（自动带出主讲教师）："));
            form.add(courseBox);
            form.add(new JLabel("教室："));
            form.add(roomBox);
            form.add(new JLabel("时间段："));
            form.add(slotBox);

            int result = JOptionPane.showConfirmDialog(this, form, "新增排课",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) return;

            Object[] c = courses.get(courseBox.getSelectedIndex());
            Object[] r = rooms.get(roomBox.getSelectedIndex());
            Object[] s = slots.get(slotBox.getSelectedIndex());
            int courseId = ((Number) c[0]).intValue();
            int teacherId = ((Number) c[2]).intValue();
            int roomId = ((Number) r[0]).intValue();
            int slotId = ((Number) s[0]).intValue();

            String conflict = ScheduleDao.findConflict(courseId, teacherId, roomId, slotId, null);
            if (conflict != null) {
                int[] picked = pickRecommended(courseId, teacherId, null, conflict, "排课冲突 · 可用时段推荐");
                if (picked == null) return;
                roomId = picked[0];
                slotId = picked[1];
            }
            ScheduleDao.insert(courseId, roomId, slotId, teacherId);
            refresh();
            UiTheme.info(this, conflict == null ? "排课成功" : "已按推荐时段排课成功，可在列表中查看");
        } catch (SQLException ex) {
            UiTheme.error(this, DBUtil.friendlyMessage(ex));
        }
    }

    /** 调整排课：选中一条排课后改教室 / 时间段；冲突时同样给出可用时段推荐，选中即自动应用 */
    private void openEditDialog() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            UiTheme.info(this, "请先选中一条排课记录");
            return;
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        int scheduleId = UiTheme.intAt(model, modelRow, 0);
        try {
            List<Object[]> cur = ScheduleDao.findById(scheduleId);
            if (cur.isEmpty()) {
                UiTheme.error(this, "该排课记录已不存在，请刷新后重试");
                refresh();
                return;
            }
            Object[] c = cur.get(0);
            int courseId = ((Number) c[0]).intValue();
            String courseName = String.valueOf(c[1]);
            int teacherId = ((Number) c[2]).intValue();
            int oldRoom = ((Number) c[4]).intValue();
            int oldSlot = ((Number) c[5]).intValue();

            List<Object[]> rooms = ScheduleDao.roomOptions();
            List<Object[]> slots = ScheduleDao.slotOptions();
            JComboBox<String> roomBox = new JComboBox<>();
            int roomIdx = 0;
            for (int i = 0; i < rooms.size(); i++) {
                Object[] r = rooms.get(i);
                roomBox.addItem(r[0] + " " + r[1] + "（" + r[2] + "座）");
                if (((Number) r[0]).intValue() == oldRoom) roomIdx = i;
            }
            JComboBox<String> slotBox = new JComboBox<>();
            int slotIdx = 0;
            for (int i = 0; i < slots.size(); i++) {
                Object[] s = slots.get(i);
                slotBox.addItem(s[0] + " " + UiTheme.weekday(((Number) s[1]).intValue())
                        + " " + UiTheme.time(s[2]) + "-" + UiTheme.time(s[3]));
                if (((Number) s[0]).intValue() == oldSlot) slotIdx = i;
            }
            roomBox.setSelectedIndex(roomIdx);
            slotBox.setSelectedIndex(slotIdx);

            JPanel form = new JPanel(new GridLayout(3, 2, 8, 8));
            form.add(new JLabel("课程（与主讲教师绑定，不可改）："));
            form.add(new JLabel(courseName + "（" + c[3] + "）"));
            form.add(new JLabel("新教室："));
            form.add(roomBox);
            form.add(new JLabel("新时间段："));
            form.add(slotBox);

            int result = JOptionPane.showConfirmDialog(this, form, "调整排课（排课编号 " + scheduleId + "）",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) return;

            Object[] r = rooms.get(roomBox.getSelectedIndex());
            Object[] s = slots.get(slotBox.getSelectedIndex());
            int newRoom = ((Number) r[0]).intValue();
            int newSlot = ((Number) s[0]).intValue();
            if (newRoom == oldRoom && newSlot == oldSlot) {
                UiTheme.info(this, "教室和时间段都没有变化");
                return;
            }

            String conflict = ScheduleDao.findConflict(courseId, teacherId, newRoom, newSlot, scheduleId);
            if (conflict != null) {
                int[] picked = pickRecommended(courseId, teacherId, scheduleId, conflict, "调课冲突 · 可用时段推荐");
                if (picked == null) return;
                newRoom = picked[0];
                newSlot = picked[1];
            }
            ScheduleDao.update(scheduleId, newRoom, newSlot, teacherId);
            refresh();
            UiTheme.info(this, conflict == null ? "排课调整成功" : "已按推荐时段调整排课成功，可在列表中查看");
        } catch (SQLException ex) {
            UiTheme.error(this, DBUtil.friendlyMessage(ex));
        }
    }

    /**
     * 冲突时弹窗：先说明冲突原因，再列出最多 5 个可用「教室 + 时间段」组合。
     * 返回选中的 {教室编号, 时间段编号}；用户取消或没有可用组合时返回 null。
     */
    private int[] pickRecommended(int courseId, int teacherId, Integer excludeScheduleId,
                                  String conflict, String title) throws SQLException {
        List<Object[]> free = ScheduleDao.suggestFree(courseId, teacherId, excludeScheduleId, 5);
        if (free.isEmpty()) {
            UiTheme.error(this, conflict + "\n当前没有可用备选时段，请先在基础数据中维护教室 / 时间段");
            return null;
        }
        String[] options = new String[free.size() + 1];
        StringBuilder sb = new StringBuilder("当前安排存在冲突：\n").append(conflict)
                .append("\n\n请直接选择下面的可用「教室 + 时间段」（选中即自动应用）：");
        for (int i = 0; i < free.size(); i++) {
            Object[] f = free.get(i);
            options[i] = UiTheme.weekday(((Number) f[3]).intValue()) + " " + UiTheme.time(f[4])
                    + "-" + UiTheme.time(f[5]) + " " + f[1] + "（教室编号 " + f[0] + "）";
            sb.append("\n  ").append(i + 1).append(". ").append(options[i]);
        }
        options[free.size()] = "取消";
        int pick = JOptionPane.showOptionDialog(this, sb.toString(), title,
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
        if (pick < 0 || pick >= free.size()) return null;
        Object[] f = free.get(pick);
        return new int[]{((Number) f[0]).intValue(), ((Number) f[2]).intValue()};
    }

    /** 删除排课：若该课程已有学生选课，先提示影响范围（学生课表将不再显示该课程） */
    private void onDelete() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            UiTheme.info(this, "请先选中一条排课记录");
            return;
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        int scheduleId = UiTheme.intAt(model, modelRow, 0);
        int courseId = UiTheme.intAt(model, modelRow, 1);
        try {
            int enrolled = ScheduleDao.enrolledCount(courseId);
            String warn = enrolled > 0
                    ? "\n该课程当前有 " + enrolled + " 名学生已选课：删除排课后，学生课表（v_student_timetable）"
                    + "将不再显示该课程，已选记录本身保留。\n"
                    : "";
            int confirm = JOptionPane.showConfirmDialog(this, "确定删除这条排课吗？" + warn, "确认删除",
                    JOptionPane.YES_NO_OPTION);
            if (confirm != JOptionPane.YES_OPTION) return;
            ScheduleDao.delete(scheduleId);
            refresh();
            footer.setText("删除排课成功");
        } catch (SQLException ex) {
            UiTheme.error(this, DBUtil.friendlyMessage(ex));
        }
    }

    /** 周课表总览：行 = 时间段，列 = 教室，格子显示“课程 / 教师”，空白即该教室该时段空闲 */
    private void openTimetable() {
        try {
            List<Object[]> slots = ScheduleDao.slotOptions();
            List<Object[]> rooms = ScheduleDao.roomOptions();
            List<Object[]> rows = ScheduleDao.timetableRows(teacherFilter);
            Map<String, String> cell = new HashMap<>();
            for (Object[] r : rows) {
                cell.put(r[0] + "-" + r[4], r[6] + " / " + r[7]);
            }
            String[] cols = new String[rooms.size() + 1];
            cols[0] = "时间段 \\ 教室";
            for (int i = 0; i < rooms.size(); i++) {
                cols[i + 1] = String.valueOf(rooms.get(i)[1]);
            }
            DefaultTableModel matrix = UiTheme.readOnlyModel(cols);
            for (Object[] s : slots) {
                Object[] line = new Object[rooms.size() + 1];
                line[0] = UiTheme.weekday(((Number) s[1]).intValue())
                        + " " + UiTheme.time(s[2]) + "-" + UiTheme.time(s[3]);
                for (int i = 0; i < rooms.size(); i++) {
                    String v = cell.get(s[0] + "-" + rooms.get(i)[0]);
                    line[i + 1] = v == null ? "" : v;
                }
                matrix.addRow(line);
            }
            JTable grid = new JTable(matrix) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return false;
                }
            };
            grid.setRowHeight(40);
            grid.getTableHeader().setReorderingAllowed(false);
            grid.setFont(UiTheme.FONT);
            grid.getColumnModel().getColumn(0).setPreferredWidth(150);
            for (int i = 1; i < cols.length; i++) {
                grid.getColumnModel().getColumn(i).setPreferredWidth(170);
            }
            grid.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
                @Override
                public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                               boolean hasFocus, int row, int column) {
                    Component comp = super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column);
                    if (!isSelected) {
                        boolean occupied = column > 0 && value != null && !value.toString().isEmpty();
                        comp.setBackground(occupied ? new Color(0xE3EEF9) : Color.WHITE);
                        comp.setForeground(occupied ? UiTheme.PRIMARY : Color.DARK_GRAY);
                        comp.setFont(occupied ? UiTheme.FONT_BOLD : UiTheme.FONT);
                    }
                    setHorizontalAlignment(SwingConstants.CENTER);
                    return comp;
                }
            });

            JLabel legend = new JLabel("共 " + rows.size() + " 条排课 · 蓝色格 = 该教室在该时段已被占用，空白 = 空闲（排课申请可选）");
            legend.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));

            JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this),
                    teacherFilter == null ? "周课表总览（全部教室）" : "周课表总览（仅我的排课）",
                    Dialog.ModalityType.APPLICATION_MODAL);
            dialog.setLayout(new BorderLayout());
            dialog.add(new JScrollPane(grid), BorderLayout.CENTER);
            dialog.add(legend, BorderLayout.SOUTH);
            dialog.setSize(900, 440);
            dialog.setLocationRelativeTo(this);
            dialog.setVisible(true);
        } catch (SQLException e) {
            UiTheme.error(this, DBUtil.friendlyMessage(e));
        }
    }
}
