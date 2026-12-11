package com.luxury.hotel.servlet;

import com.luxury.hotel.bean.AppStatus;
import com.luxury.hotel.config.AppConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Server-rendered status page demonstrating JSP + JavaBean usage.
 */
public class StatusServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        AppStatus appStatus = (AppStatus) getServletContext().getAttribute("appStatus");
        if (appStatus == null) {
            appStatus = new AppStatus(
                    AppConfig.appName(),
                    AppConfig.appVersion(),
                    LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
            );
        }

        String dbStatus = "DOWN";
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource != null) {
            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement("SELECT 1");
                 ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    dbStatus = "UP";
                }
            } catch (Exception e) {
                log("Database status check failed", e);
            }
        }

        request.setAttribute("appStatus", appStatus);
        request.setAttribute("dbStatus", dbStatus);
        request.getRequestDispatcher("/WEB-INF/views/status.jsp").forward(request, response);
    }
}
