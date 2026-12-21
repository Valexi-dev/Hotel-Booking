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
// 【文件导读】HotelDao 是“酒店表访问层”：所有要读写 hotels 表的代码都通过它，它只负责发 SQL、把结果行装进 HotelDTO，不做权限校验、也不拼页面。
// 谁在调用：① ViewServlet 首页 home() 调 findAll() 取出全部酒店，在 Java 里按城市/关键词过滤后交给 home.jsp 渲染卡片；
// ② ViewServlet 的酒店详情页 hotelDetail()、预订页 book()、前台面板、管理员后台都调 findById()；
// ③ HotelServlet（/api/hotels、/api/hotels/{id}、/api/hotels/{id}/rooms、/api/hotels/{id}/available-rooms）负责 REST 查询、按条件搜索，以及 ADMIN 的新增/修改/删除；
// ④ RoomServlet 新增或修改房间前调 existsById() 确认酒店存在，避免撞外键约束。
// 查哪些表：主表 hotels；列表查询额外用子查询读 rooms 表，算出该酒店最低房价（min_price）。hotels 表里英文列（hotel_name、city…）和中文列（hotel_name_zh、city_zh…）成对存放，DTO 两套都带回，由页面按当前语言选择显示哪一套。
// 返回给谁：HotelDTO 或 List<HotelDTO>；页面路由把 DTO 放进 request 属性给 JSP 用 EL 读取（如 ${hotel.minPrice}），REST 接口则用 JsonUtil 序列化成 JSON 给浏览器脚本。
// JDBC 怎么工作：dataSource 是 Tomcat 连接池（DataSource），每次 dataSource.getConnection() 借一条数据库连接，用完由 try-with-resources 自动 close() 归还连接池；PreparedStatement 里的 ? 是占位符，先 prepare 再 setXxx 绑定参数，数据库只把参数当值、不当 SQL 片段，从根上防止 SQL 注入。
// 异常口径：所有方法都 throws SQLException、不自己吞异常，由调用方 Servlet 包装成 ServletException，最终显示 500 错误页；查不到数据不算异常，用 Optional.empty() 或空 List 表示。
// public class 表示这个类对所有包可见，view 包、servlet 包里的类都能 import 并 new 它。
public class HotelDao {

    // SELECT_COLUMNS：酒店列表和详情共用的 16 个列名清单，每列前面都带 h.，因为 SQL 里 hotels 表的别名是 h，加前缀避免多表时列名歧义。
    // private 表示只有本类能用；static 表示它属于类、所有 HotelDao 对象共用一份；final 表示初始化后不能再指向别的字符串。
    // 英文列与中文列（*_zh）都查出来，DTO 里两套字段并存，页面切语言时不用再查一次库；created_at 也一并带回。
    private static final String SELECT_COLUMNS =
            "h.hotel_id, h.hotel_name, h.hotel_name_zh, h.description, h.description_zh, "
                    + "h.address, h.address_zh, h.city, h.city_zh, h.country, h.country_zh, "
                    + "h.star_rating, h.contact_number, h.email, h.image, h.created_at";

    // MIN_PRICE_COLUMN：一个“相关子查询”列——对外层每一家酒店 h，都去 rooms 表里找 r.hotel_id = h.hotel_id 的所有房间，取 price_per_night 的最小值，列别名 min_price。
    // 效果：首页每张酒店卡片显示“¥起价”时直接用 hotel.minPrice，不需要再单独查一次房间表（home.jsp 里用 ${hotel.minPrice} 渲染）。
    // 如果某家酒店还没有任何房间，MIN(...) 返回 NULL，DTO 的 minPrice 就是 null，页面用 c:if 判断后不显示价格。
    // 只有 findAll()/search() 会拼接这一列，findById() 不拼；所以 map() 用 withMinPrice 开关决定要不要读 min_price 列，否则会报“列不存在”。
    private static final String MIN_PRICE_COLUMN =
            "(SELECT MIN(r.price_per_night) FROM rooms r WHERE r.hotel_id = h.hotel_id) AS min_price";

    // dataSource：数据库连接池（javax.sql.DataSource），由调用方（ViewServlet/HotelServlet/RoomServlet 的 init()）从 ServletContext 属性里取出后传进来；本类只保存引用，不负责创建和关闭连接池。
    // private final：private 限制只有本类方法能访问；final 表示构造完成后不能再指向别的连接池。多个请求共用同一个 DAO 实例是线程安全的，因为本类没有可变字段。
    // 这是“构造器注入”的写法：依赖从外部传进来而不是在类里 new，方便替换成测试用数据源，也让 DAO 不关心数据库地址和账号。
    private final DataSource dataSource;

    // 构造器：new HotelDao(dataSource) 时把连接池存进字段。它很轻，不会连接数据库；真正借连接发生在每个方法调用 dataSource.getConnection() 的时候。
    // 调用方：ViewServlet.init()、HotelServlet.init()、RoomServlet.init() 都在 Servlet 初始化时创建一次 DAO，之后所有请求复用。
    public HotelDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // findAll()：查询全部酒店，按 hotel_id 从小到大排序，返回 List<HotelDTO>（没有酒店时是空列表而不是 null）。
    // 拼出来的 SQL 是：SELECT h.hotel_id, ..., (SELECT MIN(r.price_per_night) ...) AS min_price FROM hotels h ORDER BY h.hotel_id。
    // List<HotelDTO> 是“只能装 HotelDTO 的列表”（泛型），ArrayList 是它的可增长数组实现；返回空表时调用方可以直接 for 循环，不会空指针。
    // ORDER BY h.hotel_id：让首页酒店卡片和后台表格的顺序固定，每次刷新不会跳来跳去。
    // 调用方：ViewServlet.home()（首页，拿到后在内存里按搜索词过滤）、ViewServlet.adminDashboard()（后台酒店面板）、HotelServlet.listHotels()（没有任何搜索参数时）。
    // throws SQLException：数据库连不上或 SQL 出错时向上抛，Servlet 捕获后抛 ServletException，用户看到 500 错误页。
    public List<HotelDTO> findAll() throws SQLException {
        String sql = "SELECT " + SELECT_COLUMNS + ", " + MIN_PRICE_COLUMN + " FROM hotels h ORDER BY h.hotel_id";
        List<HotelDTO> hotels = new ArrayList<>();
        // try-with-resources：try 后面圆括号里声明的 Connection、PreparedStatement、ResultSet 会在代码块结束时自动 close()（即使中途抛异常也会关），
        // 关闭顺序与声明相反：先关 ResultSet（结果游标），再关 PreparedStatement，最后把 Connection 归还连接池。
        // dataSource.getConnection() 是向连接池“借”一条连接，不是每次都新建 TCP 连接；用完不关会导致连接池耗尽、所有请求卡住，所以必须用 try-with-resources。
        // connection.prepareStatement(sql) 把 SQL 预编译成 PreparedStatement；statement.executeQuery() 执行查询并返回 ResultSet。
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            // ResultSet 像一张带游标的表：刚拿到时游标在第一行之前，rs.next() 把游标下移一行，有数据返回 true、走到末尾返回 false，所以用 while 循环逐行读取。
            // 每读到一行就交给 map(rs, true) 转成 HotelDTO 并加入列表；第二个参数 true 表示这条 SQL 查了 min_price 列。
            // 循环结束后 try-with-resources 自动关闭资源，再 return 列表。
            while (rs.next()) {
                hotels.add(map(rs, true));
            }
        }
        return hotels;
    }

    // search(city, country, search)：按城市、国家、酒店名做“忽略大小写的包含匹配”，三个条件都可为空，为空的条件不参与过滤。
    // 调用方：HotelServlet 的 GET /api/hotels?city=...&country=...&search=...（listHotels 在三个参数任一非 null 时调用它）；注意参数传空串时 normalize 会返回 null，等于不筛选，最终返回全部酒店。
    // 参数 city/country/search 是用户传来的原始关键字，可能为 null 或空串；返回匹配的 HotelDTO 列表，按 hotel_id 排序；没有命中时返回空列表。
    // 为什么要动态拼 SQL：条件个数不固定，用 StringBuilder 逐段追加；每个条件都写成 AND 列 LIKE ?，值统一放进 parameters 列表最后绑定，绝不把用户输入直接拼进 SQL 字符串。
    public List<HotelDTO> search(String city, String country, String search) throws SQLException {
        // StringBuilder 是可变的字符串拼接器（String 每次相加都会产生新对象）；先写上 SELECT 列和 min_price 子查询，再追加 FROM hotels h WHERE 1 = 1。
        // WHERE 1 = 1 是一个永远成立的条件：后面无论追加几个 AND ... 条件，语法都合法，不需要判断“是不是第一个条件”来决定写 WHERE 还是 AND。
        StringBuilder sql = new StringBuilder("SELECT " + SELECT_COLUMNS + ", " + MIN_PRICE_COLUMN)
                .append(" FROM hotels h WHERE 1 = 1");
        // parameters：按追加顺序保存每个 ? 要绑定的值；后面绑定循环按同样的顺序取值，保证第几个 ? 对应第几个条件。
        List<String> parameters = new ArrayList<>();

        // normalize 返回“%小写关键字%”或 null：非 null 才追加一个 AND LOWER(h.city) LIKE ?。
        // LOWER(列) 把数据库里的值转小写、参数也在 normalize 里转了小写，两边都小写就等于忽略大小写；LIKE 配合前后 % 表示“包含”匹配。
        // 下面 country、search 两段同理，分别匹配 h.country 和 h.hotel_name。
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
        // 所有条件拼完后统一加上 ORDER BY h.hotel_id，保证搜索结果的顺序稳定。
        sql.append(" ORDER BY h.hotel_id");

        List<HotelDTO> hotels = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            // 绑定占位符：JDBC 的 ? 从 1 开始编号，所以是 i + 1；parameters 的顺序与追加 SQL 的顺序一致（城市 → 国家 → 关键字）。
            // setString 会把整个参数值当作普通字符串交给数据库，即使用户输入里带单引号或 OR 1=1 也只会被当成搜索词，不会改变 SQL 结构（防注入）。
            for (int i = 0; i < parameters.size(); i++) {
                statement.setString(i + 1, parameters.get(i));
            }
            // 执行查询并逐行映射：这里的 SQL 也带 min_price 子查询，所以 map 的第二个参数同样是 true。
            // 注意 ResultSet 单独用一层 try-with-resources 包住，是为了在关闭连接前先关闭游标（虽然外层连接关闭时也会连带关闭，但显式写更清晰）。
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    hotels.add(map(rs, true));
                }
            }
        }
        return hotels;
    }

    // findById(hotelId)：按主键查一家酒店，查到返回 Optional.of(HotelDTO)，查不到返回 Optional.empty()。
    // Optional 是“可能有值、也可能没有”的盒子：调用方写 hotelDao.findById(id).orElse(null) 或 orElseThrow()，比直接返回 null 更不容易空指针。
    // 这条 SQL 不拼 MIN_PRICE_COLUMN，因为详情页展示的是每个房型自己的价格，不需要“最低价”；所以 map(rs, false) 不会去读 min_price 列。
    // 调用方：ViewServlet 的酒店详情页、预订页、前台/后台面板，HotelServlet 的 GET /api/hotels/{id}，以及新增/修改后的回读。
    // statement.setQueryTimeout(5)：这条查询最多等 5 秒，超时抛 SQLException，防止数据库卡住时请求线程无限等待。
    public Optional<HotelDTO> findById(long hotelId) throws SQLException {
        String sql = "SELECT " + SELECT_COLUMNS + " FROM hotels h WHERE h.hotel_id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setQueryTimeout(5);
            statement.setLong(1, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                // 三目运算符“条件 ? 值1 : 值2”：rs.next() 为 true（查到一行）就把该行映射成 DTO 包进 Optional，否则返回 Optional.empty()。
                return rs.next() ? Optional.of(map(rs, false)) : Optional.empty();
            }
        }
    }

    // existsById(hotelId)：只判断酒店是否存在，不取任何业务字段。SELECT 1 不关心查什么列，只要有一行就说明存在。
    // 调用方：RoomServlet 新增/修改房间前检查 hotelId 是否合法；不存在就返回 404“Hotel not found with id: ...”，避免插入时撞外键约束报 500。
    public boolean existsById(long hotelId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM hotels WHERE hotel_id = ?")) {
            statement.setQueryTimeout(5);
            statement.setLong(1, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                // rs.next()：有下一行（即酒店存在）返回 true，没有返回 false。
                return rs.next();
            }
        }
    }

    // insert(dto)：新增一家酒店，把 DTO 里的字段写进 hotels 表，返回“补全了自增主键 hotelId 和创建时间 createdAt”的 HotelDTO。
    // 调用方：HotelServlet 的 POST /api/hotels（requireAdmin 校验管理员后调用），成功后 Servlet 以 201 Created 返回新酒店 JSON，admin-dashboard.js 收到后刷新页面。
    // 参数 dto 来自请求体 JSON（后台酒店表单）；返回值交给前端显示，调用方也可以再用 findById 回读。
    public HotelDTO insert(HotelDTO dto) throws SQLException {
        // INSERT 语句列出 15 个要写的列（英文/中文名称、描述、地址、城市、国家、星级、电话、邮箱、图片、创建时间），VALUES 里正好 15 个 ? 占位符，顺序一一对应。
        // hotel_id 是数据库自增主键，不在列清单里，由数据库生成；created_at 不用数据库函数 NOW()，而是由 Java 传入当前时间，方便和返回的 DTO 保持一致。
        String sql = "INSERT INTO hotels (hotel_name, hotel_name_zh, description, description_zh, address, address_zh, "
                + "city, city_zh, country, country_zh, star_rating, contact_number, email, image, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        // now：当前时间，既写进数据库 created_at，也放进返回的 DTO。
        // starRating 为 null 时默认 5.0 星：表里 star_rating 允许 NULL，但页面星级徽章总要显示数字，所以给个默认值。
        LocalDateTime now = LocalDateTime.now();
        double starRating = dto.getStarRating() != null ? dto.getStarRating() : 5.0;
        // Statement.RETURN_GENERATED_KEYS：告诉 JDBC 执行完 INSERT 后把数据库生成的自增主键带回来，后面用 statement.getGeneratedKeys() 读出来。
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
            // LocalDateTime 是 Java 8 的日期时间类型，JDBC 认的是 java.sql.Timestamp，所以用 Timestamp.valueOf(now) 转换后再绑定到第 15 个占位符（created_at）。
            statement.setTimestamp(15, Timestamp.valueOf(now));
            // executeUpdate() 执行 INSERT，返回受影响行数（插入成功是 1）；这条语句没有 ResultSet，所以不用 executeQuery。
            // getGeneratedKeys() 取出数据库生成的主键结果集，keys.next() 移到第一行后 keys.getLong(1) 就是新 hotel_id；keys.next() 为 false 属于异常情况，兜底为 0L。
            statement.executeUpdate();
            long id;
            try (ResultSet keys = statement.getGeneratedKeys()) {
                id = keys.next() ? keys.getLong(1) : 0L;
            }
            // 返回补全版 DTO：调用方传进来的 dto 没有 hotelId 和 createdAt，所以用 copy 生成一份新对象返回，既带回新主键和创建时间，又不改动调用方手里的原对象。
            return copy(dto, id, now);
        }
    }

    // update(hotelId, dto)：按主键整行更新酒店的可编辑字段（不更新 hotel_id 和 created_at），返回 true 表示确实改到了一行，false 表示该 id 不存在。
    // 调用方：HotelServlet 的 PUT /api/hotels/{id}（仅 ADMIN）；返回 false 时 Servlet 返回 404“Hotel not found with id: ...”，true 时再用 findById 回读最新数据以 200 返回。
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
            // star_rating 列允许 NULL：请求里没传星级时，用 setNull(11, Types.DOUBLE) 明确写 SQL NULL；
            // 不能直接 setDouble(11, null)（会自动拆箱导致空指针），也不能跳过不写（那样会保留旧值，与“整行更新”的语义不一致）。
            if (dto.getStarRating() == null) {
                statement.setNull(11, java.sql.Types.DOUBLE);
            } else {
                statement.setDouble(11, dto.getStarRating());
            }
            statement.setString(12, dto.getContactNumber());
            statement.setString(13, dto.getEmail());
            statement.setString(14, dto.getImage());
            // 第 15 个占位符是 WHERE hotel_id = ? 的主键值；executeUpdate() 返回受影响行数，大于 0 表示找到并更新了这行，等于 0 表示数据库里没有这个 id。
            statement.setLong(15, hotelId);
            return statement.executeUpdate() > 0;
        }
    }

    // deleteById(hotelId)：按主键删除酒店，返回 true 表示删掉了一行，false 表示本来就没有这个 id。
    // 调用方：HotelServlet 的 DELETE /api/hotels/{id}（仅 ADMIN）；删成功返回 204 No Content，删不到返回 404。
    // 如实说明真实约束：rooms、reviews、favorites、staff 等表都用外键引用了 hotels.hotel_id 且没有级联删除，所以如果这家酒店下面还有房间、评价、收藏或员工数据，DELETE 会被数据库外键约束拒绝并抛 SQLException，最终显示 500；正常做法是先清掉关联数据再删酒店。
    public boolean deleteById(long hotelId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM hotels WHERE hotel_id = ?")) {
            // setQueryTimeout(10) 限制这条删除最多执行 10 秒，避免锁等待拖死请求线程；? 绑定要删的酒店 id，防止拼接注入。
            statement.setQueryTimeout(10);
            statement.setLong(1, hotelId);
            return statement.executeUpdate() > 0;
        }
    }

    // normalize(value)：把用户输入的搜索关键字整理成 LIKE 用的模式串：null 或纯空白返回 null（表示这个条件不参与过滤），否则去掉首尾空格、转小写，前后各包一个 %。
    // % 在 LIKE 里代表“任意多个字符”，所以 %上海% 能匹配“上海”“上海市浦东新区”等任意包含“上海”的值；转小写是为了配合 SQL 里的 LOWER(h.city) 做忽略大小写匹配。
    // 如实说明：这里没有转义用户输入里的 % 和 _，如果用户输入 % 会匹配到全部记录，属于简化实现。
    private String normalize(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return "%" + value.trim().toLowerCase() + "%";
    }

    // map(rs, withMinPrice)：把 ResultSet 当前指向的一行 hotels 数据逐列搬到 HotelDTO。数据库列名 → DTO 字段：
    // hotel_id → hotelId；hotel_name / hotel_name_zh → hotelName / hotelNameZh；description / description_zh → description / descriptionZh；
    // address / address_zh → address / addressZh；city / city_zh → city / cityZh；country / country_zh → country / countryZh；
    // star_rating → starRating；contact_number → contactNumber；email → email；image → image；created_at → createdAt；
    // withMinPrice 为 true 时，子查询列 min_price → minPrice。
    // rs.getLong / getString 等方法的参数是“结果集里的列名”而不是下标，所以 SQL 里列的顺序变了也不影响映射。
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
        // getDouble 遇到 SQL NULL 会返回 0.0，无法区分“0 星”和“没填”；所以读完后立刻用 rs.wasNull() 问一句“刚才读的那列是不是 NULL”，是就把 DTO 的 starRating 置为 null。
        // 这种“先按基本类型读、再问 wasNull”的写法是 JDBC 处理可空数值列的标准套路。
        double starRating = rs.getDouble("star_rating");
        dto.setStarRating(rs.wasNull() ? null : starRating);
        dto.setContactNumber(rs.getString("contact_number"));
        dto.setEmail(rs.getString("email"));
        dto.setImage(rs.getString("image"));
        // created_at 是 datetime 列，JDBC 读出来是 java.sql.Timestamp，再转成 Java 8 的 LocalDateTime 放进 DTO；列为 NULL 时保持 null，避免空指针。
        Timestamp createdAt = rs.getTimestamp("created_at");
        dto.setCreatedAt(createdAt == null ? null : createdAt.toLocalDateTime());
        // 只有列表 SQL（findAll/search）查了 min_price 这一列；按 id 查详情时结果集里没有这一列，如果无条件 getBigDecimal(“min_price”) 会抛 SQLException，所以用布尔开关控制。
        // BigDecimal 是精确十进制数，用来表示金额（最低房价），不会出现 double 那种 0.1 + 0.2 的二进制舍入误差。
        if (withMinPrice) {
            BigDecimal minPrice = rs.getBigDecimal("min_price");
            dto.setMinPrice(minPrice);
        }
        return dto;
    }

    // copy(source, id, createdAt)：insert 成功后构造一份“补全版”DTO 返回给调用方。
    // 为什么不直接改 source：source 是调用方传进来的请求对象，没有自增 id 和数据库写入时间；复制一份既带回新 id 和 created_at，又不改动调用方手里的原对象。
    // starRating 这里再兜底一次 5.0，与 insert 写进数据库的默认值保持一致。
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
