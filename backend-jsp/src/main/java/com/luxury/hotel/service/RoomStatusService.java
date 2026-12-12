package com.luxury.hotel.service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;

/**
 * 根据实际预订情况回写 rooms.room_status。
 *
 * <p>页面展示的房态是读取时实时推导的（见 RoomDao.ROOM_STATUS_COLUMN），
 * 这里负责把同一套规则落到数据库，避免「未来的预订」「已取消的订单」「已退款」
 * 把房间的真实状态覆盖掉。MAINTENANCE 是人工设置的维修标记，任何预订或支付
 * 操作都不会清除它。</p>
 *
 * <p>日期判断与 RoomDao 中的实时房态 SQL 保持一致：入住日算在住宿内，离店日不算。
 * 因此已确认但未入住的订单在离店当天不会再显示为 BOOKED。</p>
 */
public final class RoomStatusService {

    private RoomStatusService() {
    }

    /**
     * 在调用方的事务中刷新单个房间的状态；维修中的房间直接跳过。
     */
    public static void refresh(Connection connection, long roomId) throws SQLException {
        String current = currentStatus(connection, roomId);
        if (current == null || "MAINTENANCE".equals(current)) {
            return;
        }
        String target = BookingRules.resolveRoomStatus(
                false,
                hasBookingWithStatus(connection, roomId, "CHECKED_IN"),
                hasCurrentConfirmedStay(connection, roomId, LocalDate.now()));
        if (target.equals(current)) {
            return;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE rooms SET room_status = ? WHERE room_id = ? AND room_status <> 'MAINTENANCE'")) {
            statement.setString(1, target);
            statement.setLong(2, roomId);
            statement.executeUpdate();
        }
    }

    private static String currentStatus(Connection connection, long roomId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT room_status FROM rooms WHERE room_id = ?")) {
            statement.setLong(1, roomId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private static boolean hasBookingWithStatus(Connection connection, long roomId, String status)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM bookings WHERE room_id = ? AND booking_status = ? LIMIT 1")) {
            statement.setLong(1, roomId);
            statement.setString(2, status);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * 是否存在「今天确实要住」的已确认订单。
     * 区间按左闭右开处理，SQL 与 {@link BookingRules#stayCoversDate} 等价。
     */
    private static boolean hasCurrentConfirmedStay(Connection connection, long roomId, LocalDate today)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM bookings WHERE room_id = ? AND booking_status = 'CONFIRMED' "
                        + "AND check_in_date <= ? AND check_out_date > ? LIMIT 1")) {
            statement.setLong(1, roomId);
            statement.setDate(2, java.sql.Date.valueOf(today));
            statement.setDate(3, java.sql.Date.valueOf(today));
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }
}
