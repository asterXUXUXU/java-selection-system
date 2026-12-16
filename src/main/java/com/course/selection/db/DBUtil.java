package com.course.selection.db;

import com.course.selection.config.AppConfig;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 数据库连接与异常翻译：
 *  - 统一从 AppConfig 取连接串；
 *  - 把 MySQL 的错误码/约束名翻译成中文提示，界面直接弹给用户。
 * 存储过程通过 SIGNAL SQLSTATE '45000' 抛出的中文（错误码 1644）原样返回。
 */
public final class DBUtil {
    private static final Map<String, String> UNIQUE_MESSAGES = new LinkedHashMap<>();
    private static final Map<String, String> CHECK_MESSAGES = new LinkedHashMap<>();

    static {
        // 唯一约束（错误码 1062）
        UNIQUE_MESSAGES.put("uk_dept_name", "院系名称已存在");
        UNIQUE_MESSAGES.put("uk_enrollment_student_course", "该学生已选过这门课");
        UNIQUE_MESSAGES.put("uk_waitlist_student_course", "该学生已在这门课的候补队列中");
        UNIQUE_MESSAGES.put("uk_app_user_username", "登录账号已存在");
        UNIQUE_MESSAGES.put("uk_schedule_room_slot", "该教室在这个时间段已有课（教室时间冲突）");
        UNIQUE_MESSAGES.put("uk_schedule_course_slot", "该课程在这个时间段已排过（课程时间冲突）");
        UNIQUE_MESSAGES.put("uk_schedule_teacher_slot", "该教师在这个时间段已有课（教师时间冲突）");

        // 检查约束（错误码 3819）
        CHECK_MESSAGES.put("chk_teacher_title", "职称只能是 助教/讲师/副教授/教授");
        CHECK_MESSAGES.put("chk_timeslot_day", "星期必须在 1—7 之间");
        CHECK_MESSAGES.put("chk_timeslot_time", "结束时间必须晚于开始时间");
        CHECK_MESSAGES.put("chk_course_credits", "学分必须大于 0");
        CHECK_MESSAGES.put("chk_course_capacity", "容量必须大于 0");
        CHECK_MESSAGES.put("chk_course_type", "课程类型只能是 REQUIRED（必修）或 ELECTIVE（选修）");
        CHECK_MESSAGES.put("chk_enroll_window_time", "选课结束时间必须晚于开始时间");
        CHECK_MESSAGES.put("chk_classroom_capacity", "座位数必须大于 0");
        CHECK_MESSAGES.put("chk_student_id_format", "学号必须是 10 位数字");
        CHECK_MESSAGES.put("chk_enrollment_score", "成绩必须在 0—100 之间");
        CHECK_MESSAGES.put("chk_enrollment_status", "选课状态只能是 enrolled 或 dropped");
        CHECK_MESSAGES.put("chk_prereq_not_self", "先修课程不能是课程本身");
        CHECK_MESSAGES.put("chk_waitlist_priority", "候补优先级必须大于等于 1");
        CHECK_MESSAGES.put("chk_stats_enrolled", "已选人数不能为负数");
        CHECK_MESSAGES.put("chk_stats_waitlist", "候补人数不能为负数");
    }

    private DBUtil() {
    }

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(AppConfig.jdbcUrl(), AppConfig.get("db.user"), AppConfig.get("db.password"));
    }

    /** 把 SQLException 转成适合直接展示给用户的中文说明 */
    public static String friendlyMessage(SQLException e) {
        int code = e.getErrorCode();
        String msg = e.getMessage() == null ? "" : e.getMessage();
        switch (code) {
            case 1644:
                // 存储过程 SIGNAL 抛出的业务错误，如“课程已满”“时间冲突”
                return msg;
            case 1062:
                for (Map.Entry<String, String> en : UNIQUE_MESSAGES.entrySet()) {
                    if (msg.contains(en.getKey())) return en.getValue();
                }
                return "数据重复，违反唯一约束：" + msg;
            case 3819:
                for (Map.Entry<String, String> en : CHECK_MESSAGES.entrySet()) {
                    if (msg.contains(en.getKey())) return en.getValue();
                }
                return "数据不满足检查约束：" + msg;
            case 1451:
            case 1217:
                // 1217：低权限账号（未授 REFERENCES）触发外键时的错误码，含义同 1451
                return "存在关联数据，不能删除（外键约束）";
            case 1452:
            case 1216:
                // 1216：低权限账号触发外键时的错误码，含义同 1452
                return "引用的数据不存在（外键约束）：请检查编号是否填写正确";
            case 1045:
                return "数据库账号或密码错误，请检查 db.local.properties";
            case 1049:
                return "数据库不存在，请先执行 sql/10-dev-database.sql 初始化演示库";
            case 1366:
                return "数据格式不正确（例如数字列填了文字，或时间格式不是 HH:mm:ss）";
            case 1406:
                return "输入内容超过字段长度限制";
            case 1264:
                return "数值超出字段允许范围";
            default:
                if (e.getSQLState() != null && e.getSQLState().startsWith("08")) {
                    return "无法连接数据库，请确认 MySQL 已启动且 db.local.properties 中的端口正确";
                }
                return "数据库错误(" + code + ")：" + msg;
        }
    }
}
