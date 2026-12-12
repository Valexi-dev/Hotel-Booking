package com.luxury.hotel.service;

import com.luxury.hotel.dto.PromotionDTO;
import com.luxury.hotel.exception.ApiException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 优惠活动业务逻辑：管理活动的新增、修改、删除，并提供促销码校验。
 * 促销码以活动标题为准（忽略大小写），只有状态为 ACTIVE 的活动可用。
 */
public class PromotionService {

    private static final String SELECT_PROMOTION =
            "SELECT promotion_id, title, discount_percentage, start_date, end_date, status FROM promotions";

    private final DataSource dataSource;

    public PromotionService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public List<PromotionDTO> getAllPromotions() throws SQLException {
        List<PromotionDTO> promotions = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     SELECT_PROMOTION + " ORDER BY promotion_id");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                promotions.add(map(rs));
            }
        }
        return promotions;
    }

    public PromotionDTO createPromotion(PromotionDTO dto) throws SQLException {
        String status = dto.getStatus() == null ? "ACTIVE" : dto.getStatus();
        String sql = "INSERT INTO promotions (discount_percentage, end_date, start_date, status, title) "
                + "VALUES (?, ?, ?, ?, ?)";
        long promotionId;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setBigDecimal(1, dto.getDiscountPercentage());
            statement.setDate(2, Date.valueOf(dto.getEndDate()));
            statement.setDate(3, Date.valueOf(dto.getStartDate()));
            statement.setString(4, status);
            statement.setString(5, dto.getTitle());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                promotionId = keys.next() ? keys.getLong(1) : 0L;
            }
        }
        return findById(promotionId)
                .orElseThrow(() -> new SQLException("Created promotion could not be reloaded"));
    }

    public PromotionDTO updatePromotion(long promotionId, PromotionDTO dto) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT 1 FROM promotions WHERE promotion_id = ?")) {
                statement.setLong(1, promotionId);
                try (ResultSet rs = statement.executeQuery()) {
                    if (!rs.next()) {
                        throw new ApiException(404, "Promotion not found with id: " + promotionId);
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE promotions SET discount_percentage = ?, end_date = ?, start_date = ?, "
                            + "status = ?, title = ? WHERE promotion_id = ?")) {
                statement.setBigDecimal(1, dto.getDiscountPercentage());
                statement.setDate(2, Date.valueOf(dto.getEndDate()));
                statement.setDate(3, Date.valueOf(dto.getStartDate()));
                statement.setString(4, dto.getStatus());
                statement.setString(5, dto.getTitle());
                statement.setLong(6, promotionId);
                statement.executeUpdate();
            }
        }
        return findById(promotionId)
                .orElseThrow(() -> new SQLException("Updated promotion could not be reloaded"));
    }

    public void deletePromotion(long promotionId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM promotions WHERE promotion_id = ?")) {
            statement.setLong(1, promotionId);
            if (statement.executeUpdate() == 0) {
                throw new ApiException(404, "Promotion not found with id: " + promotionId);
            }
        }
    }

    public PromotionDTO verifyPromoCode(String code) throws SQLException {
        String sql = "SELECT promotion_id FROM promotions WHERE LOWER(title) = LOWER(?) "
                + "AND status = 'ACTIVE' LIMIT 1";
        Long promotionId = null;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, code);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    promotionId = rs.getLong(1);
                }
            }
        }
        if (promotionId == null) {
            throw new ApiException(404, "Promo code not found or is inactive.");
        }
        PromotionDTO promotion = findById(promotionId)
                .orElseThrow(() -> new ApiException(404, "Promo code not found or is inactive."));

        LocalDate today = LocalDate.now();
        if (today.isBefore(promotion.getStartDate())) {
            throw new ApiException(400, "This promotion code is not active yet.");
        }
        if (today.isAfter(promotion.getEndDate())) {
            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement(
                         "UPDATE promotions SET status = 'EXPIRED' WHERE promotion_id = ?")) {
                statement.setLong(1, promotionId);
                statement.executeUpdate();
            }
            throw new ApiException(400, "This promotion code has expired.");
        }
        return promotion;
    }

    private Optional<PromotionDTO> findById(long promotionId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     SELECT_PROMOTION + " WHERE promotion_id = ?")) {
            statement.setLong(1, promotionId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    private PromotionDTO map(ResultSet rs) throws SQLException {
        PromotionDTO dto = new PromotionDTO();
        dto.setPromotionId(rs.getLong("promotion_id"));
        dto.setTitle(rs.getString("title"));
        dto.setDiscountPercentage(rs.getBigDecimal("discount_percentage"));
        Date startDate = rs.getDate("start_date");
        dto.setStartDate(startDate == null ? null : startDate.toLocalDate());
        Date endDate = rs.getDate("end_date");
        dto.setEndDate(endDate == null ? null : endDate.toLocalDate());

        // 展示状态按日期实时推导：未开始显示 UPCOMING，已过期显示 EXPIRED，
        // 其余沿用数据库中的存储值（如 ACTIVE / INACTIVE）。
        String storedStatus = rs.getString("status");
        LocalDate today = LocalDate.now();
        if (dto.getStartDate() != null && today.isBefore(dto.getStartDate())) {
            dto.setStatus("UPCOMING");
        } else if (dto.getEndDate() != null && today.isAfter(dto.getEndDate())) {
            dto.setStatus("EXPIRED");
        } else {
            dto.setStatus(storedStatus);
        }
        return dto;
    }
}
