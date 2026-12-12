package com.luxury.hotel.dao;

import com.luxury.hotel.dto.HotelDTO;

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

/**
 * hotels 表的 JDBC 访问：列表查询会额外带出该酒店的最低房价（min_price）用于展示。
 */
public class HotelDao {

    private static final String SELECT_COLUMNS =
            "h.hotel_id, h.hotel_name, h.hotel_name_zh, h.description, h.description_zh, "
                    + "h.address, h.address_zh, h.city, h.city_zh, h.country, h.country_zh, "
                    + "h.star_rating, h.contact_number, h.email, h.image, h.created_at";

    private static final String MIN_PRICE_COLUMN =
            "(SELECT MIN(r.price_per_night) FROM rooms r WHERE r.hotel_id = h.hotel_id) AS min_price";

    private final DataSource dataSource;

    public HotelDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public List<HotelDTO> findAll() throws SQLException {
        String sql = "SELECT " + SELECT_COLUMNS + ", " + MIN_PRICE_COLUMN + " FROM hotels h ORDER BY h.hotel_id";
        List<HotelDTO> hotels = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                hotels.add(map(rs, true));
            }
        }
        return hotels;
    }

    public List<HotelDTO> search(String city, String country, String search) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT " + SELECT_COLUMNS + ", " + MIN_PRICE_COLUMN)
                .append(" FROM hotels h WHERE 1 = 1");
        List<String> parameters = new ArrayList<>();

        String cityParam = normalize(city);
        if (cityParam != null) {
            sql.append(" AND LOWER(h.city) LIKE ?");
            parameters.add(cityParam);
        }
        String countryParam = normalize(country);
        if (countryParam != null) {
            sql.append(" AND LOWER(h.country) LIKE ?");
            parameters.add(countryParam);
        }
        String searchParam = normalize(search);
        if (searchParam != null) {
            sql.append(" AND LOWER(h.hotel_name) LIKE ?");
            parameters.add(searchParam);
        }
        sql.append(" ORDER BY h.hotel_id");

        List<HotelDTO> hotels = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            for (int i = 0; i < parameters.size(); i++) {
                statement.setString(i + 1, parameters.get(i));
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    hotels.add(map(rs, true));
                }
            }
        }
        return hotels;
    }

    public Optional<HotelDTO> findById(long hotelId) throws SQLException {
        String sql = "SELECT " + SELECT_COLUMNS + " FROM hotels h WHERE h.hotel_id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(5);
            statement.setLong(1, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs, false)) : Optional.empty();
            }
        }
    }

    public boolean existsById(long hotelId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM hotels WHERE hotel_id = ?")) {
            statement.setQueryTimeout(5);
            statement.setLong(1, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    public HotelDTO insert(HotelDTO dto) throws SQLException {
        String sql = "INSERT INTO hotels (hotel_name, hotel_name_zh, description, description_zh, address, address_zh, "
                + "city, city_zh, country, country_zh, star_rating, contact_number, email, image, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        LocalDateTime now = LocalDateTime.now();
        double starRating = dto.getStarRating() != null ? dto.getStarRating() : 5.0;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setQueryTimeout(10);
            statement.setString(1, dto.getHotelName());
            statement.setString(2, dto.getHotelNameZh());
            statement.setString(3, dto.getDescription());
            statement.setString(4, dto.getDescriptionZh());
            statement.setString(5, dto.getAddress());
            statement.setString(6, dto.getAddressZh());
            statement.setString(7, dto.getCity());
            statement.setString(8, dto.getCityZh());
            statement.setString(9, dto.getCountry());
            statement.setString(10, dto.getCountryZh());
            statement.setDouble(11, starRating);
            statement.setString(12, dto.getContactNumber());
            statement.setString(13, dto.getEmail());
            statement.setString(14, dto.getImage());
            statement.setTimestamp(15, Timestamp.valueOf(now));
            statement.executeUpdate();
            long id;
            try (ResultSet keys = statement.getGeneratedKeys()) {
                id = keys.next() ? keys.getLong(1) : 0L;
            }
            return copy(dto, id, now);
        }
    }

    public boolean update(long hotelId, HotelDTO dto) throws SQLException {
        String sql = "UPDATE hotels SET hotel_name = ?, hotel_name_zh = ?, description = ?, description_zh = ?, "
                + "address = ?, address_zh = ?, city = ?, city_zh = ?, country = ?, country_zh = ?, "
                + "star_rating = ?, contact_number = ?, email = ?, image = ? WHERE hotel_id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            statement.setString(1, dto.getHotelName());
            statement.setString(2, dto.getHotelNameZh());
            statement.setString(3, dto.getDescription());
            statement.setString(4, dto.getDescriptionZh());
            statement.setString(5, dto.getAddress());
            statement.setString(6, dto.getAddressZh());
            statement.setString(7, dto.getCity());
            statement.setString(8, dto.getCityZh());
            statement.setString(9, dto.getCountry());
            statement.setString(10, dto.getCountryZh());
            if (dto.getStarRating() == null) {
                statement.setNull(11, java.sql.Types.DOUBLE);
            } else {
                statement.setDouble(11, dto.getStarRating());
            }
            statement.setString(12, dto.getContactNumber());
            statement.setString(13, dto.getEmail());
            statement.setString(14, dto.getImage());
            statement.setLong(15, hotelId);
            return statement.executeUpdate() > 0;
        }
    }

    public boolean deleteById(long hotelId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM hotels WHERE hotel_id = ?")) {
            statement.setQueryTimeout(10);
            statement.setLong(1, hotelId);
            return statement.executeUpdate() > 0;
        }
    }

    private String normalize(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return "%" + value.trim().toLowerCase() + "%";
    }

    private HotelDTO map(ResultSet rs, boolean withMinPrice) throws SQLException {
        HotelDTO dto = new HotelDTO();
        dto.setHotelId(rs.getLong("hotel_id"));
        dto.setHotelName(rs.getString("hotel_name"));
        dto.setHotelNameZh(rs.getString("hotel_name_zh"));
        dto.setDescription(rs.getString("description"));
        dto.setDescriptionZh(rs.getString("description_zh"));
        dto.setAddress(rs.getString("address"));
        dto.setAddressZh(rs.getString("address_zh"));
        dto.setCity(rs.getString("city"));
        dto.setCityZh(rs.getString("city_zh"));
        dto.setCountry(rs.getString("country"));
        dto.setCountryZh(rs.getString("country_zh"));
        double starRating = rs.getDouble("star_rating");
        dto.setStarRating(rs.wasNull() ? null : starRating);
        dto.setContactNumber(rs.getString("contact_number"));
        dto.setEmail(rs.getString("email"));
        dto.setImage(rs.getString("image"));
        Timestamp createdAt = rs.getTimestamp("created_at");
        dto.setCreatedAt(createdAt == null ? null : createdAt.toLocalDateTime());
        if (withMinPrice) {
            BigDecimal minPrice = rs.getBigDecimal("min_price");
            dto.setMinPrice(minPrice);
        }
        return dto;
    }

    private HotelDTO copy(HotelDTO source, long id, LocalDateTime createdAt) {
        HotelDTO dto = new HotelDTO();
        dto.setHotelId(id);
        dto.setHotelName(source.getHotelName());
        dto.setHotelNameZh(source.getHotelNameZh());
        dto.setDescription(source.getDescription());
        dto.setDescriptionZh(source.getDescriptionZh());
        dto.setAddress(source.getAddress());
        dto.setAddressZh(source.getAddressZh());
        dto.setCity(source.getCity());
        dto.setCityZh(source.getCityZh());
        dto.setCountry(source.getCountry());
        dto.setCountryZh(source.getCountryZh());
        dto.setStarRating(source.getStarRating() != null ? source.getStarRating() : 5.0);
        dto.setContactNumber(source.getContactNumber());
        dto.setEmail(source.getEmail());
        dto.setImage(source.getImage());
        dto.setCreatedAt(createdAt);
        return dto;
    }
}
