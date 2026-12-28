package com.luxury.hotel.servlet;

import com.luxury.hotel.dto.BookingDTO;
import com.luxury.hotel.dto.BookingRequest;
import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.service.BookingService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * /api/bookings/* 接口：预订的查询、创建、状态流转与取消。
 * 权限约定：/my 只返回当前登录用户自己的订单；列表与改状态需要 ADMIN 或 STAFF；
 * 客户只能为自己的账号下单与取消。
 */
// 【文件导读】BookingServlet 是 /api/bookings/* 的 REST 入口，负责预订的查询、下单、改状态和取消；它自己不写 SQL，做路径解析和参数/权限初筛后把业务交给 BookingService，Service 再用 JDBC 读写 bookings、rooms、users、notifications 等表。
// 路由总表（下面的路径都是去掉 /api/bookings 后剩下的 pathInfo）：
// GET /api/bookings（或 /api/bookings/）→ 全部订单，仅 ADMIN 或前台接待 STAFF，返回 BookingDTO 列表；
// GET /api/bookings/my → 当前登录用户自己的订单，需登录，按下单时间倒序；
// GET /api/bookings/check?roomId=&checkIn=&checkOut=&guests= → 单间房是否可订，公开只读，返回 true/false；
// GET /api/bookings/availability?hotelId=&checkIn=&checkOut=&guests= → 某酒店所有房间在区间内能否预订，公开只读，返回 HotelAvailabilityDTO；
// GET /api/bookings/{id} → 按订单号查一笔订单，需登录；
// POST /api/bookings → 创建 PENDING 订单，需登录，管理员可替任意用户下单，其他人只能给自己下单，成功 201；
// PUT /api/bookings/{id}/status → 改订单状态（如 CHECKED_IN 入住、COMPLETED 退房、CANCELLED 取消），仅 ADMIN/STAFF，成功 200；
// PUT /api/bookings/{id}/cancel → 用户取消自己的订单，需登录且是下单本人，成功 200。
// 调用方：hotel-detail.jsp 的「查询空房」表单调 /availability；book.jsp 预订向导的 booking-wizard.js 先 POST /api/bookings 建单再 POST /api/payments 支付；staff-dashboard.jsp 的办理入住/退房按钮调 PUT /{id}/status；customer-dashboard.jsp 的「取消预订」按钮调 PUT /{id}/cancel。
// 返回给谁：全部是 JSON（BookingDTO、List<BookingDTO>、HotelAvailabilityDTO 或 true/false），由 LUX.api 解析；失败时 HTTP 状态是 400/401/403/404，message 由页面 toast 展示。
// 注意与页面路由区分：/dashboard、/staff、/book 这些是 ViewServlet 转发的 JSP 页面；本类是浏览器脚本在页面内部异步调用的数据接口。
public class BookingServlet extends BaseApiServlet {

    // bookingService 在 init() 里创建，之后所有请求共用；Service 内部持有连接池，每个业务方法自己借连接、开事务、关连接，所以 Servlet 本身不需要保存数据库连接。
    private BookingService bookingService;

    // init() 在 Tomcat 创建 BookingServlet 后、处理第一个请求前调用一次；它从 ServletContext 拿连接池并构造 BookingService。若连接池为 null 抛 ServletException，让部署阶段就失败，而不是等用户下单时才报空指针。
    @Override
    public void init() throws ServletException {
        // dataSource 来自 DataSourceListener 启动时放进 ServletContext 的 HikariCP 连接池；强转成 DataSource 接口后交给 Service，Service 只依赖接口，不关心底层是 Hikari 还是别的连接池。
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        // 构造 BookingService，它内部会创建通知 DAO 等依赖并把连接池存为字段；BookingServlet 只负责 HTTP 层的路径解析、权限初筛和 JSON 读写。
        bookingService = new BookingService(dataSource);
    }

    // doGet 处理所有 GET /api/bookings/* 请求。先看 pathInfo 分五条路线：根路径查全部（要 ADMIN/STAFF）、/my 查自己、/check 单房可订、/availability 酒店批量可订、其余按 /{id} 查单笔订单。
    // 为什么要按 pathInfo 手写 if 链：Servlet 没有 Spring 的 @GetMapping 注解路由，一个通配映射 /api/bookings/* 只能自己拆路径；if 的顺序也决定了优先级，固定词 /my、/check、/availability 必须先判断，否则会被当成订单号。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // pathInfo 例子：请求 /api/bookings/5 时 path 是 /5；请求 /api/bookings/my 时是 /my；请求 /api/bookings 时 Tomcat 给 null，请求 /api/bookings/ 时是 /。
        // 后面 parseSingleId 会把 /5 拆成数字 5，把 /abc 或 /1/2 判为非法并返回 400。
        String path = request.getPathInfo();
        // 根路径 GET /api/bookings 或 /api/bookings/：只有管理员和员工能看全部订单，先调 requireStaffOrAdmin 做身份与角色检查。
        // 成功时 200 返回 List<BookingDTO> 的 JSON 数组；BookingService.getAllBookingsForUser 还会细分：ADMIN 看所有酒店订单；STAFF 必须是 staff 表里有档案且岗位含 receptionist 的接待员，只看自己 assigned_hotel 的订单，否则抛 ApiException 403。
        if (path == null || path.equals("/")) {
            // requireStaffOrAdmin 返回 boolean：检查通过返回 true 继续；不通过时它已经写好 401 或 403 的 JSON 并返回 false，这里必须 return，避免继续往 response 写内容。
            if (!requireStaffOrAdmin(request, response)) {
                return;
            }
            try {
                writeJson(response, HttpServletResponse.SC_OK,
                        // 200 输出订单数组，每个元素字段来自 BookingDTO 的 getter：bookingId、userId、userEmail、userName、roomId、roomNumber、hotelName、hotelNameZh、hotelId、checkInDate、checkOutDate、guestCount、totalAmount、bookingDate、bookingStatus 等。
                        // SQL 出错抛 SQLException，包成 ServletException 交给 BaseApiServlet 变 500；业务失败（例如 STAFF 不是接待员）由 Service 抛 ApiException，基类转成对应 403 JSON。
                        bookingService.getAllBookingsForUser(authUser(request)));
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        // GET /api/bookings/my：查当前登录用户自己的订单。先取 authUser，null 返回 401（虽然过滤器通常已经拦住未登录，但接口这里仍要自己判断）。
        // 成功 200 返回 List<BookingDTO>，按 booking_date 倒序（最新订单在前）；Service 用 PreparedStatement 把 authUser.getId() 绑到 WHERE b.user_id = ?，只返回本人订单。
        // 页面上的「我的预订」卡片其实是 ViewServlet /dashboard 服务端渲染的，它直接调 Service；这个 /my 接口主要给脚本或对照客户端用，两者查的是同一个方法 getBookingsByUserId。
        if (path.equals("/my")) {
            // 取当前登录用户；null 返回 401 Unauthorized。authUser 是 JwtAuthFilter 根据 Bearer 令牌查库后放进 request 属性的，前端无法通过改请求体伪造。
            AuthUser authUser = authUser(request);
            if (authUser == null) {
                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
                return;
            }
            try {
                // 200 响应是当前用户的订单数组；如果该用户没有订单，Service 返回空数组 [] 而不是 null，前端可以放心遍历。
                writeJson(response, HttpServletResponse.SC_OK,
                        bookingService.getBookingsByUserId(authUser.getId()));
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        // GET /api/bookings/check：单间房可订预检，AuthorizationRules 把它列为公开 GET（未登录也能查），参数走 URL 查询串：roomId、checkIn、checkOut 必填，guests 可选（默认 1）。具体解析和校验在 checkAvailability 方法里。
        if (path.equals("/check")) {
            checkAvailability(request, response);
            return;
        }
        // GET /api/bookings/availability：某酒店批量可订查询，同样是公开 GET。hotel-detail.jsp 的空房表单把 hotelId、checkIn、checkOut、guests 拼到 URL 上，用 LUX.api('GET', query) 调用；返回的 rooms 数组和 availableRooms 用来更新每间房的标签与预订按钮。
        if (path.equals("/availability")) {
            checkHotelAvailability(request, response);
            return;
        }
        // 剩下的路径都当作订单号 /{id} 处理。parseSingleId 只接受恰好一段（例如 /5），/、/a/b 或非数字都返回 null，这里转成 400 Invalid booking id。
        // 注意顺序：如果先做这一步，/my、/check 这些固定词就会被 parseSingleId 判成非法订单号，所以固定路由必须写在前面。
        Long bookingId = parseSingleId(path);
        if (bookingId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid booking id");
            return;
        }
        try {
            // 查到就 200 返回单个 BookingDTO；Service 的 getBookingById 查不到会抛 ApiException 404（Booking not found with id: 数字），由基类转成 404 JSON。
            // 如实说明：这个接口在 Servlet 和 Service 里都没有校验订单是否属于当前用户，只要求已登录；真正做归属校验的是 /my 和 /cancel 接口。如果答辩被问数据隔离，可以说明这是当前实现的边界。
            writeJson(response, HttpServletResponse.SC_OK, bookingService.getBookingById(bookingId));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // doPost 处理 POST /api/bookings 创建订单。流程：路径必须是根路径 → 必须登录 → 解析 JSON 请求体 → 字段校验 → 归属校验（管理员可替任意用户，其他人只能 userId 等于自己的 id）→ 调 bookingService.createBooking 写库 → 返回 201 和 BookingDTO。
    // 为什么权限判断放在 Servlet：createBooking 只管业务规则（房间、日期、金额），不关心调用者是谁；把「谁能替谁下单」放在接口层，Service 就可以被管理员页面或其它入口安全复用。
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // POST 只接受 /api/bookings（path 为 null）或 /api/bookings/（path 为 /）；像 POST /api/bookings/5 这样的路径没有定义动作，直接 404 Resource not found。
        if (path != null && !path.equals("/")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // 取当前登录用户；null 返回 401。登录检查之后，下面还要做归属校验：只有 ADMIN，或者请求体里的 userId 等于当前用户 id 的人才能下单。
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        // 把请求体 JSON 读成 BookingRequest，字段包括 userId、roomId、checkInDate、checkOutDate、guestCount、promoCode；日期格式是 ISO 的 yyyy-MM-dd（例如 2026-12-06），由 JsonUtil 里注册的 JavaTimeModule 解析成 LocalDate。
        BookingRequest body = readJson(request, BookingRequest.class);
        // 请求体字面量为 null 时返回 400 Validation Failed，errors 是 {request: Request body is required}。
        if (body == null) {
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        // 调用本类的 validate(body) 做字段级校验：userId/roomId/checkInDate/checkOutDate/guestCount 必填，入住日不能早于今天，离店日必须晚于入住日，人数至少 1；错误按字段收集到 Map。
        // 有错误就 400 Validation Failed 和 errors 明细；通过后还会进入 Service 做房间容量、维修状态、日期冲突、优惠码等业务校验，那一步失败是 400/404 的简单 {message} JSON。
        Map<String, String> errors = validate(body);
        if (!errors.isEmpty()) {
            writeValidationError(response, errors);
            return;
        }
        // 归属校验：ADMIN 可以替任意 userId 下单（例如后台代客下单）；其他角色（CUSTOMER 和 STAFF）的 authUser.getId() 必须等于请求体里的 userId，否则 403 和 You can only create bookings for your own account.
        // 这里用 Long 对象的 equals 比较而不是 ==：id 是包装类型 Long，== 比的是对象引用，数值超过 127 或不是同一对象时会误判。
        // 例：用户 id=25 的顾客把请求体改成 userId=30 想替别人订房 → 403，订单不会写入。
        if (!"ADMIN".equalsIgnoreCase(authUser.getRole())
                && !authUser.getId().equals(body.getUserId())) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    "You can only create bookings for your own account.");
            return;
        }
        try {
            // 创建成功返回 201 Created 和完整的 BookingDTO（含数据库生成的 bookingId、bookingDate、服务端计算的 totalAmount）。booking-wizard.js 收到后把 bookingId 记到地址栏，接着用 totalAmount 调 POST /api/payments 支付。
            // Service 内部可能抛 ApiException：404 房间不存在/用户不存在/优惠码无效，400 房间维修中/人数超过容量/所选日期已被预订；SQL 异常包成 ServletException 变成 500。
            writeJson(response, HttpServletResponse.SC_CREATED, bookingService.createBooking(body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // doPut 处理 PUT /api/bookings/*，目前只有两个动作：/{id}/status 改状态（ADMIN/STAFF）和 /{id}/cancel 取消（订单本人）。PUT 在这里表示「更新已有资源」，两者都返回更新后的订单 JSON。
    // 路径解析方式：把 /12/status 去掉开头斜杠后按 / 拆成两段，第一段是订单号，第二段是动作名；段数不对或动作不认识就 404，订单号不是数字就 400。
    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // path 为 null（请求 /api/bookings）或长度小于 2（请求 /api/bookings/）都凑不出「订单号/动作」两段，直接 404。
        if (path == null || path.length() < 2) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // substring(1) 去掉 pathInfo 开头的 /，再用 split("/") 按斜杠切成字符串数组 String[]。例如 /12/status → [12, status]；/12/status/extra → 三段，会被下面的长度判断拒绝。
        // String[] 是定长数组，segments[0] 是第一段，segments[1] 是第二段。
        String[] segments = path.substring(1).split("/");
        // 必须恰好两段：/{id}/{action}；多一段或少一段都返回 404 Resource not found。
        if (segments.length != 2) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // 把第一段解析成 Long 订单号；parseId 遇到非数字（例如 /abc/status）返回 null，这里转成 400 Invalid booking id。
        Long bookingId = parseId(segments[0]);
        // 订单号非法返回 400 Invalid booking id，不会去查数据库。
        if (bookingId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid booking id");
            return;
        }
        // PUT /api/bookings/{id}/status：修改订单状态。调用方是 staff-dashboard.jsp 的办理入住/退房按钮，请求体 JSON 是 {status: CHECKED_IN} 或 {status: COMPLETED}，管理员也可以传 CANCELLED 等合法状态。
        // 权限：必须是 ADMIN 或 STAFF（requireStaffOrAdmin），否则 401/403；普通顾客改状态走 /cancel，不能直接调这里。
        // 成功 200 返回更新后的 BookingDTO；失败：401/403、400 缺少 status（空响应体）、400 状态非法或流转不允许（ApiException）、404 订单不存在、500 数据库异常。
        if (segments[1].equals("status")) {
            // 先做角色检查；不通过时 requireStaffOrAdmin 已写好 401/403 响应并返回 false，这里直接 return。
            if (!requireStaffOrAdmin(request, response)) {
                return;
            }
            // 因为请求体结构很简单，这里没有专门建 DTO，而是直接用 Jackson 读成 Map.class。Map<?, ?> 里的两个问号是通配符泛型，表示键和值的类型不确定，所以取出后是 Object，需要 toString() 再交给 Service。
            // 边界情况：如果请求体不是合法 JSON（包括空请求体），readJson 会抛 IOException，最终由 BaseApiServlet 兜底成 500。
            Map<?, ?> statusMap = readJson(request, Map.class);
            // 三元运算符：statusMap 为 null（请求体字面量是 null）时取 null，否则取键 status 对应的值；键不存在或值是 null 都会得到 null。
            Object rawStatus = statusMap == null ? null : statusMap.get("status");
            // 缺少 status 字段时这里只调用 response.setStatus(400) 就返回，没有写任何响应体；前端 LUX.api 读到空文本后会抛出 HTTP 400 的错误，页面 toast 显示失败提示。这是当前实现的简写方式，和 writeError 的 JSON 错误格式不同。
            if (rawStatus == null) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }
            try {
                // 交给 Service 处理：rawStatus.toString() 先被 Service 去掉空格转大写并校验合法性，然后在事务里锁订单行和房间行、按状态机校验流转（例如 CONFIRMED → CHECKED_IN 才算入住，PENDING 不能直接变 COMPLETED）、更新订单状态、刷新房间房态，转为 CANCELLED 时还会处理支付退款或失效。
                // 成功返回 200 和最新的 BookingDTO；staff-dashboard.jsp 收到成功后约 0.6 秒刷新页面，订单会从「入住」列表移到「退房」列表。Service 抛的 ApiException（400/404）由基类转成 JSON，message 里有具体原因，例如入住日期未到、房间维修中、房间已有在住客人。
                BookingDTO updated = bookingService.updateBookingStatus(bookingId, rawStatus.toString(), authUser(request));
                writeJson(response, HttpServletResponse.SC_OK, updated);
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        // PUT /api/bookings/{id}/cancel：顾客取消自己的订单，不需要请求体。调用方是 customer-dashboard.jsp 的「取消预订」按钮，点击后先 confirm，再发这个 PUT。
        // 权限：必须登录（否则 401）；Service.cancelBooking 会按订单邮箱和登录邮箱比对，不是本人一律 403（连 ADMIN 也不能用这个接口替别人取消，管理员走 /status）。
        // 失败：404 订单不存在；403 不是本人；400 订单已完成/已取消，或已入住时状态机不允许 CHECKED_IN → CANCELLED；成功 200 返回取消后的 BookingDTO，页面刷新后订单状态变为已取消。
        if (segments[1].equals("cancel")) {
            // 取当前登录用户；null 返回 401。这里只做登录检查，订单归属检查在 Service.cancelBooking 里做，因为它要先按订单号查出订单上的邮箱才能比较。
            AuthUser authUser = authUser(request);
            if (authUser == null) {
                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
                return;
            }
            try {
                // 200 返回取消后的订单；Service 内部会复用 updateBookingStatus(bookingId, CANCELLED)，在同一事务里把订单改为 CANCELLED、刷新房态，已支付的支付记录改 REFUNDED，待支付的改 FAILED。
                writeJson(response, HttpServletResponse.SC_OK,
                        bookingService.cancelBooking(bookingId, authUser));
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        // segments[1] 既不是 status 也不是 cancel（例如 PUT /api/bookings/12/foo）→ 404 Resource not found。
        writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
    }

    // checkAvailability：处理 GET /api/bookings/check。参数全部来自 URL 查询串，用 request.getParameter 取，取不到是 null。
    // 流程：检查三个必填参数 → 把 roomId 转 long → 把两个日期按 yyyy-MM-dd 转 LocalDate → 解析可选人数 guests → 校验日期顺序和是否早于今天 → 调 bookingService.checkAvailability 返回 true/false。
    // 响应：200 且 JSON 是 true 或 false（不是对象）；参数问题返回 400 {message}；数据库异常 500。它只是只读快照，不加锁不预留，最终能不能订到以下单时 Service 加锁复核为准。
    private void checkAvailability(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // 从 URL 查询串取参数，例如 /api/bookings/check?roomId=3&checkIn=2026-12-25&checkOut=2026-12-27&guests=2；getParameter 找不到返回 null，空字符串则原样返回。
        String roomIdParam = request.getParameter("roomId");
        String checkInParam = request.getParameter("checkIn");
        String checkOutParam = request.getParameter("checkOut");
        // roomId、checkIn、checkOut 任一缺失就 400，message 是 roomId, checkIn and checkOut are required。
        if (roomIdParam == null || checkInParam == null || checkOutParam == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "roomId, checkIn and checkOut are required");
            return;
        }
        long roomId;
        try {
            // Long.parseLong 把字符串转成 64 位整数；不是数字（例如 roomId=abc）会抛 NumberFormatException，这里捕获后返回 400 Invalid room id，而不是让异常冒泡成 500。
            roomId = Long.parseLong(roomIdParam);
        } catch (NumberFormatException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid room id");
            return;
        }
        LocalDate checkIn;
        LocalDate checkOut;
        try {
            // LocalDate.parse 按 ISO 格式 yyyy-MM-dd 解析日期，只保留年月日；格式不对（例如 2026/12/25 或 12-25-2026）抛 DateTimeParseException，返回 400 Invalid date format。
            checkIn = LocalDate.parse(checkInParam);
            checkOut = LocalDate.parse(checkOutParam);
        } catch (DateTimeParseException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid date format");
            return;
        }
        // guests 可选：没传或空白默认 1 人；传了就必须是大于等于 1 的整数，否则 parseGuestCount 返回 null，这里 400 Invalid guest count。
        Integer guests = parseGuestCount(request.getParameter("guests"));
        if (guests == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid guest count");
            return;
        }
        // validateStayDates 检查离店日必须晚于入住日、入住日不能早于今天（例如今天 12-21，入住日填 12-20 会被拒）；返回 null 表示合法，否则返回错误文案，这里 400 输出该文案。
        String dateError = validateStayDates(checkIn, checkOut);
        if (dateError != null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, dateError);
            return;
        }
        try {
            // 调用 Service 的四参数 checkAvailability(roomId, checkIn, checkOut, guests)，返回 boolean：日期非法、房间不存在、房间维修中、人数超过容量、日期区间有 PENDING/CONFIRMED/CHECKED_IN 重叠订单，任一情况都是 false；全部通过才是 true。
            // 为什么 false 也返回 200：这个接口的语义是「查询结果」，查询本身成功，只是结果为不可订；HTTP 200 + false 让前端可以直接按布尔值更新按钮状态。
            writeJson(response, HttpServletResponse.SC_OK,
                    bookingService.checkAvailability(roomId, checkIn, checkOut, guests));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // checkHotelAvailability：处理 GET /api/bookings/availability，参数 hotelId、checkIn、checkOut 必填，guests 可选。
    // 与 /check 的区别：一次查整家酒店的所有房间，返回 HotelAvailabilityDTO：hotelId、checkIn、checkOut、guestCount、totalRooms、availableRooms 以及 rooms 数组，每个房间有 roomId、roomNumber、available 和不可订原因 reason（MAINTENANCE 维修中、CAPACITY 人数超限、BOOKED 已被预订）。
    // 同样返回 400 {message} 表示参数问题；数据库异常 500。结果只是只读快照，最终仍以下单时的加锁复核为准。
    private void checkHotelAvailability(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // 从查询串取酒店 id、入住日、离店日，例如 /api/bookings/availability?hotelId=2&checkIn=2026-12-25&checkOut=2026-12-27&guests=2。
        String hotelIdParam = request.getParameter("hotelId");
        String checkInParam = request.getParameter("checkIn");
        String checkOutParam = request.getParameter("checkOut");
        // 三个必填参数缺一就 400，message 是 hotelId, checkIn and checkOut are required。
        if (hotelIdParam == null || checkInParam == null || checkOutParam == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST,
                    "hotelId, checkIn and checkOut are required");
            return;
        }
        long hotelId;
        try {
            // 酒店 id 必须是数字，否则 400 Invalid hotel id。
            hotelId = Long.parseLong(hotelIdParam);
        } catch (NumberFormatException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
            return;
        }
        LocalDate checkIn;
        LocalDate checkOut;
        try {
            // 日期按 yyyy-MM-dd 解析，格式错误返回 400 Invalid date format。
            checkIn = LocalDate.parse(checkInParam);
            checkOut = LocalDate.parse(checkOutParam);
        } catch (DateTimeParseException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid date format");
            return;
        }
        // 人数缺省为 1，非法（非数字或小于 1）返回 400 Invalid guest count。
        Integer guests = parseGuestCount(request.getParameter("guests"));
        if (guests == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid guest count");
            return;
        }
        // 同样校验离店晚于入住且入住日不早于今天；不合法返回 400 和对应文案。
        String dateError = validateStayDates(checkIn, checkOut);
        if (dateError != null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, dateError);
            return;
        }
        try {
            // 200 返回 HotelAvailabilityDTO 的 JSON。hotel-detail.jsp 的脚本检查 data.rooms 是数组后逐间调用 applyRoomState，把不可订房间的预订按钮置灰，并按 data.availableRooms 显示「有房」或「无房」提示。
            writeJson(response, HttpServletResponse.SC_OK,
                    bookingService.checkHotelAvailability(hotelId, checkIn, checkOut, guests));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // parseGuestCount：把查询串里的 guests 转成整数，返回 Integer。
    // 规则：null 或只含空白 → 默认 1；能解析但小于 1（0 或负数）→ null 表示非法；不是数字 → 捕获 NumberFormatException 返回 null。用包装类型 Integer 而不是 int，是为了能用 null 表达「非法」这个第三种状态。
    // 参数 value 是原始字符串；返回值 null 由调用方转成 400 Invalid guest count。
    private Integer parseGuestCount(String value) {
        if (value == null || value.trim().isEmpty()) {
            return 1;
        }
        try {
            int guests = Integer.parseInt(value.trim());
            return guests < 1 ? null : guests;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // validateStayDates：检查住宿日期区间是否合理，合法返回 null，不合法返回给用户看的英文错误文案。
    // 第一条：checkOut.isAfter(checkIn)，离店日必须严格晚于入住日；同一天入住离店（住 0 晚）或日期填反都不行。
    // 第二条：checkIn.isBefore(LocalDate.now())，入住日不能早于服务器今天；等于今天可以（当天入住）。例：今天 12-21，入住 12-21、离店 12-22 通过；入住 12-20 返回 Check-in date must be in the present or future。
    private String validateStayDates(LocalDate checkIn, LocalDate checkOut) {
        if (!checkOut.isAfter(checkIn)) {
            return "Check-out date must be after check-in date";
        }
        if (checkIn.isBefore(LocalDate.now())) {
            return "Check-in date must be in the present or future";
        }
        return null;
    }

    // validate：对 POST /api/bookings 的请求体做字段级校验，返回 LinkedHashMap（键是字段名、值是错误提示），空 Map 表示通过。
    // 逐项检查：userId、roomId 必填；checkInDate 必填且不能早于今天；checkOutDate 必填且必须晚于 checkInDate；guestCount 必填且至少 1。每个字段最多记一条错误，所以用 if / else if。
    // 为什么要和 Service 的 validateStay 重复校验：Servlet 层先给出按字段归类的 400 Validation Failed，方便前端定位；Service 层再校验一次是防御，保证别的调用方绕过 Servlet 也不会把非法数据写进库。
    private Map<String, String> validate(BookingRequest body) {
        Map<String, String> errors = new LinkedHashMap<>();
        // userId 和 roomId 是数据库外键，缺了无法插入 bookings 表，先记错误。
        if (body.getUserId() == null) {
            errors.put("userId", "User ID is required");
        }
        if (body.getRoomId() == null) {
            errors.put("roomId", "Room ID is required");
        }
        if (body.getCheckInDate() == null) {
            errors.put("checkInDate", "Check-in date is required");
        } else if (body.getCheckInDate().isBefore(LocalDate.now())) {
            errors.put("checkInDate", "Check-in date must be in the present or future");
        }
        // 离店日必填；填了的话还要和入住日比较，只有入住日也存在时才比较，避免空指针。
        if (body.getCheckOutDate() == null) {
            errors.put("checkOutDate", "Check-out date is required");
        } else if (body.getCheckInDate() != null
                && !body.getCheckOutDate().isAfter(body.getCheckInDate())) {
            errors.put("checkOutDate", "Check-out date must be after check-in date");
        }
        // 人数必填且至少 1；前端向导传的是 Number(guests.value)，如果输入框为空会得到 0 或 NaN，这里能拦住。
        if (body.getGuestCount() == null) {
            errors.put("guestCount", "Guest count is required");
        } else if (body.getGuestCount() < 1) {
            errors.put("guestCount", "Guest count must be at least 1");
        }
        return errors;
    }

    // parseSingleId：把 GET /api/bookings 后面的 pathInfo 解析成订单号。
    // 返回 null 的情况：path 为 null、长度小于 2（只有 /）、path 等于 /、或者去掉开头斜杠按 / 切开后不止一段（例如 /1/2）、或者那一段不是数字。调用方把 null 统一转成 400 Invalid booking id。
    // 例：/15 → segments 是 [15] → parseId 得到 15L；/15/status → 两段 → null（GET 不支持这种路径）。
    private Long parseSingleId(String path) {
        if (path == null || path.length() < 2 || path.equals("/")) {
            return null;
        }
        String[] segments = path.substring(1).split("/");
        if (segments.length != 1) {
            return null;
        }
        return parseId(segments[0]);
    }

    // parseId：把字符串转成 Long，失败返回 null。用 Long.parseLong 而不是 Integer，是因为 bookings.booking_id 是 bigint；捕获 NumberFormatException 而不是让异常冒泡，调用方用 null 判断后返回 400。
    // null 或空字符串也会进入 catch 返回 null。
    private Long parseId(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // requireStaffOrAdmin：统一检查「必须是管理员或员工」，供 GET 全部订单和 PUT 改状态两处复用。返回 true 表示通过；返回 false 时已经写好错误响应，调用方直接 return。
    // 三种结果：authUser 为 null → 401 Unauthorized；已登录但角色既不是 ADMIN 也不是 STAFF（例如 CUSTOMER）→ 403 Forbidden；ADMIN 或 STAFF → true。
    // 为什么角色比较用 equalsIgnoreCase 并把常量写在前面：角色字符串可能大小写不一致，常量在前可以避免 role 为 null 时空指针。
    private boolean requireStaffOrAdmin(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return false;
        }
        String role = authUser.getRole();
        // 角色白名单：只有 ADMIN 和 STAFF 能看全部订单和改订单状态；STAFF 的具体权限（是否接待员、属于哪家酒店）在 Service.getAllBookingsForUser 里再查 staff 表细分，而改状态接口只要角色是 STAFF 就放行。
        if (!"ADMIN".equalsIgnoreCase(role) && !"STAFF".equalsIgnoreCase(role)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return false;
        }
        return true;
    }
}
