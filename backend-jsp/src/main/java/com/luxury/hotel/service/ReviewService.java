package com.luxury.hotel.service;

import com.luxury.hotel.dto.ReviewDTO;
import com.luxury.hotel.exception.ApiException;

import javax.sql.DataSource;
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

/**
 * Review business logic backed by plain JDBC. Mirrors the former Spring service,
 * including the hotel star-rating recalculation.
 */
public class ReviewService {

    private static final String SELECT_REVIEW =
            "SELECT r.review_id, r.user_id, u.first_name, u.last_name, u.profile_image, "
                    + "r.hotel_id, r.rating, r.comment, r.created_date "
                    + "FROM reviews r JOIN users u ON r.user_id = u.id";

    private final DataSource dataSource;

    public ReviewService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public List<ReviewDTO> getReviewsByHotelId(long hotelId) throws SQLException {
        List<ReviewDTO> reviews = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     SELECT_REVIEW + " WHERE r.hotel_id = ? ORDER BY r.created_date DESC")) {
            statement.setLong(1, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    reviews.add(map(rs));
                }
            }
        }
        return reviews;
    }

    public ReviewDTO submitReview(ReviewDTO review) throws SQLException {
        long reviewId;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                if (!hasCompletedStay(connection, review.getUserId(), review.getHotelId())) {
                    throw new ApiException(400,
                            "Only customers with a COMPLETED stay at this hotel may write a review.");
                }
                if (!rowExists(connection, "SELECT 1 FROM users WHERE id = ?", review.getUserId())) {
                    throw new ApiException(404, "User not found with id: " + review.getUserId());
                }
                if (!rowExists(connection, "SELECT 1 FROM hotels WHERE hotel_id = ?", review.getHotelId())) {
                    throw new ApiException(404, "Hotel not found with id: " + review.getHotelId());
                }

                String sql = "INSERT INTO reviews (comment, created_date, rating, hotel_id, user_id) "
                        + "VALUES (?, ?, ?, ?, ?)";
                try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    statement.setString(1, review.getComment());
                    statement.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
                    statement.setInt(3, review.getRating());
                    statement.setLong(4, review.getHotelId());
                    statement.setLong(5, review.getUserId());
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        reviewId = keys.next() ? keys.getLong(1) : 0L;
                    }
                }

                updateHotelStarRating(connection, review.getHotelId());
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        return findById(reviewId)
                .orElseThrow(() -> new SQLException("Created review could not be reloaded"));
    }

    public void deleteReview(long reviewId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Long hotelId = null;
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT hotel_id FROM reviews WHERE review_id = ?")) {
                    statement.setLong(1, reviewId);
                    try (ResultSet rs = statement.executeQuery()) {
                        if (rs.next()) {
                            hotelId = rs.getLong(1);
                        }
                    }
                }
                if (hotelId == null) {
                    throw new ApiException(404, "Review not found with id: " + reviewId);
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM reviews WHERE review_id = ?")) {
                    statement.setLong(1, reviewId);
                    statement.executeUpdate();
                }
                updateHotelStarRating(connection, hotelId);
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
    }

    private Optional<ReviewDTO> findById(long reviewId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     SELECT_REVIEW + " WHERE r.review_id = ?")) {
            statement.setLong(1, reviewId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    private boolean hasCompletedStay(Connection connection, Long userId, Long hotelId) throws SQLException {
        if (userId == null || hotelId == null) {
            return false;
        }
        String sql = "SELECT COUNT(*) FROM bookings b JOIN rooms r ON b.room_id = r.room_id "
                + "WHERE b.user_id = ? AND r.hotel_id = ? AND b.booking_status = 'COMPLETED'";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            statement.setLong(2, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getLong(1) > 0;
            }
        }
    }

    private boolean rowExists(Connection connection, String sql, Long id) throws SQLException {
        if (id == null) {
            return false;
        }
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    private void updateHotelStarRating(Connection connection, long hotelId) throws SQLException {
        List<Integer> ratings = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT rating FROM reviews WHERE hotel_id = ?")) {
            statement.setLong(1, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    ratings.add(rs.getInt(1));
                }
            }
        }
        if (ratings.isEmpty()) {
            return;
        }
        double sum = 0;
        for (Integer rating : ratings) {
            sum += rating;
        }
        double average = sum / ratings.size();
        double rounded = Math.round(average * 10.0) / 10.0;
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE hotels SET star_rating = ? WHERE hotel_id = ?")) {
            statement.setDouble(1, rounded);
            statement.setLong(2, hotelId);
            statement.executeUpdate();
        }
    }

    private ReviewDTO map(ResultSet rs) throws SQLException {
        ReviewDTO dto = new ReviewDTO();
        dto.setReviewId(rs.getLong("review_id"));
        dto.setUserId(rs.getLong("user_id"));
        String firstName = rs.getString("first_name");
        String lastName = rs.getString("last_name");
        dto.setUserFirstName(firstName);
        dto.setUserLastName(lastName);
        dto.setUserName(firstName + " " + lastName);
        dto.setUserImage(rs.getString("profile_image"));
        dto.setHotelId(rs.getLong("hotel_id"));
        dto.setRating(rs.getInt("rating"));
        dto.setComment(rs.getString("comment"));
        Timestamp createdDate = rs.getTimestamp("created_date");
        dto.setCreatedDate(createdDate == null ? null : createdDate.toLocalDateTime());
        return dto;
    }

    private void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // ignored
        }
    }
}
