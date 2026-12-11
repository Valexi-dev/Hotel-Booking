package com.luxury.hotel.dao;

import com.luxury.hotel.dto.NotificationDTO;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * JDBC access for the "notifications" table. Phase D only needs the insert and
 * cleanup helpers used as side effects of booking/payment flows.
 */
public class NotificationDao {

    private final DataSource dataSource;

    public NotificationDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public void insert(long userId, String title, String message) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            insert(connection, userId, title, message);
        }
    }

    public void insert(Connection connection, long userId, String title, String message) throws SQLException {
        String sql = "INSERT INTO notifications (created_at, message, read_status, title, user_id) "
                + "VALUES (?, ?, 0, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setTimestamp(1, Timestamp.valueOf(LocalDateTime.now()));
            statement.setString(2, message);
            statement.setString(3, title);
            statement.setLong(4, userId);
            statement.executeUpdate();
        }
    }

    public List<Long> findAdminUserIds(Connection connection) throws SQLException {
        return findUserIds(connection, "SELECT id FROM users WHERE role = 'ADMIN'");
    }

    public List<Long> findStaffUserIdsForHotel(Connection connection, long hotelId) throws SQLException {
        String sql = "SELECT u.id FROM staff s JOIN users u ON u.email = s.email WHERE s.assigned_hotel = ?";
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getLong(1));
                }
            }
        }
        return ids;
    }

    /**
     * Mirrors the cleanup performed after payment: removes the pending-payment
     * notification for this user / room number.
     */
    public void deletePendingPaymentNotifications(Connection connection, long userId, String roomNumber)
            throws SQLException {
        String sql = "DELETE FROM notifications WHERE user_id = ? AND title = ? AND message LIKE ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            statement.setString(2, "New Booking Reservation");
            statement.setString(3, "%Room " + roomNumber + "%");
            statement.executeUpdate();
        }
    }

    public List<NotificationDTO> findByUserId(long userId) throws SQLException {
        String sql = "SELECT notification_id, user_id, title, message, read_status, created_at "
                + "FROM notifications WHERE user_id = ? ORDER BY created_at DESC";
        List<NotificationDTO> notifications = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    notifications.add(map(rs));
                }
            }
        }
        return notifications;
    }

    public Optional<NotificationDTO> markRead(long notificationId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE notifications SET read_status = 1 WHERE notification_id = ?")) {
            statement.setLong(1, notificationId);
            if (statement.executeUpdate() == 0) {
                return Optional.empty();
            }
        }
        String sql = "SELECT notification_id, user_id, title, message, read_status, created_at "
                + "FROM notifications WHERE notification_id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, notificationId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public void markAllRead(long userId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE notifications SET read_status = 1 WHERE user_id = ?")) {
            statement.setLong(1, userId);
            statement.executeUpdate();
        }
    }

    private NotificationDTO map(ResultSet rs) throws SQLException {
        NotificationDTO dto = new NotificationDTO();
        dto.setNotificationId(rs.getLong("notification_id"));
        dto.setUserId(rs.getLong("user_id"));
        dto.setTitle(rs.getString("title"));
        dto.setMessage(rs.getString("message"));
        dto.setReadStatus(rs.getBoolean("read_status"));
        Timestamp createdAt = rs.getTimestamp("created_at");
        dto.setCreatedAt(createdAt == null ? null : createdAt.toLocalDateTime());
        return dto;
    }

    private List<Long> findUserIds(Connection connection, String sql) throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                ids.add(rs.getLong(1));
            }
        }
        return ids;
    }
}
