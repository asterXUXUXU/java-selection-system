package com.course.selection.ui;

import com.course.selection.config.AppConfig;
import com.course.selection.db.DBUtil;
import com.course.selection.model.User;
import com.course.selection.service.AuthService;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.sql.SQLException;

/** 模块 1：登录与角色。账号存 app_user 表，登录成功后按角色打开主窗口的对应模块 */
public class LoginFrame extends JFrame {
    private final JTextField usernameField = new JTextField(18);
    private final JPasswordField passwordField = new JPasswordField(18);
    private final JLabel messageLabel = new JLabel(" ", SwingConstants.CENTER);

    public LoginFrame() {
        setTitle("选课与排课管理系统 - 登录");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(520, 460);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        getContentPane().setBackground(UiTheme.BG);

        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0xD0D7E2)),
                BorderFactory.createEmptyBorder(30, 50, 30, 50)));

        JLabel title = new JLabel("选课与排课管理系统");
        title.setFont(UiTheme.TITLE);
        title.setForeground(UiTheme.PRIMARY);
        title.setAlignmentX(CENTER_ALIGNMENT);
        JLabel subtitle = new JLabel("Java 综合 · Swing + JDBC + MySQL");
        subtitle.setFont(UiTheme.FONT);
        subtitle.setForeground(Color.GRAY);
        subtitle.setAlignmentX(CENTER_ALIGNMENT);

        JPanel userRow = row("账号：", usernameField);
        JPanel pwdRow = row("口令：", passwordField);

        JButton loginButton = UiTheme.primaryButton("登 录");
        loginButton.setAlignmentX(CENTER_ALIGNMENT);
        loginButton.setMaximumSize(new Dimension(240, 38));
        loginButton.addActionListener(this::onLogin);

        messageLabel.setForeground(new Color(0xC0392B));
        messageLabel.setAlignmentX(CENTER_ALIGNMENT);

        JLabel hint = new JLabel("<html><center>演示账号：admin / admin123（管理员）<br>"
                + "teacher1 / 123456（教师） · student1 / 123456（学生）</center></html>");
        hint.setFont(new Font("微软雅黑", Font.PLAIN, 12));
        hint.setForeground(Color.GRAY);
        hint.setAlignmentX(CENTER_ALIGNMENT);
        hint.setHorizontalAlignment(SwingConstants.CENTER);

        card.add(title);
        card.add(Box.createVerticalStrut(6));
        card.add(subtitle);
        card.add(Box.createVerticalStrut(24));
        card.add(userRow);
        card.add(Box.createVerticalStrut(12));
        card.add(pwdRow);
        card.add(Box.createVerticalStrut(18));
        card.add(loginButton);
        card.add(Box.createVerticalStrut(12));
        card.add(messageLabel);
        card.add(Box.createVerticalStrut(10));
        card.add(hint);

        JPanel center = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 30));
        center.setBackground(UiTheme.BG);
        center.add(card);
        add(center, BorderLayout.CENTER);

        JLabel dbLabel = new JLabel("数据库：" + AppConfig.dbLabel(), SwingConstants.CENTER);
        dbLabel.setFont(new Font("微软雅黑", Font.PLAIN, 12));
        dbLabel.setForeground(Color.GRAY);
        dbLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 10, 0));
        add(dbLabel, BorderLayout.SOUTH);

        getRootPane().setDefaultButton(loginButton);
        passwordField.addActionListener(this::onLogin);
    }

    private JPanel row(String labelText, JTextField field) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        row.setBackground(Color.WHITE);
        JLabel label = new JLabel(labelText);
        label.setFont(UiTheme.FONT);
        row.add(label);
        row.add(field);
        row.setAlignmentX(CENTER_ALIGNMENT);
        return row;
    }

    private void onLogin(ActionEvent e) {
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword());
        try {
            User user = AuthService.login(username, password);
            dispose();
            SwingUtilities.invokeLater(() -> new MainFrame(user).setVisible(true));
        } catch (SQLException ex) {
            messageLabel.setText(DBUtil.friendlyMessage(ex));
        } catch (ExceptionInInitializerError ex) {
            messageLabel.setText("配置读取失败：" + ex.getCause().getMessage());
        }
    }
}
