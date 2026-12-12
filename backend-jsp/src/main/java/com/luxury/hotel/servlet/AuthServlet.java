package com.luxury.hotel.servlet;

import com.luxury.hotel.config.AppConfig;
import com.luxury.hotel.dao.UserDao;
import com.luxury.hotel.dto.AuthResponse;
import com.luxury.hotel.dto.LoginRequest;
import com.luxury.hotel.dto.RefreshRequest;
import com.luxury.hotel.dto.RegisterRequest;
import com.luxury.hotel.security.JwtUtil;
import com.luxury.hotel.util.ValidationUtil;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.mindrot.jbcrypt.BCrypt;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * /api/auth/* 接口：负责注册、登录、刷新令牌与登出。
 * 密码使用 BCrypt 加密存储与校验；登录成功后签发 access token 与 refresh token。
 */
public class AuthServlet extends BaseApiServlet {

    private static final Set<String> ROLES = Set.of("ADMIN", "CUSTOMER", "STAFF");

    private UserDao userDao;
    private JwtUtil jwtUtil;

    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        userDao = new UserDao(dataSource);
        jwtUtil = new JwtUtil(AppConfig.jwtSecret(), AppConfig.jwtExpirationMs(), AppConfig.jwtRefreshExpirationMs());
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        writeError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Method not allowed");
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path == null) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        switch (path) {
            case "/register" -> register(request, response);
            case "/login" -> login(request, response);
            case "/refresh" -> refresh(request, response);
            case "/logout" -> logout(response);
            default -> writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
        }
    }

    private void register(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        RegisterRequest body = readJson(request, RegisterRequest.class);
        Map<String, String> errors = body == null
                ? Map.of("request", "Request body is required")
                : ValidationUtil.validate(body);
        if (!errors.isEmpty()) {
            writeValidationError(response, errors);
            return;
        }

        String role = "CUSTOMER";
        if (body.getRole() != null) {
            role = body.getRole().toUpperCase();
            if (!ROLES.contains(role)) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Error: Invalid Role specified!");
                return;
            }
        }

        try {
            if (userDao.existsByEmail(body.getEmail())) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Error: Email is already in use!");
                return;
            }
            String hash = BCrypt.hashpw(body.getPassword(), BCrypt.gensalt());
            userDao.insert(body.getFirstName(), body.getLastName(), body.getEmail(), hash,
                    body.getPhone(), role);
            writeJson(response, HttpServletResponse.SC_CREATED, Map.of("message", "User registered successfully!"));
        } catch (SQLIntegrityConstraintViolationException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Error: Email is already in use!");
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void login(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        LoginRequest body = readJson(request, LoginRequest.class);
        Map<String, String> errors = body == null
                ? Map.of("request", "Request body is required")
                : ValidationUtil.validate(body);
        if (!errors.isEmpty()) {
            writeValidationError(response, errors);
            return;
        }

        try {
            Optional<UserDao.UserRecord> found = userDao.findByEmail(body.getEmail());
            if (found.isEmpty() || !BCrypt.checkpw(body.getPassword(), found.get().getPasswordHash())) {
                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid email or password");
                return;
            }
            UserDao.UserRecord user = found.get();
            if (!user.isActive()) {
                writeError(response, HttpServletResponse.SC_FORBIDDEN, "Account is inactive");
                return;
            }

            String accessToken = jwtUtil.generateAccessToken(user.getEmail());
            String refreshToken = jwtUtil.generateRefreshToken(user.getEmail());
            writeJson(response, HttpServletResponse.SC_OK, buildAuthResponse(user, accessToken, refreshToken));
        } catch (SQLException e) {
            throw new ServletException(e);
        } catch (IllegalArgumentException e) {
            log.error("Invalid password hash for user", e);
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid email or password");
        }
    }

    private void refresh(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        RefreshRequest body = readJson(request, RefreshRequest.class);
        Map<String, String> errors = body == null
                ? Map.of("refreshToken", "Refresh token is required")
                : ValidationUtil.validate(body);
        if (!errors.isEmpty()) {
            writeValidationError(response, errors);
            return;
        }

        String token = body.getRefreshToken();
        if (!jwtUtil.validate(token)) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired refresh token");
            return;
        }

        try {
            String email = jwtUtil.getEmail(token);
            Optional<UserDao.UserRecord> found = userDao.findByEmail(email);
            if (found.isEmpty()) {
                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired refresh token");
                return;
            }
            String accessToken = jwtUtil.generateAccessToken(email);
            writeJson(response, HttpServletResponse.SC_OK, buildAuthResponse(found.get(), accessToken, token));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void logout(HttpServletResponse response) throws IOException {
        writeJson(response, HttpServletResponse.SC_OK, Map.of("message", "You have been logged out successfully!"));
    }

    private AuthResponse buildAuthResponse(UserDao.UserRecord user, String accessToken, String refreshToken) {
        return new AuthResponse(
                accessToken,
                refreshToken,
                user.getEmail(),
                user.getRole(),
                user.getFirstName(),
                user.getLastName(),
                user.getId(),
                user.getPhone(),
                user.getProfileImage()
        );
    }
}
