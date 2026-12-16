package com.course.selection.model;

/** 登录用户：对应 app_user 表的一行 */
public record User(int userId, String username, String role, String refId, String displayName) {
    public boolean isAdmin() {
        return "ADMIN".equals(role);
    }

    public boolean isTeacher() {
        return "TEACHER".equals(role);
    }

    public boolean isStudent() {
        return "STUDENT".equals(role);
    }

    public String roleLabel() {
        return switch (role) {
            case "ADMIN" -> "管理员";
            case "TEACHER" -> "教师";
            default -> "学生";
        };
    }
}
