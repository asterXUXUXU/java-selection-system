package com.course.selection.ui;

import com.course.selection.dao.ScheduleDao;
import com.course.selection.db.DBUtil;
import com.course.selection.model.User;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.sql.SQLException;
import java.util.List;

/**
 * 模块 3：排课管理。
 * 新增排课只做 INSERT，冲突判断完全交给 schedule 表的三条唯一约束：
 *   uk_schedule_room_slot / uk_schedule_course_slot / uk_schedule_teacher_slot，
 * 出错后 DBUtil 把约束名翻译成“教室/课程/教师时间冲突”。
 */
public class SchedulePanel extends JPanel {
    private final DefaultTableModel model = UiTheme.readOnlyModel(
            "排课编号", "课程编号", "课程名称", "教师", "教室", "星期", "开始", "结束");
    private final JTable table = UiTheme.table(model);
    private final JTextField searchField = new JTextField(12);
    private final JLabel footer = new JLabel(" ");
    /** 教师角色只看自己的排课（teacher_id 过滤）；管理员为 null，看全部并可增删 */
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
        searchBtn.addActionListener(e -> refresh());
        searchField.addActionListener(e -> refresh());
        refreshBtn.addActionListener(e -> refresh());
        toolbar.add(searchBtn);
        if (canEdit) {
            // 只有管理员能排课/删排课；教师只能查看自己的排课
            JButton addBtn = new JButton("新增排课");
            JButton delBtn = new JButton("删除排课");
            addBtn.addActionListener(e -> openAddDialog());
            delBtn.addActionListener(e -> onDelete());
            toolbar.add(addBtn);
            toolbar.add(delBtn);
        }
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
                footer.setText("共 " + rows.size() + " 条排课 · 同一教室 / 同一课程 / 同一教师在同一时间段只能有一条（数据库三条唯一约束）");
            }
        } catch (SQLException e) {
            UiTheme.error(this, DBUtil.friendlyMessage(e));
        }
    }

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
            ScheduleDao.insert(((Number) c[0]).intValue(), ((Number) r[0]).intValue(),
                    ((Number) s[0]).intValue(), ((Number) c[2]).intValue());
            refresh();
            UiTheme.info(this, "排课成功");
        } catch (SQLException ex) {
            UiTheme.error(this, DBUtil.friendlyMessage(ex));
        }
    }

    private void onDelete() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            UiTheme.info(this, "请先选中一条排课记录");
            return;
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        int confirm = JOptionPane.showConfirmDialog(this, "确定删除这条排课吗？", "确认删除",
                JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;
        try {
            ScheduleDao.delete(UiTheme.intAt(model, modelRow, 0));
            refresh();
            footer.setText("删除排课成功");
        } catch (SQLException ex) {
            UiTheme.error(this, DBUtil.friendlyMessage(ex));
        }
    }
}
