package com.course.selection;

import com.course.selection.ui.LoginFrame;
import com.course.selection.ui.UiTheme;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** 程序入口：设置外观与统一字体，打开登录窗口 */
public class App {
    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // 系统外观不可用时使用默认外观
        }
        UiTheme.apply();
        SwingUtilities.invokeLater(() -> new LoginFrame().setVisible(true));
    }
}
