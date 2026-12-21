package com.luxury.hotel.service;

import com.luxury.hotel.dto.PromotionDTO;
import com.luxury.hotel.exception.ApiException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 优惠活动业务逻辑：管理活动的新增、修改、删除，并提供促销码校验。
 * 促销码以活动标题为准（忽略大小写），只有状态为 ACTIVE 的活动可用。
 */
// 【文件导读】PromotionService 是主站「优惠活动 / 优惠码」的业务层，管的是 promotions 表（字段：promotion_id、title、discount_percentage、start_date、end_date、status）。
// 两个使用场景：
// ① 管理端：管理员在 /admin 的「优惠券管理」面板新增、编辑、删除活动，admin-dashboard.js 调 POST /api/promotions、PUT /api/promotions/{id}、DELETE /api/promotions/{id}；
// 页面首次渲染时 ViewServlet.adminDashboard() 调 getAllPromotions() 把列表放进 request 属性 promos，admin-dashboard.jsp 用 JSTL 循环出表格，并把每条活动以 JSON 塞进 script 标签供编辑弹窗回填。
// ② 顾客端：/book 预订向导第 3 步「优惠码」，booking-wizard.js 调 GET /api/promotions/verify/{code}，本类的 verifyPromoCode 校验通过后返回活动信息，向导显示「已应用 XX% 折扣」并重算总价；
// 下单时 BookingService.createBooking 又会按促销标题查一次状态为 ACTIVE 的活动来打折。
// 数据从哪来：DataSource 连接池 + JDBC 直接读写 promotions 表；返回的 PromotionDTO 会被 Jackson 转成 JSON（管理端接口）或由 JSP 用 EL 读取（如 ${p.title}）。
// 关键业务约定：促销码就是活动标题 title，忽略大小写匹配；只有 status 为 ACTIVE 的活动可用。
// 需要如实说明的限制：活动日期是否有效，在 verifyPromoCode 里会检查，但下单时的 BookingService.findActivePromotion 只看 status 不看日期；
// 列表里的 UPCOMING/EXPIRED 是读取时按日期推导出来的展示状态，不会自动写回数据库（只有 verify 发现过期时才写回 EXPIRED）。
public class PromotionService {

    // static final 常量：所有查询共用的列清单；列表、按 id 查、校验后重查都基于它拼 SQL，保证字段顺序和 map() 的读取一致。
    private static final String SELECT_PROMOTION =
            "SELECT promotion_id, title, discount_percentage, start_date, end_date, status FROM promotions";

    // 唯一字段 dataSource：连接池，由调用方（PromotionServlet.init 或 ViewServlet.init）通过构造器注入，本类不自己创建连接池。
    private final DataSource dataSource;

    // 构造器注入：保存连接池。每个 Servlet 在 init() 里 new 一个 PromotionService 长期复用；Servlet 是单例，所以本类字段里不要保存某个请求的数据。
    public PromotionService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // 查询全部优惠活动（管理端 GET /api/promotions，Servlet 先校验 ADMIN）。
    // 返回值 List<PromotionDTO>：按 promotion_id 升序；List 是有序集合，ArrayList 是它的数组实现。
    // 每一行交给 map(rs) 转 DTO，map 里会根据今天日期把 status 推导成 UPCOMING/EXPIRED/原值，所以管理页看到的状态徽章是实时的。
    // try-with-resources 同时声明连接、PreparedStatement、ResultSet，用完自动关闭；不写分页，活动数量少，影响不大。
    public List<PromotionDTO> getAllPromotions() throws SQLException {
        List<PromotionDTO> promotions = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     SELECT_PROMOTION + " ORDER BY promotion_id");
             ResultSet rs = statement.executeQuery()) {
            // ResultSet 游标初始在第一行之前，rs.next() 每调一次下移一行，有数据返回 true；循环里 map(rs) 读取当前行并加入列表。
            while (rs.next()) {
                promotions.add(map(rs));
            }
        }
        return promotions;
    }

    // 新增优惠活动（管理端 POST /api/promotions，Servlet 校验 ADMIN 并解析请求体 PromotionDTO）。
    // 参数 dto：前端表单传的 title、discountPercentage、startDate、endDate、status（admin-dashboard.js 会把 title 转大写再提交）。
    // 返回值：插入后重新查出的 PromotionDTO，带数据库生成的 promotionId，Servlet 以 201 返回。
    // 实际限制：本方法没有校验「开始日期不能晚于结束日期」「折扣必须在 0~100 之间」「标题不能重复」——这些只靠前端表单的 required 和数字输入约束；
    // 如果绕过页面直接发请求，日期为 null 时 Date.valueOf 会抛异常变成 500，标题重复则能插入多条，之后 verify 用 LIMIT 1 只会命中其中一条。
    public PromotionDTO createPromotion(PromotionDTO dto) throws SQLException {
        // 三元运算符：status 为空时默认 ACTIVE，否则用传入值；这样直接调接口不传 status 也能创建出可用活动。
        String status = dto.getStatus() == null ? "ACTIVE" : dto.getStatus();
        // INSERT 语句里列的顺序是 discount_percentage、end_date、start_date、status、title，
        // 下面绑定时 2 号参数是 endDate、3 号是 startDate，顺序与列对应，不要按直觉把开始日绑到 2 号位。
        String sql = "INSERT INTO promotions (discount_percentage, end_date, start_date, status, title) "
                + "VALUES (?, ?, ?, ?, ?)";
        long promotionId;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            // RETURN_GENERATED_KEYS 让 MySQL 把自增主键 promotion_id 返回；executeUpdate 执行插入后再用 getGeneratedKeys 读取。
            // 所有参数都用 ? 占位并 setXxx 绑定，PreparedStatement 会转义特殊字符，防止 SQL 注入。
            statement.setBigDecimal(1, dto.getDiscountPercentage());
            statement.setDate(2, Date.valueOf(dto.getEndDate()));
            statement.setDate(3, Date.valueOf(dto.getStartDate()));
            statement.setString(4, status);
            statement.setString(5, dto.getTitle());
            statement.executeUpdate();
            // 读取自增主键：keys.next() 有下一行就取第一列，否则记 0L（正常插入都会返回主键）。
            try (ResultSet keys = statement.getGeneratedKeys()) {
                promotionId = keys.next() ? keys.getLong(1) : 0L;
            }
        }
        // 用新连接把刚插入的活动完整读回来返回；如果 promotionId 是 0 或查不到，orElseThrow 抛 SQLException 让接口返回 500。
        // 为什么要重查：让返回值带上数据库生成的 id，并且与后续查询结果格式一致。
        return findById(promotionId)
                .orElseThrow(() -> new SQLException("Created promotion could not be reloaded"));
    }

    // 修改优惠活动（管理端 PUT /api/promotions/{id}，Servlet 校验 ADMIN）。
    // 参数 promotionId 来自路径；dto 是表单内容；返回更新后重查的 PromotionDTO。
    // 步骤：先用 SELECT 1 确认活动存在，不存在抛 404（ApiException）；再 UPDATE 全部业务字段；最后重查返回。
    // 注意：更新时 status 直接取 dto.getStatus()，没有像新增那样给默认值；如果请求里不带 status，数据库 status 列 NOT NULL 会报 SQLException，最终变成 500。
    // 两条语句各自自动提交，没有包在事务里；因为只影响同一行且没有跨表联动，影响可控。
    public PromotionDTO updatePromotion(long promotionId, PromotionDTO dto) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT 1 FROM promotions WHERE promotion_id = ?")) {
                statement.setLong(1, promotionId);
                try (ResultSet rs = statement.executeQuery()) {
                    // 存在性检查：SELECT 1 只关心有没有行；rs.next() 为 false 表示这个 id 不存在，抛 404 ApiException，Servlet 转成 404 JSON。
                    if (!rs.next()) {
                        throw new ApiException(404, "Promotion not found with id: " + promotionId);
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE promotions SET discount_percentage = ?, end_date = ?, start_date = ?, "
                            + "status = ?, title = ? WHERE promotion_id = ?")) {
                statement.setBigDecimal(1, dto.getDiscountPercentage());
                statement.setDate(2, Date.valueOf(dto.getEndDate()));
                statement.setDate(3, Date.valueOf(dto.getStartDate()));
                // 第 4 个参数是 status，直接绑定请求里的值；管理端表单下拉框只提供 ACTIVE 和 EXPIRED 两个选项。
                statement.setString(4, dto.getStatus());
                statement.setString(5, dto.getTitle());
                statement.setLong(6, promotionId);
                statement.executeUpdate();
            }
        }
        return findById(promotionId)
                .orElseThrow(() -> new SQLException("Updated promotion could not be reloaded"));
    }

    // 删除优惠活动（管理端 DELETE /api/promotions/{id}）。
    // 直接执行 DELETE，executeUpdate 返回删除行数；为 0 说明 id 不存在，抛 404。
    // 成功时本方法无返回值，PromotionServlet 返回 204 No Content，admin-dashboard.js 收到后刷新页面。
    // 这是物理删除，promotions 表没有被其他表外键引用（bookings 表不记录用过哪个优惠码），删掉不会破坏历史订单。
    public void deletePromotion(long promotionId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM promotions WHERE promotion_id = ?")) {
            statement.setLong(1, promotionId);
            // executeUpdate 的返回值是受影响的行数：0 表示没有这条记录，1 表示删除成功。
            if (statement.executeUpdate() == 0) {
                throw new ApiException(404, "Promotion not found with id: " + promotionId);
            }
        }
    }

    // 校验优惠码（GET /api/promotions/verify/{code}），由 /book 预订向导第 3 步的「应用」按钮触发。
    // 参数 code：从 URL 路径取出的促销码，约定等于活动标题（忽略大小写）；向导提交前会 trim 并转大写，但本方法自己不 trim，直接带空格的 code 会查不到。
    // 返回值：校验通过返回 PromotionDTO，向导用它的 title 和 discountPercentage 显示优惠信息并重算总价。
    // 失败：活动不存在或状态不是 ACTIVE → 404；还没到开始日期 → 400；已过结束日期 → 把数据库状态改成 EXPIRED 再抛 400。
    // 页面上看到的效果：成功时绿色提示「优惠码已应用，立减 X%」，订单摘要多出一行折扣；失败时 toast 显示服务端英文提示，向导清空优惠码并恢复原价。
    // 注意权限：/api/promotions/* 在 AuthorizationRules 里要求登录且角色为 ADMIN 或 CUSTOMER，未登录直接 401，所以这个校验不是匿名公开接口。
    // 老师可能追问：为什么这里查了日期，下单时却不一定拦得住过期活动？答案见下面日期判断处和 BookingService.findActivePromotion 的说明。
    public PromotionDTO verifyPromoCode(String code) throws SQLException {
        // 按标题忽略大小写查状态为 ACTIVE 的活动：LOWER(title) = LOWER(?) 两边都转小写再比，所以不论数据库里存大写还是小写都能匹配。
        // 这里只查 promotion_id，拿到 id 后再用 findById 取完整字段；LIMIT 1 表示即使标题重复也只取一条（表里 title 没有唯一约束）。
        // status = 'ACTIVE' 是写死的条件：如果管理员把状态改成 EXPIRED，这里直接查不到，返回 404 而不是 400。
        String sql = "SELECT promotion_id FROM promotions WHERE LOWER(title) = LOWER(?) "
                + "AND status = 'ACTIVE' LIMIT 1";
        Long promotionId = null;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, code);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    promotionId = rs.getLong(1);
                }
            }
        }
        // 查不到活动（不存在、标题不匹配或状态不是 ACTIVE）统一返回 404，提示 Promo code not found or is inactive.。
        if (promotionId == null) {
            throw new ApiException(404, "Promo code not found or is inactive.");
        }
        // 用新连接重新读出完整活动信息，供后面的日期检查和最终返回使用；查不到同样按 404 处理。
        PromotionDTO promotion = findById(promotionId)
                .orElseThrow(() -> new ApiException(404, "Promo code not found or is inactive."));

        // 日期判断用服务器当天日期 LocalDate.now()，只比较年月日、不含时分秒；开始日和结束日当天都算有效（闭区间）。
        // 例子：活动 2026-12-01 到 2026-12-31，今天 2026-12-21 → 既不早于开始日也不晚于结束日，校验通过；
        // 今天 2026-11-30 → 早于开始日，400 This promotion code is not active yet.；今天 2027-01-01 → 晚于结束日，先把数据库 status 改成 EXPIRED，再 400 This promotion code has expired.。
        LocalDate today = LocalDate.now();
        // 还没开始的活动不能用：虽然数据库 status 仍是 ACTIVE，但这里按日期拦住；管理端列表里它会被 map() 显示成 UPCOMING。
        // 这里的 400 不会改数据库状态，等到了开始日期自然就能用。
        if (today.isBefore(promotion.getStartDate())) {
            throw new ApiException(400, "This promotion code is not active yet.");
        }
        // 已过结束日的处理：顺手用另一条连接把数据库 status 写成 EXPIRED（自动提交），然后抛 400。
        // 为什么要写回：让之后按 status = ACTIVE 查询的地方（包括下单时的 BookingService.findActivePromotion）也查不到它。
        // 但这是「懒清理」：只有有人拿这个码来校验时才会写回；如果过期后一直没人校验，数据库里仍是 ACTIVE，
        // 而下单时的 findActivePromotion 只查 status 不看日期，所以绕过向导直接调 POST /api/bookings 仍可能按过期活动打折。
        // 另外 BookingService 也不拦「还没开始但 status=ACTIVE」的活动；向导里先 verify 能挡住普通用户，但服务端下单接口没有复刻这段日期校验，这是当前实现的真实限制。
        if (today.isAfter(promotion.getEndDate())) {
            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement(
                         "UPDATE promotions SET status = 'EXPIRED' WHERE promotion_id = ?")) {
                statement.setLong(1, promotionId);
                statement.executeUpdate();
            }
            throw new ApiException(400, "This promotion code has expired.");
        }
        return promotion;
    }

    // 按主键查一条活动，返回 Optional<PromotionDTO>；自己借连接，try-with-resources 自动关闭。
    private Optional<PromotionDTO> findById(long promotionId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     SELECT_PROMOTION + " WHERE promotion_id = ?")) {
            statement.setLong(1, promotionId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    // 把 ResultSet 当前行转成 PromotionDTO：先读数据库存储的原始字段，status 最后单独处理。
    // java.sql.Date 转 LocalDate 时先判空再调用 toLocalDate()，虽然表里是 NOT NULL，判空属于防御写法。
    private PromotionDTO map(ResultSet rs) throws SQLException {
        PromotionDTO dto = new PromotionDTO();
        dto.setPromotionId(rs.getLong("promotion_id"));
        dto.setTitle(rs.getString("title"));
        dto.setDiscountPercentage(rs.getBigDecimal("discount_percentage"));
        Date startDate = rs.getDate("start_date");
        dto.setStartDate(startDate == null ? null : startDate.toLocalDate());
        Date endDate = rs.getDate("end_date");
        dto.setEndDate(endDate == null ? null : endDate.toLocalDate());

        // 展示状态按日期实时推导：未开始显示 UPCOMING，已过期显示 EXPIRED，
        // 其余沿用数据库中的存储值（如 ACTIVE / INACTIVE）。
        // 具体规则：开始日在今天之后 → UPCOMING；结束日在今天之前 → EXPIRED；其余沿用数据库存储值（ACTIVE/EXPIRED 等），这段推导只影响展示、不改数据库。
        // 这样管理员即使不点编辑，列表里也能看到活动已过期或未开始；admin-dashboard.jsp 用 ${p.status eq 'ACTIVE'} 决定徽章颜色，非 ACTIVE 显示红色。
        // 注意：这里只是算给页面和接口看的，数据库里的 status 没变；只有 verifyPromoCode 发现过期时会真正 UPDATE 成 EXPIRED。
        String storedStatus = rs.getString("status");
        LocalDate today = LocalDate.now();
        if (dto.getStartDate() != null && today.isBefore(dto.getStartDate())) {
            dto.setStatus("UPCOMING");
        } else if (dto.getEndDate() != null && today.isAfter(dto.getEndDate())) {
            dto.setStatus("EXPIRED");
        } else {
            dto.setStatus(storedStatus);
        }
        return dto;
    }
}
