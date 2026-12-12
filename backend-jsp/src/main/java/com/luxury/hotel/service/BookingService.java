package com.luxury.hotel.service;

import com.luxury.hotel.dao.NotificationDao;
import com.luxury.hotel.dto.BookingDTO;
import com.luxury.hotel.dto.BookingRequest;
import com.luxury.hotel.dto.HotelAvailabilityDTO;
import com.luxury.hotel.dto.RoomAvailabilityDTO;
import com.luxury.hotel.exception.ApiException;
import com.luxury.hotel.security.AuthUser;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 预订业务逻辑，直接基于 JDBC 与手写事务实现。
 *
 * <p>创建预订、修改状态、取消预订都在显式事务中完成：先锁定房间（或预订）行，
 * 再校验日期冲突与状态流转，最后统一提交；出现异常则整体回滚，避免出现
 * 「订单改了、房间状态没改」这类半成功数据。</p>
 */
public class BookingService {

    /** 只有这些状态会占用房间，参与同期冲突判断。 */
    private static final String OVERLAP_STATUS_FILTER = BookingRules.OCCUPYING_STATUS_FILTER;

    private static final String SELECT_BOOKING =
            "SELECT b.booking_id, b.user_id, u.email, u.first_name, u.last_name, b.room_id, "
                    + "r.room_number, h.hotel_name, h.hotel_name_zh, h.hotel_id, "
                    + "b.check_in_date, b.check_out_date, b.guest_count, b.total_amount, "
                    + "b.booking_date, b.booking_status "
                    + "FROM bookings b JOIN users u ON b.user_id = u.id "
                    + "JOIN rooms r ON b.room_id = r.room_id "
                    + "JOIN hotels h ON r.hotel_id = h.hotel_id";

    private final DataSource dataSource;
    private final NotificationDao notificationDao;

    public BookingService(DataSource dataSource) {
        this.dataSource = dataSource;
        this.notificationDao = new NotificationDao(dataSource);
    }

    /**
     * 创建一笔待支付（PENDING）的预订，并返回落库后的订单。
     *
     * <p>校验顺序：先校验日期与人数——入住、离店都不能为空，离店必须晚于入住，
     * 入住日不早于今天，人数至少 1 人；再要求 roomId、userId 非空。之后在同一事务内
     * 先锁定房间行（{@code SELECT ... FOR UPDATE}），再依次确认房间存在、非维修中、
     * 人数不超过容量、所选区间没有重叠订单、下单用户存在。先锁房间再查冲突，
     * 是为了让同一房间的并发请求串行执行，避免两个请求同时通过冲突校验而重复预订。</p>
     *
     * <p>金额按「房价 × 住宿晚数」计算，晚数由 {@link BookingRules#nightsBetween} 得出，
     * 离店日不计入；若带促销码，则忽略大小写匹配状态为 ACTIVE 的促销标题，
     * 按折扣百分比一次性折减，促销不存在或已失效直接报 404。订单以 PENDING 状态写入，
     * 并在同一事务内给下单用户写一条通知，这条通知与订单同生共死；发给管理员/员工的通知
     * 由 {@link #safeNotifyAdminsAndStaff} 发出，其中捕获的 SQL 异常只记日志、不中断主流程。
     * 其余 SQL 异常与业务异常都会整体回滚。</p>
     *
     * <p>返回值是提交后用独立连接重新读取的订单，因此带有数据库生成的 booking_id 与下单时间。
     * 本方法不校验调用者身份，权限由上层接口负责：BookingServlet 中管理员可为任意用户下单，
     * 其他角色只能为自己的账号下单。</p>
     */
    public BookingDTO createBooking(BookingRequest request) throws SQLException {
        LocalDate checkIn = request.getCheckInDate();
        LocalDate checkOut = request.getCheckOutDate();
        Integer guestCount = request.getGuestCount();
        validateStay(checkIn, checkOut, guestCount);
        if (request.getRoomId() == null) {
            throw new ApiException(400, "Room ID is required.");
        }
        if (request.getUserId() == null) {
            throw new ApiException(400, "User ID is required.");
        }

        long bookingId;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // 先锁住房间行，保证同一房间的两个并发请求不能同时通过冲突校验而重复预订。
                RoomRow room = loadRoomForUpdate(connection, request.getRoomId());
                if (room == null) {
                    throw new ApiException(404, "Room not found with id: " + request.getRoomId());
                }
                if ("MAINTENANCE".equalsIgnoreCase(room.roomStatus())) {
                    throw new ApiException(400, "Room is under maintenance and cannot be booked.");
                }
                if (room.capacity() != null && guestCount > room.capacity()) {
                    throw new ApiException(400,
                            "Guest count exceeds the room capacity of " + room.capacity() + ".");
                }
                if (hasOverlappingBooking(connection, room.roomId(), checkIn, checkOut)) {
                    throw new ApiException(400, "Room is not available for the selected dates.");
                }
                UserRow user = loadUser(connection, request.getUserId());
                if (user == null) {
                    throw new ApiException(404, "User not found with id: " + request.getUserId());
                }

                long daysBetween = BookingRules.nightsBetween(checkIn, checkOut);
                BigDecimal totalAmount = room.pricePerNight().multiply(BigDecimal.valueOf(daysBetween));

                String promoCode = request.getPromoCode();
                if (promoCode != null && !promoCode.trim().isEmpty()) {
                    BigDecimal discountPercentage = findActivePromotion(connection, promoCode.trim());
                    if (discountPercentage == null) {
                        throw new ApiException(404, "Invalid or expired Promotion code: " + promoCode);
                    }
                    BigDecimal discountMultiplier = BigDecimal.ONE
                            .subtract(discountPercentage.divide(BigDecimal.valueOf(100)));
                    totalAmount = totalAmount.multiply(discountMultiplier);
                }

                bookingId = insertBooking(connection, room.roomId(), user.id(), checkIn, checkOut,
                        guestCount, totalAmount);

                notificationDao.insert(connection, user.id(), "New Booking Reservation",
                        "Your reservation at " + room.hotelName() + ", Room " + room.roomNumber()
                                + " is pending payment.");
                safeNotifyAdminsAndStaff(connection, room.hotelId(), "New Booking Created",
                        "Customer " + user.firstName() + " " + user.lastName() + " created booking ID #"
                                + bookingId + " for " + room.hotelName() + ".");

                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        return findById(bookingId)
                .orElseThrow(() -> new SQLException("Created booking could not be reloaded"));
    }

    public BookingDTO getBookingById(long bookingId) throws SQLException {
        return findById(bookingId)
                .orElseThrow(() -> new ApiException(404, "Booking not found with id: " + bookingId));
    }

    public List<BookingDTO> getBookingsByUserId(long userId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return query(connection, SELECT_BOOKING
                    + " WHERE b.user_id = ? ORDER BY b.booking_date DESC", userId);
        }
    }

    public List<BookingDTO> getAllBookingsForUser(AuthUser authUser) throws SQLException {
        if (authUser == null) {
            throw new ApiException(401, "Unauthorized");
        }
        if ("ADMIN".equalsIgnoreCase(authUser.getRole())) {
            return findAll();
        }
        if (!"STAFF".equalsIgnoreCase(authUser.getRole())) {
            throw new ApiException(403, "Forbidden");
        }
        StaffRow staff = findStaffByEmail(authUser.getEmail());
        if (staff == null) {
            throw new ApiException(403, "Access Denied: Only registered staff members are authorized.");
        }
        if (!staff.role().toLowerCase(Locale.ROOT).contains("receptionist")) {
            throw new ApiException(403,
                    "Access Denied: Only Receptionists are authorized to access the front-desk operations dashboard.");
        }
        return findBookingsByHotelId(staff.hotelId());
    }

    public List<BookingDTO> findAll() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return query(connection, SELECT_BOOKING + " ORDER BY b.booking_id");
        }
    }

    public List<BookingDTO> findBookingsByHotelId(long hotelId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return query(connection, SELECT_BOOKING + " WHERE h.hotel_id = ? ORDER BY b.booking_id", hotelId);
        }
    }

    /**
     * 按单人入住查询房间是否可订，等价于默认 {@code guestCount = 1} 的四参数重载。
     */
    public boolean checkAvailability(long roomId, LocalDate checkIn, LocalDate checkOut) throws SQLException {
        return checkAvailability(roomId, checkIn, checkOut, 1);
    }

    /**
     * 查询指定房间在给定住宿区间内是否可订。
     *
     * <p>出现以下任一情况返回 false：日期为空或离店不晚于入住；房间不存在；
     * 房间处于维修状态；入住人数超过容量；存在状态为 PENDING、CONFIRMED 或 CHECKED_IN
     * 的重叠订单。重叠按左闭右开判断——已有订单的入住日早于本次离店日，且其离店日
     * 晚于本次入住日，因此「上一单当天离店、下一单当天入住」不算冲突。</p>
     *
     * <p>这是只读预检：不锁定房间行、不预留房间，结论只代表查询时的快照。真正下单时
     * {@link #createBooking} 会重新锁定房间行并再次校验，所以查询通过并不保证随后一定订得到，
     * 两次查询之间也可能被其他订单改变结果。</p>
     */
    public boolean checkAvailability(long roomId, LocalDate checkIn, LocalDate checkOut, int guestCount)
            throws SQLException {
        if (checkIn == null || checkOut == null || !checkOut.isAfter(checkIn)) {
            return false;
        }
        try (Connection connection = dataSource.getConnection()) {
            RoomRow room = loadRoom(connection, roomId);
            if (room == null || "MAINTENANCE".equalsIgnoreCase(room.roomStatus())) {
                return false;
            }
            if (room.capacity() != null && guestCount > room.capacity()) {
                return false;
            }
            return !hasOverlappingBooking(connection, roomId, checkIn, checkOut);
        }
    }

    /**
     * 批量查询某酒店所有房间在给定区间、给定人数下的可订情况。
     *
     * <p>用一条 SQL 完成：相关子查询按房间统计冲突订单数，冲突条件同为左闭右开
     * （已有订单的入住日早于本次离店日，且其离店日晚于本次入住日），只统计会占用房间的状态。
     * 因此参数绑定顺序是「离店日、入住日、hotelId」，分别对应 SQL 中的
     * {@code check_in_date < ?}、{@code check_out_date > ?} 与 {@code r.hotel_id = ?}。</p>
     *
     * <p>每间房的原因按优先级取第一条：维修、超容量、已被预订，三者皆无才算可订，
     * 只有可订的房间计入 availableRooms。capacity 在表中为 NOT NULL，代码仍用
     * {@code wasNull} 防御性区分 SQL NULL 与 0，容量为空时跳过人数比较。
     * 结果用于列表展示，同样不锁定房间行，最终能否下单仍以 {@link #createBooking}
     * 加锁后的复核为准。</p>
     */
    public HotelAvailabilityDTO checkHotelAvailability(long hotelId, LocalDate checkIn, LocalDate checkOut,
                                                       int guestCount) throws SQLException {
        HotelAvailabilityDTO result = new HotelAvailabilityDTO();
        result.setHotelId(hotelId);
        result.setCheckIn(checkIn);
        result.setCheckOut(checkOut);
        result.setGuestCount(guestCount);

        String sql = "SELECT r.room_id, r.room_number, r.capacity, r.room_status, "
                + "(SELECT COUNT(*) FROM bookings b WHERE b.room_id = r.room_id "
                + "AND b.booking_status IN (" + OVERLAP_STATUS_FILTER + ") "
                + "AND b.check_in_date < ? AND b.check_out_date > ?) AS conflicts "
                + "FROM rooms r WHERE r.hotel_id = ? ORDER BY r.room_id";
        List<RoomAvailabilityDTO> rooms = new ArrayList<>();
        int availableRooms = 0;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            statement.setDate(1, Date.valueOf(checkOut));
            statement.setDate(2, Date.valueOf(checkIn));
            statement.setLong(3, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    RoomAvailabilityDTO room = new RoomAvailabilityDTO();
                    room.setRoomId(rs.getLong("room_id"));
                    room.setRoomNumber(rs.getString("room_number"));
                    int capacity = rs.getInt("capacity");
                    room.setCapacity(rs.wasNull() ? null : capacity);
                    String reason = null;
                    if ("MAINTENANCE".equalsIgnoreCase(rs.getString("room_status"))) {
                        reason = "MAINTENANCE";
                    } else if (room.getCapacity() != null && guestCount > room.getCapacity()) {
                        reason = "CAPACITY";
                    } else if (rs.getLong("conflicts") > 0) {
                        reason = "BOOKED";
                    }
                    room.setReason(reason);
                    room.setAvailable(reason == null);
                    if (reason == null) {
                        availableRooms++;
                    }
                    rooms.add(room);
                }
            }
        }
        result.setRooms(rooms);
        result.setTotalRooms(rooms.size());
        result.setAvailableRooms(availableRooms);
        return result;
    }

    /**
     * 变更订单状态，并同步房间状态与支付记录。
     *
     * <p>入参先 trim 再转大写，校验是否属于系统认可的状态。整个变更在一个事务内完成：
     * 先对订单行加锁（{@code FOR UPDATE}），读不到则 404；若新状态与当前状态相同，
     * 只补发通知，不重复走流转。状态确有变化时先按状态机校验
     * （PENDING → CONFIRMED/CANCELLED，CONFIRMED → CHECKED_IN/CANCELLED，
     * CHECKED_IN → COMPLETED），再锁定所属房间行，使同一房间的房态变更串行执行。</p>
     *
     * <p>两把锁之后会重新读取一次订单：这一步普通查询的快照建立在加锁之后，
     * 因而能看到等待锁期间其他请求已提交的结果，避免拿旧数据做后续校验。
     * 转为 CHECKED_IN 时额外校验入住窗口（不早于入住日、且未到离店日）、房间非维修，
     * 并且同房间没有其他在住订单。写回状态后调用 {@link RoomStatusService#refresh}
     * 依据当前预订情况刷新房态；转为 CANCELLED 时还会处理支付：已完成的支付改为
     * REFUNDED 并通知用户，仍待支付的改为 FAILED，没有支付记录则跳过。</p>
     *
     * <p>状态更新与用户通知在同一事务中提交，SQL 异常或业务异常都会整体回滚；
     * 发给管理员/员工的通知由 {@link #safeNotifyAdminsAndStaff} 发出，其异常只记日志、不影响本事务。
     * 维修中的房间不会被房态刷新改回，这个人工标记是刻意保留的。</p>
     */
    public BookingDTO updateBookingStatus(long bookingId, String rawStatus) throws SQLException {
        String status = rawStatus == null ? null : rawStatus.trim().toUpperCase(Locale.ROOT);
        if (!BookingRules.isValidStatus(status)) {
            throw new ApiException(400, "Invalid booking status: " + rawStatus);
        }

        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                BookingLock locked = lockBooking(connection, bookingId);
                if (locked == null) {
                    throw new ApiException(404, "Booking not found with id: " + bookingId);
                }
                BookingDTO booking;
                if (!status.equals(locked.status())) {
                    validateTransition(locked.status(), status);
                    // 按房间串行化房态流转，避免同一房间的两个订单同时被置为在住。
                    String roomStatus = lockRoom(connection, locked.roomId());
                    // 这次普通查询发生在两把锁之后，快照已包含「等待锁期间」其他请求提交的入住结果。
                    booking = findById(connection, bookingId)
                            .orElseThrow(() -> new ApiException(404,
                                    "Booking not found with id: " + bookingId));
                    if ("CHECKED_IN".equals(status)) {
                        validateCheckIn(connection, booking, roomStatus);
                    }
                    updateBookingStatus(connection, bookingId, status);
                    RoomStatusService.refresh(connection, booking.getRoomId());
                    if ("CANCELLED".equals(status)) {
                        handleCancellationPayment(connection, booking);
                    }
                } else {
                    booking = findById(connection, bookingId)
                            .orElseThrow(() -> new ApiException(404,
                                    "Booking not found with id: " + bookingId));
                }

                notificationDao.insert(connection, booking.getUserId(), "Booking Status Updated",
                        "Your booking reservation status for Room " + booking.getRoomNumber()
                                + " has been updated to " + rawStatus + ".");
                safeNotifyAdminsAndStaff(connection, booking.getHotelId(), "Booking Status Changed",
                        "Booking ID #" + bookingId + " status updated to " + rawStatus + ".");

                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        return findById(bookingId)
                .orElseThrow(() -> new SQLException("Updated booking could not be reloaded"));
    }

    /**
     * 由用户本人取消自己的订单。
     *
     * <p>先按订单号读出订单，再要求已登录且登录邮箱与订单邮箱一致，否则一律 403；
     * 已完成或已取消的订单不允许再取消。校验通过后转交 {@link #updateBookingStatus}，
     * 由后者在事务中重新加锁，执行状态流转、房态刷新以及退款或支付失效处理。</p>
     *
     * <p>因此这里的读取与判断不在事务内，只起快速失败的作用；
     * 真正的状态约束与并发控制仍然发生在 updateBookingStatus 里。</p>
     */
    public BookingDTO cancelBooking(long bookingId, AuthUser authUser) throws SQLException {
        BookingDTO booking = getBookingById(bookingId);
        if (authUser == null || !booking.getUserEmail().equals(authUser.getEmail())) {
            throw new ApiException(403, "Forbidden");
        }
        if ("COMPLETED".equals(booking.getBookingStatus()) || "CANCELLED".equals(booking.getBookingStatus())) {
            throw new ApiException(400, "Booking cannot be cancelled");
        }
        return updateBookingStatus(bookingId, "CANCELLED");
    }

    private Optional<BookingDTO> findById(long bookingId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return findById(connection, bookingId);
        }
    }

    private Optional<BookingDTO> findById(Connection connection, long bookingId) throws SQLException {
        List<BookingDTO> bookings = query(connection, SELECT_BOOKING + " WHERE b.booking_id = ?", bookingId);
        return bookings.isEmpty() ? Optional.empty() : Optional.of(bookings.get(0));
    }

    private BookingLock lockBooking(Connection connection, long bookingId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT room_id, booking_status FROM bookings WHERE booking_id = ? FOR UPDATE")) {
            statement.setLong(1, bookingId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new BookingLock(rs.getLong("room_id"), rs.getString("booking_status"));
            }
        }
    }

    private String lockRoom(Connection connection, long roomId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT room_status FROM rooms WHERE room_id = ? FOR UPDATE")) {
            statement.setLong(1, roomId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /**
     * 办理入住的业务校验：只能在入住日到离店日之间办理，房间不能处于维修状态，
     * 且同一房间不能已有其他在住客人。
     */
    private void validateCheckIn(Connection connection, BookingDTO booking, String roomStatus)
            throws SQLException {
        if (roomStatus == null) {
            throw new ApiException(404, "Room not found with id: " + booking.getRoomId());
        }
        if ("MAINTENANCE".equalsIgnoreCase(roomStatus)) {
            throw new ApiException(400, "Room is under maintenance and cannot be checked in.");
        }
        LocalDate today = LocalDate.now();
        LocalDate checkIn = booking.getCheckInDate();
        LocalDate checkOut = booking.getCheckOutDate();
        if (checkIn == null || checkOut == null) {
            throw new ApiException(400, "Booking stay dates are missing.");
        }
        if (!BookingRules.isCheckInWindowOpen(today, checkIn, checkOut)) {
            throw new ApiException(400, today.isBefore(checkIn)
                    ? "Guest cannot check in before the scheduled check-in date."
                    : "Guest cannot check in after the scheduled check-out date.");
        }
        if (hasOtherCheckedInBooking(connection, booking.getRoomId(), booking.getBookingId())) {
            throw new ApiException(400, "Room already has an in-house guest.");
        }
    }

    private boolean hasOtherCheckedInBooking(Connection connection, long roomId, long bookingId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT booking_id FROM bookings WHERE room_id = ? AND booking_id <> ? "
                        + "AND booking_status = 'CHECKED_IN' LIMIT 1")) {
            statement.setLong(1, roomId);
            statement.setLong(2, bookingId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    private List<BookingDTO> query(Connection connection, String sql, long... parameters) throws SQLException {
        List<BookingDTO> bookings = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            for (int i = 0; i < parameters.length; i++) {
                statement.setLong(i + 1, parameters[i]);
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    bookings.add(map(rs));
                }
            }
        }
        return bookings;
    }

    private BookingDTO map(ResultSet rs) throws SQLException {
        BookingDTO dto = new BookingDTO();
        dto.setBookingId(rs.getLong("booking_id"));
        dto.setUserId(rs.getLong("user_id"));
        dto.setUserEmail(rs.getString("email"));
        String firstName = rs.getString("first_name");
        String lastName = rs.getString("last_name");
        dto.setUserFirstName(firstName);
        dto.setUserLastName(lastName);
        dto.setUserName(firstName + " " + lastName);
        dto.setRoomId(rs.getLong("room_id"));
        dto.setRoomNumber(rs.getString("room_number"));
        dto.setHotelName(rs.getString("hotel_name"));
        dto.setHotelNameZh(rs.getString("hotel_name_zh"));
        dto.setHotelId(rs.getLong("hotel_id"));
        Date checkIn = rs.getDate("check_in_date");
        dto.setCheckInDate(checkIn == null ? null : checkIn.toLocalDate());
        Date checkOut = rs.getDate("check_out_date");
        dto.setCheckOutDate(checkOut == null ? null : checkOut.toLocalDate());
        dto.setGuestCount(rs.getInt("guest_count"));
        dto.setTotalAmount(rs.getBigDecimal("total_amount"));
        Timestamp bookingDate = rs.getTimestamp("booking_date");
        dto.setBookingDate(bookingDate == null ? null : bookingDate.toLocalDateTime());
        dto.setBookingStatus(rs.getString("booking_status"));
        return dto;
    }

    private void validateStay(LocalDate checkIn, LocalDate checkOut, Integer guestCount) {
        if (checkIn == null || checkOut == null) {
            throw new ApiException(400, "Check-in and check-out dates are required.");
        }
        if (!checkOut.isAfter(checkIn)) {
            throw new ApiException(400, "Check-out date must be after check-in date.");
        }
        if (checkIn.isBefore(LocalDate.now())) {
            throw new ApiException(400, "Check-in date must be in the present or future.");
        }
        if (guestCount == null || guestCount < 1) {
            throw new ApiException(400, "Guest count must be at least 1.");
        }
    }

    private void validateTransition(String from, String to) {
        if (!BookingRules.isAllowedTransition(from, to)) {
            throw new ApiException(400,
                    "Booking status cannot change from " + from + " to " + to + ".");
        }
    }

    /**
     * 半开区间的冲突判断：已有订单满足 existing.check_in &lt; new.check_out 且
     * existing.check_out &gt; new.check_in 时，视为与新住宿区间重叠。
     * 在 createBooking 中本方法运行于房间行锁之后，是该事务的第一次一致性读，
     * 因此能看到锁授予之前已提交的全部订单。
     */
    private boolean hasOverlappingBooking(Connection connection, long roomId, LocalDate checkIn,
                                          LocalDate checkOut) throws SQLException {
        String sql = "SELECT booking_id FROM bookings WHERE room_id = ? AND booking_status IN ("
                + OVERLAP_STATUS_FILTER + ") AND check_in_date < ? AND check_out_date > ? LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            statement.setLong(1, roomId);
            statement.setDate(2, Date.valueOf(checkOut));
            statement.setDate(3, Date.valueOf(checkIn));
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    private RoomRow loadRoom(Connection connection, long roomId) throws SQLException {
        return loadRoom(connection, roomId, false);
    }

    private RoomRow loadRoomForUpdate(Connection connection, long roomId) throws SQLException {
        return loadRoom(connection, roomId, true);
    }

    private RoomRow loadRoom(Connection connection, long roomId, boolean forUpdate) throws SQLException {
        String sql = "SELECT r.room_id, r.room_number, r.price_per_night, r.capacity, r.room_status, "
                + "h.hotel_name, h.hotel_id "
                + "FROM rooms r JOIN hotels h ON r.hotel_id = h.hotel_id WHERE r.room_id = ?"
                + (forUpdate ? " FOR UPDATE" : "");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, roomId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                int capacity = rs.getInt("capacity");
                Integer capacityValue = rs.wasNull() ? null : capacity;
                String roomStatus = rs.getString("room_status");
                String hotelName = rs.getString("hotel_name");
                long hotelId = rs.getLong("hotel_id");
                return new RoomRow(rs.getLong("room_id"), rs.getString("room_number"),
                        rs.getBigDecimal("price_per_night"), capacityValue, roomStatus, hotelName, hotelId);
            }
        }
    }

    private UserRow loadUser(Connection connection, Long userId) throws SQLException {
        if (userId == null) {
            return null;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, email, first_name, last_name FROM users WHERE id = ?")) {
            statement.setLong(1, userId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new UserRow(rs.getLong("id"), rs.getString("email"),
                        rs.getString("first_name"), rs.getString("last_name"));
            }
        }
    }

    private BigDecimal findActivePromotion(Connection connection, String code) throws SQLException {
        String sql = "SELECT discount_percentage FROM promotions WHERE LOWER(title) = LOWER(?) "
                + "AND status = 'ACTIVE' LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, code);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getBigDecimal("discount_percentage") : null;
            }
        }
    }

    private long insertBooking(Connection connection, long roomId, long userId, LocalDate checkIn,
                               LocalDate checkOut, Integer guestCount, BigDecimal totalAmount) throws SQLException {
        String sql = "INSERT INTO bookings (booking_date, booking_status, check_in_date, check_out_date, "
                + "guest_count, total_amount, room_id, user_id) VALUES (?, 'PENDING', ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setQueryTimeout(10);
            statement.setTimestamp(1, Timestamp.valueOf(LocalDateTime.now()));
            statement.setDate(2, Date.valueOf(checkIn));
            statement.setDate(3, Date.valueOf(checkOut));
            statement.setInt(4, guestCount);
            statement.setBigDecimal(5, totalAmount);
            statement.setLong(6, roomId);
            statement.setLong(7, userId);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : 0L;
            }
        }
    }

    private void updateBookingStatus(Connection connection, long bookingId, String status) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE bookings SET booking_status = ? WHERE booking_id = ?")) {
            statement.setString(1, status);
            statement.setLong(2, bookingId);
            statement.executeUpdate();
        }
    }

    private void handleCancellationPayment(Connection connection, BookingDTO booking) throws SQLException {
        String select = "SELECT payment_id, amount, payment_status FROM payments WHERE booking_id = ?";
        Long paymentId = null;
        BigDecimal amount = null;
        String paymentStatus = null;
        try (PreparedStatement statement = connection.prepareStatement(select)) {
            statement.setLong(1, booking.getBookingId());
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    paymentId = rs.getLong("payment_id");
                    amount = rs.getBigDecimal("amount");
                    paymentStatus = rs.getString("payment_status");
                }
            }
        }
        if (paymentId == null) {
            return;
        }
        if ("COMPLETED".equals(paymentStatus)) {
            updatePaymentStatus(connection, paymentId, "REFUNDED");
            notificationDao.insert(connection, booking.getUserId(), "Booking Refund Processed",
                    "Your payment of ¥" + amount + " for Room " + booking.getRoomNumber()
                            + " has been successfully refunded to your original payment method.");
        } else if ("PENDING".equals(paymentStatus)) {
            updatePaymentStatus(connection, paymentId, "FAILED");
        }
    }

    private void updatePaymentStatus(Connection connection, long paymentId, String status) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE payments SET payment_status = ? WHERE payment_id = ?")) {
            statement.setString(1, status);
            statement.setLong(2, paymentId);
            statement.executeUpdate();
        }
    }

    private StaffRow findStaffByEmail(String email) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT role, assigned_hotel FROM staff WHERE email = ?")) {
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new StaffRow(rs.getString("role"), rs.getLong("assigned_hotel"));
            }
        }
    }

    private void safeNotifyAdminsAndStaff(Connection connection, long hotelId, String title, String message) {
        try {
            for (Long adminId : notificationDao.findAdminUserIds(connection)) {
                notificationDao.insert(connection, adminId, title, message);
            }
            for (Long staffUserId : notificationDao.findStaffUserIdsForHotel(connection, hotelId)) {
                notificationDao.insert(connection, staffUserId, title, message);
            }
        } catch (SQLException e) {
            // 与原有实现一致：通知下发失败不能影响预订主流程，只记录日志。
            org.slf4j.LoggerFactory.getLogger(BookingService.class)
                    .error("Failed to send admin/staff notifications", e);
        }
    }

    private void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // 回滚本身可能再抛异常，这里忽略，避免掩盖原始业务异常
        }
    }

    private record BookingLock(long roomId, String status) {
    }

    private record RoomRow(long roomId, String roomNumber, BigDecimal pricePerNight, Integer capacity,
                           String roomStatus, String hotelName, long hotelId) {
    }

    private record UserRow(long id, String email, String firstName, String lastName) {
    }

    private record StaffRow(String role, long hotelId) {
    }
}
