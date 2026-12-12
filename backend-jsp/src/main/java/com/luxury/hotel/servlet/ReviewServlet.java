package com.luxury.hotel.servlet;

import com.luxury.hotel.dto.ReviewDTO;
import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.service.ReviewService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

/**
 * /api/reviews/* 接口：按酒店查询评价（公开）、登录用户提交评价、管理员删除评价。
 */
public class ReviewServlet extends BaseApiServlet {

    private ReviewService reviewService;

    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        reviewService = new ReviewService(dataSource);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path != null && path.startsWith("/hotel/")) {
            Long hotelId = parseId(path.substring("/hotel/".length()));
            if (hotelId == null) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
                return;
            }
            try {
                writeJson(response, HttpServletResponse.SC_OK, reviewService.getReviewsByHotelId(hotelId));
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
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        ReviewDTO body = readJson(request, ReviewDTO.class);
        if (body == null) {
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_CREATED, reviewService.submitReview(body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        if (authUser == null || !"ADMIN".equalsIgnoreCase(authUser.getRole())) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return;
        }
        Long reviewId = parseSingleId(request.getPathInfo());
        if (reviewId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid review id");
            return;
        }
        try {
            reviewService.deleteReview(reviewId);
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
        return parseId(segments[0]);
    }

    private Long parseId(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
