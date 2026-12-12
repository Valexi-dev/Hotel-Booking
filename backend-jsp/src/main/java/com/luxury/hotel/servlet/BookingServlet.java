package com.luxury.hotel.servlet;

import com.luxury.hotel.dto.BookingDTO;
import com.luxury.hotel.dto.BookingRequest;
import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.service.BookingService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * /api/bookings/* 接口：预订的查询、创建、状态流转与取消。
 * 权限约定：/my 只返回当前登录用户自己的订单；列表与改状态需要 ADMIN 或 STAFF；
 * 客户只能为自己的账号下单与取消。
 */
public class BookingServlet extends BaseApiServlet {

    private BookingService bookingService;

    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        bookingService = new BookingService(dataSource);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path == null || path.equals("/")) {
            if (!requireStaffOrAdmin(request, response)) {
                return;
            }
            try {
                writeJson(response, HttpServletResponse.SC_OK,
                        bookingService.getAllBookingsForUser(authUser(request)));
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        if (path.equals("/my")) {
            AuthUser authUser = authUser(request);
            if (authUser == null) {
                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
                return;
            }
            try {
                writeJson(response, HttpServletResponse.SC_OK,
                        bookingService.getBookingsByUserId(authUser.getId()));
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        if (path.equals("/check")) {
            checkAvailability(request, response);
            return;
        }
        if (path.equals("/availability")) {
            checkHotelAvailability(request, response);
            return;
        }
        Long bookingId = parseSingleId(path);
        if (bookingId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid booking id");
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_OK, bookingService.getBookingById(bookingId));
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
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        BookingRequest body = readJson(request, BookingRequest.class);
        if (body == null) {
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        Map<String, String> errors = validate(body);
        if (!errors.isEmpty()) {
            writeValidationError(response, errors);
            return;
        }
        if (!"ADMIN".equalsIgnoreCase(authUser.getRole())
                && !authUser.getId().equals(body.getUserId())) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    "You can only create bookings for your own account.");
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_CREATED, bookingService.createBooking(body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path == null || path.length() < 2) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        String[] segments = path.substring(1).split("/");
        if (segments.length != 2) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        Long bookingId = parseId(segments[0]);
        if (bookingId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid booking id");
            return;
        }
        if (segments[1].equals("status")) {
            if (!requireStaffOrAdmin(request, response)) {
                return;
            }
            Map<?, ?> statusMap = readJson(request, Map.class);
            Object rawStatus = statusMap == null ? null : statusMap.get("status");
            if (rawStatus == null) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }
            try {
                BookingDTO updated = bookingService.updateBookingStatus(bookingId, rawStatus.toString());
                writeJson(response, HttpServletResponse.SC_OK, updated);
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        if (segments[1].equals("cancel")) {
            AuthUser authUser = authUser(request);
            if (authUser == null) {
                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
                return;
            }
            try {
                writeJson(response, HttpServletResponse.SC_OK,
                        bookingService.cancelBooking(bookingId, authUser));
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
    }

    private void checkAvailability(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String roomIdParam = request.getParameter("roomId");
        String checkInParam = request.getParameter("checkIn");
        String checkOutParam = request.getParameter("checkOut");
        if (roomIdParam == null || checkInParam == null || checkOutParam == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "roomId, checkIn and checkOut are required");
            return;
        }
        long roomId;
        try {
            roomId = Long.parseLong(roomIdParam);
        } catch (NumberFormatException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid room id");
            return;
        }
        LocalDate checkIn;
        LocalDate checkOut;
        try {
            checkIn = LocalDate.parse(checkInParam);
            checkOut = LocalDate.parse(checkOutParam);
        } catch (DateTimeParseException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid date format");
            return;
        }
        Integer guests = parseGuestCount(request.getParameter("guests"));
        if (guests == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid guest count");
            return;
        }
        String dateError = validateStayDates(checkIn, checkOut);
        if (dateError != null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, dateError);
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_OK,
                    bookingService.checkAvailability(roomId, checkIn, checkOut, guests));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private void checkHotelAvailability(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String hotelIdParam = request.getParameter("hotelId");
        String checkInParam = request.getParameter("checkIn");
        String checkOutParam = request.getParameter("checkOut");
        if (hotelIdParam == null || checkInParam == null || checkOutParam == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "hotelId, checkIn and checkOut are required");
            return;
        }
        long hotelId;
        try {
            hotelId = Long.parseLong(hotelIdParam);
        } catch (NumberFormatException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
            return;
        }
        LocalDate checkIn;
        LocalDate checkOut;
        try {
            checkIn = LocalDate.parse(checkInParam);
            checkOut = LocalDate.parse(checkOutParam);
        } catch (DateTimeParseException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid date format");
            return;
        }
        Integer guests = parseGuestCount(request.getParameter("guests"));
        if (guests == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid guest count");
            return;
        }
        String dateError = validateStayDates(checkIn, checkOut);
        if (dateError != null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, dateError);
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_OK,
                    bookingService.checkHotelAvailability(hotelId, checkIn, checkOut, guests));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private Integer parseGuestCount(String value) {
        if (value == null || value.trim().isEmpty()) {
            return 1;
        }
        try {
            int guests = Integer.parseInt(value.trim());
            return guests < 1 ? null : guests;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String validateStayDates(LocalDate checkIn, LocalDate checkOut) {
        if (!checkOut.isAfter(checkIn)) {
            return "Check-out date must be after check-in date";
        }
        if (checkIn.isBefore(LocalDate.now())) {
            return "Check-in date must be in the present or future";
        }
        return null;
    }

    private Map<String, String> validate(BookingRequest body) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (body.getUserId() == null) {
            errors.put("userId", "User ID is required");
        }
        if (body.getRoomId() == null) {
            errors.put("roomId", "Room ID is required");
        }
        if (body.getCheckInDate() == null) {
            errors.put("checkInDate", "Check-in date is required");
        } else if (body.getCheckInDate().isBefore(LocalDate.now())) {
            errors.put("checkInDate", "Check-in date must be in the present or future");
        }
        if (body.getCheckOutDate() == null) {
            errors.put("checkOutDate", "Check-out date is required");
        } else if (body.getCheckInDate() != null
                && !body.getCheckOutDate().isAfter(body.getCheckInDate())) {
            errors.put("checkOutDate", "Check-out date must be after check-in date");
        }
        if (body.getGuestCount() == null) {
            errors.put("guestCount", "Guest count is required");
        } else if (body.getGuestCount() < 1) {
            errors.put("guestCount", "Guest count must be at least 1");
        }
        return errors;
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

    private boolean requireStaffOrAdmin(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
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
