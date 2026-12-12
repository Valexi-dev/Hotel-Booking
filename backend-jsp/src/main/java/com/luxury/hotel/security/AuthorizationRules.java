package com.luxury.hotel.security;

import com.luxury.hotel.util.JsonUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Map;

/**
 * 路由级授权规则：与原 Spring SecurityConfig 中声明的访问策略保持一致。
 * 先放行公开路径，再要求已认证身份，最后按角色判断是否允许访问。
 */
public final class AuthorizationRules {

    private AuthorizationRules() {
    }

    public static boolean enforce(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String method = request.getMethod();

        if (isPublic(method, path)) {
            return true;
        }

        AuthUser user = (AuthUser) request.getAttribute("authUser");
        if (user == null) {
            writeError(response, 401, "Unauthorized");
            return false;
        }

        if (!isAllowed(path, user.getRole())) {
            writeError(response, 403, "Forbidden");
            return false;
        }
        return true;
    }

    private static boolean isPublic(String method, String path) {
        if (path.startsWith("/api/auth/")) {
            return true;
        }
        if (path.equals("/api/health")) {
            return true;
        }
        if (!"GET".equalsIgnoreCase(method)) {
            return false;
        }
        return path.startsWith("/api/hotels")
                || path.startsWith("/api/rooms")
                || path.startsWith("/api/reviews/hotel/")
                || path.equals("/api/bookings/check")
                || path.equals("/api/bookings/availability")
                || path.startsWith("/api/users/profile-image/");
    }

    private static boolean isAllowed(String path, String role) {
        if (role == null) {
            return false;
        }
        String normalized = role.toUpperCase();

        if (path.startsWith("/api/analytics/") || path.equals("/api/analytics")
                || path.startsWith("/api/staff/") || path.equals("/api/staff")) {
            return "ADMIN".equals(normalized);
        }
        if (path.startsWith("/api/payments/") || path.equals("/api/payments")) {
            return "ADMIN".equals(normalized) || "CUSTOMER".equals(normalized);
        }
        if (path.startsWith("/api/reviews/") || path.equals("/api/reviews")) {
            return "ADMIN".equals(normalized) || "CUSTOMER".equals(normalized);
        }
        if (path.startsWith("/api/promotions/") || path.equals("/api/promotions")) {
            return "ADMIN".equals(normalized) || "CUSTOMER".equals(normalized);
        }
        // 预订、通知、收藏、用户等其余接口：只要已登录即放行，具体归属由业务层再校验。
        return true;
    }

    private static void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(JsonUtil.MAPPER.writeValueAsString(Map.of("message", message)));
    }
}
