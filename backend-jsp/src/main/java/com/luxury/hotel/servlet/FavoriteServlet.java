package com.luxury.hotel.servlet;

import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.service.FavoriteService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;

/**
 * /api/favorites/* 接口：查询当前用户的收藏酒店、新增收藏与取消收藏，均需登录。
 */
public class FavoriteServlet extends BaseApiServlet {

    private FavoriteService favoriteService;

    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        favoriteService = new FavoriteService(dataSource);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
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
        try {
            writeJson(response, HttpServletResponse.SC_OK,
                    favoriteService.getFavoriteHotelIds(authUser.getEmail()));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        Long hotelId = parseSingleId(request.getPathInfo());
        if (hotelId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
            return;
        }
        try {
            favoriteService.addFavorite(authUser.getEmail(), hotelId);
            response.setStatus(HttpServletResponse.SC_OK);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        Long hotelId = parseSingleId(request.getPathInfo());
        if (hotelId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
            return;
        }
        try {
            favoriteService.removeFavorite(authUser.getEmail(), hotelId);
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
}
