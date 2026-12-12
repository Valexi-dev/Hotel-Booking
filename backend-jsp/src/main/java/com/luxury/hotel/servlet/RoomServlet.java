package com.luxury.hotel.servlet;

import com.luxury.hotel.dao.HotelDao;
import com.luxury.hotel.dao.RoomDao;
import com.luxury.hotel.dto.RoomDTO;
import com.luxury.hotel.security.AuthUser;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * /api/rooms/* 接口：房间的查询与维护。新增、修改、删除仅限 ADMIN；
 * 单独的房态修改（PATCH /{id}/status）允许 ADMIN 与 STAFF 操作。
 */
public class RoomServlet extends BaseApiServlet {

    private static final Set<String> ROOM_STATUSES = Set.of("AVAILABLE", "BOOKED", "OCCUPIED", "MAINTENANCE");

    private RoomDao roomDao;
    private HotelDao hotelDao;

    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        roomDao = new RoomDao(dataSource);
        hotelDao = new HotelDao(dataSource);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        String path = request.getPathInfo();
        try {
            if (path == null || path.equals("/")) {
                List<RoomDTO> rooms = roomDao.findAll();
                writeJson(response, HttpServletResponse.SC_OK, rooms);
                return;
            }
            Long roomId = parseSingleId(path);
            if (roomId == null) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid room id");
                return;
            }
            Optional<RoomDTO> room = roomDao.findById(roomId);
            if (room.isEmpty()) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Room not found with id: " + roomId);
                return;
            }
            writeJson(response, HttpServletResponse.SC_OK, room.get());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path != null && !path.equals("/")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        if (!requireAdmin(request, response)) {
            return;
        }
        RoomDTO body = readJson(request, RoomDTO.class);
        if (body == null) {
            writeValidationError(response, java.util.Map.of("request", "Request body is required"));
            return;
        }
        String status = normalizeStatus(body.getRoomStatus());
        if (status == null) {
            writeValidationError(response, java.util.Map.of("roomStatus", "roomStatus is required"));
            return;
        }
        if (body.getHotelId() == null) {
            writeValidationError(response, java.util.Map.of("hotelId", "hotelId is required"));
            return;
        }
        if (body.getCategoryId() == null) {
            writeValidationError(response, java.util.Map.of("categoryId", "categoryId is required"));
            return;
        }
        try {
            if (!hotelDao.existsById(body.getHotelId())) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Hotel not found with id: " + body.getHotelId());
                return;
            }
            if (!roomDao.categoryExists(body.getCategoryId())) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Category not found with id: " + body.getCategoryId());
                return;
            }
            body.setRoomStatus(status);
            writeJson(response, HttpServletResponse.SC_CREATED, roomDao.insert(body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        Long roomId = parseSingleId(request.getPathInfo());
        if (roomId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid room id");
            return;
        }
        if (!requireAdmin(request, response)) {
            return;
        }
        RoomDTO body = readJson(request, RoomDTO.class);
        if (body == null) {
            writeValidationError(response, java.util.Map.of("request", "Request body is required"));
            return;
        }
        String status = normalizeStatus(body.getRoomStatus());
        if (status == null) {
            writeValidationError(response, java.util.Map.of("roomStatus", "roomStatus is required"));
            return;
        }
        if (body.getHotelId() == null) {
            writeValidationError(response, java.util.Map.of("hotelId", "hotelId is required"));
            return;
        }
        if (body.getCategoryId() == null) {
            writeValidationError(response, java.util.Map.of("categoryId", "categoryId is required"));
            return;
        }
        try {
            if (!roomDao.existsById(roomId)) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Room not found with id: " + roomId);
                return;
            }
            if (!hotelDao.existsById(body.getHotelId())) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Hotel not found with id: " + body.getHotelId());
                return;
            }
            if (!roomDao.categoryExists(body.getCategoryId())) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Room Category not found with id: " + body.getCategoryId());
                return;
            }
            body.setRoomStatus(status);
            if (!roomDao.update(roomId, body)) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Room not found with id: " + roomId);
                return;
            }
            writeJson(response, HttpServletResponse.SC_OK, roomDao.findById(roomId).orElseThrow());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        Long roomId = parseSingleId(request.getPathInfo());
        if (roomId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid room id");
            return;
        }
        if (!requireAdmin(request, response)) {
            return;
        }
        try {
            if (!roomDao.deleteById(roomId)) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Room not found with id: " + roomId);
                return;
            }
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPatch(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path == null || !path.endsWith("/status")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        Long roomId = parseSingleId(path.substring(0, path.length() - "/status".length()));
        if (roomId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid room id");
            return;
        }
        if (!requireStaffOrAdmin(request, response)) {
            return;
        }
        Map<?, ?> body = readJson(request, Map.class);
        Object rawStatus = body == null ? null : body.get("status");
        if (rawStatus == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        String status = normalizeStatus(rawStatus.toString());
        if (status == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid room status: " + rawStatus);
            return;
        }
        try {
            Optional<RoomDTO> updated = roomDao.updateStatus(roomId, status);
            if (updated.isEmpty()) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Room not found with id: " + roomId);
                return;
            }
            writeJson(response, HttpServletResponse.SC_OK, updated.get());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private String normalizeStatus(String status) {
        if (status == null) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        return ROOM_STATUSES.contains(normalized) ? normalized : null;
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

    private boolean requireAdmin(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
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

    private boolean requireStaffOrAdmin(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return false;
        }
        String role = authUser.getRole();
        if (!"ADMIN".equalsIgnoreCase(role) && !"STAFF".equalsIgnoreCase(role)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return false;
        }
        return true;
    }
}
