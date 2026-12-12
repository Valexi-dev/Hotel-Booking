package com.luxury.hotel.config;

/**
 * 全部运行期配置的统一读取入口：先读 JVM 系统属性，再读环境变量，最后回落到默认值。
 * 有意采用「用到时才读取」的方式，方便测试和容器在启动前覆盖配置。
 */
public final class AppConfig {

    private AppConfig() {
    }

    public static String get(String key, String defaultValue) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) {
            value = System.getenv(key);
        }
        return (value == null || value.isBlank()) ? defaultValue : value;
    }

    public static String dbUrl() {
        return get("DB_URL",
                "jdbc:mysql://localhost:3306/luxury_resort_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
    }

    public static String dbUser() {
        return get("DB_USER", "root");
    }

    public static String dbPassword() {
        return get("DB_PASSWORD", "Khaviya@2003");
    }

    public static int dbPoolSize() {
        return Integer.parseInt(get("DB_POOL_SIZE", "10"));
    }

    public static String jwtSecret() {
        return get("JWT_SECRET",
                "bHV4dXJ5cmVzb3J0c3lzdGVtc3VwZXJzZWN1cmVzZWNyZXRrZXkyMDI2dmVyc2lvbg==");
    }

    public static long jwtExpirationMs() {
        return Long.parseLong(get("JWT_EXPIRATION_MS", "86400000"));
    }

    public static long jwtRefreshExpirationMs() {
        return Long.parseLong(get("JWT_REFRESH_EXPIRATION_MS", "604800000"));
    }

    public static String corsAllowedOrigins() {
        String value = get("APP_CORS_ALLOWED_ORIGINS", null);
        if (value == null) {
            value = get("CORS_ALLOWED_ORIGINS", "http://localhost:5173");
        }
        return value;
    }

    public static boolean initSchema() {
        return Boolean.parseBoolean(get("APP_INIT_SCHEMA", "true"));
    }

    public static String uploadDir() {
        return get("UPLOAD_DIR", "uploads");
    }

    public static String appName() {
        return get("APP_NAME", "澜庭酒店");
    }

    public static String appVersion() {
        return get("APP_VERSION", "0.0.1-SNAPSHOT");
    }
}
