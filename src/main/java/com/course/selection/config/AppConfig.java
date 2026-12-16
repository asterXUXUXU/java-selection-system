package com.course.selection.config;

import java.io.InputStream;
import java.util.Properties;

/**
 * 读取 classpath 下的 db.local.properties（本机配置，不入库）。
 * 数据库地址、库名、账号口令都集中在这里，换库只改配置文件，不改代码。
 */
public final class AppConfig {
    private static final Properties PROPS = new Properties();

    static {
        try (InputStream in = AppConfig.class.getResourceAsStream("/db.local.properties")) {
            if (in == null) {
                throw new IllegalStateException(
                        "未找到 src/main/resources/db.local.properties，请复制 db.local.properties.example 并填写本机连接信息");
            }
            PROPS.load(in);
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private AppConfig() {
    }

    public static String get(String key) {
        return PROPS.getProperty(key);
    }

    public static String get(String key, String defaultValue) {
        return PROPS.getProperty(key, defaultValue);
    }

    /** JDBC 连接串：utf8mb4 中文、关闭 SSL（本机）、东八区时区 */
    public static String jdbcUrl() {
        return "jdbc:mysql://" + get("db.host") + ":" + get("db.port") + "/" + get("db.name")
                + "?useUnicode=true&characterEncoding=utf8"
                + "&useSSL=" + get("db.useSSL", "false")
                + "&serverTimezone=" + get("db.serverTimezone", "Asia/Shanghai")
                + "&allowPublicKeyRetrieval=true";
    }

    /** 界面上显示的数据库标识，例如 127.0.0.1:3307/course_selection_dev */
    public static String dbLabel() {
        return get("db.host") + ":" + get("db.port") + "/" + get("db.name");
    }
}
