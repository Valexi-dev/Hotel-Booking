package com.luxury.hotel.view;

import com.luxury.hotel.config.AppConfig;
import com.luxury.hotel.dao.HotelDao;
import com.luxury.hotel.dao.NotificationDao;
import com.luxury.hotel.dao.RoomDao;
import com.luxury.hotel.dao.UserDao;
import com.luxury.hotel.dto.BookingDTO;
import com.luxury.hotel.dto.DashboardAnalyticsDTO;
import com.luxury.hotel.dto.HotelDTO;
import com.luxury.hotel.dto.NotificationDTO;
import com.luxury.hotel.dto.PromotionDTO;
import com.luxury.hotel.dto.RegisterRequest;
import com.luxury.hotel.dto.ReviewDTO;
import com.luxury.hotel.dto.RoomDTO;
import com.luxury.hotel.dto.StaffDTO;
import com.luxury.hotel.exception.ApiException;
import com.luxury.hotel.security.JwtUtil;
import com.luxury.hotel.service.AnalyticsService;
import com.luxury.hotel.service.BookingService;
import com.luxury.hotel.service.FavoriteService;
import com.luxury.hotel.service.PromotionService;
import com.luxury.hotel.service.ReviewService;
import com.luxury.hotel.service.StaffService;
import com.luxury.hotel.util.ValidationUtil;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.mindrot.jbcrypt.BCrypt;

import javax.sql.DataSource;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * JSP 表现层的服务端控制器。
 *
 * <p>职责：把 URL 路由到对应的 JSP 视图，并用现有 DAO / Service 组装页面数据。
 * 浏览器端的下单、支付、增删改等交互仍然调用原有 REST API，这里只负责首屏
 * 渲染、登录注册表单和页面守卫（未登录跳登录页、角色不符跳回首页）。</p>
 *
 * <p>图表刻度等计算已抽到 {@link DashboardCharts}，本类只负责取数与转发。</p>
 */
// 【文件导读】这是 JSP 主站（服务端渲染页面）的“页面路由总入口”，继承 HttpServlet，在 web.xml 里注册为 viewServlet。
// 哪些地址会进来：web.xml 把 /home、/hotel/*、/hotels/*、/book、/login、/register、/dashboard、/staff、/admin、/about、/contact、/logout
// 都映射到本类；它只负责“打开页面时的首屏数据组装”，不负责 JSON 接口。
// 它和 REST 接口的分工：/api/* 下的下单、支付、取消、评价、收藏、后台增删改仍然走原来的 *Servlet（JWT 鉴权、返回 JSON），
// 本类只在浏览器地址栏访问页面时运行，把数据放进 request 属性后转发给 /WEB-INF/views/*.jsp 生成 HTML。
// 路由表（GET）：/home→home.jsp、/hotel/{id} 或 /hotels/{id}→hotel-detail.jsp、/book→book.jsp、/login→login.jsp、
// /register→register.jsp、/dashboard→customer-dashboard.jsp、/staff→staff-dashboard.jsp、/admin→admin-dashboard.jsp、
// /about→about.jsp、/contact→contact.jsp、/logout→清会话后回首页；POST 只接受 /login 和 /register 两个表单。
// 数据从哪里来：DAO（HotelDao/RoomDao/UserDao/NotificationDao）直接查表，Service（BookingService 等）做业务查询，
// AnalyticsService 汇总后台统计，DashboardCharts 把统计加工成图表数据；DataSource 连接池在启动时由 DataSourceListener 放进 ServletContext。
// 登录态怎么记：登录成功后把 ViewUser 放进 HttpSession（属性名 viewUser），同时签发一对 JWT 让前端脚本继续调 REST 接口；
// 页面守卫分三级：未登录跳 /login?next=原地址；角色不符（如顾客访问 /admin）重定向回 /home；前台员工还要校验员工表角色。
// 两个关键概念：请求转发 forward 是服务器内部把请求交给 JSP，浏览器地址栏不变、request 属性能带过去；
// 重定向 sendRedirect 是让浏览器重新请求一个新地址（302），地址栏会变、request 属性会丢，适合“操作成功后跳转”。
// 图表刻度等纯计算已抽到 DashboardCharts，本类只负责取数和转发。
// 读代码提示：类里所有实例字段只在 init() 里赋值一次，之后只读，所以多个请求同时进来不会互相踩数据；
// 每个请求自己的数据全部放在方法内的局部变量和 request 属性里。
public class ViewServlet extends HttpServlet {

    // 两个 Session 属性名常量：static final 表示全类共享、不可修改，避免各处手写字符串写错。
    // SESSION_USER：登录用户在 HttpSession 里的 key，值是 ViewUser 对象；
    // SESSION_LANG：当前界面语言（zh/en）在 Session 里的 key，由 resolveLang() 读写。
    private static final String SESSION_USER = "viewUser";
    private static final String SESSION_LANG = "viewLang";

    // 下面是一组协作对象：四个 DAO 负责单表查询，六个 Service 负责带业务规则的查询与写操作，JwtUtil 负责签发令牌。
    // 它们都是 private 实例字段，但只在 init() 里赋值一次，之后所有请求只读调用——Servlet 在容器里通常只有一个实例，
    // 多个请求会并发执行 doGet，所以不能把“某个请求的数据”存进这类字段，必须用局部变量或 request 属性。
    // 这里没有用 @WebServlet 注解，而是在 web.xml 里配置 servlet 与 url-pattern，两种方式等价。
    private HotelDao hotelDao;
    private RoomDao roomDao;
    private UserDao userDao;
    private NotificationDao notificationDao;
    private BookingService bookingService;
    private ReviewService reviewService;
    private FavoriteService favoriteService;
    private PromotionService promotionService;
    private StaffService staffService;
    private AnalyticsService analyticsService;
    private JwtUtil jwtUtil;

    // @Override 是给编译器的检查标记：表示下面这个方法重写了父类 HttpServlet 的 init()。
    // 如果方法名或参数写错，编译会直接报错，而不是悄悄变成一个新方法。
    // init() 是 Servlet 生命周期方法：Tomcat 创建本 Servlet 后、开始接请求前调用一次，用来做初始化。
    @Override
    public void init() throws ServletException {
        // ServletContext 是整个 Web 应用共享的“全局域”，启动时 DataSourceListener 把 HikariCP 连接池以 dataSource 为名放进去。
        // 这里取出来做强制类型转换；如果为 null 说明启动监听器没执行或初始化失败，直接抛 ServletException 让应用启动失败并报错，
        // 避免后面每个请求都在空指针上崩溃。
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        hotelDao = new HotelDao(dataSource);
        roomDao = new RoomDao(dataSource);
        userDao = new UserDao(dataSource);
        notificationDao = new NotificationDao(dataSource);
        bookingService = new BookingService(dataSource);
        reviewService = new ReviewService(dataSource);
        favoriteService = new FavoriteService(dataSource);
        promotionService = new PromotionService(dataSource);
        staffService = new StaffService(dataSource);
        analyticsService = new AnalyticsService(dataSource);
        jwtUtil = new JwtUtil(AppConfig.jwtSecret(), AppConfig.jwtExpirationMs(), AppConfig.jwtRefreshExpirationMs());
    }

    // doGet 处理所有页面 GET 请求（浏览器地址栏访问、点击链接、表单 method=get 搜索）。
    // 参数 request 封装了这次请求（路径、参数、Session、Cookie），response 用来输出响应（转发、重定向、错误码）。
    // 整体结构：先取 servletPath 判断是哪个页面，再进入 try 块分发；遇到 SQLException 统一包装成 ServletException 抛出，
    // 容器会按 web.xml 的 error-page 配置跳到 /WEB-INF/views/error/500.jsp 显示友好错误页。
    // getServletPath() 返回匹配到的路由部分，例如访问 /hotels/3 时是 /hotels，访问 /home 时是 /home；
    // 后面 hotelDetail 里还会用 getPathInfo() 取 /hotels 后面的那一段 /3。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        String path = request.getServletPath();
        try {
            // /hotels/* 同时承载详情页和酒店图片，带扩展名的请求交回 Tomcat 默认 Servlet。
            // 酒店详情页路由：/hotel/{id} 和 /hotels/{id} 两种写法都支持（home.jsp 的链接用 /hotels/${hotel.hotelId}）。
            // 但 web.xml 把 /hotels/* 整个目录都交给了本 Servlet，所以 /hotels/heguangli.jpg 这类酒店图片请求也会进来，
            // 下面先判断是不是带扩展名的静态文件，是就交回 Tomcat 默认 Servlet 处理，否则才当成详情页。
            if ("/hotel".equals(path) || "/hotels".equals(path)) {
                // pathInfo 是通配符 /* 之后剩下的路径，例如 /hotels/3 得到 "/3"，/hotels/heguangli.jpg 得到 "/heguangli.jpg"。
                // 用 lastIndexOf('.') > lastIndexOf('/') 判断“最后一个点号在最后一个斜杠后面”，即路径最后一段带扩展名（.jpg、.png、.webp），
                // 这样 /hotels/3 这种纯数字 id 不会被误判成静态文件。
                String pathInfo = request.getPathInfo();
                if (pathInfo != null && pathInfo.lastIndexOf('.') > pathInfo.lastIndexOf('/')) {
                    // getNamedDispatcher("default") 拿到 Tomcat 内置的默认 Servlet（专门按真实文件返回静态资源），把请求转发给它；
                    // var 是 Java 10 起的局部变量类型推断，编译器自动推断成 RequestDispatcher，只是少写类型名。
                    // forward 后必须 return，否则还会继续往下执行 hotelDetail 把图片路径当酒店 id 解析。
                    var staticDispatcher = getServletContext().getNamedDispatcher("default");
                    if (staticDispatcher != null) {
                        staticDispatcher.forward(request, response);
                        return;
                    }
                }
                hotelDetail(request, response);
                return;
            }
            // 路由分发：按 servletPath 精确匹配到对应处理方法。这里用的是 switch 的箭头写法（Java 14+），
            // 每个 case 只执行右边那一句、不会像老式冒号写法那样“贯穿”到下一个 case，也不需要写 break。
            // 公开页面：/home、/login、/register、/about、/contact、/logout；需要登录和角色守卫的页面在各自方法里判断。
            switch (path) {
                // 首页：酒店列表 + 城市/关键词搜索；/login、/register 是登录注册表单页（GET 显示表单，POST 提交在 doPost 处理）。
                case "/home" -> home(request, response);
                case "/login" -> loginPage(request, response);
                case "/register" -> registerPage(request, response);
                // 需要登录态的四个页面：/book 预订向导（顾客或管理员）、/dashboard 顾客控制台、/staff 前台工作台、/admin 管理员后台。
                // 它们都在方法内部先检查 viewUser 和角色，未登录会重定向到登录页。
                case "/book" -> book(request, response);
                case "/dashboard" -> customerDashboard(request, response);
                case "/staff" -> staffDashboard(request, response);
                case "/admin" -> adminDashboard(request, response);
                // /about 和 /contact 是纯展示页，共用 simplePage 助手：只要准备公共属性、设置标题、转发到对应 JSP 即可。
                case "/about" -> simplePage(request, response, "nav.about", "about.jsp");
                case "/contact" -> simplePage(request, response, "nav.contact", "contact.jsp");
                case "/logout" -> logout(request, response);
                // 其余未匹配的路径返回 HTTP 404，Tomcat 会按 web.xml 的 error-page 404 配置渲染 /WEB-INF/views/error/404.jsp。
                default -> response.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
        } catch (SQLException e) {
            // SQLException 是受检异常（编译期强制处理），这里不吞掉，而是包一层 ServletException 继续往上抛，
            // Servlet 容器收到后返回 500，并由 web.xml 的 500 错误页展示统一提示，日志里能看到完整堆栈。
            throw new ServletException(e);
        }
    }

    // doPost 只处理两种表单提交：POST /login（登录）和 POST /register（注册），其余路径一律返回 405 Method Not Allowed。
    // 页面里没有用 AJAX 提交登录注册，而是传统表单 post，这样即使浏览器禁用脚本也能完成登录；
    // 提交成功后统一用 sendRedirect 跳转（POST-重定向-GET 模式），刷新结果页时不会重复提交表单。
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        // 必须在第一次读取任何参数之前设置请求体编码为 UTF-8，否则中文姓名、中文搜索词按 ISO-8859-1 解码会变成乱码；
        // 对 GET 请求的参数编码由 Tomcat 的连接器配置决定，这里主要保证 POST 表单体正确解码。
        request.setCharacterEncoding("UTF-8");
        String path = request.getServletPath();
        try {
            // 按路径分发到登录或注册处理；同样把 SQLException 包装成 ServletException 交给 500 错误页。
            if ("/login".equals(path)) {
                loginSubmit(request, response);
            } else if ("/register".equals(path)) {
                registerSubmit(request, response);
            } else {
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            }
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // GET /home 首页：读取搜索参数 city（目的地）和 search（酒店名关键词），列出匹配的酒店卡片。
    // 入口：navbar 的“首页”链接、home.jsp 里的搜索表单（method=get，action 指向 /home#hotels-section）。
    // 数据：hotelDao.findAll() 查 hotels 表全部酒店 → 在内存里按条件过滤 → 放进 request 属性 hotels → 转发 home.jsp。
    // 搜索词还会原样回填到输入框（cityQuery、searchQuery），用户能看到自己刚才搜了什么。
    private void home(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        Messages msg = prepare(request, response, "nav.home");
        // 取查询参数并统一转小写，后面做“忽略大小写的包含匹配”；Locale.ROOT 避免在土耳其语等区域设置下字母 i 的大小写转换出问题。
        // trim() 是下面的私有助手：参数为 null 时返回空串，所以没传参数也不会空指针。
        String city = trim(request.getParameter("city")).toLowerCase(Locale.ROOT);
        String keyword = trim(request.getParameter("search")).toLowerCase(Locale.ROOT);
        // 先把 hotels 表所有酒店查出来，再逐个用 matchesCity / matchesName 过滤，符合的放进新的 ArrayList hotels。
        // 为什么不在 SQL 里加 WHERE：酒店数量很少（演示数据 8 家），复用现成的 findAll() 最简单，
        // 而且过滤条件要同时匹配英文、中文字段和词典翻译后的名称，放 Java 里比拼 SQL 更清晰。
        // List 是接口，ArrayList 是可增长数组实现；List<HotelDTO> 的泛型表示“这个列表里只能装 HotelDTO”。
        List<HotelDTO> all = hotelDao.findAll();
        List<HotelDTO> hotels = new ArrayList<>();
        for (HotelDTO hotel : all) {
            if (!matchesCity(hotel, city, msg) || !matchesName(hotel, keyword, msg)) {
                continue;
            }
            hotels.add(hotel);
        }
        // request 属性是“本次请求内共享的键值袋”：Servlet 放进去，转发后的 JSP 用 EL 的 ${hotels} 取出来。
        // 这里共放 4 个属性：hotels（过滤后的酒店列表）、cityQuery/searchQuery（搜索框回填值）、pageTitle（浏览器标签标题）。
        // 转发结束后 request 就销毁，所以属性只对这一次页面渲染有效。
        request.setAttribute("hotels", hotels);
        request.setAttribute("cityQuery", trim(request.getParameter("city")));
        request.setAttribute("searchQuery", trim(request.getParameter("search")));
        request.setAttribute("pageTitle", msg.t("brand.name") + " | " + msg.t("nav.home"));
        // 请求转发（forward）：服务器内部把请求交给 home.jsp 继续处理并输出 HTML，浏览器地址栏仍是 /home，request 属性原样带过去。
        // 为什么放在 /WEB-INF/views 下：WEB-INF 目录浏览器不能直接访问，只能由 Servlet 转发进入，
        // 这样用户无法绕过守卫直接打开 /WEB-INF/views/admin-dashboard.jsp。
        // 老师可能追问：forward 和 sendRedirect 有什么区别？——forward 是一次请求、服务器内部跳、地址栏不变、属性不丢；
        // sendRedirect 是 302 让浏览器再发一次新请求、地址栏改变、属性丢失，常用于登录后跳转和守卫拦截。
        request.getRequestDispatcher("/WEB-INF/views/home.jsp").forward(request, response);
    }

    // GET /hotel/{id} 与 /hotels/{id} 酒店详情页：展示酒店信息、该酒店的房型列表、住客评价、当前用户是否已收藏。
    // 入口：home.jsp 酒店卡片的「查看详情」链接 /hotels/${hotel.hotelId}。
    // 数据：hotelDao.findById（hotels 表）、roomDao.findByHotelId（rooms 表）、reviewService.getReviewsByHotelId（reviews 表），
    // 已登录时再用 favoriteService.getFavoriteHotelIds（favorites 表）判断收藏状态。
    // 房型的可订状态、收藏按钮点击、提交评价都交给页面脚本调用 REST API 完成，本方法只负责首屏渲染。
    private void hotelDetail(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        Messages msg = prepare(request, response, "nav.home");
        // 从路径取 id：/hotels/3 的 pathInfo 是 "/3"，replace 去掉斜杠得到 "3"，再交给 parseId 转成 Long。
        // 如果路径不是数字（例如 /hotels/abc）parseId 返回 null，后面 hotel 保持 null，页面仍能渲染但标题显示“未找到”，
        // 不会抛 500；这里用包装类型 Long 而不是基本类型 long，就是为了能表示“没有 id”。
        Long hotelId = parseId(request.getPathInfo() == null ? null : request.getPathInfo().replace("/", ""));
        HotelDTO hotel = null;
        List<RoomDTO> rooms = List.of();
        List<ReviewDTO> reviews = List.of();
        boolean favorite = false;
        if (hotelId != null) {
            // Optional 是“可能没有值”的容器：findById 查不到时返回 Optional.empty()，查到就包着 HotelDTO；
            // orElse(null) 表示“有值就取出来，没有就用 null”，于是 hotel 要么是真实酒店、要么是 null。
            // 只有酒店存在时才继续查房型和评价，避免对不存在的酒店做多余查询。
            hotel = hotelDao.findById(hotelId).orElse(null);
            if (hotel != null) {
                rooms = roomDao.findByHotelId(hotelId);
                reviews = reviewService.getReviewsByHotelId(hotelId);
                ViewUser user = viewUser(request);
                if (user != null) {
                    // 只有已登录用户才查收藏：收藏表 favorites 以 user_id + hotel_id 唯一关联，服务层按邮箱返回该用户收藏的酒店 id 列表，
                    // 再用 List.contains 判断当前酒店是否在列表里，结果交给页面决定爱心图标是否点亮。
                    // 未登录时 favorite 保持 false，点收藏按钮时前端会提示先登录。
                    favorite = favoriteService.getFavoriteHotelIds(user.getEmail()).contains(hotelId);
                }
            }
        }
        request.setAttribute("hotel", hotel);
        request.setAttribute("rooms", rooms);
        request.setAttribute("reviews", reviews);
        // 给 hotel-detail.jsp 准备的属性：hotel（可能为 null）、rooms（该酒店房型，空时是 List.of() 不可变空表）、
        // reviews（评价列表）、isFavorite（是否已收藏）、today（今天日期，用于入住/退房日期输入框的 min 限制）、
        // amenityHighlights（设施亮点）、pageTitle（标题）。
        request.setAttribute("isFavorite", favorite);
        request.setAttribute("today", LocalDate.now().toString());
        // List.of(...) 创建不可变列表，页面用 c:forEach 逐条渲染成“酒店设施亮点”。
        // 如实说明：这 8 条亮点（高速 WiFi、无边泳池、空调、智能电视等）是写死在页面层的展示文案，
        // 不是从 room_amenities / amenities 表查出来的；数据库里的房型设施关联表没有接入详情页的设施区块。
        request.setAttribute("amenityHighlights", List.of(
                "High-Speed WiFi",
                "Infinity Pool Access",
                "Climate Control A/C",
                "Smart LED TV",
                "Gourmet Mini Bar",
                "Valet Parking",
                "Private Garden Access",
                "24/7 Fitness Center"));
        // 浏览器标签标题：酒店存在时用当前语言下的酒店名（msg.hotelField 中文取 hotelNameZh），不存在时用“未找到”文案；
        // 后面统一拼「| 品牌名」，head.jspf 里用 <c:out value="${pageTitle}"/> 输出并自动做 HTML 转义。
        request.setAttribute("pageTitle", (hotel == null ? msg.t("detail.notFound")
                : msg.hotelField(hotel, "hotelName")) + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/hotel-detail.jsp").forward(request, response);
    }

    // GET /book 预订向导页：把房间、酒店、入住日期、人数等交给 book.jsp，页面加载后由 booking-wizard.js 接管 6 步交互。
    // 两种进入方式：① 从酒店详情页选好房间点预订，地址带 roomId、checkIn、checkOut、guests；
    // ② 从顾客控制台点「继续支付」，地址带 bookingId，此时不新建订单，而是复用那笔待支付订单。
    // 守卫：未登录 → 重定向到 /login?next=原地址；已登录但不是顾客也不是管理员（例如前台员工）→ 重定向回 /home。
    // 数据：roomDao.findById 查房间、hotelDao.findById 查所属酒店；续付时用 bookingService.getBookingById 查订单并核对归属和状态。
    // 交给谁：转发 book.jsp；后续真正下单 POST /api/bookings、校验优惠券 GET /api/promotions/verify/{code}、
    // 支付 POST /api/payments 都由浏览器脚本带着 JWT 调 REST 接口完成，本方法不直接写库。
    private void book(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        // 登录守卫：viewUser() 从 Session 取当前登录用户，取不到就调用 redirectLogin()。
        // redirectLogin 会把当前地址和查询串编码成 next 参数，重定向到 /login?next=...，登录成功后顾客会自动跳回这个预订页。
        // 这里用重定向而不是转发，是因为要换到 /login 这个地址让用户填表单，地址栏必须显示 /login。
        Messages msg = prepare(request, response, "");
        ViewUser user = viewUser(request);
        if (user == null) {
            redirectLogin(request, response);
            return;
        }
        // 角色守卫：只有顾客和管理员可以进入预订向导；前台员工（STAFF）被送回首页。
        // 没有返回 403 错误页，而是静默重定向，属于偏产品体验的处理方式；真正的权限校验仍在 REST 接口层，页面守卫只是入口控制。
        if (!user.isCustomer() && !user.isAdmin()) {
            response.sendRedirect(request.getContextPath() + "/home");
            return;
        }
        // 判断是不是“续付已有订单”：URL 带 bookingId 参数时先解析成 Long，没带或不是数字得到 null。
        Long requestedBookingId = parseId(request.getParameter("bookingId"));
        BookingDTO pendingBooking = null;
        if (requestedBookingId != null) {
            // getBookingById 查不到订单时会抛 ApiException（404，Booking not found），这里捕获后把 pendingBooking 置空，
            // 让流程继续往下走到“订单无效就回控制台”的判断，而不是让整个页面 500。
            try {
                pendingBooking = bookingService.getBookingById(requestedBookingId);
            } catch (ApiException e) {
                pendingBooking = null;
            }
            // 三个条件任一成立就重定向回 /dashboard：①订单不存在；②订单不属于当前登录用户（防止改 URL 里的 bookingId 去支付别人的订单）；
            // ③订单状态不是 PENDING（待支付）——已支付或已取消的订单不能再进入续付流程。
            // 邮箱比较用 equalsIgnoreCase 忽略大小写，因为用户输入和库里存的邮箱大小写可能不同。
            if (pendingBooking == null
                    || !user.getEmail().equalsIgnoreCase(pendingBooking.getUserEmail())
                    || !"PENDING".equals(pendingBooking.getBookingStatus())) {
                response.sendRedirect(request.getContextPath() + "/dashboard");
                return;
            }
        }
        // 确定要展示的房间 id：续付订单用订单里记录的 room_id（锁定原房间），新预订用 URL 参数 roomId；
        // 三目运算符 a ? b : c 表示条件成立取 b，否则取 c。
        Long roomId = pendingBooking != null
                ? pendingBooking.getRoomId() : parseId(request.getParameter("roomId"));
        // 按 id 查房间，查不到或没有 roomId 时 room 为 null，下面直接重定向回首页——没有房间就没法展示预订向导。
        RoomDTO room = roomId == null ? null : roomDao.findById(roomId).orElse(null);
        if (room == null) {
            response.sendRedirect(request.getContextPath() + "/home");
            return;
        }
        // 查房间所属酒店用于页面顶部展示店名和地址；极端情况下酒店被删会得到 null，JSP 里用空判断兜底。
        HotelDTO hotel = hotelDao.findById(room.getHotelId()).orElse(null);
        String checkIn;
        String checkOut;
        int guests;
        // 续付模式：入住日期、退房日期、人数都取订单里已锁定的值，页面上这三个输入框会被 disabled，避免用户改动后与订单金额不符；
        // 同时把 bookingId（订单号）、bookingTotal（订单应付总额）、bookingExpired（是否过期）交给页面脚本。
        // bookingExpired 的判断：订单的入住日期早于今天 → 已过期，book.jsp 会显示提示横幅并禁止继续支付。
        // 日期为 null 时用空串或默认 1 人兜底，避免 JSP 输出 "null"。
        if (pendingBooking != null) {
            checkIn = pendingBooking.getCheckInDate() == null ? "" : pendingBooking.getCheckInDate().toString();
            checkOut = pendingBooking.getCheckOutDate() == null ? "" : pendingBooking.getCheckOutDate().toString();
            guests = pendingBooking.getGuestCount() == null ? 1 : pendingBooking.getGuestCount();
            request.setAttribute("bookingId", pendingBooking.getBookingId());
            request.setAttribute("bookingTotal", pendingBooking.getTotalAmount());
            request.setAttribute("bookingExpired", pendingBooking.getCheckInDate() != null
                    && pendingBooking.getCheckInDate().isBefore(LocalDate.now()));
        } else {
            // 新预订模式：用 validDate 校验日期参数，只接受 yyyy-MM-dd 格式，格式不对或为空一律当空串（让用户重新选）。
            // 如果退房日期不晚于入住日期（isAfter 为 false，例如同一天或更早），就把退房清空，防止把非法区间带进页面。
            checkIn = validDate(request.getParameter("checkIn"));
            checkOut = validDate(request.getParameter("checkOut"));
            if (!checkIn.isEmpty() && !checkOut.isEmpty()
                    && !LocalDate.parse(checkOut).isAfter(LocalDate.parse(checkIn))) {
                checkOut = "";
            }
            // 人数至少 1 人；parseInt 解析失败时回退为 1。下面再把人数夹到房间容量以内：
            // 例如房间最多住 2 人但 URL 传了 5，会被压回 2，页面下拉框只会出现合法选项。
            guests = Math.max(1, parseInt(request.getParameter("guests"), 1));
            if (room.getCapacity() != null && guests > room.getCapacity()) {
                guests = Math.max(1, room.getCapacity());
            }
        }
        request.setAttribute("room", room);
        request.setAttribute("hotel", hotel);
        request.setAttribute("checkIn", checkIn);
        request.setAttribute("checkOut", checkOut);
        request.setAttribute("guests", guests);
        request.setAttribute("today", LocalDate.now().toString());
        // 给 book.jsp 准备的属性：room、hotel、checkIn、checkOut、guests、today（日期下限）、pageTitle，
        // 以及 wizardSteps——6 个文案 key，页面按顺序渲染成「核验日期 → 住客信息 → 优惠码 → 支付方式 → 支付 → 完成」进度条。
        // 续付模式下还有前面设置的 bookingId、bookingTotal、bookingExpired。
        request.setAttribute("wizardSteps", List.of("book.steps.verify", "book.steps.guest",
                "book.steps.promo", "book.steps.payment", "book.steps.scan", "book.steps.confirm"));
        request.setAttribute("pageTitle", msg.t("book.summary") + " | " + msg.t("brand.name"));
        // 转发到预订向导页面。book.jsp 把 room 对象序列化进 #room-data，把 bookingId 等写成 data-* 属性，
        // 随后加载的 booking-wizard.js 读取这些数据，负责步骤切换、优惠码校验、调用 /api/bookings 与 /api/payments 完成下单支付。
        request.getRequestDispatcher("/WEB-INF/views/book.jsp").forward(request, response);
    }

    // GET /dashboard 顾客控制台：显示“我的预订”列表、个人资料面板（改姓名/电话/头像）和通知入口。
    // 守卫：未登录跳登录页；已登录但不是 CUSTOMER（例如管理员或员工）重定向回 /home——他们有自己的 /admin、/staff。
    // 数据：bookingService.getBookingsByUserId(user.getUserId()) 查 bookings 表里属于本人的订单（按 booking_date 倒序）。
    // 额外计算：找出“待支付但入住日期已经过了”的订单 id 集合，页面据此禁用「继续支付」按钮；
    // avatarSeeds 是个人资料面板里可选头像的随机种子列表（写死的 6 个名字），由页面拼成头像 URL。
    private void customerDashboard(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        // 两级守卫：先判断有没有登录（没有就带着 next 去登录页），再判断是不是顾客（不是就回首页）。
        // 老师可能追问：为什么不在 JSP 里用 c:if 判断角色？——页面数据在转发前就要查库，若在 JSP 判断则未授权用户已经触发查询，
        // 而且直接访问 JSP 会被 /WEB-INF 拦住；把守卫放在 Servlet 里更集中、更安全。
        Messages msg = prepare(request, response, "nav.dashboard");
        ViewUser user = viewUser(request);
        if (user == null) {
            redirectLogin(request, response);
            return;
        }
        if (!user.isCustomer()) {
            response.sendRedirect(request.getContextPath() + "/home");
            return;
        }
        // 按当前登录用户的 id 查订单列表；每次只查自己的数据，不接收前端传来的 userId，避免越权看别人的订单。
        List<BookingDTO> bookings = bookingService.getBookingsByUserId(user.getUserId());
        // Set 是“不重复集合”，HashSet 按哈希存元素、判断 contains 很快；这里存的是过期待支付订单的 bookingId。
        // 遍历订单：状态是 PENDING 且入住日期早于今天（isBefore(today)）就加入集合。
        // 为什么在服务端算：JSP 的 EL 不方便做日期比较，且规则与员工端“过期不能办理入住”保持一致；
        // customer-dashboard.jsp 里用 ${expiredPendingIds.contains(booking.bookingId)} 判断某笔订单是否过期。
        Set<Long> expiredPendingIds = new HashSet<>();
        LocalDate today = LocalDate.now();
        for (BookingDTO booking : bookings) {
            if ("PENDING".equals(booking.getBookingStatus())
                    && booking.getCheckInDate() != null
                    && booking.getCheckInDate().isBefore(today)) {
                expiredPendingIds.add(booking.getBookingId());
            }
        }
        request.setAttribute("bookings", bookings);
        request.setAttribute("expiredPendingIds", expiredPendingIds);
        // 头像候选种子：个人资料面板用这 6 个名字生成一组风格统一的默认头像供用户挑选，属于写死的展示配置，不来自数据库。
        request.setAttribute("avatarSeeds", List.of("Felix", "Aneka", "Liliana", "Jack", "Sophia", "Milo"));
        request.setAttribute("pageTitle", msg.t("customer.yourReservations") + " | " + msg.t("brand.name"));
        // 转发到顾客控制台。页面上的「取消预订」按钮会调用 REST 接口 PUT /api/bookings/{id}/cancel（带 JWT），
        // 「保存资料」调用用户资料相关 REST 接口；改完刷新页面时，prepare() 会从数据库重新读取最新资料。
        request.getRequestDispatcher("/WEB-INF/views/customer-dashboard.jsp").forward(request, response);
    }

    // GET /staff 前台工作台：给前台接待员办理入住、退房，管理员也可以查看。
    // 权限分三种结果：① 管理员看全部订单；② 员工必须在 staff 表里查到本人邮箱且 role 含 "receptionist"（前台接待），
    // 才能看自己所属酒店的订单；③ 员工表里查不到人、或者角色不是前台（如厨师、保洁），把 accessDenied 设为 true，
    // 页面显示“无权访问”提示。这里员工表与 users 表通过邮箱对应（两张表没有外键）。
    // 数据处理：把 CONFIRMED（已确认待入住）放进 checkInList，把 CHECKED_IN（已入住待退房）放进 checkOutList，
    // 并记录在住房间 id 集合 occupiedRoomIds；再为每条待入住订单计算“不能办理入住”的原因放进 checkInBlocked。
    // 入口：navbar 控制台链接（员工登录后跳这里）；页面按钮通过 PUT /api/bookings/{id}/status 修改订单状态。
    private void staffDashboard(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        Messages msg = prepare(request, response, "nav.dashboard");
        ViewUser user = viewUser(request);
        if (user == null) {
            redirectLogin(request, response);
            return;
        }
        // 角色守卫：只有 STAFF 或 ADMIN 能进入，顾客被重定向回首页。
        if (!user.isStaff() && !user.isAdmin()) {
            response.sendRedirect(request.getContextPath() + "/home");
            return;
        }

        // 先给出三个默认值：accessDenied=false（默认有权限）、bookings=List.of()（不可变空列表，后面按分支替换）、
        // staffHotel=null（管理员没有所属酒店，页面不显示店名）。
        boolean accessDenied = false;
        List<BookingDTO> bookings = List.of();
        HotelDTO staffHotel = null;
        if (user.isAdmin()) {
            bookings = bookingService.findAll();
        } else {
            // 在全部员工里按邮箱找当前登录人：stream() 把列表变成流，filter 里是 lambda 表达式（s 代表每个员工），
            // 条件是邮箱非空且忽略大小写等于登录邮箱；findFirst() 取第一个匹配，orElse(null) 找不到就返回 null。
            // 接着校验岗位：role 转小写后必须包含 "receptionist"，否则视为无权限（accessDenied=true），
            // 这样厨师、保洁等员工即使有 STAFF 账号也看不到前台面板。
            StaffDTO staff = staffService.getAllStaff().stream()
                    .filter(s -> s.getEmail() != null && s.getEmail().equalsIgnoreCase(user.getEmail()))
                    .findFirst().orElse(null);
            if (staff == null || staff.getRole() == null
                    || !staff.getRole().toLowerCase(Locale.ROOT).contains("receptionist")) {
                accessDenied = true;
            } else {
                // 前台接待只查询所属酒店（staff.assigned_hotel）的订单，不能看其他分店的数据；staffHotel 用于页面顶部显示分店名称。
                // 管理员分支则是 bookingService.findAll()，即全部酒店的订单。
                bookings = bookingService.findBookingsByHotelId(staff.getAssignedHotelId());
                staffHotel = hotelDao.findById(staff.getAssignedHotelId()).orElse(null);
            }
        }

        // 把订单分成两张工作清单：状态 CONFIRMED 的进 checkInList（待办理入住），状态 CHECKED_IN 的进 checkOutList（在住、待办理退房）；
        // 同时在住订单的房间号记入 occupiedRoomIds，用来判断同一房间是否已经有客人在住。
        // PENDING、COMPLETED、CANCELLED 等其他状态不进入这两张清单。
        List<BookingDTO> checkInList = new ArrayList<>();
        List<BookingDTO> checkOutList = new ArrayList<>();
        Set<Long> occupiedRoomIds = new HashSet<>();
        for (BookingDTO booking : bookings) {
            if ("CONFIRMED".equals(booking.getBookingStatus())) {
                checkInList.add(booking);
            } else if ("CHECKED_IN".equals(booking.getBookingStatus())) {
                checkOutList.add(booking);
                occupiedRoomIds.add(booking.getRoomId());
            }
        }

        // 管理员可查看所有订单。前台只加载所属酒店的房间，接口写入时另行校验。
        List<RoomDTO> staffRooms = user.isAdmin() ? roomDao.findAll()
                : (staffHotel == null ? List.of() : roomDao.findByHotelId(staffHotel.getHotelId()));
        Map<Long, RoomDTO> staffRoomsById = new HashMap<>();
        for (RoomDTO room : staffRooms) {
            staffRoomsById.put(room.getRoomId(), room);
        }
        request.setAttribute("staffRooms", staffRooms);
        request.setAttribute("staffRoomsById", staffRoomsById);
        LocalDate today = LocalDate.now();
        // checkInBlocked 记录“哪条订单不能办入住、原因是什么”，页面用它禁用按钮并显示提示；能办的订单不在这个 Map 里。
        // 判断规则（按顺序命中第一条）：①房间房态是 MAINTENANCE（维护中）；②今天早于入住日期（还没到入住日，不能提前办）；
        // ③今天不早于退房日期（已经过了退房日，订单过期）；④同一房间已有别的 CHECKED_IN 订单（房间仍被占用，需先退房）。
        // 举例：客人预订 5 月 1 日入住、5 月 3 日退房，那么 4 月 30 日来办会被“未到入住日”拦住；
        // 5 月 1 日到 5 月 2 日可以正常办理；到 5 月 3 日当天再来就属于“已过退房日”被拦住。
        Map<Long, String> checkInBlocked = new HashMap<>();
        for (BookingDTO booking : checkInList) {
            // reason 为 null 表示可办理；下面用 if / else if 链按优先级找第一条不满足的规则，命中就赋值并停止判断。
            // 文案 key 都是 staff.checkInBlockedXxx，由 Messages 翻译成当前语言后存进 Map。
            String reason = null;
            RoomDTO room = staffRoomsById.get(booking.getRoomId());
            if (room != null && "MAINTENANCE".equals(room.getRoomStatus())) {
                reason = msg.t("staff.checkInBlockedMaintenance");
            } else if (room != null && "ADMIN".equals(room.getRoomStatusSource())
                    && "OCCUPIED".equals(room.getRoomStatus())) {
                reason = msg.t("staff.checkInBlockedAdmin");
            } else if (booking.getCheckInDate() != null && today.isBefore(booking.getCheckInDate())) {
                reason = msg.t("staff.checkInBlockedEarly");
            } else if (booking.getCheckOutDate() != null && !today.isBefore(booking.getCheckOutDate())) {
                reason = msg.t("staff.checkInBlockedExpired");
            } else if (occupiedRoomIds.contains(booking.getRoomId())) {
                reason = msg.t("staff.checkInBlockedOccupied");
            }
            if (reason != null) {
                checkInBlocked.put(booking.getBookingId(), reason);
            }
        }
        request.setAttribute("accessDenied", accessDenied);
        request.setAttribute("staffHotel", staffHotel);
        request.setAttribute("checkInList", checkInList);
        request.setAttribute("checkOutList", checkOutList);
        // 交给 staff-dashboard.jsp 的属性：accessDenied、staffHotel、checkInList、checkOutList、checkInBlocked。
        // 页面里 ${checkInBlocked[b.bookingId]} 取出不可办理的原因；办理入住/退房的按钮调用 PUT /api/bookings/{id}/status 改状态，
        // 成功后刷新页面重新计算这两张清单。
        request.setAttribute("checkInBlocked", checkInBlocked);
        request.setAttribute("pageTitle", msg.t("staff.title") + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/staff-dashboard.jsp").forward(request, response);
    }

    // GET /admin 管理员后台：概览图表 + 酒店/房型/员工/优惠券四个管理面板。
    // 守卫：未登录跳登录页；已登录但角色不是 ADMIN 一律重定向回 /home。
    // 数据：analyticsService 汇总 KPI 与图表原始数据；hotelDao/roomDao/staffService/promotionService 提供四个管理面板的列表；
    // 图表数据交给 DashboardCharts 计算；categories() 提供房型表单的分类下拉选项。
    // 交给谁：转发 admin-dashboard.jsp；新增/编辑/删除等操作由页面脚本调 REST 接口（/api/hotels、/api/rooms、/api/staff、/api/promotions）完成。
    private void adminDashboard(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        Messages msg = prepare(request, response, "nav.dashboard");
        ViewUser user = viewUser(request);
        if (user == null) {
            redirectLogin(request, response);
            return;
        }
        if (!user.isAdmin()) {
            response.sendRedirect(request.getContextPath() + "/home");
            return;
        }

        // 一次拿到概览所需的全部统计：酒店总数、房间总数、顾客总数、订单总数、已完成支付总金额、生效优惠券数、
        // 近 6 个月营收（LinkedHashMap，月份英文缩写 → 金额）和当前各房态房间数量。
        // 老师可能追问：这些数字是 SQL 算的还是 Java 算的？——总量和分月营收都是 AnalyticsService 里用 SQL 聚合或遍历支付记录算好后装进 DTO 的，
        // 本 Servlet 只做取数和转交；DashboardCharts 再做刻度、百分比、圆环分段这类纯展示计算。
        DashboardAnalyticsDTO analytics = analyticsService.getDashboardAnalytics();
        // 图表所需的刻度、比例和环形分段统一由 DashboardCharts 计算，便于单测。
        List<Map<String, Object>> occupancyRows =
                DashboardCharts.occupancyRows(analytics.getOccupancyRates(), msg::data);
        // 给 admin-dashboard.jsp 的属性分三类：analytics（KPI 卡片和图表原始数据）、
        // hotels / rooms / staff / promos（四个管理面板的表格数据，同时序列化成 JSON 供编辑弹窗回填）、
        // categories（房型分类下拉选项）、pageTitle（标题）。
        request.setAttribute("analytics", analytics);
        request.setAttribute("hotels", hotelDao.findAll());
        request.setAttribute("rooms", roomDao.findAll());
        request.setAttribute("staff", staffService.getAllStaff());
        request.setAttribute("promos", promotionService.getAllPromotions());
        // 图表加工：revenuePoints 生成折线图数据点，msg::data 是方法引用，作为翻译函数把月份名转成当前语言；
        // revenueAxis 生成自上而下的纵轴刻度行，revenueTickMax 给出纵轴上界用于把金额换算成像素高度；
        // occupancy 是入住率明细行（数量、百分比、颜色），occupancySegments 是算好的圆环虚线段参数。
        // 这些列表在 JSP 里通过 ${msg.json(...)} 变成页面内的 JSON 数据块，由 admin-dashboard.js 读取并画成 SVG。
        request.setAttribute("revenuePoints", DashboardCharts.revenuePoints(analytics.getRevenueByMonth(), msg::data));
        request.setAttribute("revenueAxis", DashboardCharts.revenueAxis(analytics.getRevenueByMonth()));
        request.setAttribute("revenueTickMax", DashboardCharts.revenueTickMax(analytics.getRevenueByMonth()));
        request.setAttribute("occupancy", occupancyRows);
        request.setAttribute("occupancySegments", DashboardCharts.occupancySegments(occupancyRows));
        request.setAttribute("categories", categories());
        request.setAttribute("pageTitle", msg.t("admin.title") + " | " + msg.t("brand.name"));
        // 转发到管理员后台页面。页面脚本 admin-dashboard.js 负责画营收折线图与入住率环图、切换五个面板、弹出实体编辑表单；
        // 表单提交仍走原有 REST 接口，提交后整页刷新重新执行本方法拿到最新统计。
        request.getRequestDispatcher("/WEB-INF/views/admin-dashboard.jsp").forward(request, response);
    }

    // /about 和 /contact 共用的简单页面方法：参数 titleKey 是导航/标题的文案 key，view 是 JSP 文件名。
    // 先 prepare() 准备公共属性，再设置 pageTitle，最后转发到 /WEB-INF/views/ 下的对应 JSP；
    // 这两个页面没有业务数据，纯静态展示，所以不需要查库。
    private void simplePage(HttpServletRequest request, HttpServletResponse response,
                            String titleKey, String view) throws ServletException, IOException, SQLException {
        Messages msg = prepare(request, response, titleKey);
        request.setAttribute("pageTitle", msg.t(titleKey) + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/" + view).forward(request, response);
    }

    // GET /login 登录页：如果已经登录，直接重定向到该角色对应的控制台（避免重复登录）；
    // 未登录则把 next 查询参数（登录后要回去的地址）放进 request 属性，login.jsp 会写进隐藏域随表单提交。
    // 页面表单 method=post、action=${ctx}/login，提交后由 doPost 转给 loginSubmit。
    private void loginPage(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException, SQLException {
        // 已登录判断用 viewUser(request)，它只读 Session 不新建；getDashboardPath() 按角色给出 /admin、/staff 或 /dashboard。
        // next 用 trim 做空安全处理，防止没传时页面输出 null。
        Messages msg = prepare(request, response, "nav.signIn");
        if (viewUser(request) != null) {
            response.sendRedirect(request.getContextPath() + viewUser(request).getDashboardPath());
            return;
        }
        request.setAttribute("next", trim(request.getParameter("next")));
        request.setAttribute("pageTitle", msg.t("login.title") + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/login.jsp").forward(request, response);
    }

    // GET /register 注册页：已登录用户同样被重定向到各自控制台；未登录则设置标题并转发 register.jsp。
    // 注册表单字段：firstName、lastName、email、password、phone，提交到 POST /register 由 registerSubmit 处理。
    private void registerPage(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException, SQLException {
        Messages msg = prepare(request, response, "nav.registerNow");
        if (viewUser(request) != null) {
            response.sendRedirect(request.getContextPath() + viewUser(request).getDashboardPath());
            return;
        }
        request.setAttribute("pageTitle", msg.t("register.title") + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/register.jsp").forward(request, response);
    }

    /**
     * 处理登录表单。校验顺序为：必填 → 账号密码 → 账号状态，任一失败都回到
     * 登录页并保留邮箱，成功后按角色跳转到对应控制台。
     */
    // POST /login 登录提交：校验顺序为「必填 → 账号密码 → 账号是否启用」，任一失败都转发回登录页并保留邮箱。
    // 密码校验用 BCrypt.checkpw（数据库存的是加盐哈希，不存明文）；账号不存在、密码错误、账号停用共用同一句失败提示，
    // 防止别人通过不同提示枚举出哪些邮箱已注册。
    // 成功后调用 createSession() 建立会话并签发 JWT，再按角色重定向：管理员去 /admin、员工去 /staff、顾客去 next 指定页面（默认 /home）。
    // 重定向地址带上 login=1，app.js 在页面加载时读到就弹一条“登录成功”的提示。
    private void loginSubmit(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        Messages msg = prepare(request, response, "nav.signIn");
        String email = trim(request.getParameter("email"));
        String password = request.getParameter("password");

        // 第一步必填校验：邮箱为空、密码为 null 或为空，直接转发回登录页并提示“请填写邮箱和密码”，同时把已填的邮箱带回去。
        // 密码不回填，属于基本的安全习惯。
        if (email.isEmpty() || password == null || password.isEmpty()) {
            forwardLoginError(request, response, msg, email, msg.t("login.missing"));
            return;
        }

        // 按邮箱查用户：返回 Optional，查到就是含 UserRecord 的盒子（里面有密码哈希、状态、角色等数据库原始字段），查不到是空盒子。
        // users.email 在 schema 里有唯一索引，所以最多一条记录。
        Optional<UserDao.UserRecord> found = userDao.findByEmail(email);
        boolean valid = false;
        if (found.isPresent()) {
            // BCrypt 是一种带随机盐的慢哈希算法：注册时把明文密码哈希后存进 users.password，登录时用 checkpw 对用户输入做同样计算再比对，
            // 服务端永远不知道原始密码。found.get() 从 Optional 里取出 UserRecord。
            // 如果数据库里存的哈希格式不合法，checkpw 会抛 IllegalArgumentException，这里捕获并当作“密码错误”处理，
            // 不会让整个登录接口 500。
            try {
                valid = BCrypt.checkpw(password, found.get().getPasswordHash());
            } catch (IllegalArgumentException ignored) {
                valid = false;
            }
        }
        // 三种失败合并成一个条件：账号不存在（Optional 为空）、密码不匹配、账号状态不是 ACTIVE（被停用）。
        // 下面统一用 auth.loginFailed 文案并回到登录页；这种“模糊提示”是安全设计，避免泄露账号是否存在或是否被停用。
        if (found.isEmpty() || !valid || !found.get().isActive()) {
            // 账号不存在、密码错误、账号停用使用同一条提示，避免泄露账号状态。
            forwardLoginError(request, response, msg, email, msg.t("auth.loginFailed"));
            return;
        }

        UserDao.UserRecord user = found.get();
        // 登录成功：把用户快照放进 Session 并签发 JWT 对（详见 createSession）。从这里开始浏览器就处于登录态。
        createSession(request, user);

        // 决定登录后去哪：管理员固定去 /admin，员工固定去 /staff（这两类不采用 next，防止被带到无关页面）；
        // 顾客去 next 参数指向的地址（例如从 /book 被拦下登录后跳回预订页），由 safeNext 校验必须是本站相对路径，默认 /home。
        // 最后用 sendRedirect 让浏览器重新发 GET 请求，这就是 POST-重定向-GET 模式，刷新页面不会重复提交登录表单。
        String target;
        if ("ADMIN".equalsIgnoreCase(user.getRole())) {
            target = "/admin";
        } else if ("STAFF".equalsIgnoreCase(user.getRole())) {
            target = "/staff";
        } else {
            target = safeNext(request.getParameter("next"));
        }
        // withFlag 在目标地址上追加 login=1（已有问号就用 & 连接）；app.js 的 DOMContentLoaded 检测到 URL 里的 login=1 就弹出登录成功提示。
        // 它是靠 URL 参数触发的，所以只要地址栏还带着 login=1，刷新页面仍会再弹一次；再点一次站内链接后参数消失就不再弹。
        response.sendRedirect(request.getContextPath() + withFlag(target, "login"));
    }

    // 登录失败的回显助手：把 loginError（错误文案）和 email（保留用户输入的邮箱）放进 request 属性，
    // 设置标题后转发回 login.jsp，页面会显示红色错误条并把邮箱填回输入框。
    // 这里用转发而不是重定向：属性只在同一次请求内有效，重定向后属性会丢，错误提示就显示不出来了。
    private void forwardLoginError(HttpServletRequest request, HttpServletResponse response,
                                   Messages msg, String email, String error)
            throws ServletException, IOException {
        request.setAttribute("loginError", error);
        request.setAttribute("email", email);
        request.setAttribute("pageTitle", msg.t("login.title") + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/login.jsp").forward(request, response);
    }

    /**
     * 处理注册表单。后端校验通过后写入 CUSTOMER 账号并直接建立会话；
     * 邮箱唯一性同时由应用层检查与数据库唯一索引兜底。
     */
    // POST /register 注册提交：把表单参数装进 RegisterRequest，复用 REST 接口同一套校验工具 ValidationUtil，
    // 通过后检查邮箱是否已注册 → 用 BCrypt 哈希密码 → 以 CUSTOMER 角色写入 users 表 → 自动登录并跳回首页。
    // 邮箱唯一性做了两层保障：应用层先查一次给出友好提示，数据库 users.email 的唯一索引做最终兜底（并发注册时防重复）。
    // 注册成功后同样用重定向（/home?register=1），app.js 读到 register=1 弹出注册成功提示。
    private void registerSubmit(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        Messages msg = prepare(request, response, "nav.registerNow");
        // RegisterRequest 是 REST 接口 /api/auth/register 也在用的请求 DTO；这里从表单参数逐个 set，
        // 没有直接用 request.getParameter 做校验，是为了让页面注册和接口注册共用 ValidationUtil 的同一套规则。
        // 密码原样取出（不 trim，密码里的空格也算密码的一部分）。
        RegisterRequest body = new RegisterRequest();
        body.setFirstName(trim(request.getParameter("firstName")));
        body.setLastName(trim(request.getParameter("lastName")));
        body.setEmail(trim(request.getParameter("email")));
        body.setPassword(request.getParameter("password"));
        body.setPhone(trim(request.getParameter("phone")));

        // 校验结果是一个有序 Map（LinkedHashMap）：「字段名 → 英文错误提示」，空 Map 表示全部通过。
        // 这里只取第一条错误（values().iterator().next()）展示给用户，用 translateValidation 在中文界面下翻成中文，
        // 然后转发回注册页并保留已填内容。具体规则：名字/姓氏/邮箱必填，邮箱格式要合法，密码 6~40 位，手机号不超过 20 位。
        Map<String, String> errors = ValidationUtil.validate(body);
        if (!errors.isEmpty()) {
            String firstError = errors.values().iterator().next();
            forwardRegisterError(request, response, msg, body, translateValidation(firstError, msg));
            return;
        }

        try {
            // 应用层重复检查：先查 users 表有没有同邮箱，有就回注册页提示邮箱已被占用。
            // 注意这条提示文案直接沿用原 REST 接口的英文原文，没有走翻译表；数据库唯一索引才是最终的防重手段。
            if (userDao.existsByEmail(body.getEmail())) {
                forwardRegisterError(request, response, msg, body, "Error: Email is already in use!");
                return;
            }
            // 密码加密：gensalt() 生成随机盐，hashpw 把明文密码加盐哈希成不可逆字符串，存进 users.password 列（varchar(255)）。
            // 数据库里永远不存明文密码；即使是数据库管理员也反推不出原密码。
            String hash = BCrypt.hashpw(body.getPassword(), BCrypt.gensalt());
            // 写库：角色写死为 "CUSTOMER"，不接受表单传入角色，防止有人伪造参数注册成 ADMIN；
            // UserDao.insert 的 SQL 同时把 status 设为 ACTIVE、created_at/updated_at 设为当前时间。
            userDao.insert(body.getFirstName(), body.getLastName(), body.getEmail(), hash, body.getPhone(), "CUSTOMER");
            // 插入后再按邮箱查一次，拿到数据库生成的自增 id 和完整记录，然后直接建立会话——注册完就是登录状态，不用再登录一次。
            // 最后重定向到首页并带 register=1 标志，由前端脚本弹出注册成功提示。
            Optional<UserDao.UserRecord> created = userDao.findByEmail(body.getEmail());
            if (created.isPresent()) {
                createSession(request, created.get());
            }
            response.sendRedirect(request.getContextPath() + withFlag("/home", "register"));
        } catch (SQLIntegrityConstraintViolationException e) {
            // 并发兜底：两个请求可能同时通过 existsByEmail 检查，后插入的那个会被数据库唯一索引（users.email 上的 UK）拒绝，
            // JDBC 抛出 SQLIntegrityConstraintViolationException，这里捕获后当作“邮箱已被占用”友好提示，而不是 500 错误页。
            forwardRegisterError(request, response, msg, body, "Error: Email is already in use!");
        }
    }

    // 注册失败回显助手：设置 registerError 错误文案，调用 retainRegisterForm 把用户填过的姓名/邮箱/电话放回 request，
    // 设置标题后转发回 register.jsp；密码不回填。转发能让这些属性在本次渲染中可用。
    private void forwardRegisterError(HttpServletRequest request, HttpServletResponse response,
                                      Messages msg, RegisterRequest body, String error)
            throws ServletException, IOException {
        request.setAttribute("registerError", error);
        retainRegisterForm(request, body);
        request.setAttribute("pageTitle", msg.t("register.title") + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/register.jsp").forward(request, response);
    }

    // GET /logout 退出登录：拿到当前会话并销毁，然后重定向回首页。
    // 注意 getSession(false) 表示“有会话就返回，没有就返回 null，不要新建”，所以未登录时点退出也不会创建多余会话。
    private void logout(HttpServletRequest request, HttpServletResponse response) throws IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            // invalidate() 让整个 Session 失效：里面的 viewUser、viewLang 等属性全部清除，浏览器手里的 JSESSIONID 也作废。
            // 页面重新渲染时 body 没有 data-user-id，app.js 会顺手清掉 localStorage 里缓存的用户与 JWT；
            // 如实说明：已经签发出去的 JWT 本身在过期前仍然有效（REST 层是无状态的），退出登录清除的是浏览器本地副本与服务端会话。
            session.invalidate();
        }
        response.sendRedirect(request.getContextPath() + "/home");
    }

    // 建立页面登录态：签发一对 JWT（访问令牌 + 刷新令牌），构造 ViewUser 快照放进 Session，并设置 30 分钟过期。
    // 为什么 Session 和 JWT 两套都有：页面路由和守卫看 Session，页面里的脚本调 REST 接口看 JWT；
    // 浏览器端的 app.js 会把 head.jspf 上 data-access-token 等属性写进 localStorage，请求 /api/* 时加 Authorization: Bearer 头。
    // 老师可能追问：Session 和 JWT 有什么区别？——Session 数据在服务器内存、靠 Cookie 里的 JSESSIONID 找回；
    // JWT 是把用户邮箱和过期时间签名后交给客户端保存，服务器不存状态，适合接口鉴权。
    private void createSession(HttpServletRequest request, UserDao.UserRecord user) {
        // JwtUtil 用同一个密钥签发两个令牌：访问令牌过期时间短（配置在 AppConfig），刷新令牌时间长，
        // 两者都把邮箱作为 subject；前端遇到 401 时会拿刷新令牌调 /api/auth/refresh 换新的访问令牌。
        String accessToken = jwtUtil.generateAccessToken(user.getEmail());
        String refreshToken = jwtUtil.generateRefreshToken(user.getEmail());
        // 把数据库记录转成页面侧快照 ViewUser：只带展示和判断需要的字段，不带密码哈希。
        // 变量名 viewUser 与 Session 属性名相同容易混淆：这里只是局部变量，真正存进 Session 是下面 setAttribute 那一步。
        // getSession(true) 表示“有会话就取，没有就新建一个”（登录前可能还没有 Session）；Session 由 Tomcat 管理，
        // 每个浏览器通过 Cookie JSESSIONID 对应自己的会话。
        ViewUser viewUser = new ViewUser(user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(),
                user.getPhone(), user.getProfileImage(), user.getRole(), accessToken, refreshToken);
        HttpSession session = request.getSession(true);
        // 会话固定攻击：攻击者先让受害者浏览器用一个已知的 JSESSIONID 访问站点，受害者登录后如果沿用这个 id，
        // 攻击者就能拿着同一个 id 冒充已登录用户；所以登录成功这一刻必须换发新的会话 id，让旧 id 立即作废。
        // 登录成功后更换会话 ID，防止会话固定攻击。
        request.changeSessionId();
        // 把 ViewUser 以 SESSION_USER（viewUser）为名存进会话，后续 viewUser(request) 就能取到；
        // setMaxInactiveInterval(30 * 60) 设置 30 分钟无操作自动过期（单位秒），与 web.xml 的 session-timeout 30 分钟一致。
        session.setAttribute(SESSION_USER, viewUser);
        session.setMaxInactiveInterval(30 * 60);
    }

    // 所有页面在转发 JSP 之前都会先调用它做“公共准备”，并返回本次请求的 Messages 供方法里继续取文案。
    // 参数 navTitleKey：当前页面在导航里的文案 key（如 nav.home、nav.dashboard），由 JSP 判断高亮哪个菜单。
    // 它做四件事：① 解析语言并创建 Messages；② 设置 ctx、lang、htmlLang、msg、currentPath、navTitle 等公共属性；
    // ③ 用数据库最新资料刷新 Session 里的登录用户并放进 request 属性 viewUser；④ 查当前用户的通知列表和未读数给导航栏铃铛用。
    private Messages prepare(HttpServletRequest request, HttpServletResponse response, String navTitleKey)
            throws SQLException {
        // 先确定语言（可能来自 URL 的 ?lang=、Session 或 Cookie），再为本次请求创建一个 Messages 实例。
        String lang = resolveLang(request, response);
        Messages msg = new Messages(lang);

        // 公共 request 属性：ctx 是应用上下文路径（部署为根应用时是空串，部署为 /hotel 时是 /hotel），JSP 里拼链接统一写 ${ctx}/home；
        // lang 是 zh/en，htmlLang 是 <html lang="zh-CN"> 或 "en"；msg 就是 Messages 对象，JSP 用 ${msg.t(...)} 调它；
        // currentPath 是当前 servletPath（如 /home），导航栏用它判断高亮；navTitle 是当前页面导航文案的 key。
        request.setAttribute("ctx", request.getContextPath());
        request.setAttribute("lang", lang);
        request.setAttribute("htmlLang", "zh".equals(lang) ? "zh-CN" : "en");
        request.setAttribute("msg", msg);
        request.setAttribute("currentPath", request.getServletPath());
        request.setAttribute("navTitle", navTitleKey);

        ViewUser user = viewUser(request);
        if (user != null) {
            // 每次渲染都用数据库中的最新资料刷新会话视图，改完个人资料刷新即可见。
            // 具体做法：拿 Session 里的邮箱再查一次 users 表，用最新字段重新 new 一个 ViewUser 替换会话里的旧快照。
            // 所以用户在控制台改了姓名或头像后（走 REST 接口改库），刷新页面就能看到新值，不用重新登录；
            // 新对象复用旧对象里的 accessToken 和 refreshToken，不重新签发令牌；如果用户已被管理员删除，fresh 为空就保留旧快照继续渲染。
            Optional<UserDao.UserRecord> fresh = userDao.findByEmail(user.getEmail());
            if (fresh.isPresent()) {
                UserDao.UserRecord record = fresh.get();
                user = new ViewUser(record.getId(), record.getEmail(), record.getFirstName(),
                        record.getLastName(), record.getPhone(), record.getProfileImage(), record.getRole(),
                        user.getAccessToken(), user.getRefreshToken());
                request.getSession(true).setAttribute(SESSION_USER, user);
            }
        }
        // 把登录用户（未登录时是 null）放进 request 属性，所有 JSP 都能用 ${viewUser != null} 判断登录态、
        // 用 ${viewUser.firstName} 取资料；navbar.jspf 的登录/未登录两套菜单就靠它切换。
        request.setAttribute("viewUser", user);
        if (user != null) {
            // 登录用户的通知列表（notifications 表按 user_id 查），放进 request 属性供导航栏下拉框展示；
            // 未登录时放空列表 List.of() 和 0L，保证 JSP 取 ${unreadCount} 不会报错。
            List<NotificationDTO> notifications = notificationDao.findByUserId(user.getUserId());
            // 统计未读数：stream() 把列表变成流，filter 保留“read_status 为 null 或 false”的通知（Boolean 用 == null 判断，避免拆箱空指针），
            // count() 得到数量。页面用它决定铃铛上的红点数字和“全部已读”按钮是否显示。
            long unread = notifications.stream()
                    .filter(n -> n.getReadStatus() == null || !n.getReadStatus())
                    .count();
            request.setAttribute("notifications", notifications);
            request.setAttribute("unreadCount", unread);
        } else {
            request.setAttribute("notifications", List.of());
            request.setAttribute("unreadCount", 0L);
        }
        return msg;
    }

    // 解析界面语言，优先级：URL 参数 ?lang=zh|en → Session 里记住的 viewLang → Cookie lux_lang → 默认 zh。
    // 如果 URL 明确传了合法语言，就同时写进 Session 和 Cookie（有效期一年，路径为应用上下文路径），这样切换语言后，
    // 后续点击不带 lang 参数的链接、甚至关掉浏览器再打开，都能保持上次选的语言。
    // Cookie 是浏览器保存的小段键值文本，每次请求会自动带给服务器，常用来记住语言、主题这类偏好。
    private String resolveLang(HttpServletRequest request, HttpServletResponse response) {
        String param = trim(request.getParameter("lang"));
        HttpSession session = request.getSession(true);
        if ("zh".equals(param) || "en".equals(param)) {
            session.setAttribute(SESSION_LANG, param);
            // 新建名为 lux_lang 的 Cookie：setPath 限定只有访问本站应用路径时才发送；
            // setMaxAge(60×60×24×365) 设置一年有效期（单位秒），正值表示持久化到磁盘，浏览器重启后仍在。
            Cookie cookie = new Cookie("lux_lang", param);
            cookie.setPath(request.getContextPath().isEmpty() ? "/" : request.getContextPath());
            cookie.setMaxAge(60 * 60 * 24 * 365);
            response.addCookie(cookie);
            return param;
        }
        Object stored = session.getAttribute(SESSION_LANG);
        if (stored != null) {
            return String.valueOf(stored);
        }
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if ("lux_lang".equals(cookie.getName())
                        && ("zh".equals(cookie.getValue()) || "en".equals(cookie.getValue()))) {
                    session.setAttribute(SESSION_LANG, cookie.getValue());
                    return cookie.getValue();
                }
            }
        }
        session.setAttribute(SESSION_LANG, "zh");
        return "zh";
    }

    // 从 Session 读取登录用户：getSession(false) 不新建会话，未登录或会话过期时返回 null；
    // session.getAttribute 取出来是 Object，用 instanceof 模式匹配确认类型是 ViewUser 才返回，否则返回 null。
    // 整个类里所有“有没有登录”的判断都调用它。
    private ViewUser viewUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object user = session.getAttribute(SESSION_USER);
        return user instanceof ViewUser viewUser ? viewUser : null;
    }

    // 未登录拦截：把用户原本想访问的地址记下来，重定向到 /login?next=原地址，登录成功后顾客会被送回原地址。
    // 原地址 = 当前请求 URI 去掉上下文路径 + 原有查询串；URLEncoder.encode 按 UTF-8 编码，防止 next 里的 ?、&、中文破坏 URL 结构。
    // 举例：未登录点 /book?roomId=3 → 跳到 /login?next=%2Fbook%3FroomId%3D3 → 登录后 safeNext 解码回 /book?roomId=3。
    private void redirectLogin(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String target = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && target.startsWith(contextPath)) {
            target = target.substring(contextPath.length());
        }
        // 如果原请求带查询参数（如 ?roomId=3），把它们拼回 next，登录后才能带着同样的参数回到原页面。
        if (request.getQueryString() != null) {
            target = target + "?" + request.getQueryString();
        }
        response.sendRedirect(contextPath + "/login?next="
                + URLEncoder.encode(target, StandardCharsets.UTF_8));
    }

    // 首页“目的地”过滤规则：city 为空表示不筛选（返回 true）；否则把酒店的 6 个候选文本都转小写，
    // 只要任意一个包含搜索词就匹配。6 个候选：英文城市、英文国家、中文城市、中文国家、词典翻译后的城市、词典翻译后的国家。
    // 为什么查这么多：用户用中文界面可能搜「上海」，英文界面可能搜 "Shanghai"，两边都能搜到同一家酒店。
    // nvl 把 null 变成空串，避免转小写时空指针；stream().anyMatch 表示“存在任意一个满足即可”。
    private boolean matchesCity(HotelDTO hotel, String city, Messages msg) {
        if (city.isEmpty()) {
            return true;
        }
        List<String> values = List.of(nvl(hotel.getCity()), nvl(hotel.getCountry()), nvl(hotel.getCityZh()),
                nvl(hotel.getCountryZh()), msg.data(hotel.getCity()), msg.data(hotel.getCountry()));
        return values.stream().anyMatch(value -> value.toLowerCase(Locale.ROOT).contains(city));
    }

    // 首页“酒店名关键词”过滤规则：keyword 为空不筛选；否则匹配英文店名、中文店名和词典翻译后的店名，
    // 同样是忽略大小写的包含匹配。首页会把 city 和 keyword 两个条件同时应用到每家酒店。
    private boolean matchesName(HotelDTO hotel, String keyword, Messages msg) {
        if (keyword.isEmpty()) {
            return true;
        }
        List<String> values = List.of(nvl(hotel.getHotelName()), nvl(hotel.getHotelNameZh()),
                msg.data(hotel.getHotelName()));
        return values.stream().anyMatch(value -> value.toLowerCase(Locale.ROOT).contains(keyword));
    }

    // 给管理员后台“新增/编辑房型”表单的分类下拉框提供 5 个选项：Standard Room、Deluxe Room、Family Suite、
    // Executive Suite、Presidential Penthouse，categoryId 依次是 1~5。
    // 如实说明：这份列表是写死在页面层的演示配置，并不是从 room_categories 表查出来的；
    // 数据库里该表有自己的自增主键和分类数据，所以严格来说这里的 id 只是与演示数据保持对应，并非动态同步。
    // 每行用 LinkedHashMap 保存，保证序列化成 JSON 后字段顺序稳定（categoryId、categoryName）。
    private List<Map<String, Object>> categories() {
        List<Map<String, Object>> rows = new ArrayList<>();
        String[] names = {"Standard Room", "Deluxe Room", "Family Suite", "Executive Suite", "Presidential Penthouse"};
        for (int i = 0; i < names.length; i++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("categoryId", i + 1);
            row.put("categoryName", names[i]);
            rows.add(row);
        }
        return rows;
    }

    // 防止开放重定向（Open Redirect）：登录后的 next 参数只允许站内相对路径。
    // 规则：null、空白、不以 "/" 开头（如 https://evil.com）、或以 "//" 开头（协议相对地址 //evil.com 会被浏览器当成外站）一律拒绝，
    // 退回默认首页 /home；其余以单个斜杠开头的路径（如 /book?roomId=3）原样放行。
    private String safeNext(String next) {
        if (next == null || next.isBlank() || !next.startsWith("/") || next.startsWith("//")) {
            return "/home";
        }
        return next;
    }

    // 在跳转地址上追加一次性提示标志：目标地址已有 "?" 就用 "&" 连接，否则用 "?"，例如 /home → /home?login=1。
    // 页面加载时 app.js 检测 URL 里的 login=1 / register=1 来弹出成功提示。
    private String withFlag(String target, String flag) {
        return target + (target.contains("?") ? "&" : "?") + flag + "=1";
    }

    // 注册失败时把用户已经填好的名字、姓氏、邮箱、电话放回 request 属性（formFirstName 等），
    // register.jsp 用它们回填输入框，减少重复输入；密码故意不回填。
    private void retainRegisterForm(HttpServletRequest request, RegisterRequest body) {
        request.setAttribute("formFirstName", body.getFirstName());
        request.setAttribute("formLastName", body.getLastName());
        request.setAttribute("formEmail", body.getEmail());
        request.setAttribute("formPhone", body.getPhone());
    }

    // 把 ValidationUtil 返回的英文校验提示翻成中文：中文界面下用 switch 表达式逐条匹配，命中就返回中文；
    // 英文界面或没匹配到的提示（如“名字不能超过 50 个字符”）原样返回英文。
    // switch 箭头写法每个分支直接返回值，不需要 break。
    private String translateValidation(String message, Messages msg) {
        if (message == null) {
            return "";
        }
        if (msg.isZh()) {
            return switch (message) {
                case "First name is required" -> "请输入名字";
                case "Last name is required" -> "请输入姓氏";
                case "Email is required" -> "请输入邮箱";
                case "Invalid email format" -> "邮箱格式不正确";
                case "Password is required" -> "请输入密码";
                case "Password must be between 6 and 40 characters" -> "密码长度需为 6 到 40 个字符";
                case "Phone number cannot exceed 20 characters" -> "手机号码不能超过 20 个字符";
                default -> message;
            };
        }
        return message;
    }

    // 把字符串安全地解析成 Long 类型的 id：null 或空白返回 null；
    // Long.parseLong 遇到非数字抛 NumberFormatException，这里捕获后返回 null，让调用方按“没有有效 id”处理而不是报错。
    // 返回包装类型 Long 而不是 long，才能用 null 表示“没有”。
    private Long parseId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // 解析整数参数，失败或为 null 时使用调用方给的默认值 fallback（例如人数默认 1），保证页面不因脏参数崩溃。
    private int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (Exception e) {
            return fallback;
        }
    }

    // 空安全去空格：参数为 null 时返回空串，否则返回去掉首尾空白后的结果；避免到处写 value == null ? "" : value.trim()。
    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    // validDate：只接受 LocalDate 标准的 ISO 日期（yyyy-MM-dd，如 2026-05-01），解析成功返回规范化字符串，
    // 空值、格式错误（如 2026/5/1、abc）都返回空串，让页面日期输入框留空由用户重新选择，不会把非法日期带进后续逻辑。
    /** 只接受真正的 ISO 日期参数，格式不对一律按空值处理。 */
    private String validDate(String value) {
        String text = trim(value);
        if (text.isEmpty()) {
            return "";
        }
        try {
            return LocalDate.parse(text).toString();
        } catch (Exception e) {
            return "";
        }
    }

    // 类似 Oracle 的 NVL 函数：null 转成空串，其余原样返回；首页过滤里用来避免对 null 调用 toLowerCase。
    private String nvl(String value) {
        return value == null ? "" : value;
    }
}
