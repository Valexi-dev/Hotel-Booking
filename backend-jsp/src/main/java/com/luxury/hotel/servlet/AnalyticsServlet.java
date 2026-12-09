package com.luxury.hotel.servlet;

import com.luxury.hotel.service.AnalyticsService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;

/**
 * Servlet implementation of /api/analytics/*. Access is restricted to ADMIN by
 * the JWT authorization rules.
 */
public class AnalyticsServlet extends BaseApiServlet {

    private AnalyticsService analyticsService;

    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        analyticsService = new AnalyticsService(dataSource);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path == null || !path.equals("/dashboard")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_OK, analyticsService.getDashboardAnalytics());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }
}
