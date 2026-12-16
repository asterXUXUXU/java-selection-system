package com.course.selection.ui;

import com.course.selection.model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionListener;

/** 主窗口：顶部用户信息 + 左侧模块按钮 + 中间 CardLayout 内容区；模块按角色显示 */
public class MainFrame extends JFrame {
    private final User user;

    public MainFrame(User user) {
        this.user = user;
        setTitle("选课与排课管理系统");
        setSize(1280, 800);
        setMinimumSize(new Dimension(1100, 700));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        add(buildHeader(), BorderLayout.NORTH);

        JPanel sidebar = new JPanel();
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setBackground(new Color(0xE8EEF6));
        sidebar.setBorder(BorderFactory.createEmptyBorder(16, 12, 16, 12));
        sidebar.setPreferredSize(new Dimension(180, 0));

        JPanel content = new JPanel(new CardLayout());
        content.setBackground(UiTheme.BG);
        CardLayout cards = (CardLayout) content.getLayout();

        // 六个模块 = 登录（已进入）+ 下面 5 个页面；按角色决定可见模块
        addModule(sidebar, content, cards, "基础数据管理", new BaseDataPanel(), user.isAdmin());
        addModule(sidebar, content, cards, "排课管理", new SchedulePanel(user), user.isAdmin() || user.isTeacher());
        // 排课申请：教师提交申请（冲突时系统推荐可用时段），管理员审批通过后生成正式排课
        addModule(sidebar, content, cards, "排课申请", new ScheduleRequestPanel(user), user.isAdmin() || user.isTeacher());
        // 选课/退课/候补是学生的操作：教师不显示该模块（管理员可代任何学生操作，便于演示与排错）
        addModule(sidebar, content, cards, "选课与候补", new EnrollPanel(user), user.isAdmin() || user.isStudent());
        addModule(sidebar, content, cards, "课表与成绩", new GradePanel(user), true);
        addModule(sidebar, content, cards, "统计报表", new StatsPanel(), true);

        sidebar.add(Box.createVerticalGlue());
        JLabel roleHint = new JLabel("<html>当前角色：<b>" + user.roleLabel() + "</b><br>只显示有权限的模块</html>");
        roleHint.setFont(new Font("微软雅黑", Font.PLAIN, 12));
        roleHint.setForeground(Color.GRAY);
        roleHint.setAlignmentX(LEFT_ALIGNMENT);
        sidebar.add(roleHint);

        add(sidebar, BorderLayout.WEST);
        add(content, BorderLayout.CENTER);
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(UiTheme.PRIMARY);
        header.setBorder(BorderFactory.createEmptyBorder(12, 20, 12, 20));

        JLabel title = new JLabel("选课与排课管理系统");
        title.setFont(UiTheme.TITLE);
        title.setForeground(Color.WHITE);
        header.add(title, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 4));
        right.setOpaque(false);
        JLabel who = new JLabel("当前用户：" + user.displayName() + "（" + user.roleLabel() + "）");
        who.setForeground(Color.WHITE);
        who.setFont(UiTheme.FONT_BOLD);
        JButton logout = new JButton("退出登录");
        logout.addActionListener(e -> {
            dispose();
            new LoginFrame().setVisible(true);
        });
        right.add(who);
        right.add(logout);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    private void addModule(JPanel sidebar, JPanel content, CardLayout cards,
                           String name, JPanel panel, boolean visible) {
        if (!visible) return;
        JButton button = new JButton(name);
        button.setFont(UiTheme.FONT_BOLD);
        button.setAlignmentX(LEFT_ALIGNMENT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        button.setFocusPainted(false);
        button.setBackground(Color.WHITE);
        ActionListener show = e -> cards.show(content, name);
        button.addActionListener(show);
        sidebar.add(button);
        sidebar.add(Box.createVerticalStrut(10));
        content.add(panel, name);
    }
}
