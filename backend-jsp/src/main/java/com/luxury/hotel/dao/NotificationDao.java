package com.luxury.hotel.dao;

import com.luxury.hotel.dto.NotificationDTO;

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
 * notifications 表的 JDBC 访问。主要用于预订/支付流程结束后写入站内通知，
 * 以及查询、标记已读等通知中心功能。
 */
// 【文件导读】NotificationDao 是站内通知表 notifications 的访问层：负责写通知（下单、支付、取消、退款时自动生成）、查某个用户的通知列表、标记已读。
// 谁在调用：① BookingService（下单、改订单状态、取消退款时）和 PaymentService（支付成功、退款时）通过“传入事务 Connection”的重载 insert(connection, ...) 写通知，让通知和业务改动在同一个事务里一起提交或一起回滚；
// ② 这两个 Service 用 findAdminUserIds / findStaffUserIdsForHotel 找出该收通知的管理员和该酒店员工；
// ③ PaymentService 支付成功后调 deletePendingPaymentNotifications 删掉过时的“待支付”通知；
// ④ NotificationServlet（GET /api/notifications/user/{userId}、PATCH /api/notifications/{id}/read、POST /api/notifications/user/{userId}/read-all）供浏览器脚本查询和标记已读；
// ⑤ ViewServlet.prepare() 每次渲染页面前调 findByUserId()，把列表和未读数放进 request 属性，导航栏铃铛（navbar.jspf）显示红点数字和下拉通知列表。
// 查哪些表：notifications 为主；findAdminUserIds 查 users（role = 'ADMIN'）；findStaffUserIdsForHotel 把 staff 和 users 按邮箱连接。
// 返回给谁：通知列表/单条通知交给 Servlet 序列化成 JSON，或交给 JSP 用 EL 渲染；写入类方法没有返回值，失败时抛 SQLException。
// public class 表示这个类对所有包可见，service、servlet、view 各包都能 new 它并调用；类里只有 dataSource 一个字段，没有可变状态，多线程共享实例是安全的。
public class NotificationDao {

    // dataSource：数据库连接池引用，由调用方（ViewServlet、NotificationServlet、BookingService、PaymentService 的构造/初始化代码）传入；DAO 只保存引用，不创建也不关闭连接池。
    // private final：private 表示只有本类方法能用；final 表示构造后不能更换，保证连接池引用稳定。
    private final DataSource dataSource;

    // 构造器：保存连接池引用。它很轻，不会连接数据库；真正借连接发生在各个方法里（要么 dataSource.getConnection() 自己借，要么由调用方把事务连接传进来）。
    public NotificationDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // insert(userId, title, message)：给某个用户写一条新通知的便捷重载——自己向连接池借一条连接，用完自动归还，适合没有现成事务时单独写通知。
    // 参数：userId 是接收人的 users.id；title 是通知标题（如 New Booking Reservation）；message 是正文。没有返回值，失败抛 SQLException。
    // 真正的 SQL 在下面接收 Connection 的重载里；当前主流程（BookingService、PaymentService）都走带 Connection 的重载，以便和业务改动共用同一个事务，这个重载保留给不需要事务的场景。
    public void insert(long userId, String title, String message) throws SQLException {
        // dataSource.getConnection() 从连接池借一条连接，try-with-resources 在方法结束时自动 close() 归还；下面的 insert(connection, ...) 复用这条连接，不再另借。
        try (Connection connection = dataSource.getConnection()) {
            insert(connection, userId, title, message);
        }
    }

    // insert(connection, userId, title, message)：真正的插入 SQL，使用调用方的事务连接，不自己借连接、也不提交——提交或回滚由调用方负责。
    // SQL：INSERT INTO notifications (created_at, message, read_status, title, user_id) VALUES (?, ?, 0, ?, ?)
    // read_status 直接写常量 0（bit(1) 列，0 表示未读、1 表示已读），所以新通知在铃铛上默认显示为未读红点。
    // 四个 ? 依次绑定：1 = 当前时间 Timestamp（LocalDateTime.now() 转成 java.sql.Timestamp，因为 JDBC 认 Timestamp）、2 = 正文 message、3 = 标题 title、4 = 接收人 user_id。
    // 为什么用 PreparedStatement 绑定参数而不是拼接字符串：通知正文里含用户姓名、酒店名、房号，拼接既可能被注入，也会因单引号等特殊字符出错。
    // 调用方：BookingService（New Booking Reservation / Booking Status Updated / Booking Refund Processed / New Booking Created / Booking Status Changed）、PaymentService（Booking Payment Confirmed / Refund Processed）。
    // 失败后果：抛 SQLException，因为用的是主事务连接，会让整个业务事务回滚（只有 BookingService.safeNotifyAdminsAndStaff 内部会吞掉异常只记日志，不影响下单/改状态主流程）。
    public void insert(Connection connection, long userId, String title, String message) throws SQLException {
        String sql = "INSERT INTO notifications (created_at, message, read_status, title, user_id) "
                + "VALUES (?, ?, 0, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setTimestamp(1, Timestamp.valueOf(LocalDateTime.now()));
            statement.setString(2, message);
            statement.setString(3, title);
            statement.setLong(4, userId);
            statement.executeUpdate();
        }
    }

    // findAdminUserIds(connection)：查出所有管理员账号的 users.id，返回 List<Long>（没有管理员时是空列表）。
    // 复用下面的 findUserIds 私有方法，只是把 SQL 换掉：SELECT id FROM users WHERE role = 'ADMIN' 里没有用户输入，不需要占位符。
    // 调用方：BookingService.safeNotifyAdminsAndStaff，新订单或订单状态变化时逐个给管理员写通知；管理员打开任意页面时铃铛里能看到。
    public List<Long> findAdminUserIds(Connection connection) throws SQLException {
        return findUserIds(connection, "SELECT id FROM users WHERE role = 'ADMIN'");
    }

    // findStaffUserIdsForHotel(connection, hotelId)：找出某家酒店所有员工对应的“登录账号 id”。
    // 为什么要 JOIN：staff 表存的是员工档案（assigned_hotel 是所属酒店，email 是工作邮箱），真正的站内通知要发给 users 表里的账号，所以用 u.email = s.email 把两边按邮箱对上；
    // WHERE s.assigned_hotel = ? 只取该酒店的员工，避免把别的分店员工也通知到；? 绑定 hotelId 防止 SQL 注入。
    // 返回 List<Long>：查不到员工时是空列表，调用方的 for 循环不会执行；每行用 rs.getLong(1) 取第 1 列（也就是 u.id）。
    // 调用方：BookingService.safeNotifyAdminsAndStaff(connection, hotelId, ...)。
    public List<Long> findStaffUserIdsForHotel(Connection connection, long hotelId) throws SQLException {
        String sql = "SELECT u.id FROM staff s JOIN users u ON u.email = s.email WHERE s.assigned_hotel = ?";
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getLong(1));
                }
            }
        }
        return ids;
    }

    /**
     * 与支付完成后的清理动作保持一致：删除该用户针对该房号的「待支付」通知。
     */
    // deletePendingPaymentNotifications(connection, userId, roomNumber)：支付成功后，删掉该用户关于该房号的“待支付”通知（标题固定为 New Booking Reservation，正文里含 Room 房号）。
    // 为什么删：下单时 BookingService 写了一条“Your reservation at ..., Room 101 is pending payment.”的通知；支付成功后 PaymentService 又写了一条 Booking Payment Confirmed，如果旧的待支付通知还在，用户铃铛里会同时看到“待支付”和“已支付”，产生误导。
    // SQL：DELETE FROM notifications WHERE user_id = ? AND title = ? AND message LIKE ?；三个 ? 依次绑定用户 id、标题常量、模式串“%Room 房号%”。
    // 如实说明：这里用 LIKE 模糊匹配而不是精确匹配，而且是按标题+房号删除而不是按订单号删除；如果同一用户对同一房号有多条待支付通知（例如重复下单未支付），会被一起删掉。
    // 调用方：PaymentService.processPayment，包在单独的 try/catch 里，删除失败只记日志、不影响已经成功的支付结果。
    public void deletePendingPaymentNotifications(Connection connection, long userId, String roomNumber)
            throws SQLException {
        String sql = "DELETE FROM notifications WHERE user_id = ? AND title = ? AND message LIKE ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            statement.setString(2, "New Booking Reservation");
            statement.setString(3, "%Room " + roomNumber + "%");
            statement.executeUpdate();
        }
    }

    // findByUserId(userId)：查某个用户的全部通知，按 created_at 从新到旧排序（ORDER BY created_at DESC），最新的排最前。
    // 返回 List<NotificationDTO>，没有通知时是空列表；每行由 map(rs) 把一行结果转成 DTO。
    // 调用方：NotificationServlet GET /api/notifications/user/{userId}（app.js 每 10 秒轮询一次刷新铃铛）；ViewServlet.prepare()（首屏渲染导航栏下拉列表，并统计 readStatus 为 false 的条数作为未读数）。
    // 如实说明：没有分页，会把该用户的通知全部查出来；演示数据量小没问题，数据量大时应加 LIMIT 或分页。
    public List<NotificationDTO> findByUserId(long userId) throws SQLException {
        String sql = "SELECT notification_id, user_id, title, message, read_status, created_at "
                + "FROM notifications WHERE user_id = ? ORDER BY created_at DESC";
        List<NotificationDTO> notifications = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    notifications.add(map(rs));
                }
            }
        }
        return notifications;
    }

    // markRead(notificationId)：把一条通知标记为已读，返回更新后的 NotificationDTO；通知不存在时返回 Optional.empty()。
    // 分两步、用两条连接：① UPDATE notifications SET read_status = 1 WHERE notification_id = ?，executeUpdate() 返回受影响行数，为 0 说明没有这个 id，直接返回空盒子（Servlet 据此回 404）；
    // ② 再 SELECT 出这一行映射成 DTO 返回——因为 UPDATE 本身不返回行数据，所以要回读一次。
    // read_status 是 bit(1) 类型，SQL 里写 1 表示已读，DTO 里用 rs.getBoolean 读成 true。
    // 注意：这两条语句各自自动提交（连接默认 autoCommit = true），两步之间不是同一个事务，但只是“改已读 + 回读”，影响很小。
    // 调用方：NotificationServlet PATCH /api/notifications/{id}/read，浏览器里点某条通知右侧的对勾按钮触发。
    public Optional<NotificationDTO> markRead(long notificationId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE notifications SET read_status = 1 WHERE notification_id = ?")) {
            statement.setLong(1, notificationId);
            if (statement.executeUpdate() == 0) {
                return Optional.empty();
            }
        }
        String sql = "SELECT notification_id, user_id, title, message, read_status, created_at "
                + "FROM notifications WHERE notification_id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, notificationId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    // markAllRead(userId)：把某个用户的所有通知一次性标为已读（不区分当前是否已读）。
    // SQL：UPDATE notifications SET read_status = 1 WHERE user_id = ?；返回 void，即使没有可更新的行也不会报错。
    // 调用方：NotificationServlet POST /api/notifications/user/{userId}/read-all，对应铃铛下拉框右上角的“全部已读”按钮。
    public void markAllRead(long userId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE notifications SET read_status = 1 WHERE user_id = ?")) {
            statement.setLong(1, userId);
            statement.executeUpdate();
        }
    }

    // map(rs)：把 notifications 表的一行逐列映射成 NotificationDTO。数据库列 → DTO 字段：
    // notification_id → notificationId；user_id → userId；title → title；message → message；
    // read_status（bit(1)）→ readStatus（Boolean，getBoolean 把 1/0 读成 true/false）；created_at（datetime）→ createdAt（Timestamp 转 LocalDateTime，列为 NULL 时保持 null）。
    private NotificationDTO map(ResultSet rs) throws SQLException {
        NotificationDTO dto = new NotificationDTO();
        dto.setNotificationId(rs.getLong("notification_id"));
        dto.setUserId(rs.getLong("user_id"));
        dto.setTitle(rs.getString("title"));
        dto.setMessage(rs.getString("message"));
        dto.setReadStatus(rs.getBoolean("read_status"));
        Timestamp createdAt = rs.getTimestamp("created_at");
        dto.setCreatedAt(createdAt == null ? null : createdAt.toLocalDateTime());
        return dto;
    }

    // findUserIds(connection, sql)：私有复用方法，执行一条“只返回 id 一列”的查询，并把每行第 1 列装进 List<Long>；rs.getLong(1) 里的 1 是列下标（从 1 开始）而不是列名。
    // 和 findAdminUserIds 的关系：把 SQL 作为参数传进来，管理员查询直接用；员工查询因为要绑定 hotelId 且需要 JOIN，所以单独写在 findStaffUserIdsForHotel 里。
    private List<Long> findUserIds(Connection connection, String sql) throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                ids.add(rs.getLong(1));
            }
        }
        return ids;
    }
}
