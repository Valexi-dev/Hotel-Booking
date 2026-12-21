package com.luxury.hotel.dto;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 后台数据看板的返回对象，字段结构与原 Spring Boot 接口保持一致：
 * 既包含总量指标，也包含近 6 个月营收与当前房态分布。
 */
// 【文件导读】DashboardAnalyticsDTO 是管理员后台数据看板的统计结果，一次请求把 KPI 数字和两张图的数据都装回来。
// 数据来源：AnalyticsService.getDashboardAnalytics() 用原生 JDBC 对 hotels、rooms、users、bookings、payments、promotions 六张表做 COUNT/SUM/GROUP BY，八项统计各自查一次、各自借连接，没有包在同一个事务里，所以它们是“几乎同时”的快照而不是严格同一时刻。
// 谁在读它：① ViewServlet.adminDashboard() 调 AnalyticsService 拿到对象，放进 request 属性 analytics，转发 admin-dashboard.jsp；页面用 ${analytics.totalHotels} 等 EL 显示 KPI 卡片，把两个 Map 交给 DashboardCharts 计算折线图点位、纵轴刻度和房态环图分段；② AnalyticsServlet 的 GET /api/analytics/dashboard（仅 ADMIN）把同一个 DTO 序列化成 JSON 给接口调用方。
// 注意：Map 字段在 JSON 里会变成对象（键值对），在 JSP 里由 DashboardCharts 遍历，不是页面直接 forEach。
public class DashboardAnalyticsDTO {

    // 八个字段都是 private，没有校验注解；前六个是基本类型或 BigDecimal 的标量，后两个是 Map 集合，由 Service 的各 setter 逐个填入。
    // totalHotels：酒店总数，SQL 为 SELECT COUNT(*) FROM hotels；用 long 基本类型，默认 0 而不是 null；admin-dashboard.jsp 的 Hotels 卡片直接显示。
    // totalRooms：房间总数，SQL 为 SELECT COUNT(*) FROM rooms，不区分房态；后台 Rooms 卡片显示。
    // totalCustomers：顾客总数，只统计 users 表中 role = 'CUSTOMER' 的账号，ADMIN 和 STAFF 不计入。
    // totalBookings：订单总数，统计 bookings 全表，包含 PENDING、CONFIRMED、CHECKED_IN、COMPLETED、CANCELLED 所有状态，所以取消的订单也在里面。
    // totalRevenue：累计营收，BigDecimal，来自 SELECT SUM(amount) FROM payments WHERE payment_status = 'COMPLETED'；退款后状态变 REFUNDED 的金额不再计入，SQL SUM 没有匹配行时返回 NULL，Service 已转成 BigDecimal.ZERO；页面用 msg.money(...) 格式化成带 ¥ 的金额。
    // activePromotions：进行中活动数，SQL 为 SELECT COUNT(*) FROM promotions WHERE LOWER(status) = 'active'；只看数据库存储的 status，不看开始/结束日期，所以还没开始但 status 仍是 ACTIVE 的活动也会被算进来。
    // revenueByMonth：近 6 个月营收，Map 的键是英文月份缩写（如 Jul、Aug、Dec，从 5 个月前到本月共 6 个键，按时间从旧到新），值是当月已完成支付金额之和，类型 BigDecimal；Service 用 LinkedHashMap 先把 6 个月预填为 0，保证没有营收的月份也出现在折线图上；限制是 SQL 没按年份过滤，只按月份名归类，去年同月的历史金额可能被累加进来；消费方是 DashboardCharts.revenuePoints、revenueAxis、revenueTickMax，JSON 里是对象。
    // occupancyRates：当前房态分布，Map 的键是 rooms.room_status 的四种枚举值 AVAILABLE、BOOKED、OCCUPIED、MAINTENANCE，值是该状态的房间数量（Long）；Service 用 HashMap 先预置四个键为 0，再用 GROUP BY room_status 的结果覆盖，保证环图和图例不会缺项；消费方是 DashboardCharts.occupancyRows 和 occupancySegments。
    private long totalHotels;
    private long totalRooms;
    private long totalCustomers;
    private long totalBookings;
    private BigDecimal totalRevenue;
    private long activePromotions;
    private Map<String, BigDecimal> revenueByMonth;
    private Map<String, Long> occupancyRates;

    // 这些 getter/setter 遵守 JavaBean 命名规范：getXxx() 对应属性 xxx，setXxx(值) 写入字段；注意基本类型 long 的 getter 也必须叫 getTotalHotels 而不是 isTotalHotels，EL 和 Jackson 都按 get 前缀识别。
    // 在 JSP 里写 ${analytics.totalHotels}、${analytics.totalRevenue} 时，EL 自动调用对应 getter；在 AnalyticsServlet 里 writeJson 用 Jackson 把 getter 转成 JSON 键，Map 字段会输出成 {Jul:0, Aug:...} 和 {AVAILABLE:5, ...} 这样的 JSON 对象。
    // setter 只在 AnalyticsService 组装对象时调用，调用顺序就是八条查询的执行顺序；任何一条查询失败抛 SQLException，对象不会返回，页面跳 500 错误页。
    public long getTotalHotels() {
        return totalHotels;
    }

    public void setTotalHotels(long totalHotels) {
        this.totalHotels = totalHotels;
    }

    public long getTotalRooms() {
        return totalRooms;
    }

    public void setTotalRooms(long totalRooms) {
        this.totalRooms = totalRooms;
    }

    public long getTotalCustomers() {
        return totalCustomers;
    }

    public void setTotalCustomers(long totalCustomers) {
        this.totalCustomers = totalCustomers;
    }

    public long getTotalBookings() {
        return totalBookings;
    }

    public void setTotalBookings(long totalBookings) {
        this.totalBookings = totalBookings;
    }

    public BigDecimal getTotalRevenue() {
        return totalRevenue;
    }

    public void setTotalRevenue(BigDecimal totalRevenue) {
        this.totalRevenue = totalRevenue;
    }

    public long getActivePromotions() {
        return activePromotions;
    }

    public void setActivePromotions(long activePromotions) {
        this.activePromotions = activePromotions;
    }

    public Map<String, BigDecimal> getRevenueByMonth() {
        return revenueByMonth;
    }

    public void setRevenueByMonth(Map<String, BigDecimal> revenueByMonth) {
        this.revenueByMonth = revenueByMonth;
    }

    public Map<String, Long> getOccupancyRates() {
        return occupancyRates;
    }

    public void setOccupancyRates(Map<String, Long> occupancyRates) {
        this.occupancyRates = occupancyRates;
    }
}
