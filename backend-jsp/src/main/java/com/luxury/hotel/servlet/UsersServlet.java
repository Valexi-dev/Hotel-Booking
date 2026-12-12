package com.luxury.hotel.servlet;

import com.luxury.hotel.dao.UserDao;
import com.luxury.hotel.dto.UserDTO;
import com.luxury.hotel.security.AuthUser;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Optional;

/**
 * /api/users/* 接口：管理员查看客户列表、登录用户读取与修改个人资料、管理员删除用户。
 */
public class UsersServlet extends BaseApiServlet {

    private UserDao userDao;

    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        userDao = new UserDao(dataSource);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path == null || path.equals("/")) {
            listCustomers(request, response);
        } else if (path.equals("/profile")) {
            getProfile(request, response);
        } else {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
        }
    }

    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path != null && path.equals("/profile")) {
            updateProfile(request, response);
        } else {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
        }
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path == null || path.equals("/")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        if (!requireAdmin(request, response)) {
            return;
        }
        long id;
        try {
            id = Long.parseLong(path.substring(1));
        } catch (NumberFormatException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid user id");
            return;
        }
        try {
            if (!userDao.deleteById(id)) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found", "User not found with id: " + id);
                return;
            }
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void listCustomers(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        if (!requireAdmin(request, response)) {
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_OK, userDao.findCustomers());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void getProfile(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        try {
            Optional<UserDao.UserRecord> found = userDao.findByEmail(authUser.getEmail());
            if (found.isEmpty()) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "User not found with email: " + authUser.getEmail());
                return;
            }
            writeJson(response, HttpServletResponse.SC_OK, found.get().toDTO());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void updateProfile(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        UserDTO body = readJson(request, UserDTO.class);
        if (body == null) {
            writeValidationError(response, java.util.Map.of("request", "Request body is required"));
            return;
        }
        try {
            Optional<UserDao.UserRecord> found = userDao.findByEmail(authUser.getEmail());
            if (found.isEmpty()) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "User not found with email: " + authUser.getEmail());
                return;
            }
            UserDao.UserRecord current = found.get();
            String firstName = body.getFirstName() != null ? body.getFirstName() : current.getFirstName();
            String lastName = body.getLastName() != null ? body.getLastName() : current.getLastName();
            String phone = body.getPhone() != null ? body.getPhone() : current.getPhone();
            String profileImage = body.getProfileImage() != null ? body.getProfileImage() : current.getProfileImage();

            userDao.updateProfile(current.getId(), firstName, lastName, phone, profileImage);
            writeJson(response, HttpServletResponse.SC_OK, new UserDTO(
                    current.getId(), firstName, lastName, current.getEmail(), phone,
                    current.getRole(), profileImage, current.getStatus()));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private boolean requireAdmin(HttpServletRequest request, HttpServletResponse response) throws IOException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return false;
        }
        if (!"ADMIN".equalsIgnoreCase(authUser.getRole())) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return false;
        }
        return true;
    }
}
