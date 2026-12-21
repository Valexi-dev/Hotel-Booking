package com.luxury.hotel.config;

/**
 * 全部运行期配置的统一读取入口：先读 JVM 系统属性，再读环境变量，最后回落到默认值。
 * 有意采用「用到时才读取」的方式，方便测试和容器在启动前覆盖配置。
 */
// 【文件导读】AppConfig 是 JSP 主站所有运行期配置的统一读取入口：数据库地址、账号密码、连接池大小、JWT 密钥与有效期、跨域来源、是否自动建表、上传目录、应用名称与版本，全都从这里取。
// 它不是配置文件解析器，也不保存状态：每个方法都是 static，调用时现读「JVM 系统属性（-Dkey=value）→ 环境变量（系统/容器注入）→ 代码里的默认值」三级回退，最后一级保证什么都不配也能在本机跑起来。
// 谁在用它：DataSourceListener（dbUrl、dbUser、dbPassword、dbPoolSize、initSchema、appName、appVersion）；JwtAuthFilter、AuthServlet、ViewServlet（jwtSecret、jwtExpirationMs、jwtRefreshExpirationMs 用来构造 JwtUtil）；
// CorsFilter（corsAllowedOrigins）；ProfileImageServlet（uploadDir）；StatusServlet、HealthServlet（appName、appVersion，分别用于 /status 页面和 /api/health JSON）。
// 为什么「用到时才读」而不是启动时一次性缓存：方法调用时才去读，测试代码或容器在启动前设置 -D 参数/环境变量都能生效，改完系统属性下一次调用也能立刻看到；代价是每次调用多几次查表，配置读取频率很低，可以忽略。
// 优先级例子：同时设置环境变量 DB_URL=... 和 JVM 参数 -DDB_URL=... 时，System.getProperty 先命中，用 JVM 参数的值；只设环境变量就用环境变量；都没设才用默认的 jdbc:mysql://localhost:3306/luxury_resort_db...。
// 安全提示：dbPassword 和 jwtSecret 的默认值是演示用的本机配置，写死在代码里；上线必须通过 DB_PASSWORD、JWT_SECRET 环境变量覆盖（README 也提醒上线前务必修改 JWT_SECRET），注释里不抄出这些默认值。
// 对照版本：backend/ 的 Spring Boot 版把同类配置写在 application.properties / 环境变量里，由 Spring 的 @Value 或配置绑定注入；本类是不依赖 Spring 的手工读取方式。
public final class AppConfig {

    // 类声明成 final（不能被继承）且构造器写成 private：这是一个工具类，所有方法都是 static，直接用 AppConfig.dbUrl() 调用，不需要也不能 new AppConfig()；私有构造器阻止外部实例化，方法体为空只是占位。
    private AppConfig() {
    }

    // 所有配置方法共用的底层读取方法：按优先级返回配置值。
    // 参数 key：配置项名称（例如 DB_URL）；参数 defaultValue：三级都取不到值时返回的兜底值，允许传 null（corsAllowedOrigins 就用 null 判断是否配置了首选键）。
    // 返回值：最终生效的字符串。判断顺序：先读 JVM 系统属性；为 null 或全是空白字符时读环境变量；仍为 null 或空白则返回 defaultValue。
    // 为什么要判 isBlank：空字符串或只有空格的环境变量不应该把默认值覆盖成空，否则数据库地址为空会在启动时报莫名其妙的连接错误。
    // 老师可能追问：系统属性和环境变量有什么区别？→ 系统属性是 JVM 进程内的键值对，用 java -Dkey=value 或代码 System.setProperty 设置，只影响当前 JVM；环境变量由操作系统或容器（Docker、Tomcat 启动脚本）在进程启动前注入，用 System.getenv 读取，进程内改不了。
    public static String get(String key, String defaultValue) {
        // 第一级：System.getProperty(key) 读 JVM 系统属性（例如启动 Tomcat 时加 -DDB_URL=...），取不到返回 null。
        // 第二级在 if 里：value 为 null 或空白时，System.getenv(key) 读环境变量（例如 docker-compose.yml 里 environment 配置的 DB_URL）。
        // 两级都用「null 或 isBlank」判断，所以环境变量设成空串也不会覆盖默认值。
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) {
            value = System.getenv(key);
        }
        // 三元运算符：最终仍为 null 或空白就返回 defaultValue，否则返回读到的 value。注意这里返回的是原始字符串，不 trim，前后空格会原样保留。
        return (value == null || value.isBlank()) ? defaultValue : value;
    }

    // 数据库连接地址，配置键 DB_URL，默认值是本机 MySQL/MariaDB 的 luxury_resort_db 库。
    // 默认 URL 参数含义：localhost:3306 是本机 3306 端口；useSSL=false 关闭 SSL（本机演示不需要）；allowPublicKeyRetrieval=true 允许客户端在非 SSL 连接下向服务器取公钥（MySQL 8 默认认证插件需要）；serverTimezone=UTC 指定会话时区，避免驱动报时区错误。
    // 调用方：DataSourceListener.contextInitialized 里 config.setJdbcUrl(AppConfig.dbUrl())。
    // 注意：README 说运行环境使用 MariaDB，但 JDBC 驱动仍用 MySQL Connector/J（com.mysql.cj.jdbc.Driver），两者协议兼容。
    public static String dbUrl() {
        return get("DB_URL",
                "jdbc:mysql://localhost:3306/luxury_resort_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC");
    }

    // 数据库用户名，配置键 DB_USER，默认 root（本机演示库的默认管理员）；上线应改成权限受限的专用账号。
    public static String dbUser() {
        return get("DB_USER", "root");
    }

    // 数据库密码，配置键 DB_PASSWORD，默认值是写死在代码里的本机演示密码（此处不复述具体值，避免在注释里泄露凭据）。
    // 上线或共享环境务必通过环境变量 DB_PASSWORD 覆盖；不要把它打印到日志或返回给前端。
    public static String dbPassword() {
        return get("DB_PASSWORD", "Khaviya@2003");
    }

    // 连接池最大连接数，配置键 DB_POOL_SIZE，默认 10。
    // Integer.parseInt 把字符串转成 int；如果环境变量配了非数字（例如 ten），会抛 NumberFormatException，在 DataSourceListener 启动时被 catch 到，应用启动失败并在日志里报错。
    // DataSourceListener 还会再做 Math.max(2, ...) 兜底，保证至少 2 条连接；本方法只负责读取和解析。
    public static int dbPoolSize() {
        return Integer.parseInt(get("DB_POOL_SIZE", "10"));
    }

    // JWT 签名密钥，配置键 JWT_SECRET，默认值是代码里内置的 Base64 字符串（此处不复述具体值）。
    // 用途：JwtUtil 构造时用 Decoders.BASE64.decode 解码成 HMAC-SHA 密钥，签发和校验访问令牌、刷新令牌；JwtAuthFilter、AuthServlet、ViewServlet 三处都读同一个密钥，所以令牌在三处之间通用。
    // 安全提示：密钥泄露等于任何人都能伪造登录令牌；上线前务必用环境变量换成足够长的随机值。换了密钥后，之前签发的旧令牌都会失效，用户需要重新登录。
    public static String jwtSecret() {
        return get("JWT_SECRET",
                "bHV4dXJ5cmVzb3J0c3lzdGVtc3VwZXJzZWN1cmVzZWNyZXRrZXkyMDI2dmVyc2lvbg==");
    }

    // 访问令牌（access token）有效期，配置键 JWT_EXPIRATION_MS，默认 86400000 毫秒 = 24 小时。
    // Long.parseLong 解析成 long，非数字会抛 NumberFormatException；JwtUtil 用它计算令牌过期时间，过期后前端调接口收到 401，LUX.api 会自动用刷新令牌换新令牌。
    public static long jwtExpirationMs() {
        return Long.parseLong(get("JWT_EXPIRATION_MS", "86400000"));
    }

    // 刷新令牌（refresh token）有效期，配置键 JWT_REFRESH_EXPIRATION_MS，默认 604800000 毫秒 = 7 天。
    // 前端 app.js 的 LUX.api 在收到 401 且本地有 refreshToken 时会 POST /api/auth/refresh，AuthServlet 校验刷新令牌后用这个有效期签发新令牌；刷新令牌也过期就只能重新登录。
    public static long jwtRefreshExpirationMs() {
        return Long.parseLong(get("JWT_REFRESH_EXPIRATION_MS", "604800000"));
    }

    // 允许跨域访问 API 的来源列表，供 CorsFilter 使用。
    // 读取顺序：先读 APP_CORS_ALLOWED_ORIGINS（默认值传 null），如果没配（null）再读旧键 CORS_ALLOWED_ORIGINS，仍没配就用默认 http://localhost:5173（React 对照版开发服务器地址）。
    // 为什么保留两个键：兼容旧部署只设了 CORS_ALLOWED_ORIGINS 的情况；CorsFilter 会把结果按逗号拆成集合，或识别 * 表示放行所有来源。
    // 注意：JSP 主站页面和 /api 同源（都在 Tomcat 同一个地址下），正常访问不需要跨域；这个配置主要是给 React 对照版（5173 端口）调接口时用。
    public static String corsAllowedOrigins() {
        String value = get("APP_CORS_ALLOWED_ORIGINS", null);
        if (value == null) {
            value = get("CORS_ALLOWED_ORIGINS", "http://localhost:5173");
        }
        return value;
    }

    // 是否在启动时自动初始化数据库（建表 + 灌演示数据），配置键 APP_INIT_SCHEMA，默认 true。
    // Boolean.parseBoolean 只有字符串忽略大小写等于 "true" 才返回 true，其他（false、空串、任意其他文本）都是 false。
    // 调用方：DataSourceListener 用它决定是否执行 SchemaInitializer.initialize(dataSource)；库里已有数据时 SchemaInitializer 自己也会跳过，所以默认 true 在第二次启动是安全的。
    public static boolean initSchema() {
        return Boolean.parseBoolean(get("APP_INIT_SCHEMA", "true"));
    }

    // 头像等上传文件的保存目录，配置键 UPLOAD_DIR，默认 uploads（相对路径）。
    // 调用方：ProfileImageServlet.uploadDir() 用 Paths.get(AppConfig.uploadDir()).toAbsolutePath().normalize() 转成绝对路径后读写文件；相对路径相对于 Tomcat 进程的工作目录，而不是 webapp 目录，所以部署时最好用环境变量指定一个明确可写的位置。
    public static String uploadDir() {
        return get("UPLOAD_DIR", "uploads");
    }

    // 应用显示名称，配置键 APP_NAME，默认 澜庭酒店。
    // 用途：DataSourceListener 启动时写进 AppStatus（JSP 状态页 /status 的 ${appStatus.appName} 显示）；HealthServlet 的 /api/health JSON 里 app 字段；StatusServlet 兜底构造 AppStatus 时也用它。
    public static String appName() {
        return get("APP_NAME", "澜庭酒店");
    }

    // 应用版本号，配置键 APP_VERSION，默认 0.0.1-SNAPSHOT（与 pom.xml 的 version 一致）。
    // 用途：写入 AppStatus 供 /status 页面显示，也出现在 /api/health 的 version 字段，部署后可以据此确认当前跑的是哪一版。
    public static String appVersion() {
        return get("APP_VERSION", "0.0.1-SNAPSHOT");
    }
}
