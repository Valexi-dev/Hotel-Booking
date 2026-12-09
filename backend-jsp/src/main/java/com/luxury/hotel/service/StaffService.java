package com.luxury.hotel.service;

import com.luxury.hotel.dto.StaffDTO;
import com.luxury.hotel.exception.ApiException;
import org.mindrot.jbcrypt.BCrypt;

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
 * Staff business logic backed by plain JDBC. Creating / deleting staff also
 * manages the matching STAFF login account, mirroring the old service.
 */
public class StaffService {

    private static final String SELECT_STAFF =
            "SELECT s.staff_id, s.first_name, s.last_name, s.email, s.role, s.salary, "
                    + "s.assigned_hotel, h.hotel_name "
                    + "FROM staff s JOIN hotels h ON s.assigned_hotel = h.hotel_id";

    private final DataSource dataSource;

    public StaffService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public List<StaffDTO> getAllStaff() throws SQLException {
        return query(SELECT_STAFF + " ORDER BY s.staff_id");
    }

    public List<StaffDTO> getStaffByHotelId(long hotelId) throws SQLException {
        return query(SELECT_STAFF + " WHERE s.assigned_hotel = ? ORDER BY s.staff_id", hotelId);
    }

    public StaffDTO getStaffById(long staffId) throws SQLException {
        return findById(staffId)
                .orElseThrow(() -> new ApiException(404, "Staff member not found with id: " + staffId));
    }

    public StaffDTO createStaff(StaffDTO dto) throws SQLException {
        if (existsByStaffEmail(dto.getEmail())) {
            throw new ApiException(400, "Staff email is already in use.");
        }
        if (existsByUserEmail(dto.getEmail())) {
            throw new ApiException(400, "Email is already in use by another user.");
        }

        long staffId;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                if (!hotelExists(connection, dto.getAssignedHotelId())) {
                    throw new ApiException(404, "Hotel not found with id: " + dto.getAssignedHotelId());
                }
                String sql = "INSERT INTO staff (email, first_name, last_name, role, salary, assigned_hotel) "
                        + "VALUES (?, ?, ?, ?, ?, ?)";
                try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    statement.setString(1, dto.getEmail());
                    statement.setString(2, dto.getFirstName());
                    statement.setString(3, dto.getLastName());
                    statement.setString(4, dto.getRole());
                    statement.setBigDecimal(5, dto.getSalary());
                    statement.setLong(6, dto.getAssignedHotelId());
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        staffId = keys.next() ? keys.getLong(1) : 0L;
                    }
                }

                Timestamp now = Timestamp.valueOf(LocalDateTime.now());
                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO users (first_name, last_name, email, password, role, status, created_at, updated_at) "
                                + "VALUES (?, ?, ?, ?, 'STAFF', 'ACTIVE', ?, ?)")) {
                    statement.setString(1, dto.getFirstName());
                    statement.setString(2, dto.getLastName());
                    statement.setString(3, dto.getEmail());
                    statement.setString(4, BCrypt.hashpw("staff123", BCrypt.gensalt()));
                    statement.setTimestamp(5, now);
                    statement.setTimestamp(6, now);
                    statement.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        return findById(staffId)
                .orElseThrow(() -> new SQLException("Created staff member could not be reloaded"));
    }

    public StaffDTO updateStaff(long staffId, StaffDTO dto) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Optional<StaffDTO> existing = findById(connection, staffId);
                if (existing.isEmpty()) {
                    throw new ApiException(404, "Staff member not found with id: " + staffId);
                }
                if (!hotelExists(connection, dto.getAssignedHotelId())) {
                    throw new ApiException(404, "Hotel not found with id: " + dto.getAssignedHotelId());
                }
                String currentEmail = existing.get().getEmail();
                if (!currentEmail.equalsIgnoreCase(dto.getEmail()) && existsByStaffEmail(dto.getEmail())) {
                    throw new ApiException(400, "Email is already in use by another staff member.");
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE staff SET first_name = ?, last_name = ?, email = ?, role = ?, salary = ?, "
                                + "assigned_hotel = ? WHERE staff_id = ?")) {
                    statement.setString(1, dto.getFirstName());
                    statement.setString(2, dto.getLastName());
                    statement.setString(3, dto.getEmail());
                    statement.setString(4, dto.getRole());
                    statement.setBigDecimal(5, dto.getSalary());
                    statement.setLong(6, dto.getAssignedHotelId());
                    statement.setLong(7, staffId);
                    statement.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        return findById(staffId)
                .orElseThrow(() -> new SQLException("Updated staff member could not be reloaded"));
    }

    public void deleteStaff(long staffId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String email;
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT email FROM staff WHERE staff_id = ?")) {
                    statement.setLong(1, staffId);
                    try (ResultSet rs = statement.executeQuery()) {
                        if (!rs.next()) {
                            throw new ApiException(404, "Staff member not found with id: " + staffId);
                        }
                        email = rs.getString(1);
                    }
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM users WHERE email = ?")) {
                    statement.setString(1, email);
                    statement.executeUpdate();
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM staff WHERE staff_id = ?")) {
                    statement.setLong(1, staffId);
                    statement.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
    }

    private List<StaffDTO> query(String sql, long... parameters) throws SQLException {
        List<StaffDTO> staff = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setLong(i + 1, parameters[i]);
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    staff.add(map(rs));
                }
            }
        }
        return staff;
    }

    private Optional<StaffDTO> findById(long staffId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return findById(connection, staffId);
        }
    }

    private Optional<StaffDTO> findById(Connection connection, long staffId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                SELECT_STAFF + " WHERE s.staff_id = ?")) {
            statement.setLong(1, staffId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    private boolean existsByStaffEmail(String email) throws SQLException {
        return exists("SELECT 1 FROM staff WHERE email = ?", email);
    }

    private boolean existsByUserEmail(String email) throws SQLException {
        return exists("SELECT 1 FROM users WHERE email = ?", email);
    }

    private boolean exists(String sql, String email) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    private boolean hotelExists(Connection connection, Long hotelId) throws SQLException {
        if (hotelId == null) {
            return false;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM hotels WHERE hotel_id = ?")) {
            statement.setLong(1, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    private StaffDTO map(ResultSet rs) throws SQLException {
        StaffDTO dto = new StaffDTO();
        dto.setStaffId(rs.getLong("staff_id"));
        dto.setFirstName(rs.getString("first_name"));
        dto.setLastName(rs.getString("last_name"));
        dto.setEmail(rs.getString("email"));
        dto.setRole(rs.getString("role"));
        dto.setSalary(rs.getBigDecimal("salary"));
        dto.setAssignedHotelId(rs.getLong("assigned_hotel"));
        dto.setAssignedHotelName(rs.getString("hotel_name"));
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
