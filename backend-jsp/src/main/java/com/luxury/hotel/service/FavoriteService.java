package com.luxury.hotel.service;

import com.luxury.hotel.exception.ApiException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Favorite business logic backed by plain JDBC.
 */
public class FavoriteService {

    private final DataSource dataSource;

    public FavoriteService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public List<Long> getFavoriteHotelIds(String email) throws SQLException {
        String sql = "SELECT f.hotel_id FROM favorites f JOIN users u ON f.user_id = u.id "
                + "WHERE u.email = ? ORDER BY f.created_at DESC";
        List<Long> hotelIds = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    hotelIds.add(rs.getLong(1));
                }
            }
        }
        return hotelIds;
    }

    public void addFavorite(String email, long hotelId) throws SQLException {
        if (exists(email, hotelId)) {
            return;
        }
        try (Connection connection = dataSource.getConnection()) {
            Long userId = findUserId(connection, email);
            if (userId == null) {
                throw new ApiException(404, "User not found: " + email);
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT 1 FROM hotels WHERE hotel_id = ?")) {
                statement.setLong(1, hotelId);
                try (ResultSet rs = statement.executeQuery()) {
                    if (!rs.next()) {
                        throw new ApiException(404, "Hotel not found with id: " + hotelId);
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO favorites (created_at, hotel_id, user_id) VALUES (?, ?, ?)")) {
                statement.setTimestamp(1, Timestamp.valueOf(LocalDateTime.now()));
                statement.setLong(2, hotelId);
                statement.setLong(3, userId);
                statement.executeUpdate();
            }
        }
    }

    public void removeFavorite(String email, long hotelId) throws SQLException {
        String sql = "DELETE FROM favorites WHERE hotel_id = ? AND user_id = "
                + "(SELECT id FROM users WHERE email = ?)";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, hotelId);
            statement.setString(2, email);
            statement.executeUpdate();
        }
    }

    private boolean exists(String email, long hotelId) throws SQLException {
        String sql = "SELECT 1 FROM favorites f JOIN users u ON f.user_id = u.id "
                + "WHERE u.email = ? AND f.hotel_id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            statement.setLong(2, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    private Long findUserId(Connection connection, String email) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM users WHERE email = ?")) {
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }
}
