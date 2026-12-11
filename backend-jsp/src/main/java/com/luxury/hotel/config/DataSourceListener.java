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
 * Creates the shared HikariCP pool and exposes application metadata to JSP pages.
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
        // Stops the MySQL driver's non-daemon cleanup thread and unregisters the
        // driver, otherwise Tomcat's JVM can hang after shutdown.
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
