package com.luxury.hotel.service;

import com.luxury.hotel.dao.NotificationDao;
import com.luxury.hotel.dto.BookingDTO;
import com.luxury.hotel.dto.BookingRequest;
import com.luxury.hotel.exception.ApiException;
import com.luxury.hotel.security.AuthUser;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Booking business logic backed by plain JDBC. Mirrors the former Spring service.
 */
public class BookingService {

    private static final Set<String> STATUSES =
            Set.of("PENDING", "CONFIRMED", "CHECKED_IN", "CANCELLED", "COMPLETED");

    private static final String SELECT_BOOKING =
            "SELECT b.booking_id, b.user_id, u.email, u.first_name, u.last_name, b.room_id, "
                    + "r.room_number, h.hotel_name, h.hotel_name_zh, h.hotel_id, "
                    + "b.check_in_date, b.check_out_date, b.guest_count, b.total_amount, "
                    + "b.booking_date, b.booking_status "
                    + "FROM bookings b JOIN users u ON b.user_id = u.id "
                    + "JOIN rooms r ON b.room_id = r.room_id "
                    + "JOIN hotels h ON r.hotel_id = h.hotel_id";

    private final DataSource dataSource;
    private final NotificationDao notificationDao;

    public BookingService(DataSource dataSource) {
        this.dataSource = dataSource;
        this.notificationDao = new NotificationDao(dataSource);
    }

    public BookingDTO createBooking(BookingRequest request) throws SQLException {
        LocalDate checkIn = request.getCheckInDate();
        LocalDate checkOut = request.getCheckOutDate();
        if (!checkOut.isAfter(checkIn)) {
            throw new ApiException(400, "Check-out date must be after check-in date.");
        }

        long bookingId;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                if (!isAvailable(connection, request.getRoomId(), checkIn, checkOut)) {
                    throw new ApiException(400, "Room is not available for the selected dates.");
                }
                RoomRow room = loadRoom(connection, request.getRoomId());
                if (room == null) {
                    throw new ApiException(404, "Room not found with id: " + request.getRoomId());
                }
                UserRow user = loadUser(connection, request.getUserId());
                if (user == null) {
                    throw new ApiException(404, "User not found with id: " + request.getUserId());
                }

                long daysBetween = ChronoUnit.DAYS.between(checkIn, checkOut);
                BigDecimal totalAmount = room.pricePerNight().multiply(BigDecimal.valueOf(daysBetween));

                String promoCode = request.getPromoCode();
                if (promoCode != null && !promoCode.trim().isEmpty()) {
                    BigDecimal discountPercentage = findActivePromotion(connection, promoCode.trim());
                    if (discountPercentage == null) {
                        throw new ApiException(404, "Invalid or expired Promotion code: " + promoCode);
                    }
                    BigDecimal discountMultiplier = BigDecimal.ONE
                            .subtract(discountPercentage.divide(BigDecimal.valueOf(100)));
                    totalAmount = totalAmount.multiply(discountMultiplier);
                }

                bookingId = insertBooking(connection, room.roomId(), user.id(), checkIn, checkOut,
                        request.getGuestCount(), totalAmount);

                notificationDao.insert(connection, user.id(), "New Booking Reservation",
                        "Your reservation at " + room.hotelName() + ", Room " + room.roomNumber()
                                + " is pending payment.");
                safeNotifyAdminsAndStaff(connection, room.hotelId(), "New Booking Created",
                        "Customer " + user.firstName() + " " + user.lastName() + " created booking ID #"
                                + bookingId + " for " + room.hotelName() + ".");

                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        return findById(bookingId)
                .orElseThrow(() -> new SQLException("Created booking could not be reloaded"));
    }

    public BookingDTO getBookingById(long bookingId) throws SQLException {
        return findById(bookingId)
                .orElseThrow(() -> new ApiException(404, "Booking not found with id: " + bookingId));
    }

    public List<BookingDTO> getBookingsByUserId(long userId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return query(connection, SELECT_BOOKING
                    + " WHERE b.user_id = ? ORDER BY b.booking_date DESC", userId);
        }
    }

    public List<BookingDTO> getAllBookingsForUser(AuthUser authUser) throws SQLException {
        if (authUser == null) {
            throw new ApiException(401, "Unauthorized");
        }
        if ("ADMIN".equalsIgnoreCase(authUser.getRole())) {
            return findAll();
        }
        if (!"STAFF".equalsIgnoreCase(authUser.getRole())) {
            throw new ApiException(403, "Forbidden");
        }
        StaffRow staff = findStaffByEmail(authUser.getEmail());
        if (staff == null) {
            throw new ApiException(403, "Access Denied: Only registered staff members are authorized.");
        }
        if (!staff.role().toLowerCase(Locale.ROOT).contains("receptionist")) {
            throw new ApiException(403,
                    "Access Denied: Only Receptionists are authorized to access the front-desk operations dashboard.");
        }
        return findBookingsByHotelId(staff.hotelId());
    }

    public List<BookingDTO> findAll() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return query(connection, SELECT_BOOKING + " ORDER BY b.booking_id");
        }
    }

    public List<BookingDTO> findBookingsByHotelId(long hotelId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return query(connection, SELECT_BOOKING + " WHERE h.hotel_id = ? ORDER BY b.booking_id", hotelId);
        }
    }

    public boolean checkAvailability(long roomId, LocalDate checkIn, LocalDate checkOut) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return isAvailable(connection, roomId, checkIn, checkOut);
        }
    }

    public BookingDTO updateBookingStatus(long bookingId, String rawStatus) throws SQLException {
        String status = rawStatus == null ? null : rawStatus.trim().toUpperCase(Locale.ROOT);
        if (status == null || !STATUSES.contains(status)) {
            throw new ApiException(400, "Invalid booking status: " + rawStatus);
        }

        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Optional<BookingDTO> found = findById(connection, bookingId);
                if (found.isEmpty()) {
                    throw new ApiException(404, "Booking not found with id: " + bookingId);
                }
                BookingDTO booking = found.get();

                updateBookingStatus(connection, bookingId, status);
                applyRoomStatus(connection, booking.getRoomId(), status);
                if ("CANCELLED".equals(status)) {
                    handleCancellationPayment(connection, booking);
                }

                notificationDao.insert(connection, booking.getUserId(), "Booking Status Updated",
                        "Your booking reservation status for Room " + booking.getRoomNumber()
                                + " has been updated to " + rawStatus + ".");
                safeNotifyAdminsAndStaff(connection, booking.getHotelId(), "Booking Status Changed",
                        "Booking ID #" + bookingId + " status updated to " + rawStatus + ".");

                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        return findById(bookingId)
                .orElseThrow(() -> new SQLException("Updated booking could not be reloaded"));
    }

    public BookingDTO cancelBooking(long bookingId, AuthUser authUser) throws SQLException {
        BookingDTO booking = getBookingById(bookingId);
        if (authUser == null || !booking.getUserEmail().equals(authUser.getEmail())) {
            throw new ApiException(403, "Forbidden");
        }
        if ("COMPLETED".equals(booking.getBookingStatus()) || "CANCELLED".equals(booking.getBookingStatus())) {
            throw new ApiException(400, "Booking cannot be cancelled");
        }
        return updateBookingStatus(bookingId, "CANCELLED");
    }

    private Optional<BookingDTO> findById(long bookingId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return findById(connection, bookingId);
        }
    }

    private Optional<BookingDTO> findById(Connection connection, long bookingId) throws SQLException {
        List<BookingDTO> bookings = query(connection, SELECT_BOOKING + " WHERE b.booking_id = ?", bookingId);
        return bookings.isEmpty() ? Optional.empty() : Optional.of(bookings.get(0));
    }

    private List<BookingDTO> query(Connection connection, String sql, long... parameters) throws SQLException {
        List<BookingDTO> bookings = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            for (int i = 0; i < parameters.length; i++) {
                statement.setLong(i + 1, parameters[i]);
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    bookings.add(map(rs));
                }
            }
        }
        return bookings;
    }

    private BookingDTO map(ResultSet rs) throws SQLException {
        BookingDTO dto = new BookingDTO();
        dto.setBookingId(rs.getLong("booking_id"));
        dto.setUserId(rs.getLong("user_id"));
        dto.setUserEmail(rs.getString("email"));
        String firstName = rs.getString("first_name");
        String lastName = rs.getString("last_name");
        dto.setUserFirstName(firstName);
        dto.setUserLastName(lastName);
        dto.setUserName(firstName + " " + lastName);
        dto.setRoomId(rs.getLong("room_id"));
        dto.setRoomNumber(rs.getString("room_number"));
        dto.setHotelName(rs.getString("hotel_name"));
        dto.setHotelNameZh(rs.getString("hotel_name_zh"));
        dto.setHotelId(rs.getLong("hotel_id"));
        Date checkIn = rs.getDate("check_in_date");
        dto.setCheckInDate(checkIn == null ? null : checkIn.toLocalDate());
        Date checkOut = rs.getDate("check_out_date");
        dto.setCheckOutDate(checkOut == null ? null : checkOut.toLocalDate());
        dto.setGuestCount(rs.getInt("guest_count"));
        dto.setTotalAmount(rs.getBigDecimal("total_amount"));
        Timestamp bookingDate = rs.getTimestamp("booking_date");
        dto.setBookingDate(bookingDate == null ? null : bookingDate.toLocalDateTime());
        dto.setBookingStatus(rs.getString("booking_status"));
        return dto;
    }

    private boolean isAvailable(Connection connection, long roomId, LocalDate checkIn, LocalDate checkOut)
            throws SQLException {
        String sql = "SELECT COUNT(*) FROM bookings WHERE room_id = ? AND booking_status <> 'CANCELLED' "
                + "AND check_in_date < ? AND check_out_date > ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            statement.setLong(1, roomId);
            statement.setDate(2, Date.valueOf(checkOut));
            statement.setDate(3, Date.valueOf(checkIn));
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getLong(1) == 0;
            }
        }
    }

    private RoomRow loadRoom(Connection connection, long roomId) throws SQLException {
        String sql = "SELECT r.room_id, r.room_number, r.price_per_night, h.hotel_name, h.hotel_id "
                + "FROM rooms r JOIN hotels h ON r.hotel_id = h.hotel_id WHERE r.room_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, roomId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new RoomRow(rs.getLong("room_id"), rs.getString("room_number"),
                        rs.getBigDecimal("price_per_night"), rs.getString("hotel_name"), rs.getLong("hotel_id"));
            }
        }
    }

    private UserRow loadUser(Connection connection, Long userId) throws SQLException {
        if (userId == null) {
            return null;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, email, first_name, last_name FROM users WHERE id = ?")) {
            statement.setLong(1, userId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new UserRow(rs.getLong("id"), rs.getString("email"),
                        rs.getString("first_name"), rs.getString("last_name"));
            }
        }
    }

    private BigDecimal findActivePromotion(Connection connection, String code) throws SQLException {
        String sql = "SELECT discount_percentage FROM promotions WHERE LOWER(title) = LOWER(?) "
                + "AND status = 'ACTIVE' LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, code);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getBigDecimal("discount_percentage") : null;
            }
        }
    }

    private long insertBooking(Connection connection, long roomId, long userId, LocalDate checkIn,
                               LocalDate checkOut, Integer guestCount, BigDecimal totalAmount) throws SQLException {
        String sql = "INSERT INTO bookings (booking_date, booking_status, check_in_date, check_out_date, "
                + "guest_count, total_amount, room_id, user_id) VALUES (?, 'PENDING', ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setQueryTimeout(10);
            statement.setTimestamp(1, Timestamp.valueOf(LocalDateTime.now()));
            statement.setDate(2, Date.valueOf(checkIn));
            statement.setDate(3, Date.valueOf(checkOut));
            statement.setInt(4, guestCount);
            statement.setBigDecimal(5, totalAmount);
            statement.setLong(6, roomId);
            statement.setLong(7, userId);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : 0L;
            }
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

    private void applyRoomStatus(Connection connection, long roomId, String bookingStatus) throws SQLException {
        String roomStatus = switch (bookingStatus) {
            case "CONFIRMED" -> "BOOKED";
            case "CHECKED_IN" -> "OCCUPIED";
            case "CANCELLED", "COMPLETED" -> "AVAILABLE";
            default -> null;
        };
        if (roomStatus == null) {
            return;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE rooms SET room_status = ? WHERE room_id = ?")) {
            statement.setString(1, roomStatus);
            statement.setLong(2, roomId);
            statement.executeUpdate();
        }
    }

    private void handleCancellationPayment(Connection connection, BookingDTO booking) throws SQLException {
        String select = "SELECT payment_id, amount, payment_status FROM payments WHERE booking_id = ?";
        Long paymentId = null;
        BigDecimal amount = null;
        String paymentStatus = null;
        try (PreparedStatement statement = connection.prepareStatement(select)) {
            statement.setLong(1, booking.getBookingId());
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    paymentId = rs.getLong("payment_id");
                    amount = rs.getBigDecimal("amount");
                    paymentStatus = rs.getString("payment_status");
                }
            }
        }
        if (paymentId == null) {
            return;
        }
        if ("COMPLETED".equals(paymentStatus)) {
            updatePaymentStatus(connection, paymentId, "REFUNDED");
            notificationDao.insert(connection, booking.getUserId(), "Booking Refund Processed",
                    "Your payment of ¥" + amount + " for Room " + booking.getRoomNumber()
                            + " has been successfully refunded to your original payment method.");
        } else if ("PENDING".equals(paymentStatus)) {
            updatePaymentStatus(connection, paymentId, "FAILED");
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

    private StaffRow findStaffByEmail(String email) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT role, assigned_hotel FROM staff WHERE email = ?")) {
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new StaffRow(rs.getString("role"), rs.getLong("assigned_hotel"));
            }
        }
    }

    private void safeNotifyAdminsAndStaff(Connection connection, long hotelId, String title, String message) {
        try {
            for (Long adminId : notificationDao.findAdminUserIds(connection)) {
                notificationDao.insert(connection, adminId, title, message);
            }
            for (Long staffUserId : notificationDao.findStaffUserIdsForHotel(connection, hotelId)) {
                notificationDao.insert(connection, staffUserId, title, message);
            }
        } catch (SQLException e) {
            // Mirrors the old service: notification fan-out failures must not break the booking.
            org.slf4j.LoggerFactory.getLogger(BookingService.class)
                    .error("Failed to send admin/staff notifications", e);
        }
    }

    private void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // ignored
        }
    }

    private record RoomRow(long roomId, String roomNumber, BigDecimal pricePerNight,
                           String hotelName, long hotelId) {
    }

    private record UserRow(long id, String email, String firstName, String lastName) {
    }

    private record StaffRow(String role, long hotelId) {
    }
}
