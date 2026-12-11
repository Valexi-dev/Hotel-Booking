package com.luxury.hotel.dao;

import com.luxury.hotel.dto.UserDTO;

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
 * JDBC access for the "users" table.
 */
public class UserDao {

    private static final String COLUMNS =
            "id, first_name, last_name, email, password, phone, profile_image, role, status";

    private final DataSource dataSource;

    public UserDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public Optional<UserRecord> findByEmail(String email) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM users WHERE email = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(5);
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public Optional<UserRecord> findById(long id) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM users WHERE id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(5);
            statement.setLong(1, id);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    public boolean existsByEmail(String email) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM users WHERE email = ?")) {
            statement.setQueryTimeout(5);
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    public UserRecord insert(String firstName, String lastName, String email, String passwordHash,
                             String phone, String role) throws SQLException {
        String sql = "INSERT INTO users (first_name, last_name, email, password, phone, role, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?)";
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS)) {
            statement.setQueryTimeout(10);
            statement.setString(1, firstName);
            statement.setString(2, lastName);
            statement.setString(3, email);
            statement.setString(4, passwordHash);
            statement.setString(5, phone);
            statement.setString(6, role);
            statement.setTimestamp(7, now);
            statement.setTimestamp(8, now);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                long id = keys.next() ? keys.getLong(1) : 0L;
                return new UserRecord(id, firstName, lastName, email, passwordHash, phone, null, role, "ACTIVE");
            }
        }
    }

    public void updateProfile(long id, String firstName, String lastName, String phone, String profileImage)
            throws SQLException {
        String sql = "UPDATE users SET first_name = ?, last_name = ?, phone = ?, profile_image = ?, updated_at = ? WHERE id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            statement.setString(1, firstName);
            statement.setString(2, lastName);
            statement.setString(3, phone);
            statement.setString(4, profileImage);
            statement.setTimestamp(5, Timestamp.valueOf(LocalDateTime.now()));
            statement.setLong(6, id);
            statement.executeUpdate();
        }
    }

    public List<UserDTO> findCustomers() throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM users WHERE role = 'CUSTOMER' ORDER BY id";
        List<UserDTO> customers = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    customers.add(map(rs).toDTO());
                }
            }
        }
        return customers;
    }

    public boolean deleteById(long id) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM users WHERE id = ?")) {
            statement.setQueryTimeout(10);
            statement.setLong(1, id);
            return statement.executeUpdate() > 0;
        }
    }

    private UserRecord map(ResultSet rs) throws SQLException {
        return new UserRecord(
                rs.getLong("id"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getString("email"),
                rs.getString("password"),
                rs.getString("phone"),
                rs.getString("profile_image"),
                rs.getString("role"),
                rs.getString("status")
        );
    }

    /**
     * Full row including the password hash; never serialised directly.
     */
    public static final class UserRecord {

        private final long id;
        private final String firstName;
        private final String lastName;
        private final String email;
        private final String passwordHash;
        private final String phone;
        private final String profileImage;
        private final String role;
        private final String status;

        public UserRecord(long id, String firstName, String lastName, String email, String passwordHash,
                          String phone, String profileImage, String role, String status) {
            this.id = id;
            this.firstName = firstName;
            this.lastName = lastName;
            this.email = email;
            this.passwordHash = passwordHash;
            this.phone = phone;
            this.profileImage = profileImage;
            this.role = role;
            this.status = status;
        }

        public long getId() {
            return id;
        }

        public String getFirstName() {
            return firstName;
        }

        public String getLastName() {
            return lastName;
        }

        public String getEmail() {
            return email;
        }

        public String getPasswordHash() {
            return passwordHash;
        }

        public String getPhone() {
            return phone;
        }

        public String getProfileImage() {
            return profileImage;
        }

        public String getRole() {
            return role;
        }

        public String getStatus() {
            return status;
        }

        public boolean isActive() {
            return "ACTIVE".equalsIgnoreCase(status);
        }

        public UserDTO toDTO() {
            return new UserDTO(id, firstName, lastName, email, phone, role, profileImage, status);
        }
    }
}
