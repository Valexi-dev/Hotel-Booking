package com.luxury.hotel.config;

/**
 * Central place for environment/system-property based configuration.
 * Values are intentionally read lazily so tests and containers can override them.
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
