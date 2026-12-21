package com.luxury.hotel.servlet;

import com.luxury.hotel.dao.HotelDao;
import com.luxury.hotel.dao.RoomDao;
import com.luxury.hotel.dto.RoomDTO;
import com.luxury.hotel.security.AuthUser;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * /api/rooms/* 接口：房间的查询与维护。新增、修改、删除仅限 ADMIN；
 * 单独的房态修改（PATCH /{id}/status）允许 ADMIN 与 STAFF 操作。
 */
// 【文件导读】RoomServlet 是主站「房间接口 /api/rooms/*」的入口，对应 web.xml 里 roomServlet 的 <url-pattern>/api/rooms/*</url-pattern>。它负责房间的查询与维护：新增、修改、删除只允许 ADMIN；单独改房态（PATCH /api/rooms/{id}/status）允许 ADMIN 和 STAFF。
// URL 与动作对照：① GET /api/rooms → 全部房间 JSON（200）；GET /api/rooms/{id} → 单个房间（200/400/404）；② POST /api/rooms → 新增房间（仅 ADMIN，成功 201）；③ PUT /api/rooms/{id} → 整体修改房间（仅 ADMIN，成功 200 返回更新后的房间）；④ DELETE /api/rooms/{id} → 删除房间（仅 ADMIN，成功 204）；⑤ PATCH /api/rooms/{id}/status → 只改房态（ADMIN 或 STAFF，成功 200 返回更新后的房间）。
// 调用链：admin-dashboard.js 的房型表单用 LUX.api('POST'/'PUT'/'DELETE', '/rooms...') 发请求 → JwtAuthFilter 解析 Authorization: Bearer 令牌得到 AuthUser → AuthorizationRules 放行 GET /api/rooms*（公开）并对写操作要求已登录 → BaseApiServlet.service() 特别把 PATCH 转给 doPatch → 本类按 pathInfo 分发 → RoomDao / HotelDao 用 JDBC 读写 rooms、room_categories、hotels、room_amenities、amenities 表 → 父类 writeJson 写回 JSON，页面弹 toast 后 600ms 整页刷新。
// 为什么 GET 是公开的：AuthorizationRules 把 GET /api/rooms 列为公开路径，因为首页/酒店详情页/预订页展示房型时不需要登录；写操作仍要求 JWT 且在本类里二次校验角色，防止越权。
// PATCH 分发说明：标准 HttpServlet 没有 doPatch 方法，父类 BaseApiServlet 重写了 service()，检测到请求方法是 PATCH 时手动调用本类重写的 doPatch；所以 PATCH /api/rooms/{id}/status 才能走到下面第 5 个方法。
// 房态口径提醒：本类校验的 roomStatus 只是写入 rooms.room_status 的存储值（AVAILABLE/BOOKED/OCCUPIED/MAINTENANCE 四选一）；RoomDao 查询返回的 roomStatus 是按 bookings 表实时推导的展示值，只有 MAINTENANCE 一定生效，其它状态在没有对应订单时页面可能仍显示 AVAILABLE，答辩被问到要如实说明。
// 返回给谁：List<RoomDTO> / RoomDTO / 空响应；页面侧 ViewServlet.adminDashboard 和 ViewServlet.hotelDetail 也会直接用 RoomDao 取数给 JSP 渲染，不经过本类。异常口径：DAO 抛 SQLException 被本类包成 ServletException，最终 500；参数/权限问题由本类直接写 4xx JSON。
// 阅读建议：先看 init() 与字段，再依次看 doGet、doPost、doPut、doDelete、doPatch，最后看 normalizeStatus 与两个权限检查工具方法。
public class RoomServlet extends BaseApiServlet {

    // 合法房态白名单：Set 是「元素不重复」的集合，Set.of(...) 创建一个不可变集合（不能增删改）；contains 判断传入值是否在白名单里。
    // 四个值与数据库 rooms.room_status 的枚举列 enum('AVAILABLE','BOOKED','MAINTENANCE','OCCUPIED') 完全对应，提前在这里拦成 400，比让 INSERT/UPDATE 撞枚举约束抛 SQL 异常（变成 500）更友好。
    // static final：static 表示属于类、所有实例共用一份；final 表示引用不能再换。private 表示只有本类内部使用。
    private static final Set<String> ROOM_STATUSES = Set.of("AVAILABLE", "BOOKED", "OCCUPIED", "MAINTENANCE");

    // roomDao：房间数据访问对象，在 init() 里用连接池创建一次；它负责查询房间（含 JOIN 酒店名、房型名、设施，以及按今天实时推导的房态）、插入、更新、改房态、删除。
    // hotelDao：酒店数据访问对象，本类只用它的 existsById() 做「新增/修改房间前先确认酒店存在」的前置校验，避免撞 rooms.hotel_id 的外键约束。
    // 两个字段都 private 且无请求级状态，所有请求线程共享是安全的；每次操作各自从连接池借连接、用完归还。
    private RoomDao roomDao;
    private HotelDao hotelDao;

    // init() 是 Servlet 生命周期方法，Tomcat 在创建本 Servlet 实例后、第一个请求到来前调用一次；@Override 注解表示重写父类 HttpServlet 的 init()，签名写错会编译失败。
    // 这里从 ServletContext 取出 DataSourceListener 启动时放入的连接池并创建两个 DAO；连接池为 null 就抛 ServletException 让 Servlet 初始化失败，而不是等每个请求都空指针。
    @Override
    public void init() throws ServletException {
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        // 把连接池注入 RoomDao；本 Servlet 自己不写 SQL，所有房间表操作都委托给 RoomDao，页面路由 ViewServlet 也复用同一个 RoomDao 类。
        roomDao = new RoomDao(dataSource);
        // 注入 HotelDao，下面 doPost/doPut 调 hotelDao.existsById(hotelId) 判断酒店是否存在；不存在返回 404，而不是让数据库外键报错变成 500。
        hotelDao = new HotelDao(dataSource);
    }

    // doGet 处理两种查询：GET /api/rooms（pathInfo 为 null 或 "/"）返回全部房间；GET /api/rooms/{id} 返回单个房间。成功都是 200 + JSON。
    // 失败情况：路径不是合法单段 id（例如 /api/rooms/abc、/api/rooms/1/2）→ 400 Invalid room id；id 是数字但查不到 → 404 {timestamp,status,error,message}；数据库异常 → ServletException 走 500。
    // 这个方法公开可访问（AuthorizationRules 放行 GET /api/rooms），所以返回的房态是按「今天」推导的展示值，不代表用户选的任意日期区间都可订。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        // pathInfo 是 /api/rooms 之后剩下的部分：请求 /api/rooms 时是 null，/api/rooms/ 时是 "/"，/api/rooms/7 时是 /7。用它区分「查全部」和「查单个」。
        String path = request.getPathInfo();
        try {
            // 没有子路径就是列表查询：roomDao.findAll() 查全部酒店的所有房间（按 room_id 升序，附带实时房态和设施名称），直接 200 写回 JSON 数组。
            if (path == null || path.equals("/")) {
                List<RoomDTO> rooms = roomDao.findAll();
                writeJson(response, HttpServletResponse.SC_OK, rooms);
                return;
            }
            // 有子路径就按单个房间处理：parseSingleId 只接受恰好一段数字（如 /7），否则返回 null → 400。注意这里用的是包装类 Long，null 表示解析失败。
            Long roomId = parseSingleId(path);
            if (roomId == null) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid room id");
                return;
            }
            // Optional 是 Java 8 的「可能没有值」容器：查到了是 Optional.of(房间)，查不到是 Optional.empty()，强迫调用方显式处理「不存在」，比直接返回 null 更安全。
            // RoomDao.findById 查不到不会抛异常，而是返回空 Optional；下面用 room.isEmpty() 判断（Java 11 方法，等价于 !room.isPresent()）。
            Optional<RoomDTO> room = roomDao.findById(roomId);
            // 房间不存在 → 404，响应体用 writeErrorBody 输出 {timestamp,status:404,error:"Not Found",message:"Room not found with id: 数字"}，格式沿用原 Spring 全局异常处理器，前端可读 message 弹提示。
            if (room.isEmpty()) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Room not found with id: " + roomId);
                return;
            }
            // Optional.get() 取出里面的 RoomDTO（前面已判非空，不会抛 NoSuchElementException），200 写出 JSON。字段包括 roomId、hotelId、hotelName、hotelNameZh、categoryId、categoryName、roomNumber、floorNumber、capacity、pricePerNight、roomSize、image、roomStatus、amenities。
            writeJson(response, HttpServletResponse.SC_OK, room.get());
        // SQLException 是 JDBC 的受检异常（数据库连不上、SQL 语法/约束错误等）；本类不在这里转成 JSON，而是包成 ServletException 继续抛出，最终由 BaseApiServlet.service() 的 catch (Exception) 记日志并返回 500 Internal server error，避免把数据库细节暴露给浏览器。
        // 方法签名里的 throws IOException, ServletException 就是父类 doGet 规定的；writeJson/writeError 写响应可能抛 IOException，这里也一并向上抛。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // doPost 处理 POST /api/rooms 新增房间（仅 ADMIN）。请求体是 admin-dashboard.js 房型表单提交的 JSON：hotelId、categoryId、roomNumber、floorNumber、capacity、pricePerNight、roomSize、image、roomStatus。
    // 完整校验顺序：路径必须是 / 或空（否则 404）→ 必须 ADMIN（未登录 401、非管理员 403）→ 请求体不能为空（400）→ roomStatus 必填且在白名单（400）→ hotelId、categoryId 必填（400）→ 酒店存在、房型分类存在（404）→ RoomDao.insert（事务写房间和设施）→ 201 + 新房间 JSON。
    // 为什么先做权限再做参数校验：没权限的人不应该有机会探测参数规则；而且权限失败返回 401/403，与参数错误 400 语义不同。
    // 页面效果：管理员在 /admin 的「房型」面板点新增、保存成功后，弹「房间已创建」toast、弹窗关闭，约 0.6 秒后整页刷新，表格多出一行；新房间的 roomStatus 返回的是按今天实时推导的值。
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        String path = request.getPathInfo();
        // 新增只允许 POST /api/rooms（pathInfo 为 null 或 "/"）；带多余子路径（如 /api/rooms/5）时 404，避免把「新增」和「对某个 id 的操作」混在一起。
        if (path != null && !path.equals("/")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // requireAdmin 是本类私有助手：未登录写 401 Unauthorized，已登录但角色不是 ADMIN 写 403 Forbidden，并返回 false；返回 true 才继续。
        // 为什么返回 boolean 而不是抛异常：每个 doXxx 开头写 if (!requireAdmin(...)) return; 就能在权限不足时立刻结束方法，逻辑直观；响应已经由助手写好，调用方只需 return。
        if (!requireAdmin(request, response)) {
            return;
        }
        // 用父类 readJson 把请求体反序列化成 RoomDTO（JavaBean：私有字段 + getter/setter，Jackson 按属性名填值）。请求体字面量 null 时返回 null → 400 Validation Failed，errors 里提示 Request body is required。
        RoomDTO body = readJson(request, RoomDTO.class);
        if (body == null) {
            writeValidationError(response, java.util.Map.of("request", "Request body is required"));
            return;
        }
        // normalizeStatus 先判空、再 trim() 去空格、toUpperCase 转大写，最后用白名单校验：合法返回标准大写状态，非法或缺失返回 null。下面 status == null 统一提示 roomStatus is required（即使传了非法值也是这条提示，这是当前实现的文案）。
        String status = normalizeStatus(body.getRoomStatus());
        if (status == null) {
            writeValidationError(response, java.util.Map.of("roomStatus", "roomStatus is required"));
            return;
        }
        // hotelId 必填：房间必须属于某家酒店，缺失会撞 rooms.hotel_id 的非空/外键约束，所以先拦成 400。下面 categoryId 同理。
        if (body.getHotelId() == null) {
            writeValidationError(response, java.util.Map.of("hotelId", "hotelId is required"));
            return;
        }
        // categoryId 必填：每个房间都要归到 room_categories 的一个房型分类下（如豪华大床房）。
        if (body.getCategoryId() == null) {
            writeValidationError(response, java.util.Map.of("categoryId", "categoryId is required"));
            return;
        }
        try {
            // 前置存在性校验：hotelId 在 hotels 表查不到就 404，避免 INSERT 撞外键变成 500。紧接着还要用 roomDao.categoryExists 确认房型分类存在。
            if (!hotelDao.existsById(body.getHotelId())) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Hotel not found with id: " + body.getHotelId());
                return;
            }
            // categoryId 不存在 → 404 "Category not found with id: ..."。校验通过后才把规范化后的状态写回 DTO（body.setRoomStatus(status)），保证入库的一定是四个标准大写值之一。
            if (!roomDao.categoryExists(body.getCategoryId())) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Category not found with id: " + body.getCategoryId());
                return;
            }
            body.setRoomStatus(status);
            // roomDao.insert 在一个事务里 INSERT rooms 并写入设施关联（amenities 为 null 时不加设施），提交后用新连接重新查出带酒店名、房型名、实时房态、设施列表的 RoomDTO。
            // 201 Created 表示新资源已创建，响应体就是这个新房间 JSON；如果房间号在同一酒店重复（rooms 表有 (hotel_id, room_number) 唯一索引），数据库会抛 SQLException 最终返回 500。
            writeJson(response, HttpServletResponse.SC_CREATED, roomDao.insert(body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // doPut 处理 PUT /api/rooms/{id} 整体更新房间（仅 ADMIN）。请求体字段与新增相同，是「整体替换」语义：前端会把表单里所有字段都传上来。
    // 校验顺序：先解析路径 id（非法 400）→ 再 requireAdmin（401/403）→ 请求体非空、roomStatus/hotelId/categoryId 必填（400）→ 房间存在（404）、酒店存在（404）、房型分类存在（404）→ RoomDao.update（返回 false 说明房间不存在，404）→ 重新查出最新房间 200 返回。
    // 为什么先解析 id 再验权限：这是代码当前顺序，非法 id 会先得到 400；正常前端只会对合法 id 发请求，实际影响很小。
    // 页面效果：管理员编辑房型保存成功后弹「房间已更新」toast、关闭弹窗并刷新页面，表格该行显示新值。
    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        // 从 /api/rooms/{id} 解析房间 id；/api/rooms 本身、/api/rooms/abc、/api/rooms/1/2 都会得到 null → 400 Invalid room id。
        Long roomId = parseSingleId(request.getPathInfo());
        if (roomId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid room id");
            return;
        }
        // 修改同样只允许 ADMIN；未登录 401、非管理员（例如 STAFF 或 CUSTOMER）403。
        if (!requireAdmin(request, response)) {
            return;
        }
        // 解析 PUT 请求体；下面依次校验 roomStatus、hotelId、categoryId，规则与新增一致。
        RoomDTO body = readJson(request, RoomDTO.class);
        if (body == null) {
            writeValidationError(response, java.util.Map.of("request", "Request body is required"));
            return;
        }
        // 修改时同样先规范化并校验 roomStatus；缺失或不在白名单返回 400 Validation Failed（errors.roomStatus）。
        String status = normalizeStatus(body.getRoomStatus());
        if (status == null) {
            writeValidationError(response, java.util.Map.of("roomStatus", "roomStatus is required"));
            return;
        }
        // 修改后的房间仍必须指定所属酒店，缺失返回 400；下面 categoryId 同理。
        if (body.getHotelId() == null) {
            writeValidationError(response, java.util.Map.of("hotelId", "hotelId is required"));
            return;
        }
        // 修改后的房型分类必填，缺失返回 400 Validation Failed（errors.categoryId）。
        if (body.getCategoryId() == null) {
            writeValidationError(response, java.util.Map.of("categoryId", "categoryId is required"));
            return;
        }
        try {
            // 先确认要改的房间本身存在；再确认新指定的 hotelId 和 categoryId 存在，防止把房间改到不存在的酒店/房型下。
            if (!roomDao.existsById(roomId)) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Room not found with id: " + roomId);
                return;
            }
            // 修改时可以把房间调到另一家酒店，所以目标酒店也要存在；不存在返回 404 "Hotel not found with id: ..."。
            if (!hotelDao.existsById(body.getHotelId())) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Hotel not found with id: " + body.getHotelId());
                return;
            }
            // 目标房型分类不存在 → 404，提示文案是 "Room Category not found with id: ..."（与新增时的 Category not found 文案略有不同，属于当前实现细节）。
            if (!roomDao.categoryExists(body.getCategoryId())) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Room Category not found with id: " + body.getCategoryId());
                return;
            }
            body.setRoomStatus(status);
            // RoomDao.update 返回 boolean：true 表示 UPDATE 影响了一行并提交成功；false 表示 WHERE room_id = ? 没匹配到行（房间在这期间被删了），此时返回 404。
            // update 内部是事务：先更新 rooms 字段，只有请求体里 amenities 不为 null 才替换设施关联；后台房型表单不传 amenities，所以已有设施保持不变。
            if (!roomDao.update(roomId, body)) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Room not found with id: " + roomId);
                return;
            }
            // 更新成功后重新查一次并返回 200 + 最新 RoomDTO。Optional.orElseThrow() 不带参数时，如果查不到会抛 NoSuchElementException，由父类兜底成 500；正常刚更新完一定查得到。
            // 为什么回读而不是直接返回请求体：回读能带上 JOIN 出来的酒店名、房型名、设施和实时推导房态，前端拿到的和列表里看到的完全一致。
            writeJson(response, HttpServletResponse.SC_OK, roomDao.findById(roomId).orElseThrow());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // doDelete 处理 DELETE /api/rooms/{id} 删除房间（仅 ADMIN）。校验顺序：解析 id（非法 400）→ requireAdmin（401/403）→ roomDao.deleteById（返回 false 说明房间不存在 → 404）→ 成功返回 204 No Content。
    // 删除的实际行为：RoomDao.deleteById 在事务里先删 room_amenities 关联再删 rooms 行；如果这个房间还有 bookings 订单引用它，数据库外键会拒绝删除并抛 SQLException，最终返回 500——只有没有订单关联的房间能删掉。
    // 页面效果：管理员在房型面板点删除并确认后，弹「房间已删除」toast，约 0.6 秒后整页刷新，表格少一行；若有历史订单删除失败，页面 toast 显示删除失败。
    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        // 删除同样只接受单段数字 id；非法路径 400 Invalid room id。
        Long roomId = parseSingleId(request.getPathInfo());
        if (roomId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid room id");
            return;
        }
        // 删除是高危操作，只允许 ADMIN；STAFF 虽然能改房态，但不能删房间。
        if (!requireAdmin(request, response)) {
            return;
        }
        try {
            // deleteById 返回 false 表示 rooms 表里没有这个 room_id（可能已被别人删掉），返回 404 "Room not found with id: ..."；返回 true 则走下面的 204。
            if (!roomDao.deleteById(roomId)) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Room not found with id: " + roomId);
                return;
            }
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // doPatch 处理 PATCH /api/rooms/{id}/status：只改房态，是管理员和前台员工（STAFF）都能做的日常操作。它能被调用是因为父类 BaseApiServlet.service() 检测到 PATCH 后手动分发到 doPatch（标准 HttpServlet 没有这个方法）。
    // 路由校验：路径必须以 /status 结尾，否则 404；把末尾的 /status 截掉后剩下的部分交给 parseSingleId 解析房间 id，非法则 400 Invalid room id。例如 PATCH /api/rooms/7/status → pathInfo=/7/status → 截掉后 /7 → id=7。
    // 请求体：{"status":"MAINTENANCE"}（大小写、前后空格会被 normalizeStatus 规范化）。成功 200 返回更新后的 RoomDTO；缺少 status 字段返回 400 空响应体（只 setStatus，不写 JSON）；状态值不在白名单返回 400 {"message":"Invalid room status: 原值"}；房间不存在 404。
    // 重要口径：RoomDao.updateStatus 写的是 rooms.room_status 存储列，随后 findById 返回的 roomStatus 却是按 bookings 表实时推导的展示值；所以设成 BOOKED/OCCUPIED/AVAILABLE 而库中没有对应订单时，返回和页面可能仍显示 AVAILABLE；只有 MAINTENANCE 维修标记优先级最高，一定生效。后续预订/支付触发的 RoomStatusService.refresh 也可能把非维修状态改回按订单推导的结果。
    @Override
    protected void doPatch(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        // PATCH 的路径判断：必须非空且以 /status 结尾；像 PATCH /api/rooms/7 或 /api/rooms/7/name 都返回 404 Resource not found。
        String path = request.getPathInfo();
        if (path == null || !path.endsWith("/status")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // substring(0, path.length() - "/status".length()) 把末尾 7 个字符 /status 去掉，剩下 /7 这样的单段路径再交给 parseSingleId；如果路径只是 /status，截完是空串，parseSingleId 返回 null → 400。
        Long roomId = parseSingleId(path.substring(0, path.length() - "/status".length()));
        if (roomId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid room id");
            return;
        }
        // 房态修改允许 ADMIN 和 STAFF 两种角色（requireStaffOrAdmin 校验），CUSTOMER 会得到 403；未登录 401。为什么放宽给 STAFF：前台员工需要把房间标成维修或恢复可订，但不需要改价格、房号或删房间。
        if (!requireStaffOrAdmin(request, response)) {
            return;
        }
        // 这里不建 DTO，而是直接反序列化成 Map（键值对字典）：Map<?, ?> 里的两个问号是通配符，表示键和值的类型未知，所以取出来的 rawStatus 是 Object，要用 toString() 再处理。
        // 为什么用 Map：请求体只有一个字段 status，单独建 DTO 类不划算；body == null（请求体是字面量 null）时三元表达式得到 null，避免空指针。
        Map<?, ?> body = readJson(request, Map.class);
        Object rawStatus = body == null ? null : body.get("status");
        // 缺少 status 字段或请求体为 null → 直接 response.setStatus(400) 返回空响应体（没有写 JSON 错误信息）。这是当前实现的特殊之处：其它错误都用 writeError 返回 {"message":...}，前端 LUX.api 收到 400 空体会抛 HTTP 400 错误。
        if (rawStatus == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        // 把 Object 转成字符串再规范化校验；非法值（例如 "CLEANING"）返回 400 并带上原值，方便调用方排查。
        String status = normalizeStatus(rawStatus.toString());
        if (status == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid room status: " + rawStatus);
            return;
        }
        try {
            // RoomDao.updateStatus 先 UPDATE rooms SET room_status = ? WHERE room_id = ?，影响行数为 0 时返回 Optional.empty()（房间不存在）；否则再 findById 返回最新 RoomDTO。
            Optional<RoomDTO> updated = roomDao.updateStatus(roomId, status);
            // 房间不存在 → 404 "Room not found with id: ..."；否则 200 写回更新后的房间 JSON。
            if (updated.isEmpty()) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Room not found with id: " + roomId);
                return;
            }
            writeJson(response, HttpServletResponse.SC_OK, updated.get());
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // normalizeStatus：房态规范化与白名单校验的私有助手。参数 status 可能为 null、带空格或小写；返回标准大写状态字符串，非法或 null 返回 null。
    // Locale.ROOT 的作用：toUpperCase 时不受服务器所在地区语言影响（避免土耳其语等地区把 i 转成带点的 İ 之类的问题），对英文状态值更稳妥。
    // 为什么统一转大写：前端或调用方可能传 "maintenance"，规范化后与数据库枚举和 ROOM_STATUSES 白名单一致，避免大小写差异导致合法值被拒。
    private String normalizeStatus(String status) {
        if (status == null) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        // 三元运算符：在白名单里就返回规范化值，否则返回 null 表示非法。调用方统一用 status == null 判断失败。
        return ROOM_STATUSES.contains(normalized) ? normalized : null;
    }

    // parseSingleId：把 /7 这种单段路径解析成 Long。path 为 null、长度小于 2 或正好是 "/" 都视为没有 id；substring(1) 去掉开头斜杠后按 / 拆分，段数不是 1（例如 /7/status 这种多段）返回 null；最后 Long.parseLong 转换，捕获 NumberFormatException 返回 null。
    // 返回包装类 Long，用 null 表示「路径不合法」，调用方统一回 400 Invalid room id。
    private Long parseSingleId(String path) {
        if (path == null || path.length() < 2 || path.equals("/")) {
            return null;
        }
        String[] segments = path.substring(1).split("/");
        if (segments.length != 1) {
            return null;
        }
        try {
            // 把第一段转成 long；如果包含非数字字符会抛 NumberFormatException，被下面的 catch 捕获并返回 null，而不是变成 500。
            return Long.parseLong(segments[0]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // requireAdmin：管理操作（新增/修改/删除房间）的权限检查助手。步骤：取 authUser → 为 null 写 401 Unauthorized 返回 false → 角色不是 ADMIN（忽略大小写）写 403 Forbidden 返回 false → 都通过返回 true。
    // 身份来源是 JwtAuthFilter 解析 Authorization: Bearer 令牌后放入 request 属性的 AuthUser，浏览器无法通过改参数伪造；AuthorizationRules 也做了路由级限制，这里是第二道防线。
    private boolean requireAdmin(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return false;
        }
        if (!"ADMIN".equalsIgnoreCase(authUser.getRole())) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return false;
        }
        return true;
    }

    // requireStaffOrAdmin：房态修改的权限检查助手，比 requireAdmin 宽松一档：ADMIN 和 STAFF 都放行，其它角色 403、未登录 401。
    // 为什么单独写一个方法：把「角色规则」集中在一处，doPatch 只需一行 if (!requireStaffOrAdmin(...)) return;，以后调整权限不用改业务代码。
    private boolean requireStaffOrAdmin(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return false;
        }
        String role = authUser.getRole();
        // 两个条件同时不满足才拒绝：角色既不是 ADMIN 也不是 STAFF（例如 CUSTOMER）→ 403。equalsIgnoreCase 忽略大小写，数据库枚举存的是大写，但这样写更健壮。
        if (!"ADMIN".equalsIgnoreCase(role) && !"STAFF".equalsIgnoreCase(role)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return false;
        }
        return true;
    }
}
