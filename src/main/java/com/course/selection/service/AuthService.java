package com.course.selection.service;

import com.course.selection.db.Db;
import com.course.selection.model.User;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.util.List;

/** 登录与角色：口令以 SHA-256 十六进制存库，Java 端同样计算后比对，库里不存明文 */
public final class AuthService {
    private AuthService() {
    }

    public static User login(String username, String password) throws SQLException {
        if (username == null || username.isBlank()) {
            throw new SQLException("请输入账号");
        }
        String hash = sha256(password == null ? "" : password);
        List<Object[]> rows = Db.query(
                "SELECT user_id, username, role, ref_id, display_name FROM app_user "
                        + "WHERE username = ? AND password_sha256 = ?",
                username.trim(), hash);
        if (rows.isEmpty()) {
            throw new SQLException("账号或口令不正确");
        }
        Object[] r = rows.get(0);
        return new User((Integer) r[0], (String) r[1], (String) r[2], (String) r[3], (String) r[4]);
    }

    public static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
