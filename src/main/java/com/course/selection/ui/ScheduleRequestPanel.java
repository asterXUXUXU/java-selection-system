package com.course.selection.ui;

import com.course.selection.dao.ScheduleRequestDao;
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
import java.sql.SQLException;
import java.util.List;

/**
 * 模块：排课申请（教师提交 → 冲突检测 + 可用时段推荐 → 管理员审批 → 生成正式排课）。
 * 教师：选本人课程、教室、时间段提交申请；若冲突，弹窗列明冲突并给出可用时段，选中即自动提交。
 * 管理员：查看全部申请，通过（写 schedule）/ 驳回（写意见）。
 */
public class ScheduleRequestPanel extends JPanel {
    private final User user;
    private final DefaultTableModel model = UiTheme.readOnlyModel(
            "申请编号", "课程", "教师", "教室", "时间段", "申请说明", "状态", "申请时间", "审批人", "审批意见");
    private final JTable table = UiTheme.table(model);
    private final JLabel footer = new JLabel(" ");
    private final JComboBox<String> statusFilter = new JComboBox<>(new String[]{"全部", "待审批", "已通过", "已驳回"});

    private List<Object[]> courses;
    private List<Object[]> rooms;
    private List<Object[]> slots;
    private JComboBox<String> courseBox;
    private JComboBox<String> roomBox;
    private JComboBox<String> slotBox;
    private JTextField reasonField;

    public ScheduleRequestPanel(User user) {
        this.user = user;
        setLayout(new BorderLayout(8, 8));
        setBackground(UiTheme.BG);
        setBorder(BorderFactory.createEmptyBorder(10, 10, 6, 10));

        add(user.isTeacher() ? buildApplyForm() : buildAdminToolbar(), BorderLayout.NORTH);
        int[] widths = {70, 110, 70, 90, 150, 160, 70, 150, 80, 160};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        add(new JScrollPane(table), BorderLayout.CENTER);
        footer.setBorder(BorderFactory.createEmptyBorder(0, 4, 2, 4));
        add(footer, BorderLayout.SOUTH);
        refresh();
    }

    /** 教师：提交申请表单 */
    private JPanel buildApplyForm() {
        JPanel wrap = new JPanel(new BorderLayout(4, 4));
        wrap.setBackground(UiTheme.BG);
        wrap.setBorder(BorderFactory.createTitledBorder(
                "提交排课申请（只列本人主讲课程；若时间冲突，系统会直接给出可用时段推荐）"));
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        row.setBackground(UiTheme.BG);

        courseBox = new JComboBox<>();
        roomBox = new JComboBox<>();
        slotBox = new JComboBox<>();
        reasonField = new JTextField(10);
        try {
            courses = ScheduleRequestDao.myCourses(Integer.valueOf(user.refId()));
            rooms = ScheduleRequestDao.rooms();
            slots = ScheduleRequestDao.slots();
            for (Object[] c : courses) {
                courseBox.addItem(c[0] + " " + c[1] + "（" + c[3] + "）");
            }
            for (Object[] r : rooms) {
                roomBox.addItem(r[0] + " " + r[1] + "（" + r[2] + "座）");
            }
            for (Object[] s : slots) {
                slotBox.addItem(s[0] + " " + UiTheme.weekday(((Number) s[1]).intValue())
                        + " " + UiTheme.time(s[2]) + "-" + UiTheme.time(s[3]));
            }
        } catch (SQLException e) {
            row.add(new JLabel("加载失败：" + msg(e)));
        }
        row.add(new JLabel("课程："));
        row.add(courseBox);
        row.add(new JLabel("教室："));
        row.add(roomBox);
        row.add(new JLabel("时间段："));
        row.add(slotBox);
        row.add(new JLabel("说明："));
        row.add(reasonField);
        JButton submit = UiTheme.primaryButton("提交申请");
        submit.addActionListener(e -> onSubmit());
        row.add(submit);
        JButton cancelBtn = new JButton("撤回选中申请");
        cancelBtn.addActionListener(e -> onCancel());
        row.add(cancelBtn);
        wrap.add(row, BorderLayout.CENTER);
        return wrap;
    }

    /** 管理员：状态筛选 + 通过 / 驳回 */
    private JPanel buildAdminToolbar() {
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        toolbar.setBackground(UiTheme.BG);
        toolbar.add(new JLabel("状态："));
        toolbar.add(statusFilter);
        JButton refreshBtn = new JButton("刷新");
        JButton approveBtn = new JButton("通过申请");
        JButton rejectBtn = new JButton("驳回申请");
        refreshBtn.addActionListener(e -> refresh());
        approveBtn.addActionListener(e -> onApprove());
        rejectBtn.addActionListener(e -> onReject());
        statusFilter.addActionListener(e -> refresh());
        toolbar.add(refreshBtn);
        toolbar.add(approveBtn);
        toolbar.add(rejectBtn);
        toolbar.add(new JLabel("（通过后自动写入正式排课；冲突时由 schedule 唯一约束兜底拒绝）"));
        return toolbar;
    }

    public void refresh() {
        try {
            Integer teacherFilter = user.isTeacher() ? Integer.valueOf(user.refId()) : null;
            String status = "";
            if (!user.isTeacher()) {
                status = switch (statusFilter.getSelectedIndex()) {
                    case 1 -> "pending";
                    case 2 -> "approved";
                    case 3 -> "rejected";
                    default -> "";
                };
            }
            List<Object[]> rows = ScheduleRequestDao.listRequests(teacherFilter, status);
            model.setRowCount(0);
            int pending = 0;
            for (Object[] r : rows) {
                String slotText = ScheduleRequestDao.slotLabel(((Number) r[4]).intValue(), r[5], r[6]);
                String statusCode = (String) r[8];
                if ("pending".equals(statusCode)) pending++;
                model.addRow(new Object[]{
                        UiTheme.display(r[0]), UiTheme.display(r[1]), UiTheme.display(r[2]), UiTheme.display(r[3]),
                        slotText, UiTheme.display(r[7]), ScheduleRequestDao.statusLabel(statusCode),
                        UiTheme.display(r[9]), UiTheme.display(r[10]), UiTheme.display(r[11])
                });
            }
            footer.setText((user.isTeacher() ? "我的排课申请共 " : "排课申请共 ") + rows.size()
                    + " 条（待审批 " + pending + " 条）");
        } catch (SQLException e) {
            UiTheme.error(this, msg(e));
        }
    }

    /** 教师提交申请：无冲突直接提交；冲突则列出可用时段，选中一个即自动提交（不用反复试错） */
    private void onSubmit() {
        if (courses == null || courses.isEmpty()) {
            UiTheme.info(this, "当前账号没有可申请排课的课程");
            return;
        }
        Object[] c = courses.get(courseBox.getSelectedIndex());
        Object[] rm = rooms.get(roomBox.getSelectedIndex());
        Object[] sl = slots.get(slotBox.getSelectedIndex());
        int courseId = ((Number) c[0]).intValue();
        int teacherId = ((Number) c[2]).intValue();
        int roomId = ((Number) rm[0]).intValue();
        int slotId = ((Number) sl[0]).intValue();
        String reason = reasonField.getText();
        try {
            String conflict = ScheduleRequestDao.findConflict(courseId, teacherId, roomId, slotId);
            if (conflict != null) {
                List<Object[]> free = ScheduleRequestDao.suggestFree(courseId, teacherId, 5);
                if (free.isEmpty()) {
                    UiTheme.error(this, conflict + "\n当前没有可用备选时段，请联系管理员维护教室/时间段");
                    return;
                }
                String[] options = new String[free.size() + 1];
                StringBuilder sb = new StringBuilder("当前安排存在冲突：\n").append(conflict)
                        .append("\n\n请直接选择下面的可用时段（选中即自动提交申请）：");
                for (int i = 0; i < free.size(); i++) {
                    Object[] f = free.get(i);
                    String label = ScheduleRequestDao.slotLabel(((Number) f[3]).intValue(), f[4], f[5])
                            + " " + f[1] + "（教室" + f[0] + "）";
                    options[i] = label;
                    sb.append("\n  ").append(i + 1).append(". ").append(label);
                }
                options[free.size()] = "取消";
                int pick = JOptionPane.showOptionDialog(this, sb.toString(), "时间冲突 · 可用时段推荐",
                        JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
                if (pick < 0 || pick >= free.size()) return;
                Object[] f = free.get(pick);
                ScheduleRequestDao.apply(courseId, teacherId,
                        ((Number) f[0]).intValue(), ((Number) f[2]).intValue(), reason);
                reasonField.setText("");
                refresh();
                UiTheme.info(this, "已按推荐时段提交申请：" + options[pick] + "\n状态：待审批，等待管理员审批");
                return;
            }
            ScheduleRequestDao.apply(courseId, teacherId, roomId, slotId, reason);
            reasonField.setText("");
            refresh();
            UiTheme.info(this, "排课申请已提交（待审批），管理员通过后会生成正式排课");
        } catch (SQLException ex) {
            UiTheme.error(this, msg(ex));
        }
    }

    private void onApprove() {
        int row = selectedModelRow();
        if (row < 0) return;
        if (!"待审批".equals(String.valueOf(model.getValueAt(row, 6)))) {
            UiTheme.info(this, "只能审批「待审批」的申请");
            return;
        }
        int reqId = UiTheme.intAt(model, row, 0);
        try {
            // 审批前先做一次冲突预检：把“为什么不能通过”说清楚，避免只看到数据库唯一约束报错
            String conflict = ScheduleRequestDao.conflictOfRequest(reqId);
            if (conflict != null) {
                UiTheme.error(this, "该申请当前无法通过：\n" + conflict
                        + "\n\n请驳回该申请并让教师改选时间段（可参考「周课表总览」里的空闲格）。");
                return;
            }
        } catch (SQLException ex) {
            UiTheme.error(this, msg(ex));
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this,
                "确定通过申请 " + reqId + " 吗？\n通过后会在同一事务内写入正式排课（schedule）。",
                "审批通过", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;
        try {
            ScheduleRequestDao.approve(reqId, user.username());
            refresh();
            UiTheme.info(this, "审批通过，已生成正式排课，可在「排课管理」中查看");
        } catch (SQLException ex) {
            refresh();
            UiTheme.error(this, msg(ex));
        }
    }

    private void onReject() {
        int row = selectedModelRow();
        if (row < 0) return;
        if (!"待审批".equals(String.valueOf(model.getValueAt(row, 6)))) {
            UiTheme.info(this, "只能审批「待审批」的申请");
            return;
        }
        int reqId = UiTheme.intAt(model, row, 0);
        String note = JOptionPane.showInputDialog(this, "请输入驳回原因：", "驳回申请",
                JOptionPane.QUESTION_MESSAGE);
        if (note == null) return;
        try {
            ScheduleRequestDao.reject(reqId, user.username(), note);
            refresh();
            UiTheme.info(this, "已驳回申请 " + reqId);
        } catch (SQLException ex) {
            refresh();
            UiTheme.error(this, msg(ex));
        }
    }

    /** 教师撤回本人待审批的申请（申请单直接删除，不影响正式排课） */
    private void onCancel() {
        int row = selectedModelRow();
        if (row < 0) return;
        if (!"待审批".equals(String.valueOf(model.getValueAt(row, 6)))) {
            UiTheme.info(this, "只能撤回「待审批」的申请");
            return;
        }
        int reqId = UiTheme.intAt(model, row, 0);
        int confirm = JOptionPane.showConfirmDialog(this, "确定撤回申请 " + reqId + " 吗？撤回后该申请不再保留。",
                "撤回申请", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;
        try {
            ScheduleRequestDao.cancel(reqId, Integer.parseInt(user.refId()));
            refresh();
            UiTheme.info(this, "已撤回申请 " + reqId);
        } catch (SQLException ex) {
            refresh();
            UiTheme.error(this, msg(ex));
        }
    }

    private int selectedModelRow() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            UiTheme.info(this, "请先选中一条申请记录");
            return -1;
        }
        return table.convertRowIndexToModel(viewRow);
    }

    private String msg(SQLException e) {
        return e.getErrorCode() == 0 ? e.getMessage() : DBUtil.friendlyMessage(e);
    }
}
