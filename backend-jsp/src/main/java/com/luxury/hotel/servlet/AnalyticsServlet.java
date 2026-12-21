package com.luxury.hotel.servlet;

import com.luxury.hotel.service.AnalyticsService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;

/**
 * /api/analytics/* 接口：目前提供后台看板所需的统计数据。
 * 访问权限由 JWT 授权规则限制为 ADMIN。
 */
// 【文件导读】AnalyticsServlet 是 /api/analytics/* 的入口，目前只提供一个接口：GET /api/analytics/dashboard，返回后台看板所需的统计数据 JSON。
// 调用链：浏览器脚本或对照客户端带管理员 JWT 请求 → JwtAuthFilter 解析令牌并把 AuthUser 放进 request → AuthorizationRules 检查 /api/analytics/ 只允许 ADMIN（不是管理员会被过滤器直接 403，未登录 401）→ 本 Servlet.doGet 检查 pathInfo 必须是 /dashboard → 调 AnalyticsService.getDashboardAnalytics() → writeJson 输出。
// 数据来源：AnalyticsService 用原生 JDBC 对 hotels、rooms、users、bookings、payments、promotions 六张表做 COUNT / SUM / GROUP BY；Servlet 本身不碰 SQL。
// 返回给谁：DashboardAnalyticsDTO 序列化成 JSON，字段有 totalHotels、totalRooms、totalCustomers、totalBookings、totalRevenue、activePromotions、revenueByMonth（近 6 个月营收 Map）、occupancyRates（房态分布 Map）。页面上的 /admin 后台是 ViewServlet.adminDashboard() 直接调同一个 Service 再转发 admin-dashboard.jsp 服务端渲染的；这个 JSON 接口主要给脚本调用或与 React 对照版联调。
// 和页面路由区分：/admin 是返回 HTML 的页面路由，/api/analytics/dashboard 是返回 JSON 的数据接口，两者权限都要求管理员，但页面权限由 ViewServlet 自己判断。
public class AnalyticsServlet extends BaseApiServlet {

    // analyticsService 在 init() 里创建，内部只持有连接池，每次统计查询各自借连接；Servlet 本身无请求级状态，可被多个请求并发使用。
    private AnalyticsService analyticsService;

    // init() 由 Tomcat 在第一次使用前调用一次：从 ServletContext 取连接池并 new AnalyticsService；取不到连接池就抛 ServletException，避免处理请求时才发现依赖缺失。
    @Override
    public void init() throws ServletException {
        // 连接池是 DataSourceListener 启动时放进 ServletContext 的 HikariCP 实例，这里强转成 DataSource 接口使用。
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        // 把连接池交给 AnalyticsService；后面 doGet 每次请求调用它的 getDashboardAnalytics()。
        analyticsService = new AnalyticsService(dataSource);
    }

    // doGet 处理 GET /api/analytics/*：只接受 /api/analytics/dashboard（此时 pathInfo 是 /dashboard），其它子路径一律 404 Resource not found。
    // 成功 200 返回 DashboardAnalyticsDTO 的 JSON；数据库查询失败时 Service 抛 SQLException，这里包成 ServletException 交给 BaseApiServlet 记录日志并返回 500 Internal server error。
    // 没有重写 doPost/doPut/doDelete，用 POST 等其它方法访问时父类 HttpServlet 默认返回 405；未登录或非管理员在进入本方法前就被 JwtAuthFilter 拦成 401/403。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // pathInfo 来自 web.xml 的 /api/analytics/* 映射：请求 /api/analytics/dashboard 时是 /dashboard，请求 /api/analytics 时是 null。
        String path = request.getPathInfo();
        // path 为 null（请求 /api/analytics）或不等于 /dashboard（例如 /api/analytics/foo）都返回 404 {message: Resource not found}，和 BaseApiServlet.writeError 的格式一致。
        if (path == null || !path.equals("/dashboard")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        try {
            // 200 输出统计 JSON。其中 totalRevenue 是 BigDecimal，会写成 JSON 数字；revenueByMonth 的键是英文月份缩写（Jul、Aug 等），occupancyRates 的键是 AVAILABLE/BOOKED/OCCUPIED/MAINTENANCE。八个统计各自一条查询，不是严格同一时刻的快照，页面看到的是「几乎同时」的数据。
            writeJson(response, HttpServletResponse.SC_OK, analyticsService.getDashboardAnalytics());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }
}
