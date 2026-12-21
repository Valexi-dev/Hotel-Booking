package com.luxury.hotel.config;

import com.luxury.hotel.bean.AppStatus;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 应用启动/停止监听器：职责是创建全局共享的 HikariCP 连接池，
 * 并把应用元信息（名称、版本、启动时间）放入 ServletContext 供 JSP 直接读取。
 * 若 APP_INIT_SCHEMA 为 true，首次启动时还会自动建表并灌入演示数据。
 */
// 【文件导读】DataSourceListener 是 JSP 主站的「应用启停监听器」：实现 jakarta.servlet.ServletContextListener 接口，在 web.xml 的 <listener> 里注册（listener-class 指向本类）。
// 生命周期：Tomcat 启动 Web 应用时，先于所有 Servlet、Filter 的 init() 调用 contextInitialized(event) 一次；应用停止或重新部署时调用 contextDestroyed(event) 一次。
// 启动时做三件事：① 按 AppConfig 的配置创建全局唯一的 HikariCP 连接池，并以属性名 dataSource 放进 ServletContext；② 创建 AppStatus（应用名、版本、启动时间）以属性名 appStatus 放进 ServletContext，供 /status 页面用 EL 读取；
// ③ 若 APP_INIT_SCHEMA 为 true（默认），调用 SchemaInitializer.initialize(dataSource)，在空库时自动执行 schema.sql 建表并导入 seed.sql 演示数据。
// 谁在用这些属性：所有 Servlet 和 ViewServlet、BaseApiServlet 在 init() 或运行时用 getServletContext().getAttribute("dataSource") 取出连接池再 new 各个 Service；JwtAuthFilter 也用它查用户；StatusServlet 转发 status.jsp 时读取 appStatus；HealthServlet 探测数据库连通性。
// 停止时做三件事：关闭 HikariCP 连接池 → 用反射关闭 MySQL 驱动的 AbandonedConnectionCleanupThread → 注销本应用类加载器注册的 JDBC 驱动，防止 Tomcat 停机/热部署时线程残留、内存泄漏、JVM 退不出去。
// 失败后果：contextInitialized 里任何异常都会被 catch 住，打印日志、关闭已创建的连接池，再抛 IllegalStateException，Tomcat 判定应用启动失败，整个站点访问不了（404/503），日志里能看到 Failed to initialise the JSP backend。
// 老师可能追问：为什么用监听器初始化连接池，而不是在某个 Servlet 里初始化？→ 连接池必须在任何请求到来前就绪，并且全局只有一份；监听器的 contextInitialized 是 Servlet 规范里最早的生命周期回调，且先于所有 Servlet 的 init()，所以在 Servlet.init() 里一定能取到 dataSource。
// 对照版本：backend/ 的 Spring Boot 版由 Spring 容器根据 application.properties 自动创建并注入 DataSource（底层同样是 HikariCP），不需要手写监听器；本类是在纯 Servlet 容器里的等价手工实现。
public class DataSourceListener implements ServletContextListener {

    // private static final Logger log：SLF4J 日志记录器，static final 表示全类共享一个、不可更换；getLogger(类名) 按类名创建。
    // logback.xml 把 com.luxury.hotel 的日志级别设为 DEBUG 并输出到控制台，所以启动、停止时的 info/error 都会出现在 Tomcat 控制台或 catalina.out 日志里，方便排查启动失败原因。
    private static final Logger log = LoggerFactory.getLogger(DataSourceListener.class);

    // @Override 是注解（给编译器的检查标记）：表示下面这个方法重写了 ServletContextListener 接口的 contextInitialized；名字或参数写错时编译直接报错，不会悄悄变成一个没人调用的新方法。
    // 这是应用启动回调：Tomcat 在 Web 应用启动阶段调用一次，参数 ServletContextEvent 封装了事件来源，用 event.getServletContext() 取出全局的 ServletContext。
    @Override
    public void contextInitialized(ServletContextEvent event) {
        // ServletContext 是整个 Web 应用共享的「全局域」（一个应用一份，所有用户、所有请求都能访问），后面用 setAttribute 往里面放连接池和应用状态。
        // 三个域的区别：ServletContext 全局共享（连接池、应用状态）；HttpSession 每个浏览器会话一份（登录用户 ViewUser）；request 每次请求一份（页面数据）。连接池必须全局唯一，所以放 ServletContext。
        ServletContext context = event.getServletContext();
        // HikariDataSource 变量声明在 try 外面并先置为 null：因为 catch 块要判断「池是否已经创建成功」，只有创建成功才需要 close()，避免对空引用操作。
        // HikariDataSource 同时实现了 javax.sql.DataSource 接口，所以放进 ServletContext 后，各处可以统一按 DataSource 类型取用。
        HikariDataSource dataSource = null;
        try {
            // HikariCP 是高性能 JDBC 连接池（Spring Boot 默认也用它）。连接池的意义：预先建立若干条数据库连接放在池子里，请求来了借一条、用完还回去，避免每个请求都重新建立 TCP 连接和做数据库认证。
            // HikariConfig 是连接池的配置对象：先逐项设置参数，再用它 new 出真正的连接池；下面几行就是全部配置项。
            HikariConfig config = new HikariConfig();
            // 最基础的连接信息：数据库地址、用户名、密码都来自 AppConfig（可被环境变量或 JVM 系统属性覆盖），驱动类名固定为 MySQL 8 的 com.mysql.cj.jdbc.Driver。
            // 密码来自 AppConfig.dbPassword()，注意不要把密码写进日志或异常消息里。
            config.setJdbcUrl(AppConfig.dbUrl());
            config.setUsername(AppConfig.dbUser());
            config.setPassword(AppConfig.dbPassword());
            config.setDriverClassName("com.mysql.cj.jdbc.Driver");
            // 计算最大连接数：读取 AppConfig.dbPoolSize()（默认 10），再用 Math.max(2, ...) 保证至少 2 条。
            // 为什么至少 2：如果只有 1 条，一个请求占着连接时另一个请求只能干等，容易自己把自己卡死。setMaximumPoolSize 决定同一时刻最多借出多少条连接，超出的请求会在超时时间内排队等待。
            int poolSize = Math.max(2, AppConfig.dbPoolSize());
            config.setMaximumPoolSize(poolSize);
            // 最小空闲连接数：Math.max(1, Math.min(5, poolSize)) 把值夹在 1 到 5 之间（池小于 5 时取池大小），保证池里始终保留 1~5 条随时可用的空闲连接，又不会空闲太多浪费数据库连接配额。
            config.setMinimumIdle(Math.max(1, Math.min(5, poolSize)));
            // 连接超时 30_000 毫秒（30 秒）：池里连接都被借走时，新请求最多等 30 秒，等不到就抛 SQLException，接口返回 500；数字里的下划线是 Java 字面量分隔符，30_000 就是 30000，只为易读。
            // 下一行 validationTimeout 5_000 毫秒（5 秒）：检测一条连接是否还活着（比如数据库重启后）的超时时间。
            config.setConnectionTimeout(30_000);
            config.setValidationTimeout(5_000);
            // 连接池名字 hotel-jsp-pool：会出现在 HikariCP 的日志和线程名里，排查连接问题时能一眼认出是哪个池。
            config.setPoolName("hotel-jsp-pool");

            // 根据配置真正创建连接池。HikariCP 默认会在构造时就尝试获取一条连接做初始化，所以数据库地址错、账号密码错或数据库没启动时，这里会直接抛异常，而不是等第一个请求才失败——启动阶段快速失败（fail fast）更容易发现问题。
            // 此时如果抛异常，dataSource 仍是 null，下面的 catch 不会重复关闭。
            dataSource = new HikariDataSource(config);
            // 把连接池放进 ServletContext，属性名固定为 "dataSource"——这是全项目的约定：ViewServlet、各 API Servlet（经 BaseApiServlet.dataSource()）、JwtAuthFilter、StatusServlet、HealthServlet 都用 getServletContext().getAttribute("dataSource") 取它。
            // 属性名写错会导致所有 Servlet 在 init() 时报 DataSource is not available，应用无法正常响应。
            context.setAttribute("dataSource", dataSource);
            // 同时把应用元信息封装成 AppStatus（JavaBean：appName、version、startTime）放进 ServletContext，属性名 appStatus。
            // 启动时间用 LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) 格式化成类似 2026-12-21 10:30:00 的字符串；/status 页面（StatusServlet 转发 status.jsp）用 EL 表达式 ${appStatus.appName}、${appStatus.version}、${appStatus.startTime} 通过 getter 读取并显示。
            context.setAttribute("appStatus", new AppStatus(
                    AppConfig.appName(),
                    AppConfig.appVersion(),
                    LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
            ));

            // 按配置决定是否自动初始化数据库：AppConfig.initSchema() 读 APP_INIT_SCHEMA（默认 true）；为 true 时调用 SchemaInitializer.initialize(dataSource)。
            // SchemaInitializer 内部先检查 users 表是否存在，已存在就跳过，所以第二次启动不会重复建表或灌数据。
            // 顺序说明：连接池已经创建并放进 ServletContext 之后才执行初始化；如果初始化抛出异常，会进入下面的 catch，关闭连接池并让启动失败。
            if (AppConfig.initSchema()) {
                SchemaInitializer.initialize(dataSource);
            }
            // SLF4J 的参数化日志：字符串里的 {} 是占位符，运行时替换成后面的 poolSize，比用 + 拼接更高效也更清晰。启动成功后控制台会看到类似 JSP backend started. Database pool ready (max=10). 的日志。
            log.info("JSP backend started. Database pool ready (max={}).", poolSize);
        // catch (Exception e) 捕获 try 块里所有异常（包括 SQLException、HikariCP 的运行时异常、配置解析异常等）。
        // 处理三步：① log.error 把错误信息和完整堆栈写进日志；② 如果连接池已经创建成功，先 close() 释放连接和后台线程；③ 抛 IllegalStateException。
        // 失败后果：contextInitialized 抛异常后，Tomcat 判定这个 Web 应用启动失败，整个站点无法访问（浏览器看到 404/503 或 Tomcat 错误页），日志里能看到 Failed to initialise the JSP backend 和根因；修好数据库或配置后重启 Tomcat 即可。
        } catch (Exception e) {
            log.error("Failed to initialise the JSP backend", e);
            if (dataSource != null) {
                // 关闭连接池：释放池里所有数据库连接并停止 HikariCP 的后台线程；创建成功但后续步骤失败时也要调用，避免资源泄漏。
                dataSource.close();
            }
            // 为什么要包一层再抛：contextInitialized 的方法签名没有声明受检异常，不能直接抛 SQLException；IllegalStateException 是运行时异常，表示「应用状态不对、无法启动」。Tomcat 捕获后会标记应用启动失败，并把异常和原始原因一起写进日志。
            throw new IllegalStateException("Failed to initialise data source", e);
        }
    }

    // 应用停止或重新部署（热部署）时由 Tomcat 调用一次，负责反向清理：关闭连接池 → 关闭 MySQL 驱动的清理线程 → 注销本应用注册的 JDBC 驱动。
    // 为什么必须清理：Tomcat 可能在同一 JVM 里运行多个 Web 应用或反复重载应用；如果本应用启动的线程和驱动没清理，Tomcat 会报内存泄漏警告（The web application appears to have started a thread but has failed to stop it），甚至导致 JVM 无法退出、重启时挂住。
    @Override
    public void contextDestroyed(ServletContextEvent event) {
        // 从 ServletContext 取出启动时放进去的连接池；这里先按 Object 类型取，因为属性可能为 null（例如启动就失败了），下面用 instanceof 判断真实类型后再关闭。
        Object dataSource = event.getServletContext().getAttribute("dataSource");
        // instanceof 模式匹配（Java 16+）：判断 dataSource 是不是 HikariDataSource，是的话直接绑定成变量 hikari，后面就能调用 hikari.close()，省去强制类型转换；如果启动失败没放进属性，这里是 null，判断为 false 直接跳过。
        if (dataSource instanceof HikariDataSource hikari) {
            hikari.close();
            log.info("Database pool closed.");
        }
        // 关闭 MySQL 驱动的非守护清理线程并注销驱动，
        // 否则 Tomcat 停机后 JVM 无法正常退出（应用重启时会挂住）。
        // 这一段用反射关闭 MySQL 驱动的 AbandonedConnectionCleanupThread（废弃连接清理线程）：MySQL Connector/J 会启动一个非守护线程清理被遗弃的连接，如果不主动关闭，Tomcat 停止时这个线程还活着，会导致 JVM 退出挂住或类加载器泄漏警告。
        // 反射三步：Class.forName(类全名) 加载类 → getMethod("checkedShutdown") 拿到静态方法 → invoke(null) 调用（静态方法第一个参数传 null）。
        // 为什么用反射而不是直接写 import 调用：如果驱动版本变化没有这个类，直接引用会编译或运行失败；反射包在 try/catch (Throwable) 里，类不存在就记一条 debug 日志继续，不影响停机流程。
        try {
            Class<?> cleanup = Class.forName("com.mysql.cj.jdbc.AbandonedConnectionCleanupThread");
            cleanup.getMethod("checkedShutdown").invoke(null);
        } catch (Throwable t) {
            log.debug("MySQL cleanup thread shutdown unavailable: {}", t.getMessage());
        }
        // 注销 JDBC 驱动：DriverManager.getDrivers() 返回一个 Enumeration（老式枚举，用法类似迭代器：hasMoreElements 判断还有没有、nextElement 取下一个）。
        // 只注销「由本 Web 应用的类加载器加载的驱动」：Tomcat 里每个应用有自己的类加载器，别的应用的驱动不能动；不注销的话，驱动会持有本应用的类加载器引用，热部署后旧类无法被回收，造成内存泄漏。
        // 这一步用 try/catch (Exception) 包住并只记 warn：清理失败不应该让停机流程报错中断。
        try {
            java.util.Enumeration<java.sql.Driver> drivers = java.sql.DriverManager.getDrivers();
            while (drivers.hasMoreElements()) {
                java.sql.Driver driver = drivers.nextElement();
                // getClass().getClassLoader() 是加载 DataSourceListener 的类加载器（即本 Web 应用的类加载器）；driver.getClass().getClassLoader() 是加载该驱动的类加载器。两者相同说明这个驱动是本应用加载的，才调用 DriverManager.deregisterDriver 注销。
                if (driver.getClass().getClassLoader() == getClass().getClassLoader()) {
                    java.sql.DriverManager.deregisterDriver(driver);
                }
            }
        } catch (Exception e) {
            log.warn("Failed to deregister JDBC drivers: {}", e.getMessage());
        }
    }
}
