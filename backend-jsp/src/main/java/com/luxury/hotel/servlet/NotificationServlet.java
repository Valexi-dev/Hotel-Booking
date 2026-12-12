package com.luxury.hotel.servlet;

import com.luxury.hotel.dao.NotificationDao;
import com.luxury.hotel.dto.NotificationDTO;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Optional;

/**
 * /api/notifications/* 接口：按用户查询站内通知、单条标记已读以及全部标记已读。
 */
public class NotificationServlet extends BaseApiServlet {

    private NotificationDao notificationDao;

    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        notificationDao = new NotificationDao(dataSource);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path == null || !path.startsWith("/user/")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        Long userId = parseId(path.substring("/user/".length()));
        if (userId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid user id");
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_OK, notificationDao.findByUserId(userId));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPatch(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path == null || !path.endsWith("/read")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        Long notificationId = parseId(path.substring(1, path.length() - "/read".length()));
        if (notificationId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid notification id");
            return;
        }
        try {
            Optional<NotificationDTO> updated = notificationDao.markRead(notificationId);
            if (updated.isEmpty()) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Notification not found with id: " + notificationId);
                return;
            }
            writeJson(response, HttpServletResponse.SC_OK, updated.get());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path == null || !path.startsWith("/user/") || !path.endsWith("/read-all")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        Long userId = parseId(path.substring("/user/".length(), path.length() - "/read-all".length()));
        if (userId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid user id");
            return;
        }
        try {
            notificationDao.markAllRead(userId);
            response.setStatus(HttpServletResponse.SC_OK);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private Long parseId(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
