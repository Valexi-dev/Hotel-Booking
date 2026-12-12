package com.luxury.hotel.dao;

import com.luxury.hotel.dto.RoomDTO;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * rooms、room_amenities、amenities 三张表的 JDBC 访问。
 */
public class RoomDao {

    /**
     * 每次查询都实时推导房态，而不是只读 rooms.room_status：
     * 明天的预订不会让房间今天就显示占用；已实际入住的房间是 OCCUPIED，跨零点后仍然保持；
     * 只有「仍在有效期内、已确认但还没入住」的订单才显示 BOOKED。
     * 这样不需要额外的写事务，维修标记优先级最高。
     *
     * <p>入住日当天算住宿、离店日当天不算（check_in &lt;= 今天 &lt; check_out），
     * 与 {@link com.luxury.hotel.service.BookingRules#stayCoversDate} 的规则一致。</p>
     */
    private static final String ROOM_STATUS_COLUMN =
            "CASE WHEN r.room_status = 'MAINTENANCE' THEN 'MAINTENANCE' "
                    + "WHEN EXISTS (SELECT 1 FROM bookings b WHERE b.room_id = r.room_id "
                    + "AND b.booking_status = 'CHECKED_IN') THEN 'OCCUPIED' "
                    + "WHEN EXISTS (SELECT 1 FROM bookings b WHERE b.room_id = r.room_id "
                    + "AND b.booking_status = 'CONFIRMED' AND b.check_in_date <= ? "
                    + "AND b.check_out_date > ?) THEN 'BOOKED' "
                    + "ELSE 'AVAILABLE' END AS room_status";

    private static final String SELECT_COLUMNS =
            "r.room_id, r.hotel_id, h.hotel_name, h.hotel_name_zh, r.category_id, c.category_name, "
                    + "r.room_number, r.floor_number, r.capacity, r.price_per_night, r.room_size, r.image, "
                    + ROOM_STATUS_COLUMN;

    private static final String FROM_JOIN =
            " FROM rooms r JOIN hotels h ON r.hotel_id = h.hotel_id "
                    + "JOIN room_categories c ON r.category_id = c.category_id";

    private final DataSource dataSource;

    public RoomDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public List<RoomDTO> findAll() throws SQLException {
        return query(LocalDate.now(), "SELECT " + SELECT_COLUMNS + FROM_JOIN + " ORDER BY r.room_id");
    }

    public List<RoomDTO> findByHotelId(long hotelId) throws SQLException {
        return query(LocalDate.now(), "SELECT " + SELECT_COLUMNS + FROM_JOIN
                + " WHERE r.hotel_id = ? ORDER BY r.room_id", hotelId);
    }

    public List<RoomDTO> findAvailableByHotelId(long hotelId) throws SQLException {
        List<RoomDTO> rooms = new ArrayList<>();
        for (RoomDTO room : findByHotelId(hotelId)) {
            if ("AVAILABLE".equals(room.getRoomStatus())) {
                rooms.add(room);
            }
        }
        return rooms;
    }

    public Optional<RoomDTO> findById(long roomId) throws SQLException {
        List<RoomDTO> rooms = query(LocalDate.now(),
                "SELECT " + SELECT_COLUMNS + FROM_JOIN + " WHERE r.room_id = ?", roomId);
        return rooms.isEmpty() ? Optional.empty() : Optional.of(rooms.get(0));
    }

    public boolean existsById(long roomId) throws SQLException {
        return exists("SELECT 1 FROM rooms WHERE room_id = ?", roomId);
    }

    public boolean categoryExists(long categoryId) throws SQLException {
        return exists("SELECT 1 FROM room_categories WHERE category_id = ?", categoryId);
    }

    /** 统一的存在性判断，避免每个方法各写一遍 prepare/execute 样板代码。 */
    private boolean exists(String sql, long id) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(5);
            statement.setLong(1, id);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * 新增房间及其设施关联。
     *
     * <p>房间行与设施关联在同一事务中写入，任一失败则整体回滚；提交后用新连接重新读取，
     * 返回的 roomStatus 是按「今天」推导的实时房态，并不代表指定日期区间可订。</p>
     */
    public RoomDTO insert(RoomDTO dto) throws SQLException {
        long roomId;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String sql = "INSERT INTO rooms (hotel_id, category_id, room_number, floor_number, capacity, "
                        + "price_per_night, room_size, image, room_status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
                try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    statement.setQueryTimeout(10);
                    bindRoomFields(statement, dto);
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

    /**
     * 更新房间字段；仅当传入 amenities 非 null 时才替换设施关联。
     *
     * <p>房间字段更新与设施替换在同一事务内完成，设施替换失败会连同字段一起回滚；
     * 房间不存在（影响行数为 0）时回滚并返回 false，避免留下不一致的数据。</p>
     */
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
                    bindRoomFields(statement, dto);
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

    /**
     * 插入与更新共用同一段字段绑定，且顺序必须与 SQL 中的列顺序一致。
     * INSERT 语句的九个占位符恰好也是按这个顺序排列。
     */
    private void bindRoomFields(PreparedStatement statement, RoomDTO dto) throws SQLException {
        statement.setLong(1, dto.getHotelId());
        statement.setLong(2, dto.getCategoryId());
        statement.setString(3, dto.getRoomNumber());
        setInteger(statement, 4, dto.getFloorNumber());
        setInteger(statement, 5, dto.getCapacity());
        statement.setBigDecimal(6, dto.getPricePerNight());
        setInteger(statement, 7, dto.getRoomSize());
        statement.setString(8, dto.getImage());
        statement.setString(9, dto.getRoomStatus());
    }

    /**
     * 直接改写 rooms.room_status，用于管理端手动调整房态。
     *
     * <p>这是对库中存储值的人工覆盖，与读取时实时推导的房态口径不同：之后任何触发
     * {@link com.luxury.hotel.service.RoomStatusService#refresh} 的预订操作都可能把它改回实际状态，
     * 唯独 MAINTENANCE 会被保留。房间不存在时返回空。</p>
     */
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

    /**
     * 删除房间：先删设施关联再删房间行，两步在同一事务中完成，避免外键约束拦截。
     */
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

    /**
     * 房间查询的统一入口，负责绑定占位符、映射结果并补齐设施。
     *
     * <p>前两个占位符都绑定 {@code today}，对应 ROOM_STATUS_COLUMN 中已确认订单覆盖今天的
     * 条件 {@code check_in_date <= ?} 与 {@code check_out_date > ?}——入住当天算住宿、
     * 离店当天不算，用来推导「今天」的实时房态；其余 long 参数按顺序从第 3 个占位符起绑定。</p>
     *
     * <p>映射完成后，用同一条连接批量补齐设施，避免逐房间查询。</p>
     */
    private List<RoomDTO> query(LocalDate today, String sql, long... parameters) throws SQLException {
        List<RoomDTO> rooms = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(10);
            statement.setDate(1, Date.valueOf(today));
            statement.setDate(2, Date.valueOf(today));
            for (int i = 0; i < parameters.length; i++) {
                statement.setLong(i + 3, parameters[i]);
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

    /**
     * 为本次查询到的房间批量填充设施名称。
     *
     * <p>按房间数动态拼接 IN 占位符，一次查出全部关联，再借 room_id 索引归并回对应 DTO，
     * 避免逐房间查询造成 N+1。结果按 {@code ra.room_id, a.amenity_id} 排序，
     * 保证同一房间的设施顺序稳定；房间集合为空时直接返回，不发出 SQL。</p>
     */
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

    /**
     * 用给定名称集合整体替换某房间的设施关联。
     *
     * <p>先删除该房间的全部关联，再逐条按名称取得（必要时新建）设施主键并写入；
     * 空白名称跳过，INSERT IGNORE 依赖 room_amenities 的 (room_id, amenity_id) 主键去重。
     * 本方法不自行提交，必须运行在调用方的事务中——insert 与 update 都依赖这一点，
     * 以保证房间字段与设施关联不会只写成功一半。</p>
     */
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

    /**
     * 按名称查找设施主键，不存在则新建一条。
     *
     * <p>amenities.amenity_name 上有唯一约束，先查后插即可避免重复；并发下若两处同时
     * 插入同名设施，唯一约束会让其中一方抛 SQLException，交由调用方所在事务回滚。</p>
     */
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

    /**
     * 把一行结果集映射成 RoomDTO。
     *
     * <p>floor_number、capacity、room_size 在表结构中为 NOT NULL，这里读成整数后仍用
     * {@code wasNull} 判断一次，属防御性处理：真遇到 SQL NULL 就置为 null，
     * 而不是被 {@code getInt} 默默读成 0。字符串与金额列保持驱动返回的原值；
     * amenities 先置为空集合，由 {@link #attachAmenities} 统一填充。</p>
     */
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
