package com.luxury.hotel.servlet;

import com.luxury.hotel.dao.HotelDao;
import com.luxury.hotel.dao.RoomDao;
import com.luxury.hotel.dto.HotelDTO;
import com.luxury.hotel.dto.RoomDTO;
import com.luxury.hotel.security.AuthUser;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * /api/hotels/* 接口：酒店的查询（含按城市/国家/关键字搜索、附带最低房价）
 * 与维护操作。新增、修改、删除仅限 ADMIN。
 */
public class HotelServlet extends BaseApiServlet {

    private HotelDao hotelDao;
    private RoomDao roomDao;

    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        hotelDao = new HotelDao(dataSource);
        roomDao = new RoomDao(dataSource);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path == null || path.equals("/")) {
            listHotels(request, response);
            return;
        }
        String[] segments = path.substring(1).split("/");
        Long hotelId = parseId(segments[0]);
        if (hotelId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
            return;
        }
        try {
            if (segments.length == 1) {
                Optional<HotelDTO> hotel = hotelDao.findById(hotelId);
                if (hotel.isEmpty()) {
                    writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                            "Hotel not found with id: " + hotelId);
                    return;
                }
                writeJson(response, HttpServletResponse.SC_OK, hotel.get());
            } else if (segments.length == 2 && segments[1].equals("rooms")) {
                List<RoomDTO> rooms = roomDao.findByHotelId(hotelId);
                writeJson(response, HttpServletResponse.SC_OK, rooms);
            } else if (segments.length == 2 && segments[1].equals("available-rooms")) {
                List<RoomDTO> rooms = roomDao.findAvailableByHotelId(hotelId);
                writeJson(response, HttpServletResponse.SC_OK, rooms);
            } else {
                writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            }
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
        HotelDTO body = readJson(request, HotelDTO.class);
        if (body == null) {
            writeValidationError(response, java.util.Map.of("request", "Request body is required"));
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_CREATED, hotelDao.insert(body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        Long hotelId = parseSingleId(request);
        if (hotelId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
            return;
        }
        if (!requireAdmin(request, response)) {
            return;
        }
        HotelDTO body = readJson(request, HotelDTO.class);
        if (body == null) {
            writeValidationError(response, java.util.Map.of("request", "Request body is required"));
            return;
        }
        try {
            if (!hotelDao.update(hotelId, body)) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Hotel not found with id: " + hotelId);
                return;
            }
            writeJson(response, HttpServletResponse.SC_OK, hotelDao.findById(hotelId).orElseThrow());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        Long hotelId = parseSingleId(request);
        if (hotelId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
            return;
        }
        if (!requireAdmin(request, response)) {
            return;
        }
        try {
            if (!hotelDao.deleteById(hotelId)) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Hotel not found with id: " + hotelId);
                return;
            }
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void listHotels(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        String city = request.getParameter("city");
        String country = request.getParameter("country");
        String search = request.getParameter("search");
        try {
            List<HotelDTO> hotels = (city != null || country != null || search != null)
                    ? hotelDao.search(city, country, search)
                    : hotelDao.findAll();
            writeJson(response, HttpServletResponse.SC_OK, hotels);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private Long parseSingleId(HttpServletRequest request) {
        String path = request.getPathInfo();
        if (path == null || path.equals("/")) {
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
}
