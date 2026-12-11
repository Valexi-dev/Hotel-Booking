package com.luxury.hotel.servlet;

import com.luxury.hotel.config.AppConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Public health endpoint used by Docker and the status page.
 */
public class HealthServlet extends BaseApiServlet {

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws java.io.IOException {
        boolean databaseUp = false;
        try {
            DataSource dataSource = dataSource();
            if (dataSource != null) {
                try (Connection connection = dataSource.getConnection();
                     PreparedStatement statement = connection.prepareStatement("SELECT 1");
                     ResultSet rs = statement.executeQuery()) {
                    databaseUp = rs.next();
                }
            }
        } catch (Exception e) {
            log.warn("Database health check failed: {}", e.getMessage());
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", databaseUp ? "UP" : "DOWN");
        body.put("database", databaseUp ? "UP" : "DOWN");
        body.put("app", AppConfig.appName());
        body.put("version", AppConfig.appVersion());
        body.put("timestamp", Instant.now().toString());
        if (!databaseUp) {
            body.put("message", "Database unavailable");
        }

        writeJson(response, databaseUp ? 200 : 503, body);
    }
}
