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
// 【文件导读】RoomDao 是“房间 + 房型分类 + 设施”三张表的访问层：rooms（每个具体房间：房号、楼层、容量、每晚价格、面积、图片、房态）、room_categories（房型分类名，如豪华大床房）、room_amenities 与 amenities（房间和设施名称的多对多关联）。
// 它最特别的地方：返回的 RoomDTO.roomStatus 不是直接读 rooms.room_status 列，而是每次查询时按 bookings 表的订单实时推导出来的（见下面的 ROOM_STATUS_COLUMN）：维修标记优先，其次有在住订单是 OCCUPIED，其次有覆盖今天的已确认订单是 BOOKED，否则 AVAILABLE。
// 谁在调用：① ViewServlet 酒店详情页 hotelDetail() 调 findByHotelId()，把该酒店房间交给 hotel-detail.jsp 渲染房型卡片、设施标签和房态；预订页 book() 调 findById()；前台面板、管理员后台调 findAll()；
// ② HotelServlet 的 GET /api/hotels/{id}/rooms（全部房间）与 /available-rooms（只留 AVAILABLE）；
// ③ RoomServlet（/api/rooms、/api/rooms/{id}、PATCH /api/rooms/{id}/status）负责 ADMIN 的新增/修改/删除，以及 ADMIN/STAFF 手动改房态；
// ④ RoomServlet 新增/修改前通过 existsById / categoryExists 做前置校验。
// 返回给谁：RoomDTO / List<RoomDTO> / Optional<RoomDTO>；页面路由放进 request 属性给 JSP 用 EL 读取（room.amenities、room.roomStatus 等），REST 接口序列化成 JSON 给 admin-dashboard.js 等浏览器脚本。
// 日期重叠查询说明：真正判断“某段日期能不能订”的重叠 SQL 写在 BookingService（下单前锁住房间后用 check_in_date < 新离店日 AND check_out_date > 新入住日 查冲突），本类只负责“今天”这一天的展示房态。
// 异常口径：方法都 throws SQLException，由 Servlet 包装成 ServletException（500）；查不到用 Optional.empty() 或空列表表示，不算异常。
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
    // ROOM_STATUS_COLUMN：一段拼进 SELECT 里的 CASE 表达式，别名叫 room_status，用来在查询时实时算出“今天”这间房该显示什么状态。
    // private static final 表示：只有本类能用、全类共用一份、不可变，避免每次查询重复写这段 SQL。
    // 逐段读：① WHEN r.room_status = 'MAINTENANCE' THEN 'MAINTENANCE' —— 数据库里被管理员标记为维修的房间，维修优先级最高，永远显示维修中；
    // ② WHEN EXISTS (... bookings 里该房间有 booking_status = 'CHECKED_IN' 的订单) THEN 'OCCUPIED' —— 只要还有已入住未退房的订单，不管日期过没过都显示已占用；
    // ③ WHEN EXISTS (... booking_status = 'CONFIRMED' 且 check_in_date <= ? 且 check_out_date > ?) THEN 'BOOKED' —— 已确认但还没入住的订单，只有住宿区间覆盖“今天”才显示已预订；
    // ④ ELSE 'AVAILABLE' —— 其余情况（没有有效订单、订单已取消/已完成/待支付、或者预订的是未来日期）都显示可订。
    // 两个 ? 占位符都要绑定“今天”的日期，对应左闭右开区间：入住日 <= 今天 < 离店日（入住日当天算住宿、离店日当天不算）。
    // 例子：今天 12-06，订单 12-06 入住、12-09 离店 → 12-06 <= 12-06 且 12-09 > 12-06 成立，显示 BOOKED；今天 12-09（离店当天）→ 12-09 > 12-09 不成立，不再显示 BOOKED，房间当天可以卖给下一位客人；
    // 订单 12-20 才入住 → 今天不满足 check_in_date <= 今天，房间今天就还是 AVAILABLE，不会被“未来的预订”提前占掉。
    // 为什么要实时推导而不是只读 rooms.room_status：存储值可能被未来的预订、已取消的订单或跨零点的时间变化弄得不一致；实时算不需要定时任务或额外写事务，页面看到的永远是按当前订单算出的结果。
    // 老师可能追问：PENDING（待支付）订单为什么不算 BOOKED？——待支付订单不把房间标成已预订；它是否挡住某段日期的预订，由下单和查空房时的日期重叠 SQL 另外判断。
    // 老师可能追问：这个条件和 RoomStatusService 写回数据库的条件一致吗？——一致，都是“入住日算住宿、离店日不算”，两边改规则时必须同步修改。
    private static final String ROOM_STATUS_COLUMN =
            "CASE WHEN r.room_status = 'MAINTENANCE' THEN 'MAINTENANCE' "
                    + "WHEN EXISTS (SELECT 1 FROM bookings b WHERE b.room_id = r.room_id "
                    + "AND b.booking_status = 'CHECKED_IN') THEN 'OCCUPIED' "
                    + "WHEN EXISTS (SELECT 1 FROM bookings b WHERE b.room_id = r.room_id "
                    + "AND b.booking_status = 'CONFIRMED' AND b.check_in_date <= ? "
                    + "AND b.check_out_date > ?) THEN 'BOOKED' "
                    + "ELSE 'AVAILABLE' END AS room_status";

    // SELECT_COLUMNS：房间查询共用的列清单：房间自身字段（room_id、hotel_id、category_id、room_number、floor_number、capacity、price_per_night、room_size、image）
    // 加上 JOIN 出来的酒店名（h.hotel_name、h.hotel_name_zh）和房型分类名（c.category_name），最后拼上实时推导的 ROOM_STATUS_COLUMN 作为 room_status。
    // 列名前缀 r. / h. / c. 分别对应 rooms、hotels、room_categories 三张表的别名，避免同名列（如 room_id、hotel_id）歧义。
    private static final String SELECT_COLUMNS =
            "r.room_id, r.hotel_id, h.hotel_name, h.hotel_name_zh, r.category_id, c.category_name, "
                    + "r.room_number, r.floor_number, r.capacity, r.price_per_night, r.room_size, r.image, "
                    + ROOM_STATUS_COLUMN;

    // FROM_JOIN：查询的“表连接”部分：rooms r 是主表，JOIN hotels h ON r.hotel_id = h.hotel_id 取酒店名，JOIN room_categories c ON r.category_id = c.category_id 取房型名。
    // 为什么用 JOIN 而不是再查一次：页面显示房间卡片时要同时显示所属酒店名和房型分类名，一条 SQL 用外键把三张表连起来，避免对每个房间再查两次（N+1 次查询）。
    private static final String FROM_JOIN =
            " FROM rooms r JOIN hotels h ON r.hotel_id = h.hotel_id "
                    + "JOIN room_categories c ON r.category_id = c.category_id";

    // dataSource：数据库连接池引用，由调用方（ViewServlet / RoomServlet / HotelServlet 的 init()）传入；本类只保存引用，不创建也不关闭连接池。
    // private final 的含义：只有本类方法能访问，且构造后不能再换连接池；多个请求共用同一个 RoomDao 实例是线程安全的，因为本类没有可变字段，每次查询的连接都是方法内的局部变量。
    private final DataSource dataSource;

    // 构造器：new RoomDao(dataSource) 时把连接池存进字段，构造很轻不会连数据库；真正借连接发生在每次查询的 dataSource.getConnection()。
    public RoomDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // findAll()：查询所有酒店的所有房间，按 room_id 升序；房态按“今天”实时推导，设施由 query() 里的 attachAmenities 统一补齐。
    // 调用方：RoomServlet 的 GET /api/rooms（REST 接口）；ViewServlet.adminDashboard()（后台房型表格）；ViewServlet 前台面板用它把 roomId → 房态放进 Map，判断订单所在房间是否维修中。
    public List<RoomDTO> findAll() throws SQLException {
        return query(LocalDate.now(), "SELECT " + SELECT_COLUMNS + FROM_JOIN + " ORDER BY r.room_id");
    }

    // findByHotelId(hotelId)：查询某家酒店的全部房间，按 room_id 升序；? 绑定酒店 id，防止注入。
    // 调用方：ViewServlet 酒店详情页 hotelDetail()（渲染该酒店房型列表）；HotelServlet GET /api/hotels/{id}/rooms。
    // 内部直接委托 query(today, sql, hotelId)：query 先把“今天”绑定到房态 CASE 的两个 ?，再把 hotelId 绑定到第 3 个 ?，然后映射并补设施。
    public List<RoomDTO> findByHotelId(long hotelId) throws SQLException {
        return query(LocalDate.now(), "SELECT " + SELECT_COLUMNS + FROM_JOIN
                + " WHERE r.hotel_id = ? ORDER BY r.room_id", hotelId);
    }

    // findAvailableByHotelId(hotelId)：在 findByHotelId 的结果里只保留实时房态为 AVAILABLE 的房间。
    // 为什么在 Java 里过滤而不是再写一条 SQL：房态是 SELECT 里的 CASE 算出来的别名，WHERE 里不能直接引用 SELECT 别名；而且房间数量很少，复用 findByHotelId 最简单，也保证“可订”的判断口径与页面显示完全一致。
    // 调用方：HotelServlet GET /api/hotels/{id}/available-rooms。
    // 如实说明：这里的 AVAILABLE 是“今天”的房态，不代表用户选的任意日期区间都空；按日期区间查空房由 BookingService 的日期重叠 SQL 负责。
    public List<RoomDTO> findAvailableByHotelId(long hotelId) throws SQLException {
        List<RoomDTO> rooms = new ArrayList<>();
        for (RoomDTO room : findByHotelId(hotelId)) {
            if ("AVAILABLE".equals(room.getRoomStatus())) {
                rooms.add(room);
            }
        }
        return rooms;
    }

    // findById(roomId)：按主键查一个房间，查到返回 Optional.of(RoomDTO)，查不到返回 Optional.empty()；同样带实时房态和设施列表。
    // 实现上用 query(...) 查出 0 或 1 条：结果为空返回 Optional.empty()，否则取第 0 个包进 Optional。
    // 调用方：ViewServlet 预订页 book()（按 URL 的 roomId 或续付订单里的 roomId 查房间）；RoomServlet GET /api/rooms/{id}、修改后回读、改房态后回读。
    public Optional<RoomDTO> findById(long roomId) throws SQLException {
        List<RoomDTO> rooms = query(LocalDate.now(),
                "SELECT " + SELECT_COLUMNS + FROM_JOIN + " WHERE r.room_id = ?", roomId);
        return rooms.isEmpty() ? Optional.empty() : Optional.of(rooms.get(0));
    }

    // existsById(roomId)：判断房间是否存在（SELECT 1 FROM rooms WHERE room_id = ?），返回 true/false；委托下面的 exists 私有方法，省去重复样板代码。
    // 调用方：RoomServlet PUT /api/rooms/{id} 修改前检查房间是否存在，不存在返回 404。
    public boolean existsById(long roomId) throws SQLException {
        return exists("SELECT 1 FROM rooms WHERE room_id = ?", roomId);
    }

    // categoryExists(categoryId)：判断房型分类是否存在（查 room_categories 表），返回 true/false。
    // 调用方：RoomServlet 新增/修改房间前校验 categoryId；不存在就返回 404，避免插入时违反 rooms.category_id 的外键约束。
    public boolean categoryExists(long categoryId) throws SQLException {
        return exists("SELECT 1 FROM room_categories WHERE category_id = ?", categoryId);
    }

    /** 统一的存在性判断，避免每个方法各写一遍 prepare/execute 样板代码。 */
    // exists(sql, id)：本类内部复用的“存在性查询”小工具，参数 sql 必须是一条只有一个 ? 的 SELECT 1 查询；id 绑定到第 1 个占位符。
    // try-with-resources 一次声明 Connection 和 PreparedStatement：用完自动关闭；内层 ResultSet 也单独用 try-with-resources 关闭；rs.next() 有行返回 true，否则 false。
    // 把查询 SQL 作为参数传进来，是为了让 existsById 和 categoryExists 共用同一段借连接、绑参数、判结果的代码。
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
    // insert(dto)：新增一个房间，并在同一事务里写入它和设施的关联；返回从数据库重新读出来的 RoomDTO（含自增 roomId、JOIN 出的酒店名/房型名、实时房态和设施列表）。
    // 调用方：RoomServlet POST /api/rooms（仅 ADMIN，校验过酒店和房型分类存在后调用），成功后以 201 Created 返回新房间 JSON。
    // 参数 dto 来自请求体：hotelId、categoryId、roomNumber、floorNumber、capacity、pricePerNight、roomSize、image、roomStatus 等字段；amenities 是设施名称集合（当前后台表单不传，所以通常是 null）。
    public RoomDTO insert(RoomDTO dto) throws SQLException {
        // 事务与连接：dataSource.getConnection() 借一条连接；connection.setAutoCommit(false) 关闭自动提交、开启事务，之后每条 SQL 都只有 commit() 才生效；
        // try-with-resources 结束（无论正常还是异常）会把连接归还连接池，如果连接还处在未提交事务里，连接池会负责回滚，避免脏数据。
        // catch (SQLException | RuntimeException e) 是多重捕获：数据库异常和运行时异常都先 connection.rollback() 撤销本次事务里的改动，再把原异常抛给 Servlet（变成 500 JSON/错误页）。
        long roomId;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // INSERT 写入 9 列（hotel_id、category_id、room_number、floor_number、capacity、price_per_night、room_size、image、room_status），对应 9 个 ? 占位符，顺序与 bindRoomFields 里的绑定完全一致。
                // room_id 是数据库自增主键，不在列清单里；room_status 先按请求里传来的状态写入存储列，之后页面展示仍以实时推导为准。
                String sql = "INSERT INTO rooms (hotel_id, category_id, room_number, floor_number, capacity, "
                        + "price_per_night, room_size, image, room_status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
                // Statement.RETURN_GENERATED_KEYS：让 JDBC 执行 INSERT 后把数据库生成的自增 room_id 带回来，下面用 getGeneratedKeys() 取出；
                // bindRoomFields(statement, dto) 把 dto 的 9 个字段按顺序绑到 9 个占位符上；executeUpdate() 执行插入。
                try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    statement.setQueryTimeout(10);
                    bindRoomFields(statement, dto);
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        roomId = keys.next() ? keys.getLong(1) : 0L;
                    }
                }
                // 写设施关联：传的是同一个事务连接 connection，所以设施写入和房间插入同生共死——设施写入失败会连房间一起回滚，不会出现“房间建好了但设施只写了一半”。
                // dto.getAmenities() 为 null 时，replaceAmenities 先删一遍旧关联（此时本来就没有）然后直接返回，等于不添加设施。
                // 随后 connection.commit() 提交整个事务，房间行和设施关联一起生效。
                replaceAmenities(connection, roomId, dto.getAmenities());
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
        // 提交后连接已经在 try 结束时归还连接池；这里用 findById(roomId) 重新借一条连接读库，返回 JOIN 好酒店名/房型名、带设施和实时房态的完整 DTO。
        // orElseThrow 的参数是一个 Lambda 表达式 () -> new SQLException(...)：只有真的查不到时才创建并抛出这个异常（正常不会发生）。
        // 注意返回的 roomStatus 是按“今天”实时推导的值，不一定等于请求里传的 roomStatus；它只代表今天这间房的展示状态，不代表用户选的日期区间可订。
        return findById(roomId).orElseThrow(() -> new SQLException("Inserted room could not be reloaded"));
    }

    /**
     * 更新房间字段；仅当传入 amenities 非 null 时才替换设施关联。
     *
     * <p>房间字段更新与设施替换在同一事务内完成，设施替换失败会连同字段一起回滚；
     * 房间不存在（影响行数为 0）时回滚并返回 false，避免留下不一致的数据。</p>
     */
    // update(roomId, dto)：更新房间字段；仅当传入的 amenities 非 null 时才替换设施关联。返回 true 表示更新成功，false 表示房间不存在。
    // 调用方：RoomServlet PUT /api/rooms/{id}（仅 ADMIN）；返回 false 时 Servlet 回 404，成功后再用 findById 回读返回 200。
    // 整个过程在一个事务里：房间字段更新和设施替换要么一起成功，要么一起回滚；房间不存在（影响行数为 0）时主动回滚并返回 false，避免留下不一致的数据。
    public boolean update(long roomId, RoomDTO dto) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // UPDATE 有 10 个占位符：前 9 个与 INSERT 完全相同（由 bindRoomFields 按顺序绑定），第 10 个是 WHERE room_id = ? 的主键值（下面 setLong(10, roomId) 绑定）。
                // executeUpdate() 的返回值存进 updated：受影响行数，用来判断这个房间是否存在。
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
                // 影响行数为 0 说明没有这个 roomId：先回滚事务（释放事务状态），再返回 false，让 Servlet 回 404；此时不会去动设施关联表。
                if (updated == 0) {
                    connection.rollback();
                    return false;
                }
                // 只有 amenities 非 null 才替换设施：后台房型编辑表单（admin-dashboard.js）提交的 JSON 里没有 amenities 字段，所以这里为 null，已有设施关联保持不变；
                // 如果调用方明确传了一个空集合，则会先删光旧关联、再因为集合为空而不新增，等于清空设施。
                if (dto.getAmenities() != null) {
                    replaceAmenities(connection, roomId, dto.getAmenities());
                }
                // 提交事务：房间字段和（可能的）设施替换一起生效；返回 true 后 Servlet 会再调 findById 把最新数据返回给前端。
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
    // bindRoomFields(statement, dto)：插入与更新共用的字段绑定方法，参数顺序必须与 SQL 里的列顺序一致。逐项对应：
    // 1 = hotelId（setLong）；2 = categoryId（setLong）；3 = roomNumber（setString）；4 = floorNumber（可空整数）；5 = capacity（可空整数）；
    // 6 = pricePerNight（setBigDecimal，金额用精确十进制）；7 = roomSize（可空整数）；8 = image（setString，可为 null）；9 = roomStatus（setString）。
    private void bindRoomFields(PreparedStatement statement, RoomDTO dto) throws SQLException {
        statement.setLong(1, dto.getHotelId());
        statement.setLong(2, dto.getCategoryId());
        statement.setString(3, dto.getRoomNumber());
        // floorNumber、capacity、roomSize 在 DTO 里是包装类型 Integer（可以为 null），不能直接 setInt；统一交给下面的 setInteger 助手处理 null。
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
    // updateStatus(roomId, status)：直接把 rooms.room_status 改成传入的状态（AVAILABLE / BOOKED / OCCUPIED / MAINTENANCE 之一，RoomServlet 已校验过），返回改完后重新查出的 RoomDTO；房间不存在返回 Optional.empty()。
    // 调用方：RoomServlet PATCH /api/rooms/{id}/status（ADMIN 或 STAFF 可调用）。
    // 为什么 UPDATE 之后还要 findById 再查一次：UPDATE 不返回行数据，而 findById 会带上酒店名、房型名、设施和实时推导的房态，前端拿到就能直接更新页面。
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
        // 如实说明这里有一个口径差异：UPDATE 写入的是“存储值”，而 findById 返回的是按订单实时推导的“显示值”。
        // 如果管理员手动把房间设成 BOOKED/OCCUPIED/AVAILABLE，但 bookings 表里并没有对应订单，返回值（以及页面表格）会按实时推导显示（例如仍显示 AVAILABLE）；只有设成 MAINTENANCE 时两者才一致，因为维修标记优先级最高。
        // 另外之后任何预订、支付或订单状态变更触发 RoomStatusService.refresh 时，也会把存储值改回按订单推导的结果，唯独 MAINTENANCE 会被保留。
        return findById(roomId);
    }

    /**
     * 删除房间：先删设施关联再删房间行，两步在同一事务中完成，避免外键约束拦截。
     */
    // deleteById(roomId)：删除一个房间，返回 true 表示删掉了房间行，false 表示本来就没有这个房间。
    // 为什么分两条 SQL 且要事务：room_amenities 通过外键引用 rooms.room_id，直接删 rooms 会被外键约束拦住，所以先 DELETE FROM room_amenities WHERE room_id = ? 清掉设施关联，再 DELETE FROM rooms WHERE room_id = ?；两条在同一个事务里，要么都成功要么都回滚。
    // 调用方：RoomServlet DELETE /api/rooms/{id}（仅 ADMIN），成功返回 204，房间不存在返回 404。
    // 注意：bookings 表也用外键引用 rooms.room_id；如果这个房间还有历史订单，删房间会被外键拒绝并抛 SQLException（最终 500），只有没有订单关联的房间才能删掉。
    public boolean deleteById(long roomId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM room_amenities WHERE room_id = ?")) {
                    statement.setLong(1, roomId);
                    statement.executeUpdate();
                }
                // 先删关联表再删主表：第二条 DELETE 的受影响行数存进 deleted，用来判断房间是否存在（deleted > 0 表示删到了）。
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
    // query(today, sql, parameters)：所有房间查询的统一入口。参数 today 是“今天”（调用方传 LocalDate.now()，方便测试时传固定日期）；sql 是已经拼好列清单、表连接和 WHERE 的查询语句；
    // parameters 是可变参数（long... 表示可以传 0 个或多个 long），对应 SQL 里除了房态两个日期占位符之外的其余 ?。
    // 占位符绑定顺序：第 1、2 个 ? 都在 ROOM_STATUS_COLUMN 里（check_in_date <= ? 和 check_out_date > ?），都绑定今天的日期；java.time.LocalDate 不能直接给 JDBC 用，所以用 Date.valueOf(today) 转成 java.sql.Date。第 3 个占位符开始按顺序绑定 parameters（例如 findById 的 roomId、findByHotelId 的 hotelId）。
    // 为什么不把 today 直接写进 SQL 字符串：? 占位符更安全、也方便测试传任意日期；setDate 绑定不会出现日期格式或注入问题。
    // 流程：借连接 → 绑参数 → 执行查询逐行 map 成 RoomDTO → 在同一条连接上调用 attachAmenities 批量补设施 → try-with-resources 结束自动关闭资源并归还连接。
    private List<RoomDTO> query(LocalDate today, String sql, long... parameters) throws SQLException {
        List<RoomDTO> rooms = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            // setQueryTimeout(10) 限制这条查询最多执行 10 秒，防止慢查询拖死请求线程；
            // 第 1、2 个占位符都绑定同一个 today：第 1 个对应 check_in_date <= ?（入住日不晚于今天），第 2 个对应 check_out_date > ?（离店日晚于今天），合起来就是“今天在住宿期内”。
            statement.setQueryTimeout(10);
            statement.setDate(1, Date.valueOf(today));
            statement.setDate(2, Date.valueOf(today));
            // 其余参数从第 3 个占位符开始按顺序绑定：JDBC 占位符从 1 开始计数，所以是 i + 3。
            // 例如 findByHotelId(3) 时 parameters 是 [3]，第 3 个 ? 就是 WHERE r.hotel_id = ?，绑定 3。
            for (int i = 0; i < parameters.length; i++) {
                statement.setLong(i + 3, parameters[i]);
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    rooms.add(map(rs));
                }
            }
            // 映射完成后，用同一条连接补设施：此时 ResultSet 已经读完，复用这条连接不必再向连接池借一条；attachAmenities 结束后方法返回，try-with-resources 再关闭连接。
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
    // attachAmenities(connection, rooms)：给一批房间补上设施名称。参数 rooms 是刚查出的房间列表，每个 DTO 的 amenities 在 map() 里已经初始化为空的 LinkedHashSet。
    // 做法：先按 roomId → RoomDTO 建一个 LinkedHashMap 索引，再拼一条 IN (?, ?, ...) 查询，一次从 room_amenities JOIN amenities 取出所有房间的设施名称，
    // 然后遍历结果行，用 room_id 找到对应 DTO，把 amenity_name 加进它的集合。避免对每个房间单独查一次（N+1 次查询）。
    private void attachAmenities(Connection connection, List<RoomDTO> rooms) throws SQLException {
        // 空列表直接返回，避免拼出 IN () 这种非法 SQL，也不发出无意义的查询。
        if (rooms.isEmpty()) {
            return;
        }
        // Map 是“键 → 值”的字典集合，这里键是 Long 类型的 roomId、值是 RoomDTO；LinkedHashMap 是 Map 的一种实现，会保留插入顺序，遍历时顺序和房间列表一致。
        // 建索引后，从结果行拿到 room_id 就能直接 byId.get(...) 找到对应 DTO，不用再循环整个列表（O(1) 查找）。
        Map<Long, RoomDTO> byId = new LinkedHashMap<>();
        for (RoomDTO room : rooms) {
            byId.put(room.getRoomId(), room);
        }
        // SQL 结构：room_amenities 是房间和设施的关联表（只有 room_id 和 amenity_id 两个外键），JOIN amenities 取设施名称；WHERE ra.room_id IN (...) 一次取出这批房间的全部设施。
        // 下面的 for 循环按房间数量动态拼出对应个数的 ?（第一个不加逗号，后面的加逗号），值仍然通过 setLong 绑定，不把 id 拼进字符串。
        // ORDER BY ra.room_id, a.amenity_id：结果先按房间、再按设施主键排序，保证同一房间的设施顺序稳定，页面标签每次刷新顺序一样。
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
                    // 每行结果用 room_id 找到对应 DTO，再把 amenity_name 加进它的 Set<String>；Set 会自动去重，同一设施不会重复出现。
                    // if (room != null) 是防御性判断：理论上结果行的 room_id 都来自 IN 列表，一定能找到；真找不到时跳过，不会空指针。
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
    // replaceAmenities(connection, roomId, names)：把某房间的设施关联“整体替换”成 names 里的名称集合。
    // 它不借连接也不提交，必须在调用方的事务里运行（insert 和 update 都传自己的事务 connection），这样房间字段和设施关联要么一起成功、要么一起回滚。
    // 步骤：① 先 DELETE FROM room_amenities WHERE room_id = ? 删掉旧关联；② names 为 null 直接返回；③ 遍历 names，跳过 null 和空白名称，对每个名称调用 findOrCreateAmenity 拿到 amenity_id，再 INSERT IGNORE 写入关联。
    // Set<String> 是“元素不重复的集合”，DTO 用 LinkedHashSet 保持添加顺序；INSERT IGNORE 遇到重复主键（同一房间同一设施）会忽略而不是报错，和 room_amenities 的联合主键 (room_id, amenity_id) 配合去重。
    private void replaceAmenities(Connection connection, long roomId, Set<String> names) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM room_amenities WHERE room_id = ?")) {
            statement.setLong(1, roomId);
            statement.executeUpdate();
        }
        // names 为 null 表示调用方没有提供设施清单：旧关联已经在上一步删掉了，这里直接返回，不再新增。
        if (names == null) {
            return;
        }
        for (String name : names) {
            if (name == null || name.trim().isEmpty()) {
                continue;
            }
            long amenityId = findOrCreateAmenity(connection, name.trim());
            try (PreparedStatement statement = connection.prepareStatement(
                    // INSERT IGNORE：如果这条 (room_id, amenity_id) 已经存在（重复添加同一设施），数据库忽略这条插入而不是抛主键冲突异常。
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
    // findOrCreateAmenity(connection, name)：按设施名称找 amenities.amenity_id，找不到就插入一条新设施再返回新主键。
    // 为什么先 SELECT 再 INSERT：amenities.amenity_name 上有唯一约束，直接插会因重名报错；先查能覆盖绝大多数情况，SELECT ... LIMIT 1 找到一条就停。
    // INSERT 时用 Statement.RETURN_GENERATED_KEYS 取回自增的 amenity_id；并发下如果两个请求同时插入同名设施，唯一约束会让其中一个抛 SQLException，由调用方的事务回滚，不会产生重复数据。
    private long findOrCreateAmenity(Connection connection, String name) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT amenity_id FROM amenities WHERE amenity_name = ? LIMIT 1")) {
            statement.setString(1, name);
            try (ResultSet rs = statement.executeQuery()) {
                // 查到同名设施就直接返回它的 amenity_id（结果集第 1 列）；查不到才走下面的 INSERT 新建。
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

    // setInteger(statement, index, value)：把可能为 null 的 Integer 绑定到占位符——null 时用 setNull(index, Types.INTEGER) 写 SQL NULL，非 null 时 setInt。
    // 直接 setInt(index, null) 会空指针，因为基本类型 int 不能装 null；DTO 里 floorNumber、capacity、roomSize 用包装类型 Integer，就是为了能表示“没有值”。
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
    // map(rs)：把一行查询结果映射成 RoomDTO。数据库列 → DTO 字段：
    // r.room_id → roomId；r.hotel_id → hotelId；h.hotel_name → hotelName；h.hotel_name_zh → hotelNameZh；
    // r.category_id → categoryId；c.category_name → categoryName；r.room_number → roomNumber；r.floor_number → floorNumber；
    // r.capacity → capacity；r.price_per_night → pricePerNight（BigDecimal）；r.room_size → roomSize；r.image → image；
    // CASE 表达式算出的别名 room_status → roomStatus（实时推导的房态，不是直接读存储列）；amenities 先置为空 LinkedHashSet，稍后由 attachAmenities 填充。
    private RoomDTO map(ResultSet rs) throws SQLException {
        RoomDTO dto = new RoomDTO();
        dto.setRoomId(rs.getLong("room_id"));
        dto.setHotelId(rs.getLong("hotel_id"));
        dto.setHotelName(rs.getString("hotel_name"));
        dto.setHotelNameZh(rs.getString("hotel_name_zh"));
        dto.setCategoryId(rs.getLong("category_id"));
        dto.setCategoryName(rs.getString("category_name"));
        dto.setRoomNumber(rs.getString("room_number"));
        // floor_number、capacity、room_size 在表结构里是 NOT NULL，但这里读成 int 后仍用 rs.wasNull() 判断一次，属防御性处理：真遇到 SQL NULL 就置为 null，而不是被 getInt 默默读成 0。
        int floorNumber = rs.getInt("floor_number");
        dto.setFloorNumber(rs.wasNull() ? null : floorNumber);
        int capacity = rs.getInt("capacity");
        dto.setCapacity(rs.wasNull() ? null : capacity);
        dto.setPricePerNight(rs.getBigDecimal("price_per_night"));
        int roomSize = rs.getInt("room_size");
        dto.setRoomSize(rs.wasNull() ? null : roomSize);
        dto.setImage(rs.getString("image"));
        dto.setRoomStatus(rs.getString("room_status"));
        // 先给 amenities 一个空的 LinkedHashSet：JSP 里 c:forEach items=${room.amenities} 遍历的就是它，不能是 null；
        // LinkedHashSet 既去重又保留插入顺序，attachAmenities 按设施主键顺序往里面 add，页面标签顺序就稳定。
        dto.setAmenities(new LinkedHashSet<>());
        return dto;
    }
}
