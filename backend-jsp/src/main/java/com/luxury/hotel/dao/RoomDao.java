package com.luxury.hotel.dao;

import com.luxury.hotel.dto.RoomDTO;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * JDBC access for the "rooms", "room_amenities" and "amenities" tables.
 */
public class RoomDao {

    private static final String SELECT_COLUMNS =
            "r.room_id, r.hotel_id, h.hotel_name, h.hotel_name_zh, r.category_id, c.category_name, "
                    + "r.room_number, r.floor_number, r.capacity, r.price_per_night, r.room_size, r.image, r.room_status";

    private static final String FROM_JOIN =
            " FROM rooms r JOIN hotels h ON r.hotel_id = h.hotel_id "
                    + "JOIN room_categories c ON r.category_id = c.category_id";

    private final DataSource dataSource;

    public RoomDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public List<RoomDTO> findAll() throws SQLException {
        return query("SELECT " + SELECT_COLUMNS + FROM_JOIN + " ORDER BY r.room_id");
    }

    public List<RoomDTO> findByHotelId(long hotelId) throws SQLException {
        return query("SELECT " + SELECT_COLUMNS + FROM_JOIN + " WHERE r.hotel_id = ? ORDER BY r.room_id", hotelId);
    }

    public List<RoomDTO> findAvailableByHotelId(long hotelId) throws SQLException {
        return query("SELECT " + SELECT_COLUMNS + FROM_JOIN
                + " WHERE r.hotel_id = ? AND r.room_status = 'AVAILABLE' ORDER BY r.room_id", hotelId);
    }

    public Optional<RoomDTO> findById(long roomId) throws SQLException {
        List<RoomDTO> rooms = query("SELECT " + SELECT_COLUMNS + FROM_JOIN + " WHERE r.room_id = ?", roomId);
        return rooms.isEmpty() ? Optional.empty() : Optional.of(rooms.get(0));
    }

    public boolean existsById(long roomId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM rooms WHERE room_id = ?")) {
            statement.setQueryTimeout(5);
            statement.setLong(1, roomId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    public boolean categoryExists(long categoryId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT 1 FROM room_categories WHERE category_id = ?")) {
            statement.setQueryTimeout(5);
            statement.setLong(1, categoryId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    public RoomDTO insert(RoomDTO dto) throws SQLException {
        long roomId;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String sql = "INSERT INTO rooms (hotel_id, category_id, room_number, floor_number, capacity, "
                        + "price_per_night, room_size, image, room_status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
                try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    statement.setQueryTimeout(10);
                    statement.setLong(1, dto.getHotelId());
                    statement.setLong(2, dto.getCategoryId());
                    statement.setString(3, dto.getRoomNumber());
                    setInteger(statement, 4, dto.getFloorNumber());
                    setInteger(statement, 5, dto.getCapacity());
                    statement.setBigDecimal(6, dto.getPricePerNight());
                    setInteger(statement, 7, dto.getRoomSize());
                    statement.setString(8, dto.getImage());
                    statement.setString(9, dto.getRoomStatus());
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        roomId = keys.next() ? keys.getLong(1) : 0L;
                    }
                }
                replaceAmenities(connection, roomId, dto.getAmenities());
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
        return findById(roomId).orElseThrow(() -> new SQLException("Inserted room could not be reloaded"));
    }

    public boolean update(long roomId, RoomDTO dto) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String sql = "UPDATE rooms SET hotel_id = ?, category_id = ?, room_number = ?, floor_number = ?, "
                        + "capacity = ?, price_per_night = ?, room_size = ?, image = ?, room_status = ? "
                        + "WHERE room_id = ?";
                int updated;
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setQueryTimeout(10);
                    statement.setLong(1, dto.getHotelId());
                    statement.setLong(2, dto.getCategoryId());
                    statement.setString(3, dto.getRoomNumber());
                    setInteger(statement, 4, dto.getFloorNumber());
                    setInteger(statement, 5, dto.getCapacity());
                    statement.setBigDecimal(6, dto.getPricePerNight());
                    setInteger(statement, 7, dto.getRoomSize());
                    statement.setString(8, dto.getImage());
                    statement.setString(9, dto.getRoomStatus());
                    statement.setLong(10, roomId);
                    updated = statement.executeUpdate();
                }
                if (updated == 0) {
                    connection.rollback();
                    return false;
                }
                if (dto.getAmenities() != null) {
                    replaceAmenities(connection, roomId, dto.getAmenities());
                }
                connection.commit();
                return true;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    public Optional<RoomDTO> updateStatus(long roomId, String status) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE rooms SET room_status = ? WHERE room_id = ?")) {
            statement.setQueryTimeout(10);
            statement.setString(1, status);
            statement.setLong(2, roomId);
            if (statement.executeUpdate() == 0) {
                return Optional.empty();
            }
        }
        return findById(roomId);
    }

    public boolean deleteById(long roomId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM room_amenities WHERE room_id = ?")) {
                    statement.setLong(1, roomId);
                    statement.executeUpdate();
                }
                int deleted;
                try (PreparedStatement statement = connection.prepareStatement("DELETE FROM rooms WHERE room_id = ?")) {
                    statement.setQueryTimeout(10);
                    statement.setLong(1, roomId);
                    deleted = statement.executeUpdate();
                }
                connection.commit();
                return deleted > 0;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    private List<RoomDTO> query(String sql, long... parameters) throws SQLException {
        List<RoomDTO> rooms = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            for (int i = 0; i < parameters.length; i++) {
                statement.setLong(i + 1, parameters[i]);
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    rooms.add(map(rs));
                }
            }
            attachAmenities(connection, rooms);
        }
        return rooms;
    }

    private void attachAmenities(Connection connection, List<RoomDTO> rooms) throws SQLException {
        if (rooms.isEmpty()) {
            return;
        }
        Map<Long, RoomDTO> byId = new LinkedHashMap<>();
        for (RoomDTO room : rooms) {
            byId.put(room.getRoomId(), room);
        }
        StringBuilder sql = new StringBuilder(
                "SELECT ra.room_id, a.amenity_name FROM room_amenities ra "
                        + "JOIN amenities a ON ra.amenity_id = a.amenity_id "
                        + "WHERE ra.room_id IN (");
        for (int i = 0; i < rooms.size(); i++) {
            sql.append(i == 0 ? "?" : ", ?");
        }
        sql.append(") ORDER BY ra.room_id, a.amenity_id");

        try (PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            for (int i = 0; i < rooms.size(); i++) {
                statement.setLong(i + 1, rooms.get(i).getRoomId());
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    RoomDTO room = byId.get(rs.getLong("room_id"));
                    if (room != null) {
                        room.getAmenities().add(rs.getString("amenity_name"));
                    }
                }
            }
        }
    }

    private void replaceAmenities(Connection connection, long roomId, Set<String> names) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM room_amenities WHERE room_id = ?")) {
            statement.setLong(1, roomId);
            statement.executeUpdate();
        }
        if (names == null) {
            return;
        }
        for (String name : names) {
            if (name == null || name.trim().isEmpty()) {
                continue;
            }
            long amenityId = findOrCreateAmenity(connection, name.trim());
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT IGNORE INTO room_amenities (room_id, amenity_id) VALUES (?, ?)")) {
                statement.setLong(1, roomId);
                statement.setLong(2, amenityId);
                statement.executeUpdate();
            }
        }
    }

    private long findOrCreateAmenity(Connection connection, String name) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT amenity_id FROM amenities WHERE amenity_name = ? LIMIT 1")) {
            statement.setString(1, name);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return rs.getLong(1);
                }
            }
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO amenities (amenity_name) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, name);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : 0L;
            }
        }
    }

    private void setInteger(PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.INTEGER);
        } else {
            statement.setInt(index, value);
        }
    }

    private RoomDTO map(ResultSet rs) throws SQLException {
        RoomDTO dto = new RoomDTO();
        dto.setRoomId(rs.getLong("room_id"));
        dto.setHotelId(rs.getLong("hotel_id"));
        dto.setHotelName(rs.getString("hotel_name"));
        dto.setHotelNameZh(rs.getString("hotel_name_zh"));
        dto.setCategoryId(rs.getLong("category_id"));
        dto.setCategoryName(rs.getString("category_name"));
        dto.setRoomNumber(rs.getString("room_number"));
        int floorNumber = rs.getInt("floor_number");
        dto.setFloorNumber(rs.wasNull() ? null : floorNumber);
        int capacity = rs.getInt("capacity");
        dto.setCapacity(rs.wasNull() ? null : capacity);
        dto.setPricePerNight(rs.getBigDecimal("price_per_night"));
        int roomSize = rs.getInt("room_size");
        dto.setRoomSize(rs.wasNull() ? null : roomSize);
        dto.setImage(rs.getString("image"));
        dto.setRoomStatus(rs.getString("room_status"));
        dto.setAmenities(new LinkedHashSet<>());
        return dto;
    }
}
