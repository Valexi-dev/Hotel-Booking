package com.luxury.hotel.filter;

import com.luxury.hotel.config.AppConfig;
import com.luxury.hotel.dao.UserAuthDao;
import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.security.AuthorizationRules;
import com.luxury.hotel.security.JwtUtil;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Optional;

/**
 * JWT 认证过滤器：解析 Authorization 头中的 Bearer 令牌，通过 JDBC 查出用户身份，
 * 把 AuthUser 放入请求属性，然后交给 {@link AuthorizationRules} 做路由级授权。
 */
public class JwtAuthFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);

    private UserAuthDao userAuthDao;
    private JwtUtil jwtUtil;

    @Override
    public void init(FilterConfig filterConfig) {
        Object dataSource = filterConfig.getServletContext().getAttribute("dataSource");
        if (dataSource instanceof DataSource ds) {
            this.userAuthDao = new UserAuthDao(ds);
            this.jwtUtil = new JwtUtil(
                    AppConfig.jwtSecret(),
                    AppConfig.jwtExpirationMs(),
                    AppConfig.jwtRefreshExpirationMs()
            );
        } else {
            log.error("DataSource is not available; JWT filter will reject API requests.");
        }
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        if (userAuthDao == null || jwtUtil == null) {
            writeError(httpResponse, 503, "Authentication service unavailable");
            return;
        }

        AuthUser authUser = null;
        String authError = null;
        String token = parseToken(httpRequest);

        if (token != null) {
            if (jwtUtil.validate(token)) {
                String email = jwtUtil.getEmail(token);
                try {
                    Optional<AuthUser> found = userAuthDao.findByEmail(email);
                    if (found.isPresent() && found.get().isActive()) {
                        authUser = found.get();
                    } else {
                        authError = "User is inactive or not found";
                    }
                } catch (SQLException e) {
                    log.error("Failed to load authenticated user", e);
                    writeError(httpResponse, 503, "Authentication service unavailable");
                    return;
                }
            } else {
                authError = "Invalid or expired token";
            }
        }

        httpRequest.setAttribute("authUser", authUser);
        if (authUser != null) {
            httpRequest.setAttribute("authUserId", authUser.getId());
            httpRequest.setAttribute("authEmail", authUser.getEmail());
            httpRequest.setAttribute("authRole", authUser.getRole());
        }
        if (authError != null) {
            httpRequest.setAttribute("authError", authError);
        }

        if (!AuthorizationRules.enforce(httpRequest, httpResponse)) {
            return;
        }

        chain.doFilter(request, response);
    }

    private String parseToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            return token.isEmpty() ? null : token;
        }
        return null;
    }

    private void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"message\":\"" + message + "\"}");
    }
}
