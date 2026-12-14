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
public class ViewServlet extends HttpServlet {

    private static final String SESSION_USER = "viewUser";
    private static final String SESSION_LANG = "viewLang";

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

    @Override
    public void init() throws ServletException {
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

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        String path = request.getServletPath();
        try {
            // /hotels/* 同时承载详情页和酒店图片，带扩展名的请求交回 Tomcat 默认 Servlet。
            if ("/hotel".equals(path) || "/hotels".equals(path)) {
                String pathInfo = request.getPathInfo();
                if (pathInfo != null && pathInfo.lastIndexOf('.') > pathInfo.lastIndexOf('/')) {
                    var staticDispatcher = getServletContext().getNamedDispatcher("default");
                    if (staticDispatcher != null) {
                        staticDispatcher.forward(request, response);
                        return;
                    }
                }
                hotelDetail(request, response);
                return;
            }
            switch (path) {
                case "/home" -> home(request, response);
                case "/login" -> loginPage(request, response);
                case "/register" -> registerPage(request, response);
                case "/book" -> book(request, response);
                case "/dashboard" -> customerDashboard(request, response);
                case "/staff" -> staffDashboard(request, response);
                case "/admin" -> adminDashboard(request, response);
                case "/about" -> simplePage(request, response, "nav.about", "about.jsp");
                case "/contact" -> simplePage(request, response, "nav.contact", "contact.jsp");
                case "/logout" -> logout(request, response);
                default -> response.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        request.setCharacterEncoding("UTF-8");
        String path = request.getServletPath();
        try {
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

    private void home(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        Messages msg = prepare(request, response, "nav.home");
        String city = trim(request.getParameter("city")).toLowerCase(Locale.ROOT);
        String keyword = trim(request.getParameter("search")).toLowerCase(Locale.ROOT);
        List<HotelDTO> all = hotelDao.findAll();
        List<HotelDTO> hotels = new ArrayList<>();
        for (HotelDTO hotel : all) {
            if (!matchesCity(hotel, city, msg) || !matchesName(hotel, keyword, msg)) {
                continue;
            }
            hotels.add(hotel);
        }
        request.setAttribute("hotels", hotels);
        request.setAttribute("cityQuery", trim(request.getParameter("city")));
        request.setAttribute("searchQuery", trim(request.getParameter("search")));
        request.setAttribute("pageTitle", msg.t("brand.name") + " | " + msg.t("nav.home"));
        request.getRequestDispatcher("/WEB-INF/views/home.jsp").forward(request, response);
    }

    private void hotelDetail(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        Messages msg = prepare(request, response, "nav.home");
        Long hotelId = parseId(request.getPathInfo() == null ? null : request.getPathInfo().replace("/", ""));
        HotelDTO hotel = null;
        List<RoomDTO> rooms = List.of();
        List<ReviewDTO> reviews = List.of();
        boolean favorite = false;
        if (hotelId != null) {
            hotel = hotelDao.findById(hotelId).orElse(null);
            if (hotel != null) {
                rooms = roomDao.findByHotelId(hotelId);
                reviews = reviewService.getReviewsByHotelId(hotelId);
                ViewUser user = viewUser(request);
                if (user != null) {
                    favorite = favoriteService.getFavoriteHotelIds(user.getEmail()).contains(hotelId);
                }
            }
        }
        request.setAttribute("hotel", hotel);
        request.setAttribute("rooms", rooms);
        request.setAttribute("reviews", reviews);
        request.setAttribute("isFavorite", favorite);
        request.setAttribute("today", LocalDate.now().toString());
        request.setAttribute("amenityHighlights", List.of(
                "High-Speed WiFi",
                "Infinity Pool Access",
                "Climate Control A/C",
                "Smart LED TV",
                "Gourmet Mini Bar",
                "Valet Parking",
                "Private Garden Access",
                "24/7 Fitness Center"));
        request.setAttribute("pageTitle", (hotel == null ? msg.t("detail.notFound")
                : msg.hotelField(hotel, "hotelName")) + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/hotel-detail.jsp").forward(request, response);
    }

    private void book(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        Messages msg = prepare(request, response, "");
        ViewUser user = viewUser(request);
        if (user == null) {
            redirectLogin(request, response);
            return;
        }
        if (!user.isCustomer() && !user.isAdmin()) {
            response.sendRedirect(request.getContextPath() + "/home");
            return;
        }
        Long requestedBookingId = parseId(request.getParameter("bookingId"));
        BookingDTO pendingBooking = null;
        if (requestedBookingId != null) {
            try {
                pendingBooking = bookingService.getBookingById(requestedBookingId);
            } catch (ApiException e) {
                pendingBooking = null;
            }
            if (pendingBooking == null
                    || !user.getEmail().equalsIgnoreCase(pendingBooking.getUserEmail())
                    || !"PENDING".equals(pendingBooking.getBookingStatus())) {
                response.sendRedirect(request.getContextPath() + "/dashboard");
                return;
            }
        }
        Long roomId = pendingBooking != null
                ? pendingBooking.getRoomId() : parseId(request.getParameter("roomId"));
        RoomDTO room = roomId == null ? null : roomDao.findById(roomId).orElse(null);
        if (room == null) {
            response.sendRedirect(request.getContextPath() + "/home");
            return;
        }
        HotelDTO hotel = hotelDao.findById(room.getHotelId()).orElse(null);
        String checkIn;
        String checkOut;
        int guests;
        if (pendingBooking != null) {
            checkIn = pendingBooking.getCheckInDate() == null ? "" : pendingBooking.getCheckInDate().toString();
            checkOut = pendingBooking.getCheckOutDate() == null ? "" : pendingBooking.getCheckOutDate().toString();
            guests = pendingBooking.getGuestCount() == null ? 1 : pendingBooking.getGuestCount();
            request.setAttribute("bookingId", pendingBooking.getBookingId());
            request.setAttribute("bookingTotal", pendingBooking.getTotalAmount());
            request.setAttribute("bookingExpired", pendingBooking.getCheckInDate() != null
                    && pendingBooking.getCheckInDate().isBefore(LocalDate.now()));
        } else {
            checkIn = validDate(request.getParameter("checkIn"));
            checkOut = validDate(request.getParameter("checkOut"));
            if (!checkIn.isEmpty() && !checkOut.isEmpty()
                    && !LocalDate.parse(checkOut).isAfter(LocalDate.parse(checkIn))) {
                checkOut = "";
            }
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
        request.setAttribute("wizardSteps", List.of("book.steps.verify", "book.steps.guest",
                "book.steps.promo", "book.steps.payment", "book.steps.scan", "book.steps.confirm"));
        request.setAttribute("pageTitle", msg.t("book.summary") + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/book.jsp").forward(request, response);
    }

    private void customerDashboard(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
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
        List<BookingDTO> bookings = bookingService.getBookingsByUserId(user.getUserId());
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
        request.setAttribute("avatarSeeds", List.of("Felix", "Aneka", "Liliana", "Jack", "Sophia", "Milo"));
        request.setAttribute("pageTitle", msg.t("customer.yourReservations") + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/customer-dashboard.jsp").forward(request, response);
    }

    private void staffDashboard(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        Messages msg = prepare(request, response, "nav.dashboard");
        ViewUser user = viewUser(request);
        if (user == null) {
            redirectLogin(request, response);
            return;
        }
        if (!user.isStaff() && !user.isAdmin()) {
            response.sendRedirect(request.getContextPath() + "/home");
            return;
        }

        boolean accessDenied = false;
        List<BookingDTO> bookings = List.of();
        HotelDTO staffHotel = null;
        if (user.isAdmin()) {
            bookings = bookingService.findAll();
        } else {
            StaffDTO staff = staffService.getAllStaff().stream()
                    .filter(s -> s.getEmail() != null && s.getEmail().equalsIgnoreCase(user.getEmail()))
                    .findFirst().orElse(null);
            if (staff == null || staff.getRole() == null
                    || !staff.getRole().toLowerCase(Locale.ROOT).contains("receptionist")) {
                accessDenied = true;
            } else {
                bookings = bookingService.findBookingsByHotelId(staff.getAssignedHotelId());
                staffHotel = hotelDao.findById(staff.getAssignedHotelId()).orElse(null);
            }
        }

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

        Map<Long, String> roomStatuses = new HashMap<>();
        for (RoomDTO room : roomDao.findAll()) {
            roomStatuses.put(room.getRoomId(), room.getRoomStatus());
        }
        LocalDate today = LocalDate.now();
        Map<Long, String> checkInBlocked = new HashMap<>();
        for (BookingDTO booking : checkInList) {
            String reason = null;
            if ("MAINTENANCE".equals(roomStatuses.get(booking.getRoomId()))) {
                reason = msg.t("staff.checkInBlockedMaintenance");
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
        request.setAttribute("checkInBlocked", checkInBlocked);
        request.setAttribute("pageTitle", msg.t("staff.title") + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/staff-dashboard.jsp").forward(request, response);
    }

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

        DashboardAnalyticsDTO analytics = analyticsService.getDashboardAnalytics();
        // 图表所需的刻度、比例和环形分段统一由 DashboardCharts 计算，便于单测。
        List<Map<String, Object>> occupancyRows =
                DashboardCharts.occupancyRows(analytics.getOccupancyRates(), msg::data);
        request.setAttribute("analytics", analytics);
        request.setAttribute("hotels", hotelDao.findAll());
        request.setAttribute("rooms", roomDao.findAll());
        request.setAttribute("staff", staffService.getAllStaff());
        request.setAttribute("promos", promotionService.getAllPromotions());
        request.setAttribute("revenuePoints", DashboardCharts.revenuePoints(analytics.getRevenueByMonth(), msg::data));
        request.setAttribute("revenueAxis", DashboardCharts.revenueAxis(analytics.getRevenueByMonth()));
        request.setAttribute("revenueTickMax", DashboardCharts.revenueTickMax(analytics.getRevenueByMonth()));
        request.setAttribute("occupancy", occupancyRows);
        request.setAttribute("occupancySegments", DashboardCharts.occupancySegments(occupancyRows));
        request.setAttribute("categories", categories());
        request.setAttribute("pageTitle", msg.t("admin.title") + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/admin-dashboard.jsp").forward(request, response);
    }

    private void simplePage(HttpServletRequest request, HttpServletResponse response,
                            String titleKey, String view) throws ServletException, IOException, SQLException {
        Messages msg = prepare(request, response, titleKey);
        request.setAttribute("pageTitle", msg.t(titleKey) + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/" + view).forward(request, response);
    }

    private void loginPage(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException, SQLException {
        Messages msg = prepare(request, response, "nav.signIn");
        if (viewUser(request) != null) {
            response.sendRedirect(request.getContextPath() + viewUser(request).getDashboardPath());
            return;
        }
        request.setAttribute("next", trim(request.getParameter("next")));
        request.setAttribute("pageTitle", msg.t("login.title") + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/login.jsp").forward(request, response);
    }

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
    private void loginSubmit(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        Messages msg = prepare(request, response, "nav.signIn");
        String email = trim(request.getParameter("email"));
        String password = request.getParameter("password");

        if (email.isEmpty() || password == null || password.isEmpty()) {
            forwardLoginError(request, response, msg, email, msg.t("login.missing"));
            return;
        }

        Optional<UserDao.UserRecord> found = userDao.findByEmail(email);
        boolean valid = false;
        if (found.isPresent()) {
            try {
                valid = BCrypt.checkpw(password, found.get().getPasswordHash());
            } catch (IllegalArgumentException ignored) {
                valid = false;
            }
        }
        if (found.isEmpty() || !valid || !found.get().isActive()) {
            // 账号不存在、密码错误、账号停用使用同一条提示，避免泄露账号状态。
            forwardLoginError(request, response, msg, email, msg.t("auth.loginFailed"));
            return;
        }

        UserDao.UserRecord user = found.get();
        createSession(request, user);

        String target;
        if ("ADMIN".equalsIgnoreCase(user.getRole())) {
            target = "/admin";
        } else if ("STAFF".equalsIgnoreCase(user.getRole())) {
            target = "/staff";
        } else {
            target = safeNext(request.getParameter("next"));
        }
        response.sendRedirect(request.getContextPath() + withFlag(target, "login"));
    }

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
    private void registerSubmit(HttpServletRequest request, HttpServletResponse response)
            throws SQLException, ServletException, IOException {
        Messages msg = prepare(request, response, "nav.registerNow");
        RegisterRequest body = new RegisterRequest();
        body.setFirstName(trim(request.getParameter("firstName")));
        body.setLastName(trim(request.getParameter("lastName")));
        body.setEmail(trim(request.getParameter("email")));
        body.setPassword(request.getParameter("password"));
        body.setPhone(trim(request.getParameter("phone")));

        Map<String, String> errors = ValidationUtil.validate(body);
        if (!errors.isEmpty()) {
            String firstError = errors.values().iterator().next();
            forwardRegisterError(request, response, msg, body, translateValidation(firstError, msg));
            return;
        }

        try {
            if (userDao.existsByEmail(body.getEmail())) {
                forwardRegisterError(request, response, msg, body, "Error: Email is already in use!");
                return;
            }
            String hash = BCrypt.hashpw(body.getPassword(), BCrypt.gensalt());
            userDao.insert(body.getFirstName(), body.getLastName(), body.getEmail(), hash, body.getPhone(), "CUSTOMER");
            Optional<UserDao.UserRecord> created = userDao.findByEmail(body.getEmail());
            if (created.isPresent()) {
                createSession(request, created.get());
            }
            response.sendRedirect(request.getContextPath() + withFlag("/home", "register"));
        } catch (SQLIntegrityConstraintViolationException e) {
            forwardRegisterError(request, response, msg, body, "Error: Email is already in use!");
        }
    }

    private void forwardRegisterError(HttpServletRequest request, HttpServletResponse response,
                                      Messages msg, RegisterRequest body, String error)
            throws ServletException, IOException {
        request.setAttribute("registerError", error);
        retainRegisterForm(request, body);
        request.setAttribute("pageTitle", msg.t("register.title") + " | " + msg.t("brand.name"));
        request.getRequestDispatcher("/WEB-INF/views/register.jsp").forward(request, response);
    }

    private void logout(HttpServletRequest request, HttpServletResponse response) throws IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        response.sendRedirect(request.getContextPath() + "/home");
    }

    private void createSession(HttpServletRequest request, UserDao.UserRecord user) {
        String accessToken = jwtUtil.generateAccessToken(user.getEmail());
        String refreshToken = jwtUtil.generateRefreshToken(user.getEmail());
        ViewUser viewUser = new ViewUser(user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(),
                user.getPhone(), user.getProfileImage(), user.getRole(), accessToken, refreshToken);
        HttpSession session = request.getSession(true);
        // 登录成功后更换会话 ID，防止会话固定攻击。
        request.changeSessionId();
        session.setAttribute(SESSION_USER, viewUser);
        session.setMaxInactiveInterval(30 * 60);
    }

    private Messages prepare(HttpServletRequest request, HttpServletResponse response, String navTitleKey)
            throws SQLException {
        String lang = resolveLang(request, response);
        Messages msg = new Messages(lang);

        request.setAttribute("ctx", request.getContextPath());
        request.setAttribute("lang", lang);
        request.setAttribute("htmlLang", "zh".equals(lang) ? "zh-CN" : "en");
        request.setAttribute("msg", msg);
        request.setAttribute("currentPath", request.getServletPath());
        request.setAttribute("navTitle", navTitleKey);

        ViewUser user = viewUser(request);
        if (user != null) {
            // 每次渲染都用数据库中的最新资料刷新会话视图，改完个人资料刷新即可见。
            Optional<UserDao.UserRecord> fresh = userDao.findByEmail(user.getEmail());
            if (fresh.isPresent()) {
                UserDao.UserRecord record = fresh.get();
                user = new ViewUser(record.getId(), record.getEmail(), record.getFirstName(),
                        record.getLastName(), record.getPhone(), record.getProfileImage(), record.getRole(),
                        user.getAccessToken(), user.getRefreshToken());
                request.getSession(true).setAttribute(SESSION_USER, user);
            }
        }
        request.setAttribute("viewUser", user);
        if (user != null) {
            List<NotificationDTO> notifications = notificationDao.findByUserId(user.getUserId());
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

    private String resolveLang(HttpServletRequest request, HttpServletResponse response) {
        String param = trim(request.getParameter("lang"));
        HttpSession session = request.getSession(true);
        if ("zh".equals(param) || "en".equals(param)) {
            session.setAttribute(SESSION_LANG, param);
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

    private ViewUser viewUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object user = session.getAttribute(SESSION_USER);
        return user instanceof ViewUser viewUser ? viewUser : null;
    }

    private void redirectLogin(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String target = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && target.startsWith(contextPath)) {
            target = target.substring(contextPath.length());
        }
        if (request.getQueryString() != null) {
            target = target + "?" + request.getQueryString();
        }
        response.sendRedirect(contextPath + "/login?next="
                + URLEncoder.encode(target, StandardCharsets.UTF_8));
    }

    private boolean matchesCity(HotelDTO hotel, String city, Messages msg) {
        if (city.isEmpty()) {
            return true;
        }
        List<String> values = List.of(nvl(hotel.getCity()), nvl(hotel.getCountry()), nvl(hotel.getCityZh()),
                nvl(hotel.getCountryZh()), msg.data(hotel.getCity()), msg.data(hotel.getCountry()));
        return values.stream().anyMatch(value -> value.toLowerCase(Locale.ROOT).contains(city));
    }

    private boolean matchesName(HotelDTO hotel, String keyword, Messages msg) {
        if (keyword.isEmpty()) {
            return true;
        }
        List<String> values = List.of(nvl(hotel.getHotelName()), nvl(hotel.getHotelNameZh()),
                msg.data(hotel.getHotelName()));
        return values.stream().anyMatch(value -> value.toLowerCase(Locale.ROOT).contains(keyword));
    }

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

    private String safeNext(String next) {
        if (next == null || next.isBlank() || !next.startsWith("/") || next.startsWith("//")) {
            return "/home";
        }
        return next;
    }

    private String withFlag(String target, String flag) {
        return target + (target.contains("?") ? "&" : "?") + flag + "=1";
    }

    private void retainRegisterForm(HttpServletRequest request, RegisterRequest body) {
        request.setAttribute("formFirstName", body.getFirstName());
        request.setAttribute("formLastName", body.getLastName());
        request.setAttribute("formEmail", body.getEmail());
        request.setAttribute("formPhone", body.getPhone());
    }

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

    private int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (Exception e) {
            return fallback;
        }
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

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

    private String nvl(String value) {
        return value == null ? "" : value;
    }
}
