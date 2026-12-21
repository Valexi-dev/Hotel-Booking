package com.luxury.hotel.service;

import com.luxury.hotel.dto.ReviewDTO;
import com.luxury.hotel.exception.ApiException;

import javax.sql.DataSource;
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
 * 评价业务逻辑。关键规则：
 * 只有在该酒店存在 COMPLETED 订单的用户才能发表评价；
 * 新增或删除评价后都会在同一事务内重算该酒店的平均星级（保留一位小数）。
 */
// 【文件导读】ReviewService 是主站「酒店评价」的业务层：酒店详情页展示评价、顾客提交评价、管理员删除评价，以及每次增删评价后重算酒店平均星级，都在这里完成。
// 业务入口：① 酒店详情页 /hotel/{id}（ViewServlet.hotelDetail）调 getReviewsByHotelId，把结果放进 request 属性 reviews 交给 hotel-detail.jsp 的「住客评价」面板；
// ② 公开接口 GET /api/reviews/hotel/{id}（ReviewServlet.doGet）直接返回评价 JSON；③ 顾客控制台 /dashboard 中状态为 COMPLETED 的订单有「评价本次入住」按钮，弹窗提交后脚本 POST /api/reviews（body 带 userId、hotelId、rating、comment），进入 ReviewServlet.doPost → submitReview；
// ④ 管理员删除评价 DELETE /api/reviews/{id} → ReviewServlet.doDelete → deleteReview；注意后台页面目前没有评价管理按钮，这个接口主要通过接口工具调用，Servlet 里限定只有 ADMIN 角色能删。
// 数据来源：reviews 表（review_id、comment、created_date、rating、hotel_id、user_id）；展示时 JOIN users 表拿 first_name、last_name、profile_image；
// 判断「有没有资格评价」要查 bookings JOIN rooms（订单按房间记录，房间才属于酒店），要求该用户在该酒店存在 booking_status = 'COMPLETED' 的订单；写完还要 UPDATE hotels.star_rating。
// 连接来自 DataSource 连接池（DataSourceListener 启动时放进 ServletContext），ReviewServlet.init() 与 ViewServlet.init() 都会 new ReviewService(dataSource) 注入进来。
// 做完交给谁：ReviewDTO / List<ReviewDTO> 由 Servlet 转成 JSON（REST），或由 ViewServlet 放进 request 属性供 JSP 用 EL 渲染；评价提交后重新打开酒店详情页能看到新评价和新的平均星级。
// 核心规则：没有该酒店的 COMPLETED 订单不能评价（400）；新增或删除评价后，在同一事务里重新计算该酒店所有评价的平均分并保留一位小数写回 hotels.star_rating。
// 对照版本：backend/ 的 Spring 版 ReviewServiceImpl 用 @Service + @Transactional + Repository 实现同样规则；本类用 JDBC 手写 setAutoCommit(false) / commit / rollback 来控制事务。
// 读代码建议：先看 submitReview（主流程，包含事务、校验、生成主键、重算星级），再看 deleteReview，最后看 map、hasCompletedStay、updateHotelStarRating 等私有方法。
public class ReviewService {

    // static final 常量：static 表示属于类而不是某个对象，final 表示赋值后不能再改。
    // 它把「评价 + 评价人」的公共查询列和 JOIN 抽成一段字符串：reviews r JOIN users u ON r.user_id = u.id，一次查出评价内容和作者姓名、头像。
    // getReviewsByHotelId 在后面拼 WHERE r.hotel_id = ? ORDER BY r.created_date DESC，findById 拼 WHERE r.review_id = ?，两处共用列清单，改字段只改这一处。
    private static final String SELECT_REVIEW =
            "SELECT r.review_id, r.user_id, u.first_name, u.last_name, u.profile_image, "
                    + "r.hotel_id, r.rating, r.comment, r.created_date "
                    + "FROM reviews r JOIN users u ON r.user_id = u.id";

    // private final DataSource dataSource：private 只本类可用，final 构造后不能再指向别的对象；类型用接口 DataSource 表示只依赖「借连接」能力。
    // 依赖注入（构造器注入）：ReviewServlet 和 ViewServlet 的 init() 从 ServletContext 取出连接池后 new ReviewService(dataSource) 传入；Service 本身不创建连接池，也不保存任何与单个请求有关的状态，所以一个实例可以被所有请求并发使用。
    private final DataSource dataSource;

    // 构造器：把外部传入的连接池保存到字段；构造器名与类名相同、没有返回值类型，new 对象时自动执行。
    public ReviewService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // 按酒店查询评价列表，最新的排在最前（ORDER BY r.created_date DESC）。
    // 参数 hotelId：酒店主键；返回值 List<ReviewDTO>：每条评价包含评价 id、用户 id、姓名（userName / userFirstName / userLastName）、头像 userImage、星级 rating、内容 comment、时间 createdDate；没有评价时返回空列表。
    // 调用方：ViewServlet.hotelDetail（页面首屏）和 ReviewServlet.doGet 的 GET /api/reviews/hotel/{id}（公开接口，AuthorizationRules 把 GET /api/reviews/hotel/ 列为公开路径）。
    // 异常：数据库异常抛 SQLException，由调用方包装处理。
    public List<ReviewDTO> getReviewsByHotelId(long hotelId) throws SQLException {
        // 先建一个空 ArrayList 收集结果；每读到一行就调用 map(rs) 把数据库行转成 ReviewDTO 放进去。没有评价时返回空列表，hotel-detail.jsp 判断 reviews 为空时会显示暂无评价提示。
        List<ReviewDTO> reviews = new ArrayList<>();
        // try-with-resources：圆括号里借来的 Connection 和 PreparedStatement 在代码块结束时自动关闭（连接归还连接池），中途抛异常也会关，避免连接泄漏。
        // PreparedStatement 用 ? 占位，执行前用 setLong 绑定酒店 id，数据库会先编译 SQL 再代入参数，能防 SQL 注入。
        // 这里把常量 SELECT_REVIEW 与 WHERE 条件拼在一起：SELECT_REVIEW 末尾是 FROM reviews r JOIN users u ON r.user_id = u.id，拼完就是完整查询。
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     SELECT_REVIEW + " WHERE r.hotel_id = ? ORDER BY r.created_date DESC")) {
            // 绑定第 1 个 ? 为 hotelId，执行查询；while (rs.next()) 遍历每一行，map(rs) 把当前行按列名取出来装进 ReviewDTO，再 add 到列表里。
            statement.setLong(1, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    reviews.add(map(rs));
                }
            }
        }
        // 返回查询结果；此时连接等资源已经自动关闭。调用方拿到的是内存里的 DTO 列表，后续转 JSON 或交给 JSP 渲染都不再占用数据库连接。
        return reviews;
    }

    // 提交一条评价：POST /api/reviews（ReviewServlet.doPost），请求体 JSON 由 Jackson 解析成 ReviewDTO 传入，其中包含 userId、hotelId、rating、comment。
    // 参数 review：前端传来的评价数据；返回值 ReviewDTO：插入成功后重新从数据库查出的完整评价（带 reviewId、评价人姓名和头像、创建时间），ReviewServlet 以 HTTP 201 + JSON 返回。
    // 事务说明：整个方法在一个数据库事务里完成——关闭自动提交后，先校验资格，再 INSERT reviews，再 UPDATE hotels.star_rating，最后 commit；任何一步失败都 rollback，保证「评价写入」和「星级更新」要么都成功要么都不生效。
    // 校验顺序：① 必须在该酒店有 COMPLETED 订单（否则 400）；② 用户存在（否则 404）；③ 酒店存在（否则 404）。
    // 异常：业务校验失败抛 ApiException（运行时异常），由 BaseApiServlet 统一转成 JSON 错误响应；SQLException 交给 Servlet 包成 ServletException 走 500 错误页。
    // 页面效果：customer-dashboard.jsp 的提交评价弹窗成功后弹「评价已提交」toast 并关闭弹窗，但页面不会自动刷新，要重新打开酒店详情页才能看到新评价；酒店星级已经更新。
    // 如实说明：本实现沿用原接口约定，userId 取自请求体（前端 localStorage 里的 LUX.user().userId），Servlet 只校验请求已登录，没有在服务层比对 userId 与 JWT 用户是否一致；评分的 1~5 范围和评论长度也没有在服务层校验，依赖前端弹窗默认 5 星与数据库字段约束。
    public ReviewDTO submitReview(ReviewDTO review) throws SQLException {
        // reviewId 声明在 try 外面：因为下面连接关闭后还要用它去重新查询评价，如果在 try 花括号里声明，出了作用域就访问不到了。
        // try-with-resources 借一条连接；紧接着 connection.setAutoCommit(false) 关闭自动提交，表示从这里开始的写操作不会立即生效，必须显式调用 commit()，这就是事务。
        long reviewId;
        try (Connection connection = dataSource.getConnection()) {
            // 关闭自动提交，开启事务；之后 INSERT reviews 和 UPDATE hotels 都在同一个事务里，最后 commit() 才真正落库，异常时 rollback() 撤销。
            connection.setAutoCommit(false);
            try {
                // 资格校验：hasCompletedStay 查该用户在该酒店是否有 COMPLETED（已完成入住）的订单；没有就抛 400 ApiException，消息是 Only customers with a COMPLETED stay at this hotel may write a review.，前端弹窗 toast 会显示这句英文。
                // 举例：演示数据里 customer@luxury.com（id=3）有一条 COMPLETED 订单住的是 1 号酒店的房间，所以他可以评价 1 号酒店，但不能评价其他酒店；订单是 PENDING、CONFIRMED、CANCELLED 都不算。
                // 这里用已有事务连接 connection 去查，和后面的写入处于同一事务视图。
                if (!hasCompletedStay(connection, review.getUserId(), review.getHotelId())) {
                    throw new ApiException(400,
                            "Only customers with a COMPLETED stay at this hotel may write a review.");
                }
                // 用户存在性校验：userId 在 users 表里查不到就 404。注意执行顺序——如果 userId 为 null，上一个 hasCompletedStay 会先返回 false，于是先得到 400 而不是 404。
                if (!rowExists(connection, "SELECT 1 FROM users WHERE id = ?", review.getUserId())) {
                    throw new ApiException(404, "User not found with id: " + review.getUserId());
                }
                // 酒店存在性校验：hotelId 不存在就 404，消息 Hotel not found with id: 数字。
                if (!rowExists(connection, "SELECT 1 FROM hotels WHERE hotel_id = ?", review.getHotelId())) {
                    throw new ApiException(404, "Hotel not found with id: " + review.getHotelId());
                }

                // 插入评价的 SQL：comment、created_date、rating、hotel_id、user_id 五列对应五个 ?；created_date 用服务器当前时间生成，不接受前端传时间。
                // 如实说明：服务层没有校验 rating 是否在 1~5 之间、comment 是否为空，rating 列是 NOT NULL 的 int，comment 允许 NULL；前端弹窗固定默认 5 星。若想更严谨可以在这里补校验。
                String sql = "INSERT INTO reviews (comment, created_date, rating, hotel_id, user_id) "
                        + "VALUES (?, ?, ?, ?, ?)";
                // prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)：告诉 JDBC 执行 INSERT 后把数据库自增生成的主键（review_id）带回来，否则拿不到新评价的 id。
                // Statement.RETURN_GENERATED_KEYS 是 java.sql.Statement 接口里的常量；下面用 statement.getGeneratedKeys() 读取。
                try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    // 按 ? 的顺序绑定五个参数：1=评论内容（可能为 null，写入 NULL）、2=当前时间 Timestamp、3=星级、4=酒店 id、5=用户 id。
                    statement.setString(1, review.getComment());
                    statement.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
                    statement.setInt(3, review.getRating());
                    statement.setLong(4, review.getHotelId());
                    statement.setLong(5, review.getUserId());
                    statement.executeUpdate();
                    // 读取数据库生成的自增主键：keys.next() 有值就取第 1 列作为 reviewId，万一取不到就记 0L；正常情况一定能取到。上一行 executeUpdate() 已经完成插入。
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        reviewId = keys.next() ? keys.getLong(1) : 0L;
                    }
                }

                // 重算酒店平均星级：把 connection 和 hotelId 传进去，让 UPDATE hotels 与刚才的 INSERT 处在同一个事务里；如果这一步失败，前面的评价插入也会被回滚。
                updateHotelStarRating(connection, review.getHotelId());
                // 提交事务：到这里评价插入和酒店星级更新一起生效；如果上面任何一步抛异常，会跳到 catch 里 rollback，不会执行到这里。
                connection.commit();
            // catch (SQLException | RuntimeException e) 是多重捕获：同时接住受检的数据库异常 SQLException 和运行时异常（包括 ApiException 与空指针等）。
            // 先 rollbackQuietly 回滚事务，再把原异常原样 throw 出去：如果是 ApiException，BaseApiServlet 会转成对应状态码的 JSON 错误；如果是 SQLException，ReviewServlet 会包成 ServletException 走 500。
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
        // 事务提交、连接归还之后，用新连接按 reviewId 重新查一遍：这样返回给前端的 DTO 包含 JOIN 出来的用户名、头像和数据库生成的 created_date。
        // Optional.orElseThrow：查到就取出 ReviewDTO；如果查不到（理论上刚插入不会发生）就抛 SQLException，最终前端收到 500——虽然评价其实已经写入成功，这是「写入成功但响应失败」的边界情况。
        return findById(reviewId)
                .orElseThrow(() -> new SQLException("Created review could not be reloaded"));
    }

    // 删除一条评价：DELETE /api/reviews/{id}（ReviewServlet.doDelete），只有 ADMIN 角色可以调用（ReviewServlet 先判断 authUser.getRole() 是否为 ADMIN，AuthorizationRules 也只允许 ADMIN/CUSTOMER 访问 /api/reviews/，再叠加 Servlet 的角色判断）。
    // 参数 reviewId：要删除的评价主键；返回 void，成功时 Servlet 返回 HTTP 204。
    // 流程：开启事务 → 先查这条评价属于哪个酒店（查不到 404）→ DELETE 评价 → 用同一个事务连接重算该酒店平均星级 → commit；失败 rollback。
    // 为什么要先查 hotel_id：删掉评价后就不知道它原来属于哪家酒店了，必须先记下来才能更新对应酒店的星级。
    // 后台页面目前没有评价管理按钮，这个接口主要用于演示/接口调用；删除后重新打开对应酒店详情页，评价列表会少一条，星级也会重新计算。
    public void deleteReview(long reviewId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            // 同样关闭自动提交开启事务：删除评价和重算星级必须一起成功或一起撤销。
            connection.setAutoCommit(false);
            try {
                // hotelId 用包装类 Long 并初始化为 null：查不到评价时保持 null 作为「不存在」的标记；查询只取 hotel_id 一列。
                Long hotelId = null;
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT hotel_id FROM reviews WHERE review_id = ?")) {
                    statement.setLong(1, reviewId);
                    try (ResultSet rs = statement.executeQuery()) {
                        // 如果查到记录，就把 hotel_id 取出来（getLong(1) 按第 1 列序号取）；查不到则保持 null，后面统一抛 404。这里不直接抛异常是为了让异常处理统一走下面的 catch/rollback。
                        if (rs.next()) {
                            hotelId = rs.getLong(1);
                        }
                    }
                }
                // 没查到对应评价 → 抛 404 ApiException，消息 Review not found with id: 数字；这个异常会触发下面的 catch，回滚事务后再抛给 BaseApiServlet。
                if (hotelId == null) {
                    throw new ApiException(404, "Review not found with id: " + reviewId);
                }
                // 删除评价的 SQL：按 review_id 删除；执行完紧接着调用 updateHotelStarRating 重算该酒店的平均星级。
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM reviews WHERE review_id = ?")) {
                    statement.setLong(1, reviewId);
                    statement.executeUpdate();
                }
                // 用刚才查到的 hotelId 重算平均星级；注意如果删的是该酒店最后一条评价，updateHotelStarRating 内部会因为列表为空直接返回，hotels.star_rating 保持删除前的值不变（不会被清零或恢复默认），这是当前实现的实际行为。
                updateHotelStarRating(connection, hotelId);
                // 提交事务：删除和星级更新一起生效。
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection);
                throw e;
            }
        }
    }

    // 私有辅助：按 review_id 查单条评价，返回 Optional<ReviewDTO>。
    // Optional 是 Java 8 引入的「可能没有值」的容器：查到就包成 Optional.of(dto)，查不到返回 Optional.empty()，强迫调用方显式处理「没有」的情况，比直接返回 null 更不容易忘记判空。
    // 这里复用 SELECT_REVIEW 常量并在末尾拼 WHERE r.review_id = ?。
    private Optional<ReviewDTO> findById(long reviewId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     SELECT_REVIEW + " WHERE r.review_id = ?")) {
            statement.setLong(1, reviewId);
            try (ResultSet rs = statement.executeQuery()) {
                // 三元运算符：rs.next() 为 true 时把 map(rs) 的结果包进 Optional.of(...)，否则返回 Optional.empty()；调用方用 orElseThrow 在空的时候抛异常。
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    // 私有辅助：判断用户 userId 是否在酒店 hotelId 有 COMPLETED 订单。参数用包装类 Long，允许传 null（传 null 直接返回 false）。
    // 方法接收调用方的事务连接 connection，不自己借连接，也不关闭它；这样校验和后面的插入看到的是同一事务里的数据。
    private boolean hasCompletedStay(Connection connection, Long userId, Long hotelId) throws SQLException {
        // userId 或 hotelId 为 null 直接返回 false（没有资格），于是 submitReview 会抛 400 而不是 404；这是校验顺序带来的实际结果。
        if (userId == null || hotelId == null) {
            return false;
        }
        // SQL 解析：bookings 表记录的是 room_id，房间才属于酒店，所以要 JOIN rooms r ON b.room_id = r.room_id，再用 r.hotel_id = ? 限定酒店；
        // b.booking_status = 'COMPLETED' 限定订单必须已完成入住；SELECT COUNT(*) 统计条数，rs.getLong(1) > 0 表示至少有一条，用计数比把全部行查出来再判断更省内存。
        String sql = "SELECT COUNT(*) FROM bookings b JOIN rooms r ON b.room_id = r.room_id "
                + "WHERE b.user_id = ? AND r.hotel_id = ? AND b.booking_status = 'COMPLETED'";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            statement.setLong(2, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getLong(1) > 0;
            }
        }
    }

    // 通用存在性检查助手：传入任意形如 SELECT 1 FROM 表 WHERE 主键 = ? 的 SQL 和 id，有行返回 true，无行或 id 为 null 返回 false。
    // submitReview 用它检查用户和酒店是否存在；PreparedStatement 绑定第 1 个 ? 为 id。
    private boolean rowExists(Connection connection, String sql, Long id) throws SQLException {
        if (id == null) {
            return false;
        }
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    // 重算并更新酒店平均星级（只在评价增删的同一事务里调用）。
    // 步骤：查出该酒店所有评价的 rating → 求和求平均 → 四舍五入保留一位小数 → UPDATE hotels SET star_rating = ? WHERE hotel_id = ?。
    // 为什么不用 SQL 的 AVG：在 Java 里算便于控制四舍五入和空列表处理，也与原 Spring 版的算法保持一致。
    // 两个需要注意的实际行为：① 该酒店一条评价都没有时直接 return，不更新 star_rating；② 管理员后台也可以手动编辑酒店的 starRating，而评价增删会覆盖这个字段，两处写入以最后一次为准。
    private void updateHotelStarRating(Connection connection, long hotelId) throws SQLException {
        // 先收集这家酒店的所有评分（SELECT rating FROM reviews WHERE hotel_id = ?），用 ArrayList<Integer> 存起来，后面要算总和与条数。
        List<Integer> ratings = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT rating FROM reviews WHERE hotel_id = ?")) {
            statement.setLong(1, hotelId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    ratings.add(rs.getInt(1));
                }
            }
        }
        // 没有任何评价时直接返回：不执行 UPDATE，hotels.star_rating 保持原值（例如删掉最后一条评价后仍显示删除前的分数）。老师可能追问「删光评价后星级为什么不归零」——这就是原因。
        if (ratings.isEmpty()) {
            return;
        }
        double sum = 0;
        for (Integer rating : ratings) {
            sum += rating;
        }
        double average = sum / ratings.size();
        // 四舍五入保留一位小数：先乘 10，用 Math.round 取整，再除以 10.0。
        // 举例：三条评分 5、4、4 → 总和 13，平均 4.3333… → ×10=43.333 → round 得 43 → ÷10=4.3；两条 5、4 → 平均 4.5 → 4.5×10=45 → 45÷10=4.5。
        // Math.round 对正数是四舍五入；除以 10.0 而不是 10，保证结果是 double 小数而不是整数除法。
        double rounded = Math.round(average * 10.0) / 10.0;
        // 把算好的平均分写回 hotels.star_rating 列；用的是同一个事务连接，所以与评价的增删同生共死。
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE hotels SET star_rating = ? WHERE hotel_id = ?")) {
            statement.setDouble(1, rounded);
            statement.setLong(2, hotelId);
            statement.executeUpdate();
        }
    }

    // 私有辅助：把 ResultSet 当前行映射成 ReviewDTO。ResultSet 的 getXxx(列名) 按列名取值，比按序号更不容易因 SELECT 列顺序调整而出错。
    // 字段对应关系：review_id→reviewId、user_id→userId、first_name/last_name→userFirstName/userLastName 并拼出 userName、profile_image→userImage、hotel_id→hotelId、rating→rating、comment→comment、created_date→createdDate。
    private ReviewDTO map(ResultSet rs) throws SQLException {
        ReviewDTO dto = new ReviewDTO();
        dto.setReviewId(rs.getLong("review_id"));
        dto.setUserId(rs.getLong("user_id"));
        String firstName = rs.getString("first_name");
        String lastName = rs.getString("last_name");
        dto.setUserFirstName(firstName);
        dto.setUserLastName(lastName);
        // userName 是「名 + 空格 + 姓」拼出来的展示名；hotel-detail.jsp 优先用 userFirstName/userLastName 走多语言姓名格式，姓名为空时回退显示 userName，所以两个都要设。
        dto.setUserName(firstName + " " + lastName);
        dto.setUserImage(rs.getString("profile_image"));
        dto.setHotelId(rs.getLong("hotel_id"));
        dto.setRating(rs.getInt("rating"));
        dto.setComment(rs.getString("comment"));
        // 数据库 datetime 列用 rs.getTimestamp 取出 Timestamp，再转成 LocalDateTime；下一行先判空再调用 toLocalDateTime()，避免数据库值为 NULL 时抛空指针。
        // LocalDateTime 序列化成 JSON 时由 Jackson 的 JSR310 模块处理（pom 里引入了 jackson-datatype-jsr310）；页面里再用 msg.date(...) 按语言格式化显示。
        Timestamp createdDate = rs.getTimestamp("created_date");
        dto.setCreatedDate(createdDate == null ? null : createdDate.toLocalDateTime());
        return dto;
    }

    // 回滚助手：catch 块里调用 connection.rollback() 撤销事务。回滚本身也可能抛 SQLException，这里捕获后忽略，目的是不让「回滚失败」掩盖真正导致失败的原始异常（原始异常还会继续 throw 出去）。
    private void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // 回滚本身可能再抛异常，这里忽略，避免掩盖原始业务异常
        }
    }
}
