package com.luxury.hotel.service;

import com.luxury.hotel.dao.NotificationDao;
import com.luxury.hotel.dto.PaymentDTO;
import com.luxury.hotel.dto.PaymentRequest;
import com.luxury.hotel.exception.ApiException;
import com.luxury.hotel.security.AuthUser;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 支付业务逻辑。关键规则：只有本人、状态为 PENDING、且入住日未过的订单可以支付；
 * 支付金额以数据库中的订单总额为准（前端传入必须一致）；支付成功即把订单置为
 * CONFIRMED 并刷新房态，以上步骤在同一事务中完成，异常则整体回滚。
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

    public PaymentDTO processPayment(PaymentRequest request, AuthUser authUser) throws SQLException {
        if (authUser == null) {
            throw new ApiException(401, "Unauthorized");
        }
        if (request.getBookingId() == null) {
            throw new ApiException(400, "Booking ID is required.");
        }
        if (request.getAmount() == null) {
            throw new ApiException(400, "Amount is required.");
        }
        if (request.getPaymentMethod() == null || request.getPaymentMethod().trim().isEmpty()) {
            throw new ApiException(400, "Payment method is required.");
        }

        long paymentId;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // 锁定订单行，防止两个并发支付请求同时确认同一订单而重复扣款。
                BookingPaymentRow booking = loadBookingForPayment(connection, request.getBookingId(), true);
                if (booking == null) {
                    throw new ApiException(404, "Booking not found with id: " + request.getBookingId());
                }
                if (!authUser.getId().equals(booking.userId())) {
                    throw new ApiException(403, "You can only pay for your own bookings.");
                }
                if (!"PENDING".equals(booking.status())) {
                    throw new ApiException(400, "Payment can only be processed for PENDING bookings.");
                }
                if (booking.checkInDate() != null && booking.checkInDate().isBefore(LocalDate.now())) {
                    throw new ApiException(400,
                            "This booking has expired because its check-in date has passed.");
                }
                // 以数据库中保存的订单总额为准，前端提交的金额必须与之完全一致。
                if (request.getAmount().compareTo(booking.totalAmount()) != 0) {
                    throw new ApiException(400,
                            "Payment amount does not match booking total amount of: " + booking.totalAmount());
                }
                if ("MAINTENANCE".equalsIgnoreCase(booking.roomStatus())) {
                    throw new ApiException(400, "Room is under maintenance and cannot be paid for.");
                }
                if (hasConflictingBooking(connection, booking)) {
                    throw new ApiException(400, "Room is no longer available for the selected dates.");
                }
                String method = request.getPaymentMethod().trim();
                if ("UnionPay".equalsIgnoreCase(method)) {
                    String card = request.getCardNumber();
                    String cvv = request.getCvv();
                    if (card == null || card.replaceAll("\\s+", "").length() < 13
                            || cvv == null || cvv.length() < 3) {
                        throw new ApiException(400, "Invalid UnionPay card details submitted.");
                    }
                }

                PaymentRow existing = findPaymentByBookingId(connection, booking.bookingId(), true);
                if (existing != null && "COMPLETED".equals(existing.status())) {
                    throw new ApiException(400, "This booking has already been paid.");
                }
                if (confirmBooking(connection, booking.bookingId()) == 0) {
                    throw new ApiException(400, "Payment can only be processed for PENDING bookings.");
                }

                String transactionId = "TXN-" + UUID.randomUUID().toString().toUpperCase().substring(0, 12);
                if (existing == null) {
                    paymentId = insertPayment(connection, booking.bookingId(), booking.totalAmount(),
                            method, transactionId, "COMPLETED");
                } else {
                    paymentId = existing.paymentId();
                    updatePaymentCompleted(connection, paymentId, booking.totalAmount(), method, transactionId);
                }

                RoomStatusService.refresh(connection, booking.roomId());

                notificationDao.insert(connection, booking.userId(), "Booking Payment Confirmed",
                        "Your payment of ¥" + booking.totalAmount() + " for Room " + booking.roomNumber()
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
                Optional<PaymentDTO> found = findById(connection, paymentId, true);
                if (found.isEmpty()) {
                    throw new ApiException(404, "Payment not found with id: " + paymentId);
                }
                PaymentDTO payment = found.get();
                if (!"COMPLETED".equals(payment.getPaymentStatus())) {
                    throw new ApiException(400, "Only completed payments can be refunded.");
                }

                BookingPaymentRow booking = loadBookingForPayment(connection, payment.getBookingId(), true);
                if (booking == null) {
                    throw new ApiException(404, "Booking not found with id: " + payment.getBookingId());
                }
                if (!"PENDING".equals(booking.status()) && !"CONFIRMED".equals(booking.status())) {
                    throw new ApiException(400, "Only active bookings can be refunded.");
                }

                updatePaymentStatus(connection, paymentId, "REFUNDED");
                updateBookingStatus(connection, payment.getBookingId(), "CANCELLED");
                RoomStatusService.refresh(connection, booking.roomId());

                notificationDao.insert(connection, booking.userId(), "Refund Processed",
                        "Your refund of ¥" + payment.getAmount() + " for Booking ID: "
                                + payment.getBookingId() + " has been processed.");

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
            return findById(connection, paymentId, false);
        }
    }

    private Optional<PaymentDTO> findById(Connection connection, long paymentId, boolean forUpdate)
            throws SQLException {
        String sql = SELECT_PAYMENT + " WHERE payment_id = ?" + (forUpdate ? " FOR UPDATE" : "");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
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

    private PaymentRow findPaymentByBookingId(Connection connection, long bookingId, boolean forUpdate)
            throws SQLException {
        String sql = "SELECT payment_id, payment_status FROM payments WHERE booking_id = ?"
                + (forUpdate ? " FOR UPDATE" : "");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, bookingId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? new PaymentRow(rs.getLong("payment_id"), rs.getString("payment_status")) : null;
            }
        }
    }

    private BookingPaymentRow loadBookingForPayment(Connection connection, long bookingId, boolean forUpdate)
            throws SQLException {
        String sql = "SELECT b.booking_id, b.booking_status, b.total_amount, b.user_id, "
                + "b.check_in_date, b.check_out_date, r.room_id, r.room_number, r.room_status, h.hotel_name "
                + "FROM bookings b JOIN rooms r ON b.room_id = r.room_id "
                + "JOIN hotels h ON r.hotel_id = h.hotel_id WHERE b.booking_id = ?"
                + (forUpdate ? " FOR UPDATE" : "");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, bookingId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new BookingPaymentRow(rs.getLong("booking_id"), rs.getString("booking_status"),
                        rs.getBigDecimal("total_amount"), rs.getLong("user_id"), rs.getLong("room_id"),
                        rs.getString("room_number"), rs.getString("room_status"), rs.getString("hotel_name"),
                        rs.getDate("check_in_date").toLocalDate(), rs.getDate("check_out_date").toLocalDate());
            }
        }
    }

    /**
     * 待支付订单可能在早前创建，其间数据可能已变化；
     * 支付这一步再按左闭右开规则做一次日期冲突检查，作为最后一道防线。
     */
    private boolean hasConflictingBooking(Connection connection, BookingPaymentRow booking) throws SQLException {
        String sql = "SELECT booking_id FROM bookings WHERE room_id = ? AND booking_id <> ? "
                + "AND booking_status IN ('PENDING','CONFIRMED','CHECKED_IN') "
                + "AND check_in_date < ? AND check_out_date > ? LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, booking.roomId());
            statement.setLong(2, booking.bookingId());
            statement.setDate(3, java.sql.Date.valueOf(booking.checkOutDate()));
            statement.setDate(4, java.sql.Date.valueOf(booking.checkInDate()));
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    private int confirmBooking(Connection connection, long bookingId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE bookings SET booking_status = 'CONFIRMED' WHERE booking_id = ? AND booking_status = 'PENDING'")) {
            statement.setLong(1, bookingId);
            return statement.executeUpdate();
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

    private void updatePaymentCompleted(Connection connection, long paymentId, BigDecimal amount, String method,
                                        String transactionId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE payments SET amount = ?, payment_date = ?, payment_method = ?, "
                        + "payment_status = 'COMPLETED', transaction_id = ? WHERE payment_id = ?")) {
            statement.setBigDecimal(1, amount);
            statement.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
            statement.setString(3, method);
            statement.setString(4, transactionId);
            statement.setLong(5, paymentId);
            statement.executeUpdate();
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
            // 回滚本身可能再抛异常，这里忽略，避免掩盖原始业务异常
        }
    }

    private record BookingPaymentRow(long bookingId, String status, BigDecimal totalAmount, long userId,
                                     long roomId, String roomNumber, String roomStatus, String hotelName,
                                     LocalDate checkInDate, LocalDate checkOutDate) {
    }

    private record PaymentRow(long paymentId, String status) {
    }
}
