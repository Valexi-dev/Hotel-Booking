package com.luxury.hotel.service;

import com.luxury.hotel.exception.ApiException;
import com.luxury.hotel.security.AuthUser;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;

/** 订单、支付、退款和解除手动设置均在原事务内调用。管理员房态不能被业务事件覆盖。 */
public final class RoomStatusService {
    private RoomStatusService() {
    }

    /** 管理员表单和 PATCH 共用此处。AUTO 立即从现有订单重新计算，不修改任何订单。 */
    public static void setByAdmin(Connection connection, long roomId, String status) throws SQLException {
        if ("AUTO".equals(status)) {
            writeStatus(connection, roomId, "AVAILABLE", "AUTO");
            refresh(connection, roomId);
        } else {
            writeStatus(connection, roomId, status, "ADMIN");
        }
    }

    public static boolean changeStatus(Connection connection, long roomId, String status, AuthUser user)
            throws SQLException {
        if (user == null) throw new ApiException(401, "Unauthorized");
        boolean admin = "ADMIN".equalsIgnoreCase(user.getRole());
        if (!admin && !"STAFF".equalsIgnoreCase(user.getRole())) {
            throw new ApiException(403, "Forbidden");
        }
        try (PreparedStatement lock = connection.prepareStatement(
                "SELECT hotel_id, room_status, room_status_source FROM rooms WHERE room_id = ? FOR UPDATE")) {
            lock.setLong(1, roomId);
            try (ResultSet row = lock.executeQuery()) {
                if (!row.next()) return false;
                if (!admin) {
                    if (StaffService.requireFrontDeskHotel(connection, user.getEmail()) != row.getLong("hotel_id")) {
                        throw new ApiException(403, "This room is assigned to a different hotel.");
                    }
                    if ("ADMIN".equals(row.getString("room_status_source"))
                            || "MAINTENANCE".equals(row.getString("room_status"))) {
                        throw new ApiException(409, "Room status is fixed by the administrator.");
                    }
                }
            }
        }
        if (admin) {
            setByAdmin(connection, roomId, status);
        } else {
            if (!"AVAILABLE".equals(status) && !"BOOKED".equals(status)) {
                throw new ApiException(403, "Use the booking to check a guest in or out.");
            }
            if (hasBookingWithStatus(connection, roomId, "CHECKED_IN")
                    || ("AVAILABLE".equals(status) && hasCurrentConfirmedStay(connection, roomId, LocalDate.now()))) {
                throw new ApiException(409, "The room has an active booking.");
            }
            writeStatus(connection, roomId, status, "STAFF");
        }
        return true;
    }

    private static void writeStatus(Connection connection, long roomId, String status, String source)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE rooms SET room_status = ?, room_status_source = ? WHERE room_id = ?")) {
            statement.setString(1, status);
            statement.setString(2, source);
            statement.setLong(3, roomId);
            statement.executeUpdate();
        }
    }

    public static void refresh(Connection connection, long roomId) throws SQLException {
        // 与管理员保存串行化。原有库中的维修房即使来源仍为 AUTO，也继续受保护。
        try (PreparedStatement lock = connection.prepareStatement(
                "SELECT room_status, room_status_source FROM rooms WHERE room_id = ? FOR UPDATE")) {
            lock.setLong(1, roomId);
            try (ResultSet row = lock.executeQuery()) {
                if (!row.next() || "ADMIN".equals(row.getString("room_status_source"))
                        || "MAINTENANCE".equals(row.getString("room_status"))) {
                    return;
                }
            }
        }
        String target = BookingRules.resolveRoomStatus(false,
                hasBookingWithStatus(connection, roomId, "CHECKED_IN"),
                hasCurrentConfirmedStay(connection, roomId, LocalDate.now()));
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE rooms SET room_status = ?, room_status_source = 'AUTO' "
                + "WHERE room_id = ? AND room_status_source <> 'ADMIN' AND room_status <> 'MAINTENANCE'")) {
            statement.setString(1, target);
            statement.setLong(2, roomId);
            statement.executeUpdate();
        }
    }

    // 私有辅助方法：判断某房间是否存在指定状态的订单（本类只传 CHECKED_IN，但写成通用参数方便复用）。
    // SELECT 1 表示不关心具体列值，只关心有没有行；LIMIT 1 找到一条就停；rs.next() 有下一行返回 true，否则 false。
    // 这里故意不限制日期：只要客人还没被前台办理退房（状态仍是 CHECKED_IN），房间就持续显示 OCCUPIED，防止逾期未退房时房间被误标成可售。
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
    // 私有辅助方法：判断某房间今天是否有「已确认且确实要住」的订单。参数 today 是服务器当天日期。
    // SQL 条件 check_in_date <= ? AND check_out_date > ? 就是左闭右开区间：入住日 <= 今天 < 离店日。
    // 例子：订单 12-06 入住、12-09 离店。今天是 12-05 → 条件不成立（明天才住，今天不标 BOOKED）；今天 12-06 → 成立，标 BOOKED；
    // 今天 12-09（离店日）→ 12-09 > 12-09 不成立，不再标 BOOKED，房间当天可以卖给下一位客人。
    // 只查 CONFIRMED 不查 PENDING：未支付订单不把房间标成已预订；未支付订单是否占房由下单/查询空房时的日期重叠 SQL 另外判断。
    private static boolean hasCurrentConfirmedStay(Connection connection, long roomId, LocalDate today)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM bookings WHERE room_id = ? AND booking_status = 'CONFIRMED' "
                        + "AND check_in_date <= ? AND check_out_date > ? LIMIT 1")) {
            statement.setLong(1, roomId);
            // 两个日期占位符都要绑定同一个 today：第 2 个对应 check_in_date <= ?，第 3 个对应 check_out_date > ?。
            // LocalDate 是 Java 8 的日期类型，JDBC 需要 java.sql.Date，所以用 Date.valueOf 转换；这里写全限定名是为了不和文件顶部没有导入的 Date 冲突。
            statement.setDate(2, java.sql.Date.valueOf(today));
            statement.setDate(3, java.sql.Date.valueOf(today));
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }
}
