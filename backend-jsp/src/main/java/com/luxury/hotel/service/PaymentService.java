package com.luxury.hotel.service;

import com.luxury.hotel.dao.NotificationDao;
import com.luxury.hotel.dto.PaymentDTO;
import com.luxury.hotel.dto.PaymentRequest;
import com.luxury.hotel.exception.ApiException;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Payment business logic backed by plain JDBC. Mirrors the former Spring service.
 */
public class PaymentService {

    private static final String SELECT_PAYMENT =
            "SELECT payment_id, booking_id, amount, payment_method, transaction_id, payment_status, payment_date "
                    + "FROM payments";

    private final DataSource dataSource;
    private final NotificationDao notificationDao;

    public PaymentService(DataSource dataSource) {
        this.dataSource = dataSource;
        this.notificationDao = new NotificationDao(dataSource);
    }

    public PaymentDTO processPayment(PaymentRequest request) throws SQLException {
        long paymentId;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                BookingPaymentRow booking = loadBookingForPayment(connection, request.getBookingId());
                if (booking == null) {
                    throw new ApiException(404, "Booking not found with id: " + request.getBookingId());
                }
                if (!"PENDING".equals(booking.status())) {
                    throw new ApiException(400, "Payment can only be processed for PENDING bookings.");
                }
                if (request.getAmount().compareTo(booking.totalAmount()) != 0) {
                    throw new ApiException(400,
                            "Payment amount does not match booking total amount of: " + booking.totalAmount());
                }
                if ("UnionPay".equalsIgnoreCase(request.getPaymentMethod())) {
                    String card = request.getCardNumber();
                    String cvv = request.getCvv();
                    if (card == null || card.replaceAll("\\s+", "").length() < 13
                            || cvv == null || cvv.length() < 3) {
                        throw new ApiException(400, "Invalid UnionPay card details submitted.");
                    }
                }

                updateBookingStatus(connection, booking.bookingId(), "CONFIRMED");
                updateRoomStatus(connection, booking.roomId(), "BOOKED");

                String transactionId = "TXN-" + UUID.randomUUID().toString().toUpperCase().substring(0, 12);
                paymentId = insertPayment(connection, booking.bookingId(), request.getAmount(),
                        request.getPaymentMethod(), transactionId, "COMPLETED");

                notificationDao.insert(connection, booking.userId(), "Booking Payment Confirmed",
                        "Your payment of ¥" + request.getAmount() + " for Room " + booking.roomNumber()
                                + " at " + booking.hotelName() + " is successful.");

                try {
                    notificationDao.deletePendingPaymentNotifications(connection, booking.userId(),
                            booking.roomNumber());
                } catch (SQLException e) {
                    org.slf4j.LoggerFactory.getLogger(PaymentService.class)
                            .error("Failed to delete redundant pending payment notification", e);
                }

                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        return findById(paymentId)
                .orElseThrow(() -> new SQLException("Created payment could not be reloaded"));
    }

    public PaymentDTO getPaymentByBookingId(long bookingId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return findByBookingId(connection, bookingId)
                    .orElseThrow(() -> new ApiException(404, "Payment not found for booking id: " + bookingId));
        }
    }

    public PaymentDTO refundPayment(long paymentId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Optional<PaymentDTO> found = findById(connection, paymentId);
                if (found.isEmpty()) {
                    throw new ApiException(404, "Payment not found with id: " + paymentId);
                }
                PaymentDTO payment = found.get();
                if (!"COMPLETED".equals(payment.getPaymentStatus())) {
                    throw new ApiException(400, "Only completed payments can be refunded.");
                }

                updatePaymentStatus(connection, paymentId, "REFUNDED");
                updateBookingStatus(connection, payment.getBookingId(), "CANCELLED");

                BookingPaymentRow booking = loadBookingForPayment(connection, payment.getBookingId());
                if (booking != null) {
                    updateRoomStatus(connection, booking.roomId(), "AVAILABLE");
                    notificationDao.insert(connection, booking.userId(), "Refund Processed",
                            "Your refund of ¥" + payment.getAmount() + " for Booking ID: "
                                    + payment.getBookingId() + " has been processed.");
                }

                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        return findById(paymentId)
                .orElseThrow(() -> new SQLException("Refunded payment could not be reloaded"));
    }

    public List<PaymentDTO> getAllPayments() throws SQLException {
        List<PaymentDTO> payments = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(SELECT_PAYMENT + " ORDER BY payment_id");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                payments.add(map(rs));
            }
        }
        return payments;
    }

    private Optional<PaymentDTO> findById(long paymentId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return findById(connection, paymentId);
        }
    }

    private Optional<PaymentDTO> findById(Connection connection, long paymentId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_PAYMENT + " WHERE payment_id = ?")) {
            statement.setLong(1, paymentId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    private Optional<PaymentDTO> findByBookingId(Connection connection, long bookingId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_PAYMENT + " WHERE booking_id = ?")) {
            statement.setLong(1, bookingId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    private BookingPaymentRow loadBookingForPayment(Connection connection, Long bookingId) throws SQLException {
        if (bookingId == null) {
            return null;
        }
        String sql = "SELECT b.booking_id, b.booking_status, b.total_amount, b.user_id, "
                + "r.room_id, r.room_number, h.hotel_name "
                + "FROM bookings b JOIN rooms r ON b.room_id = r.room_id "
                + "JOIN hotels h ON r.hotel_id = h.hotel_id WHERE b.booking_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, bookingId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new BookingPaymentRow(rs.getLong("booking_id"), rs.getString("booking_status"),
                        rs.getBigDecimal("total_amount"), rs.getLong("user_id"), rs.getLong("room_id"),
                        rs.getString("room_number"), rs.getString("hotel_name"));
            }
        }
    }

    private long insertPayment(Connection connection, long bookingId, BigDecimal amount, String method,
                               String transactionId, String status) throws SQLException {
        String sql = "INSERT INTO payments (amount, payment_date, payment_method, payment_status, "
                + "transaction_id, booking_id) VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setQueryTimeout(10);
            statement.setBigDecimal(1, amount);
            statement.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
            statement.setString(3, method);
            statement.setString(4, status);
            statement.setString(5, transactionId);
            statement.setLong(6, bookingId);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : 0L;
            }
        }
    }

    private void updatePaymentStatus(Connection connection, long paymentId, String status) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE payments SET payment_status = ? WHERE payment_id = ?")) {
            statement.setString(1, status);
            statement.setLong(2, paymentId);
            statement.executeUpdate();
        }
    }

    private void updateBookingStatus(Connection connection, long bookingId, String status) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE bookings SET booking_status = ? WHERE booking_id = ?")) {
            statement.setString(1, status);
            statement.setLong(2, bookingId);
            statement.executeUpdate();
        }
    }

    private void updateRoomStatus(Connection connection, long roomId, String status) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE rooms SET room_status = ? WHERE room_id = ?")) {
            statement.setString(1, status);
            statement.setLong(2, roomId);
            statement.executeUpdate();
        }
    }

    private PaymentDTO map(ResultSet rs) throws SQLException {
        PaymentDTO dto = new PaymentDTO();
        dto.setPaymentId(rs.getLong("payment_id"));
        dto.setBookingId(rs.getLong("booking_id"));
        dto.setAmount(rs.getBigDecimal("amount"));
        dto.setPaymentMethod(rs.getString("payment_method"));
        dto.setTransactionId(rs.getString("transaction_id"));
        dto.setPaymentStatus(rs.getString("payment_status"));
        Timestamp paymentDate = rs.getTimestamp("payment_date");
        dto.setPaymentDate(paymentDate == null ? null : paymentDate.toLocalDateTime());
        return dto;
    }

    private void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // ignored
        }
    }

    private record BookingPaymentRow(long bookingId, String status, BigDecimal totalAmount, long userId,
                                     long roomId, String roomNumber, String hotelName) {
    }
}
