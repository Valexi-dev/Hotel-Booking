package com.luxury.hotel.service;

import com.luxury.hotel.dto.DashboardAnalyticsDTO;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 后台数据看板的统计查询，全部通过原生 JDBC 实现。
 * 负责汇总总量指标、累计营收、近 6 个月营收趋势以及当前房态分布。
 */
// 【文件导读】AnalyticsService 是后台数据看板的统计查询类，只读不写，所有数字都来自原生 JDBC 的 COUNT / SUM / GROUP BY 查询。
// 业务入口：管理员登录后打开 /admin，ViewServlet.adminDashboard() 先调 getDashboardAnalytics() 拿到 DashboardAnalyticsDTO，
// 放进 request 属性 analytics，再交给 admin-dashboard.jsp：5 个 KPI 卡片用 ${analytics.totalHotels} 等 EL 读取，
// 营收折线图和房态环图则由 ViewServlet 把 DTO 里的两个 Map 交给 DashboardCharts 算出刻度/角度后再渲染；
// 此外 AnalyticsServlet 暴露了 GET /api/analytics/dashboard（仅 ADMIN 可访问），把同一个 DTO 序列化成 JSON，供接口调用或对照版本联调。
// 数据来源：hotels、rooms、users、bookings、payments、promotions 六张表；
// 输出：DashboardAnalyticsDTO，包含 totalHotels / totalRooms / totalCustomers / totalBookings / totalRevenue / activePromotions 六个标量，以及 revenueByMonth（近 6 个月月份→营收）和 occupancyRates（房态→房间数）两个 Map。
// 注意：八个统计各自调用一次 helper、各自从连接池借一次连接，没有包在同一个事务里，所以它们是「几乎同时」而不是严格同一时刻的快照。
public class AnalyticsService {

    // 唯一字段 dataSource：连接池，由 AnalyticsServlet.init 或 ViewServlet.init 通过构造器注入；本类不保存任何请求数据。
    private final DataSource dataSource;

    // 构造器注入：保存连接池即可，没有其他依赖。
    public AnalyticsService(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // 看板总入口：一次性组装出后台概览需要的全部统计数据。
    // 无参数；返回 DashboardAnalyticsDTO（JavaBean，字段都有 getter/setter，JSP 通过 EL 属性名取值，AnalyticsServlet 通过 Jackson 转成 JSON 键名）。
    // 每个 setXxx 调用对应一次独立查询，顺序是：酒店数、房间数、客户数、订单数、累计营收、进行中活动数、近 6 个月营收、房态分布。
    // 任何一条 SQL 出错都会抛 SQLException，Servlet 包装成 500，页面跳到错误页；正常时这些数字就是 /admin 顶部卡片与两张图的数据。
    public DashboardAnalyticsDTO getDashboardAnalytics() throws SQLException {
        DashboardAnalyticsDTO dto = new DashboardAnalyticsDTO();
        // KPI 卡片①「酒店总数」：直接数 hotels 表行数，admin-dashboard.jsp 的 Hotels 卡片显示它。
        dto.setTotalHotels(count("SELECT COUNT(*) FROM hotels"));
        // KPI②「房间总数」：数 rooms 表所有房间，不区分房态。
        dto.setTotalRooms(count("SELECT COUNT(*) FROM rooms"));
        // KPI③「客户总数」：只统计 users 表里 role = 'CUSTOMER' 的账号，管理员 ADMIN 和员工 STAFF 不计入。
        dto.setTotalCustomers(count("SELECT COUNT(*) FROM users WHERE role = 'CUSTOMER'"));
        // KPI④「订单总数」：bookings 表全部行数，包含 PENDING、CONFIRMED、CANCELLED、COMPLETED 等所有状态（取消的也算在内）。
        dto.setTotalBookings(count("SELECT COUNT(*) FROM bookings"));
        // KPI⑤「累计营收」：由 totalRevenue() 汇总已完成支付的金额，JSP 用 msg.money(...) 格式化成 ¥ 金额。
        dto.setTotalRevenue(totalRevenue());
        // 「进行中活动数」：只看数据库存储的 status 字段（忽略大小写是否为 active），不看开始/结束日期；
        // 所以一个还没开始、但 status 仍是 ACTIVE 的活动也会被算进来；数据库里 status 列是 varchar，值由管理员表单或 verifyPromoCode 写入。
        dto.setActivePromotions(count(
                "SELECT COUNT(*) FROM promotions WHERE LOWER(status) = 'active'"));
        // 近 6 个月营收趋势：Map 的键是英文月份缩写（如 Jul、Aug），值是当月已完成支付金额之和；供折线图使用。
        dto.setRevenueByMonth(revenueByMonth());
        // 当前房态分布：Map 的键是四种房态 AVAILABLE/BOOKED/OCCUPIED/MAINTENANCE，值是房间数；供入住率环图使用。
        dto.setOccupancyRates(occupancyRates());
        return dto;
    }

    // 通用计数方法：传入一条 SELECT COUNT(*) 语句，返回第一列的数字。
    // 因为 SQL 全部是本类写死的常量字符串，不包含用户输入，所以这里直接把 sql 交给 prepareStatement 是安全的；
    // COUNT(*) 聚合查询一定会返回一行（没有数据时返回 0），所以 rs.next() 必有值；rs.getLong(1) 取第一列。
    private long count(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    // 累计营收：把 payments 表里 payment_status 为 COMPLETED 的金额求和。
    // 为什么只算 COMPLETED：PENDING/FAILED 没有真正付成功，REFUNDED 已经退给客人，都不算收入；所以退款后这笔钱会从总营收里消失。
    // SQL 的 SUM 在没有匹配行时返回 NULL，而不是 0；所以 rs.getBigDecimal(1) 后要判 null，空就返回 BigDecimal.ZERO，否则页面显示金额时会空指针或空白。
    // 金额用 BigDecimal 而不是 double，避免 0.1 + 0.2 这类小数精度误差。
    private BigDecimal totalRevenue() throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT SUM(amount) FROM payments WHERE payment_status = 'COMPLETED'");
             ResultSet rs = statement.executeQuery()) {
            // 聚合查询即使没有符合条件的支付也会返回一行，只是 SUM 的结果是 NULL；所以这里先读成 BigDecimal 再判空。
            if (rs.next()) {
                BigDecimal sum = rs.getBigDecimal(1);
                return sum == null ? BigDecimal.ZERO : sum;
            }
            return BigDecimal.ZERO;
        }
    }

    // 近 6 个月营收：返回一个「英文月份缩写 → 当月营收」的有序 Map，供折线图逐点绘制。
    // 实现分两步：① 先把从 5 个月前到本月共 6 个月份以 0 预填进 LinkedHashMap（保证没有营收的月份也出现在图上，且顺序从旧到新）；
    // ② 查出所有已完成且支付时间不为空的支付记录，逐条按支付日期的月份英文缩写累加到对应键上。
    // LinkedHashMap 会保留插入顺序，所以折线图点位按时间从旧到新排列；普通 HashMap 不保证顺序。
    // 实际限制：SQL 没有加日期范围条件，只按「月份名」归类；如果去年同月也有已完成支付，它的月份缩写和今年同月相同，会被一起累加到今年的桶里。
    // 窗口只有 6 个月，不会出现两个不同年份的同名月份同时落在窗口内，所以图上不会串位，但跨年同月的历史金额会被多算进去。
    private Map<String, BigDecimal> revenueByMonth() throws SQLException {
        // Map<K,V> 是键值对集合，这里 K 是 String 月份名、V 是 BigDecimal 金额；LinkedHashMap 是保持插入顺序的实现。
        Map<String, BigDecimal> revenueByMonth = new LinkedHashMap<>();
        // YearMonth 表示「某年某月」（不含日），now() 取服务器当前年月，例如 2026-12；用它做加减月份不会像 LocalDate 那样受月底天数影响。
        YearMonth now = YearMonth.now();
        // 从 5 递减到 0，一共 6 次：now.minusMonths(5) 到 now.minusMonths(0) 即 6 个月前一直到本月。
        // 例子：今天是 2026 年 12 月 → 依次放入 Jul、Aug、Sep、Oct、Nov、Dec 六个月份，值都是 0。
        // getDisplayName(TextStyle.SHORT, Locale.ENGLISH) 取英文短月份名（Jul 而不是 7月），固定用英文是因为后面 JSP 层会按当前语言再翻译。
        for (int i = 5; i >= 0; i--) {
            String monthName = now.minusMonths(i).getMonth()
                    .getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
            revenueByMonth.put(monthName, BigDecimal.ZERO);
        }

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT payment_date, amount FROM payments WHERE payment_status = 'COMPLETED' "
                             + "AND payment_date IS NOT NULL");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                // 遍历每一笔已完成支付：paymentDate 可能为 null（SQL 里虽然过滤了 IS NOT NULL，这里再判一次属于防御），amount 为空也跳过。
                // 取出支付时间所属月份并转成英文缩写，只有在这个 Map 里（近 6 个月窗口内）才累加；更早月份的支付直接忽略。
                // BigDecimal 的加法用 add 而不是 + 号，结果仍是精确小数。
                Timestamp paymentDate = rs.getTimestamp("payment_date");
                BigDecimal amount = rs.getBigDecimal("amount");
                if (paymentDate == null || amount == null) {
                    continue;
                }
                String monthName = paymentDate.toLocalDateTime().getMonth()
                        .getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
                // containsKey 判断这个月份是否在 6 个月窗口里：不在就忽略（例如 8 个月前的支付）；
                // 在的话取出旧值 add(amount) 后放回去，形成「原值 + 本笔金额」的累计。
                if (revenueByMonth.containsKey(monthName)) {
                    revenueByMonth.put(monthName, revenueByMonth.get(monthName).add(amount));
                }
            }
        }
        return revenueByMonth;
    }

    // 当前房态分布：统计 rooms 表每个 room_status 有多少间房，返回 Map，键为房态、值为房间数量。
    // 先把四种合法房态都预置为 0，再用 GROUP BY room_status 的查询结果逐行覆盖；
    // 这样即使某种状态一间房都没有（例如没有维修中的房间），Map 里仍有这个键，环图和图例不会缺项。
    // 注意：这里用的是 HashMap，不保证保持预置顺序；而 DashboardCharts.occupancyRows 是按 Map 的遍历顺序依次分配颜色的，
    // 严格来说改成 LinkedHashMap 更能保证颜色与分类顺序稳定；实际展示时由于字符串键的哈希固定，同一 JDK 下顺序是确定的。
    private Map<String, Long> occupancyRates() throws SQLException {
        // Map<String, Long>：键是房态字符串，值是房间数量；Long 是 long 的包装类型，因为 Map 的泛型不能直接放基本类型。
        Map<String, Long> occupancyRates = new HashMap<>();
        // 预置四个键，0L 是 long 类型的 0；随后数据库查出的数量会覆盖同名键。
        occupancyRates.put("AVAILABLE", 0L);
        occupancyRates.put("BOOKED", 0L);
        occupancyRates.put("OCCUPIED", 0L);
        occupancyRates.put("MAINTENANCE", 0L);

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT room_status, COUNT(*) FROM rooms GROUP BY room_status");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                // 逐行读取 GROUP BY 的结果：第 1 列是 room_status 字符串，第 2 列是该状态的房间数。
                // rooms.room_status 是枚举类型，只会出现 AVAILABLE、BOOKED、OCCUPIED、MAINTENANCE 四种值，所以不会往 Map 里加出第五个键。
                occupancyRates.put(rs.getString(1), rs.getLong(2));
            }
        }
        return occupancyRates;
    }
}
