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
// 【文件导读】这个文件负责把「根据真实订单推导出来的房间状态」写回数据库 rooms.room_status 字段，是一个只有静态方法的工具类。
// 谁调用它：BookingService.updateBookingStatus（订单状态变更后）、PaymentService.processPayment（支付成功把订单改为 CONFIRMED 后）、
// PaymentService.refundPayment（退款并把订单改为 CANCELLED 后）；调用时都传入自己事务里的同一个 Connection，所以房态更新和订单变更同生共死。
// 数据从哪里来：先查 rooms.room_status 当前值，再查 bookings 表里该房间有没有 CHECKED_IN 订单、有没有覆盖今天的 CONFIRMED 订单，
// 然后按 BookingRules.resolveRoomStatus 的优先级算出目标状态，用 UPDATE rooms SET room_status = ? 写回。
// 和页面展示的关系：RoomDao.ROOM_STATUS_COLUMN 在查询房间时也按同一套规则实时推导房态给 hotel-detail.jsp / admin-dashboard.jsp 展示；
// 这里写回数据库是为了让存储值也保持一致。维修 MAINTENANCE 是管理员人工设置的标记，本类任何情况下都不会把它改掉。
// 日期口径：入住日算住宿、离店日不算（左闭右开），所以已确认未入住的订单在离店当天不会再把房间标成 BOOKED。
public final class RoomStatusService {

    // 私有构造器 + final 类：禁止外部 new 出对象或继承，所有能力通过 static 方法调用（例如 RoomStatusService.refresh(...)）。
    private RoomStatusService() {
    }

    /**
     * 在调用方的事务中刷新单个房间的状态；维修中的房间直接跳过。
     */
    // 刷新单个房间的存储房态。参数 connection 是调用方已经开启事务的连接（本方法不自己拿连接、也不 commit）；roomId 是房间主键。
    // 没有返回值；遇到数据库错误会抛出 SQLException 交给调用方，调用方捕获后回滚整个事务。
    // 关键步骤：1) 读出当前 rooms.room_status，房间不存在或已是 MAINTENANCE 就直接返回；2) 查是否有 CHECKED_IN 订单、是否有覆盖今天的 CONFIRMED 订单；
    // 3) 用纯规则算出目标状态；4) 目标与当前相同就不发 UPDATE；5) 不同才执行带 MAINTENANCE 保护的 UPDATE。
    // 例子：订单今天入住且已付款（CONFIRMED）→ 房间写成 BOOKED；前台办理入住后订单变 CHECKED_IN → 房间写成 OCCUPIED；
    // 退房变 COMPLETED 且没有其他有效订单 → 房间写回 AVAILABLE；如果房间是 MAINTENANCE，则无论订单怎么变都保持 MAINTENANCE。
    public static void refresh(Connection connection, long roomId) throws SQLException {
        // 第一步：先读数据库里当前存的房态，后面用来判断要不要更新，也用来识别维修标记。
        String current = currentStatus(connection, roomId);
        // current == null 说明房间不存在（正常流程不会发生，属于防御性处理）；等于 MAINTENANCE 说明管理员把房间设为维修中，
        // 维修是人工标记，优先级最高，这里直接跳过，保证任何订单或支付操作都不会把维修房改回可售。
        if (current == null || "MAINTENANCE".equals(current)) {
            return;
        }
        // 第二步：调用纯规则算出目标房态。第一个参数传 false 是因为维修情况在上一步已经提前返回了；
        // 第二个参数查该房间是否存在任意 CHECKED_IN 订单（只要客人还没办理退房，房间就是 OCCUPIED，哪怕已经过了计划离店日）；
        // 第三个参数查是否存在 CONFIRMED 且住宿区间覆盖今天的订单（已付款、今天确实要住，才显示 BOOKED）。
        String target = BookingRules.resolveRoomStatus(
                false,
                hasBookingWithStatus(connection, roomId, "CHECKED_IN"),
                hasCurrentConfirmedStay(connection, roomId, LocalDate.now()));
        // 第三步：目标房态和当前存储值一样就什么都不做，避免每次状态变更都发一条没有意义的 UPDATE。
        if (target.equals(current)) {
            return;
        }
        // 第四步：写回数据库。try-with-resources 保证 PreparedStatement 用完自动关闭（不会把连接关掉，连接归调用方管理）。
        // SQL 里额外加了 AND room_status <> 'MAINTENANCE' 作为第二道保险：即使并发下管理员刚把房间设为维修，这条 UPDATE 也不会覆盖维修标记。
        // 注意本方法没有 commit：改动只在调用方事务内可见，调用方 commit 后才真正生效，回滚时房态改动也会一起撤销。
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE rooms SET room_status = ? WHERE room_id = ? AND room_status <> 'MAINTENANCE'")) {
            // 占位符 1 绑定目标房态字符串，占位符 2 绑定 roomId；用 PreparedStatement 的 ? 占位符可以防止 SQL 注入并自动处理转义。
            statement.setString(1, target);
            statement.setLong(2, roomId);
            statement.executeUpdate();
        }
    }

    // 私有辅助方法：查询某个房间当前存储的 room_status。参数 connection 复用调用方事务连接，roomId 是房间主键。
    // 查到一行就返回该字符串，房间不存在返回 null；抛出 SQLException 由上层处理。
    private static String currentStatus(Connection connection, long roomId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT room_status FROM rooms WHERE room_id = ?")) {
            statement.setLong(1, roomId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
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
