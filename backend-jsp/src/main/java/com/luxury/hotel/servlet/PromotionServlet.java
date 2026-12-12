package com.luxury.hotel.servlet;

import com.luxury.hotel.dto.PromotionDTO;
import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.service.PromotionService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

/**
 * /api/promotions/* 接口：包含促销码校验（GET /verify/{code}）以及管理员端的
 * 活动增删改查。
 */
public class PromotionServlet extends BaseApiServlet {

    private PromotionService promotionService;

    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        promotionService = new PromotionService(dataSource);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path != null && path.startsWith("/verify/")) {
            String code = path.substring("/verify/".length());
            try {
                writeJson(response, HttpServletResponse.SC_OK, promotionService.verifyPromoCode(code));
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        if (path == null || path.equals("/")) {
            if (!requireAdmin(request, response)) {
                return;
            }
            try {
                writeJson(response, HttpServletResponse.SC_OK, promotionService.getAllPromotions());
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path != null && !path.equals("/")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        if (!requireAdmin(request, response)) {
            return;
        }
        PromotionDTO body = readJson(request, PromotionDTO.class);
        if (body == null) {
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_CREATED, promotionService.createPromotion(body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        Long promotionId = parseSingleId(request.getPathInfo());
        if (promotionId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid promotion id");
            return;
        }
        if (!requireAdmin(request, response)) {
            return;
        }
        PromotionDTO body = readJson(request, PromotionDTO.class);
        if (body == null) {
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_OK,
                    promotionService.updatePromotion(promotionId, body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        Long promotionId = parseSingleId(request.getPathInfo());
        if (promotionId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid promotion id");
            return;
        }
        if (!requireAdmin(request, response)) {
            return;
        }
        try {
            promotionService.deletePromotion(promotionId);
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private Long parseSingleId(String path) {
        if (path == null || path.length() < 2 || path.equals("/")) {
            return null;
        }
        String[] segments = path.substring(1).split("/");
        if (segments.length != 1) {
            return null;
        }
        try {
            return Long.parseLong(segments[0]);
        } catch (NumberFormatException e) {
            return null;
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
