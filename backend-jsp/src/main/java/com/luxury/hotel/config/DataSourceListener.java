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
public class DataSourceListener implements ServletContextListener {

    private static final Logger log = LoggerFactory.getLogger(DataSourceListener.class);

    @Override
    public void contextInitialized(ServletContextEvent event) {
        ServletContext context = event.getServletContext();
        HikariDataSource dataSource = null;
        try {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(AppConfig.dbUrl());
            config.setUsername(AppConfig.dbUser());
            config.setPassword(AppConfig.dbPassword());
            config.setDriverClassName("com.mysql.cj.jdbc.Driver");
            int poolSize = Math.max(2, AppConfig.dbPoolSize());
            config.setMaximumPoolSize(poolSize);
            config.setMinimumIdle(Math.max(1, Math.min(5, poolSize)));
            config.setConnectionTimeout(30_000);
            config.setValidationTimeout(5_000);
            config.setPoolName("hotel-jsp-pool");

            dataSource = new HikariDataSource(config);
            context.setAttribute("dataSource", dataSource);
            context.setAttribute("appStatus", new AppStatus(
                    AppConfig.appName(),
                    AppConfig.appVersion(),
                    LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
            ));

            if (AppConfig.initSchema()) {
                SchemaInitializer.initialize(dataSource);
            }
            log.info("JSP backend started. Database pool ready (max={}).", poolSize);
        } catch (Exception e) {
            log.error("Failed to initialise the JSP backend", e);
            if (dataSource != null) {
                dataSource.close();
            }
            throw new IllegalStateException("Failed to initialise data source", e);
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        Object dataSource = event.getServletContext().getAttribute("dataSource");
        if (dataSource instanceof HikariDataSource hikari) {
            hikari.close();
            log.info("Database pool closed.");
        }
        // 关闭 MySQL 驱动的非守护清理线程并注销驱动，
        // 否则 Tomcat 停机后 JVM 无法正常退出（应用重启时会挂住）。
        try {
            Class<?> cleanup = Class.forName("com.mysql.cj.jdbc.AbandonedConnectionCleanupThread");
            cleanup.getMethod("checkedShutdown").invoke(null);
        } catch (Throwable t) {
            log.debug("MySQL cleanup thread shutdown unavailable: {}", t.getMessage());
        }
        try {
            java.util.Enumeration<java.sql.Driver> drivers = java.sql.DriverManager.getDrivers();
            while (drivers.hasMoreElements()) {
                java.sql.Driver driver = drivers.nextElement();
                if (driver.getClass().getClassLoader() == getClass().getClassLoader()) {
                    java.sql.DriverManager.deregisterDriver(driver);
                }
            }
        } catch (Exception e) {
            log.warn("Failed to deregister JDBC drivers: {}", e.getMessage());
        }
    }
}
