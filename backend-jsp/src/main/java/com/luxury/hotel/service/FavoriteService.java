package com.luxury.hotel.service;

import com.luxury.hotel.exception.ApiException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 收藏（心愿单）业务逻辑：按用户邮箱维护其收藏的酒店，重复收藏视为幂等成功。
 */
// 【文件导读】FavoriteService 是主站「收藏 / 心愿单」功能的业务层：酒店详情页右上角的爱心按钮点一下收藏、再点一下取消，以及页面首屏判断爱心是否点亮，背后都走这个类。
// 业务入口有三条：① 酒店详情页 /hotel/{id}（ViewServlet.hotelDetail）首屏调用 getFavoriteHotelIds 拿到当前用户的收藏 id 列表，用 contains(hotelId) 算出 isFavorite 交给 hotel-detail.jsp 渲染爱心；
// ② 爱心按钮点击：hotel-detail.jsp 里的脚本调 LUX.api('POST' 或 'DELETE', '/favorites/' + hotelId)，分别进入 FavoriteServlet 的 doPost / doDelete；③ GET /api/favorites 返回当前用户的收藏酒店 id 数组。
// 数据来源：MySQL 的 favorites 表（favorite_id 自增主键、created_at 收藏时间、hotel_id 酒店、user_id 用户；user_id + hotel_id 上有唯一索引 uk_favorites_user_hotel，两列还分别有指向 users、hotels 的外键）；
// 用户不是按 id 传进来的：JwtAuthFilter 解析 JWT 令牌里的邮箱得到 AuthUser，FavoriteServlet 再把 authUser.getEmail() 传进来，SQL 里用邮箱 JOIN users 表换算成 user_id。
// 数据库连接来自 DataSource（HikariCP 连接池，由 DataSourceListener 启动时放进 ServletContext），本类不创建连接池，只在需要时借一条连接。
// 做完交给谁：getFavoriteHotelIds 返回 List<Long>，FavoriteServlet 用 Jackson 转成 JSON（如 [1,3]）写回浏览器；ViewServlet 只取布尔结果放进 request 属性 isFavorite；
// addFavorite / removeFavorite 不返回数据，成功时 Servlet 回 HTTP 200 或 204，页面脚本随即把爱心图标变红或变空并弹 toast。
// 重要规则：重复收藏是幂等的——已经收藏过再点收藏，直接返回成功，不会重复插入也不会报错；取消一个本来就没收藏的酒店也不会报错（删除 0 行）。
// 对照版本：backend/ 下的 Spring Boot 版 FavoriteServiceImpl 用 @Service + @Transactional + FavoriteRepository（JPA）实现同样逻辑；本类是不依赖 Spring 的 JDBC 手写版本。
// 读代码建议：先看 addFavorite（最完整，含幂等判断、存在性校验、插入），再看 getFavoriteHotelIds 与 removeFavorite，最后看两个私有小方法 exists、findUserId。
public class FavoriteService {

    // private final DataSource：private 表示只有本类内部能用，final 表示构造完成后不能再指向别的对象。
    // dataSource 是数据库连接池对象，类型写成接口 javax.sql.DataSource 而不是具体的 HikariDataSource，是为了让业务层只依赖「能借连接」这件事，换连接池实现时本类不用改。
    // 依赖注入（这里是构造器注入）：FavoriteServlet.init()、ViewServlet.init() 先从 ServletContext 取出启动时放好的连接池，再 new FavoriteService(dataSource) 传进来；
    // 本类不自己 new 连接池，好处是全局只有一份池，写单元测试时也可以传入测试用的数据源。
    private final DataSource dataSource;

    // 构造器：new FavoriteService(dataSource) 时把传入的连接池保存到字段里。构造器与类同名、没有返回值类型，只负责初始化对象。
    // 一个 Servlet 只在 init() 里 new 一次本类，之后所有请求复用同一个实例；因为本类没有任何可变的成员字段（只有只读的 dataSource），多个请求并发调用是安全的。
    public FavoriteService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // 查询某个用户收藏的全部酒店 id，按收藏时间倒序（最新收藏的排最前）。
    // 参数 email：当前登录用户的邮箱（来自 JWT 解析结果），不是页面任意传的；返回 List<Long>：酒店 id 列表，没有收藏时返回空列表而不是 null，调用方可以直接 contains 或遍历。
    // List 是接口（有序、可重复的集合），ArrayList 是它的一种实现（底层是会自动扩容的数组）；泛型 <Long> 表示列表里只能装 Long 类型的酒店 id，取出来时不用强制转换。
    // 异常：throws SQLException 是受检异常，数据库连不上、SQL 出错时会抛出，方法签名必须声明；FavoriteServlet 捕获后包成 ServletException 交给容器返回 500 错误。
    // 调用方：ViewServlet.hotelDetail 用它判断当前酒店是否已收藏；FavoriteServlet.doGet 在 GET /api/favorites 时把整个列表转成 JSON 返回。
    public List<Long> getFavoriteHotelIds(String email) throws SQLException {
        // SQL 拆成两行字符串用 + 拼接只是为了可读；? 是 JDBC 占位符，真正的值在下面用 setString 绑定，不能直接把变量拼进 SQL，否则会有 SQL 注入风险。
        // JOIN users u ON f.user_id = u.id：favorites 表存的是数字 user_id，而调用方只有邮箱，所以联表按邮箱过滤；ORDER BY f.created_at DESC 让最近收藏的排在前面。
        String sql = "SELECT f.hotel_id FROM favorites f JOIN users u ON f.user_id = u.id "
                + "WHERE u.email = ? ORDER BY f.created_at DESC";
        // 先创建一个空的 ArrayList 用来装结果，后面每查到一行就 add 一个酒店 id；返回类型写 List 而不是 ArrayList，是面向接口编程的习惯。
        List<Long> hotelIds = new ArrayList<>();
        // try-with-resources 写法：圆括号里声明的资源在代码块结束时会自动 close()，就算中间抛异常也会关，不需要手写 finally。
        // 这里借了两样资源：Connection 是从连接池借的一条数据库连接（close() 实际是归还连接池），PreparedStatement 是预编译好的 SQL 语句对象。
        // 为什么必须关：连接池里的连接数量有限（默认最多 10 条），借了不还，请求一多所有页面都会卡在等连接上，最后超时 500。
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            // 参数绑定：JDBC 的占位符从 1 开始编号，1 对应 SQL 里第一个 ?，也就是 u.email = ? 的邮箱。
            // try (ResultSet rs = statement.executeQuery())：执行查询拿到结果集 ResultSet，它像一张临时表格，下面用 while 一行一行读；循环里 rs.getLong(1) 按列序号取第 1 列（SELECT 只查了 f.hotel_id 一列）。
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                // ResultSet 刚拿到时游标在第一行之前，rs.next() 把游标移到下一行：有数据返回 true，读完了返回 false，循环自然结束。
                // 如果用户没有任何收藏，循环一次也不进，最终返回空列表。
                while (rs.next()) {
                    hotelIds.add(rs.getLong(1));
                }
            }
        }
        // 返回结果列表；此时 try-with-resources 已经自动关闭了 ResultSet、PreparedStatement 和连接，调用方拿到的是纯粹的内存数据，不占用数据库连接。
        return hotelIds;
    }

    // 收藏一家酒店：POST /api/favorites/{hotelId}（FavoriteServlet.doPost）。
    // 参数 email：当前登录用户邮箱；参数 hotelId：路径里的酒店 id，Servlet 已经用 parseSingleId 把 /3 解析成数字并校验非法情况，所以这里用基本类型 long 接收。
    // 返回值 void：成功时 Servlet 只设置 HTTP 200 空响应体，页面脚本把爱心图标变红并提示已收藏；没有返回值不代表失败，失败会抛异常。
    // 流程：先 exists 判断是否已收藏（已收藏直接 return，保证幂等）→ 借连接 → 用邮箱查 userId（查不到抛 404 ApiException）→ 检查酒店是否存在（不存在抛 404）→ INSERT 一条 favorites 记录。
    // 异常：ApiException 是运行时异常，由 BaseApiServlet.service() 统一捕获并转成 {timestamp,status,error,message} 的 JSON 错误；SQLException 是受检异常，FavoriteServlet 包成 ServletException 走 500。
    // 老师可能追问：为什么不直接 INSERT、让数据库唯一索引报错？→ 那样用户重复点击收藏会看到 500；先查一次给出幂等成功体验，唯一索引仍作为并发下的最后防线（极少数并发场景仍可能撞索引抛 SQLException）。
    public void addFavorite(String email, long hotelId) throws SQLException {
        // 幂等判断：已经收藏过就直接返回，不报错也不重复插入。页面用户连点两次、或网络重试导致同一请求发两次，结果都一样，这就是「幂等」。
        // 注意 exists 内部会自己借一条连接查询，和下面的插入不是同一个事务；真正的唯一性由 favorites 表的唯一索引 uk_favorites_user_hotel(user_id, hotel_id) 兜底。
        if (exists(email, hotelId)) {
            return;
        }
        // 这里借一条连接完成后面三步（查用户、查酒店、插入）。本方法没有调用 setAutoCommit(false)，所以每条 SQL 都是自动提交、各自立即生效——这里不存在「必须一起成功或一起撤销」的多表修改，不需要显式事务。
        try (Connection connection = dataSource.getConnection()) {
            // 调用私有方法 findUserId，把刚借到的 connection 传进去复用，避免在同一个方法里再借一条连接。
            // 返回类型是包装类 Long 而不是基本类型 long：查不到用户时返回 null，基本类型无法表示「没有值」这个状态。
            Long userId = findUserId(connection, email);
            // 查不到邮箱对应的用户 → 抛 404 ApiException，消息是 User not found: 邮箱。正常登录用户不会遇到；如果令牌对应的账号后来被删了，页面 toast 会显示这条英文提示。
            if (userId == null) {
                throw new ApiException(404, "User not found: " + email);
            }
            // 存在性检查：只关心 hotels 表里有没有这一行，所以 SELECT 1 而不是查所有列；? 绑定酒店 id。
            // 为什么不直接 INSERT 让外键报错：先查一次可以在酒店不存在时返回明确的 404 提示，而不是数据库外键约束错误的 500。
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT 1 FROM hotels WHERE hotel_id = ?")) {
                statement.setLong(1, hotelId);
                try (ResultSet rs = statement.executeQuery()) {
                    // rs.next() 返回 false 表示查询结果一行都没有，即酒店不存在 → 抛 404 ApiException。页面上若手动把 URL 改成 /api/favorites/9999，toast 会显示 Hotel not found with id: 9999，爱心不会点亮。
                    if (!rs.next()) {
                        throw new ApiException(404, "Hotel not found with id: " + hotelId);
                    }
                }
            }
            // 真正写库：INSERT INTO favorites (created_at, hotel_id, user_id) VALUES (?, ?, ?)，三个 ? 按顺序绑定：1=当前时间、2=酒店 id、3=用户 id。
            // Timestamp.valueOf(LocalDateTime.now()) 把 Java 的日期时间对象转成 JDBC 的 Timestamp，对应数据库的 datetime(6) 列；statement.executeUpdate() 执行 INSERT，返回受影响行数（这里用不到）。
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO favorites (created_at, hotel_id, user_id) VALUES (?, ?, ?)")) {
                statement.setTimestamp(1, Timestamp.valueOf(LocalDateTime.now()));
                statement.setLong(2, hotelId);
                statement.setLong(3, userId);
                statement.executeUpdate();
            }
        }
    }

    // 取消收藏：DELETE /api/favorites/{hotelId}（FavoriteServlet.doDelete）。
    // 参数 email、hotelId 同上；返回 void，成功时 Servlet 返回 HTTP 204 No Content，hotel-detail.jsp 把爱心图标从红色变回空心并弹「已取消收藏」提示。
    // SQL 用子查询按邮箱找到 user_id，同时限定 hotel_id 和 user_id，保证只会删掉「当前用户对这家酒店」的收藏，不会误删别人的记录。
    // 幂等：删除一条本来就不存在的收藏时 executeUpdate 返回 0 行，不抛异常，页面重复点取消也安全；如果邮箱根本查不到用户，子查询返回 NULL，user_id = NULL 永远不成立，同样不会误删。
    public void removeFavorite(String email, long hotelId) throws SQLException {
        // DELETE 语句同样用 ? 占位：第 1 个 ? 是 hotel_id，第 2 个 ? 在子查询里是 email。
        // 子查询 (SELECT id FROM users WHERE email = ?) 先按邮箱查出用户 id，再让 favorites.user_id 去等于它；users.email 有唯一索引，所以子查询最多返回一个 id。
        String sql = "DELETE FROM favorites WHERE hotel_id = ? AND user_id = "
                + "(SELECT id FROM users WHERE email = ?)";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            // 绑定参数：1 → hotelId，2 → email，然后 executeUpdate 执行删除。参数序号是按 ? 在整个 SQL 里出现的先后顺序数的，子查询里的 ? 是第 2 个。
            statement.setLong(1, hotelId);
            statement.setString(2, email);
            statement.executeUpdate();
        }
    }

    // 私有辅助方法：判断某个用户是否已经收藏了某家酒店。
    // 返回 boolean：查到记录返回 true，查不到返回 false。它自己借连接、自己关闭，不参与调用方的事务；抽成独立方法是为了让 addFavorite 主流程更清楚。
    private boolean exists(String email, long hotelId) throws SQLException {
        String sql = "SELECT 1 FROM favorites f JOIN users u ON f.user_id = u.id "
                + "WHERE u.email = ? AND f.hotel_id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            statement.setLong(2, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                // rs.next() 直接作为返回值：有至少一行返回 true，没有返回 false；exists 只关心「有没有记录」，不需要读取具体列。
                return rs.next();
            }
        }
    }

    // 私有辅助方法：用邮箱查 users 表的自增 id。
    // 参数 connection 是调用方已经借好的连接，本方法不关闭它（谁借谁还，由调用方的 try-with-resources 负责关闭）；本方法只关闭自己创建的 PreparedStatement 和 ResultSet。
    // 返回值 Long：查到返回用户 id，查不到返回 null；SQL 是 SELECT id FROM users WHERE email = ?，因为 users.email 唯一，最多一行。
    private Long findUserId(Connection connection, String email) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM users WHERE email = ?")) {
            statement.setString(1, email);
            try (ResultSet rs = statement.executeQuery()) {
                // 三元运算符 条件 ? 值1 : 值2：rs.next() 为 true 时取第 1 列 id（getLong(1)），否则返回 null。这里必须返回包装类 Long 才能表示「查不到」。
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }
}
