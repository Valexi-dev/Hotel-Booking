package com.luxury.hotel.service;

import com.luxury.hotel.dto.DashboardAnalyticsDTO;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Analytics queries backed by plain JDBC. Mirrors the former Spring service.
 */
public class AnalyticsService {

    private final DataSource dataSource;

    public AnalyticsService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public DashboardAnalyticsDTO getDashboardAnalytics() throws SQLException {
        DashboardAnalyticsDTO dto = new DashboardAnalyticsDTO();
        dto.setTotalHotels(count("SELECT COUNT(*) FROM hotels"));
        dto.setTotalRooms(count("SELECT COUNT(*) FROM rooms"));
        dto.setTotalCustomers(count("SELECT COUNT(*) FROM users WHERE role = 'CUSTOMER'"));
        dto.setTotalBookings(count("SELECT COUNT(*) FROM bookings"));
        dto.setTotalRevenue(totalRevenue());
        dto.setActivePromotions(count(
                "SELECT COUNT(*) FROM promotions WHERE LOWER(status) = 'active'"));
        dto.setRevenueByMonth(revenueByMonth());
        dto.setOccupancyRates(occupancyRates());
        return dto;
    }

    private long count(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private BigDecimal totalRevenue() throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT SUM(amount) FROM payments WHERE payment_status = 'COMPLETED'");
             ResultSet rs = statement.executeQuery()) {
            if (rs.next()) {
                BigDecimal sum = rs.getBigDecimal(1);
                return sum == null ? BigDecimal.ZERO : sum;
            }
            return BigDecimal.ZERO;
        }
    }

    private Map<String, BigDecimal> revenueByMonth() throws SQLException {
        Map<String, BigDecimal> revenueByMonth = new LinkedHashMap<>();
        YearMonth now = YearMonth.now();
        for (int i = 5; i >= 0; i--) {
            String monthName = now.minusMonths(i).getMonth()
                    .getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
            revenueByMonth.put(monthName, BigDecimal.ZERO);
        }

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT payment_date, amount FROM payments WHERE payment_status = 'COMPLETED' "
                             + "AND payment_date IS NOT NULL");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                Timestamp paymentDate = rs.getTimestamp("payment_date");
                BigDecimal amount = rs.getBigDecimal("amount");
                if (paymentDate == null || amount == null) {
                    continue;
                }
                String monthName = paymentDate.toLocalDateTime().getMonth()
                        .getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
                if (revenueByMonth.containsKey(monthName)) {
                    revenueByMonth.put(monthName, revenueByMonth.get(monthName).add(amount));
                }
            }
        }
        return revenueByMonth;
    }

    private Map<String, Long> occupancyRates() throws SQLException {
        Map<String, Long> occupancyRates = new HashMap<>();
        occupancyRates.put("AVAILABLE", 0L);
        occupancyRates.put("BOOKED", 0L);
        occupancyRates.put("OCCUPIED", 0L);
        occupancyRates.put("MAINTENANCE", 0L);

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT room_status, COUNT(*) FROM rooms GROUP BY room_status");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                occupancyRates.put(rs.getString(1), rs.getLong(2));
            }
        }
        return occupancyRates;
    }
}
