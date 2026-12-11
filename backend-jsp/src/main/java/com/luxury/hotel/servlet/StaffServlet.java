package com.luxury.hotel.servlet;

import com.luxury.hotel.dto.StaffDTO;
import com.luxury.hotel.service.StaffService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

/**
 * Servlet implementation of /api/staff/*. Access is restricted to ADMIN by the
 * JWT authorization rules, mirroring the old SecurityConfig.
 */
public class StaffServlet extends BaseApiServlet {

    private StaffService staffService;

    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        staffService = new StaffService(dataSource);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        try {
            if (path == null || path.equals("/")) {
                writeJson(response, HttpServletResponse.SC_OK, staffService.getAllStaff());
                return;
            }
            if (path.startsWith("/hotel/")) {
                Long hotelId = parseId(path.substring("/hotel/".length()));
                if (hotelId == null) {
                    writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
                    return;
                }
                writeJson(response, HttpServletResponse.SC_OK, staffService.getStaffByHotelId(hotelId));
                return;
            }
            Long staffId = parseSingleId(path);
            if (staffId == null) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid staff id");
                return;
            }
            writeJson(response, HttpServletResponse.SC_OK, staffService.getStaffById(staffId));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path != null && !path.equals("/")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        StaffDTO body = readJson(request, StaffDTO.class);
        if (body == null) {
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_CREATED, staffService.createStaff(body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        Long staffId = parseSingleId(request.getPathInfo());
        if (staffId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid staff id");
            return;
        }
        StaffDTO body = readJson(request, StaffDTO.class);
        if (body == null) {
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_OK, staffService.updateStaff(staffId, body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        Long staffId = parseSingleId(request.getPathInfo());
        if (staffId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid staff id");
            return;
        }
        try {
            staffService.deleteStaff(staffId);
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
