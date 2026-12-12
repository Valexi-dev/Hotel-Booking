package com.luxury.hotel.servlet;

import com.luxury.hotel.dto.PaymentRequest;
import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.service.PaymentService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * /api/payments/* 接口：提交支付、按订单查询支付记录、管理员查看全部支付与退款。
 */
public class PaymentServlet extends BaseApiServlet {

    private PaymentService paymentService;

    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        paymentService = new PaymentService(dataSource);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path == null || path.equals("/")) {
            if (!requireAdmin(request, response)) {
                return;
            }
            try {
                writeJson(response, HttpServletResponse.SC_OK, paymentService.getAllPayments());
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        if (path.startsWith("/booking/")) {
            Long bookingId = parseId(path.substring("/booking/".length()));
            if (bookingId == null) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid booking id");
                return;
            }
            try {
                writeJson(response, HttpServletResponse.SC_OK,
                        paymentService.getPaymentByBookingId(bookingId));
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
        if (path == null || path.equals("/")) {
            processPayment(request, response);
            return;
        }
        if (path.endsWith("/refund")) {
            String idPart = path.substring(1, path.length() - "/refund".length());
            Long paymentId = parseId(idPart);
            if (paymentId == null) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid payment id");
                return;
            }
            if (!requireAdmin(request, response)) {
                return;
            }
            try {
                writeJson(response, HttpServletResponse.SC_OK, paymentService.refundPayment(paymentId));
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
    }

    private void processPayment(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        PaymentRequest body = readJson(request, PaymentRequest.class);
        if (body == null) {
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        Map<String, String> errors = new LinkedHashMap<>();
        if (body.getBookingId() == null) {
            errors.put("bookingId", "Booking ID is required");
        }
        if (body.getAmount() == null) {
            errors.put("amount", "Amount is required");
        }
        if (body.getPaymentMethod() == null || body.getPaymentMethod().trim().isEmpty()) {
            errors.put("paymentMethod", "Payment method is required");
        }
        if (!errors.isEmpty()) {
            writeValidationError(response, errors);
            return;
        }
        try {
            writeJson(response, HttpServletResponse.SC_CREATED, paymentService.processPayment(body, authUser));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    private Long parseId(String value) {
        try {
            return Long.parseLong(value);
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
