package com.luxury.hotel.servlet;

import com.luxury.hotel.dao.HotelDao;
import com.luxury.hotel.dao.RoomDao;
import com.luxury.hotel.dto.HotelDTO;
import com.luxury.hotel.dto.RoomDTO;
import com.luxury.hotel.security.AuthUser;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * /api/hotels/* 接口：酒店的查询（含按城市/国家/关键字搜索、附带最低房价）
 * 与维护操作。新增、修改、删除仅限 ADMIN。
 */
// 【文件导读】HotelServlet 是主站「酒店」资源的 JSON 接口入口，web.xml 把 /api/hotels/* 映射到本类。它同时承担两类职责：给浏览器脚本或外部客户端提供酒店/房间的只读查询，以及给管理员提供酒店的新增、修改、删除。
// 路由一览（{id} 都是 URL 路径里的酒店主键，对应 hotels.hotel_id）：
// ① GET /api/hotels 或 /api/hotels/：列表，可带查询参数 ?city=、?country=、?search=（任一出现就走 HotelDao.search 做忽略大小写的包含匹配），否则 HotelDao.findAll；结果带每家酒店的最低房价 minPrice。
// ② GET /api/hotels/{id}：单家酒店详情（不带 minPrice）；③ GET /api/hotels/{id}/rooms：该酒店全部房间；④ GET /api/hotels/{id}/available-rooms：只留实时房态为 AVAILABLE 的房间。
// ⑤ POST /api/hotels：新增酒店（仅 ADMIN）；⑥ PUT /api/hotels/{id}：整行修改（仅 ADMIN）；⑦ DELETE /api/hotels/{id}：删除（仅 ADMIN）。
// 谁在调用：管理后台 /admin 的酒店面板脚本 admin-dashboard.js 用 LUX.api 发 POST/PUT /hotels 与 DELETE /hotels/{id}，成功后弹 toast 并整页刷新；GET 系列在 JSP 页面里没有直接使用（首页、详情页由 ViewServlet 在服务器端直接调 HotelDao 渲染 JSP），主要供 REST 客户端和 React 对照版调用。
// 权限与调用链：浏览器 fetch（带或不带 Bearer 令牌）→ CorsFilter → JwtAuthFilter 解析令牌把 AuthUser 放进 request 属性 → AuthorizationRules：GET /api/hotels 开头属于公开路径，不带令牌也放行；非 GET 不公开，先要求已登录（未登录 401），而角色限制由本类 requireAdmin 再判一次（不是 ADMIN 回 403）→ Tomcat 按 web.xml 分发到本类 → doGet/doPost/doPut/doDelete → HotelDao / RoomDao 用 JDBC 读写 hotels、rooms、room_categories、room_amenities、amenities 表 → writeJson 写 JSON 或 setStatus 写空响应。
// JWT 与 Session：本类不读 HttpSession，身份完全来自 JwtAuthFilter 解析 JWT 后放进 request 的 authUser；页面路由（/home、/admin 等）才依赖 Session 里的登录快照。这样同一个接口可以被页面脚本、React 应用或 curl 调用。
// 错误格式有三种，都是父类 BaseApiServlet 提供的：writeError 返回 {"message":"..."}（鉴权、路径非法等简单错误）；writeErrorBody 返回 {timestamp,status,error,message}（酒店不存在）；writeValidationError 返回 {timestamp,status:400,error:"Validation Failed",errors:{字段:提示}}（请求体缺失）。数据库故障统一包成 ServletException，由基类兜底成 500 {"message":"Internal server error"}。
// 读代码顺序：先看 init() 拿到两个 DAO，再看 doGet 如何用路径段数区分详情/房间/可订房间，然后看 doPost/doPut/doDelete 的「解析 id → requireAdmin → 读 JSON → 调 DAO」四步，最后看 listHotels、parseSingleId、parseId、requireAdmin 四个私有方法。
public class HotelServlet extends BaseApiServlet {

    // hotelDao 负责 hotels 表的增删改查；roomDao 负责按酒店查房间（含房型、设施和实时推导的房态）。
    // 两个字段都声明为 private，只有本类方法能用；在 init() 里用同一个 DataSource 各创建一个实例，之后所有请求复用，因为 DAO 本身没有可变状态，多线程共享安全。
    private HotelDao hotelDao;
    // 为什么本类要持有 RoomDao：GET /api/hotels/{id}/rooms 和 /available-rooms 两个子资源挂在酒店路径下，直接复用 RoomDao 的查询，不必自己再写一遍 SQL。
    private RoomDao roomDao;

    // init() 在 Servlet 实例创建后由 Tomcat 调用一次；@Override 注解表示重写父类 GenericServlet 的 init()，方法签名写错会编译报错。
    // 流程：从 ServletContext（整个 Web 应用共享的上下文）取 DataSourceListener 启动时放进去的连接池 dataSource → 为空就抛 ServletException 让初始化失败 → 否则 new 出 HotelDao 和 RoomDao 保存到字段。
    // 失败后果：如果连接池没初始化成功，本 Servlet 初始化抛异常，访问 /api/hotels/* 会直接 500，而不是运行中途才报空指针。
    @Override
    public void init() throws ServletException {
        // getServletContext().getAttribute 取的是应用级属性（Object 类型），所以强制转换成 javax.sql.DataSource；连接池全局一份，所有 Servlet 和 DAO 共用。
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        // 构造器注入：DAO 构造器只保存连接池引用，不立刻连数据库；真正借连接发生在每次查询/更新时，用完由 try-with-resources 自动归还。
        hotelDao = new HotelDao(dataSource);
        // RoomDao 查房间时会联表 hotels、room_categories，并用 CASE 表达式按 bookings 实时推导「今天」的房态；本类只负责把结果转成 JSON，不重复写这些 SQL。
        roomDao = new RoomDao(dataSource);
    }

    // doGet 统一处理四个只读路由，靠 request.getPathInfo()（URL 去掉 /api/hotels 后的剩余部分）判断要做什么：
    // path 为 null 或 "/" → 列表（带可选查询参数 city、country、search）；path 为 "/{id}" → 单家酒店；"/{id}/rooms" → 全部房间；"/{id}/available-rooms" → 今天可订的房间；其他路径（如 /{id}/reviews）→ 404 Resource not found。
    // 为什么这些 GET 不用登录：AuthorizationRules 把 GET /api/hotels 开头列为公开路径，游客浏览酒店和房型不需要令牌；如果带了令牌，过滤器仍会解析出 authUser，只是本方法用不到。
    // 状态码：成功一律 200；id 不是数字 400；酒店不存在 404（{timestamp,status,error,message}）；子路径不认识 404（{"message":"Resource not found"}）；SQL 故障最终 500。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        String path = request.getPathInfo();
        // 没有子路径（GET /api/hotels 或 /api/hotels/）就是列表查询，交给私有方法 listHotels 处理并直接 return，不再往下拆路径。
        if (path == null || path.equals("/")) {
            listHotels(request, response);
            return;
        }
        // 把路径拆成段："/3" → ["3"]；"/3/rooms" → ["3","rooms"]；"/3/available-rooms" → ["3","available-rooms"]。第一段永远是酒店 id。
        // substring(1) 去掉开头的斜杠；split 返回 String[] 定长数组，segments.length 就是段数，后面用段数和第二段名字做路由分发。
        String[] segments = path.substring(1).split("/");
        // parseId 用 Long.parseLong 把第一段转成数字，失败返回 null；返回包装类 Long 是为了表示「无效」这个 null 状态。
        Long hotelId = parseId(segments[0]);
        // 第一段不是数字（例如 GET /api/hotels/abc 或 /api/hotels//rooms 拆出空串）直接回 400 Invalid hotel id，不查数据库。
        if (hotelId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
            return;
        }
        try {
            // 只有一段（如 /api/hotels/3）→ 查单家酒店详情。
            if (segments.length == 1) {
                // findById 返回 Optional<HotelDTO>：Optional 是「可能有值、也可能没有」的容器，查不到时是 Optional.empty() 而不是 null，调用方必须显式判断，减少空指针。
                // 这条查询不查 min_price 子查询，所以返回的 DTO 里 minPrice 为 null；详情页需要的是各房型自己的价格。
                Optional<HotelDTO> hotel = hotelDao.findById(hotelId);
                // isEmpty() 为真说明数据库没有这个 id 的酒店 → 回 404，错误体用 writeErrorBody 保持与原 Spring 版一致的 {timestamp,status,error,message} 结构，message 为 Hotel not found with id: 数字。
                if (hotel.isEmpty()) {
                    // 为什么用 writeErrorBody 而不是 writeError：需要带 timestamp、status、error 字段，和原 Spring 全局异常处理器的格式一致，对照版前端也能解析。
                    writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                            "Hotel not found with id: " + hotelId);
                    return;
                }
                // hotel.get() 从 Optional 里取出 HotelDTO，序列化成 JSON 对象返回，字段名来自 getter：hotelId、hotelName、hotelNameZh、description、address、city、country、starRating、contactNumber、email、image、createdAt、minPrice 等。
                writeJson(response, HttpServletResponse.SC_OK, hotel.get());
            // 两段且第二段是 rooms → 查该酒店全部房间。注意这里没有先确认酒店是否存在：不存在的酒店 id 会返回 200 和空数组 []，而不是 404。
            } else if (segments.length == 2 && segments[1].equals("rooms")) {
                // RoomDao.findByHotelId 返回 List<RoomDTO>：List 是有序集合，ArrayList 是其可扩容数组实现；每个 RoomDTO 带房号、楼层、容量、每晚价格、面积、图片、房型名，以及按「今天」实时推导的 roomStatus 和设施名称集合 amenities。
                List<RoomDTO> rooms = roomDao.findByHotelId(hotelId);
                // 直接返回 JSON 数组，例如 [{"roomId":1,"roomNumber":"101","pricePerNight":1288.00,"roomStatus":"AVAILABLE","amenities":["WiFi",...]}, ...]。
                writeJson(response, HttpServletResponse.SC_OK, rooms);
            // 两段且第二段是 available-rooms → 只返回实时房态为 AVAILABLE 的房间。
            // 如实说明：这里的「可订」只看「今天」这一天的房态，不是用户选的入住~离店区间；按日期区间查空房是 BookingServlet 的 /api/bookings/check 或 availability 接口负责的。
            } else if (segments.length == 2 && segments[1].equals("available-rooms")) {
                // findAvailableByHotelId 内部先查该酒店全部房间，再在 Java 里筛出 roomStatus 等于 AVAILABLE 的；酒店不存在时同样返回空数组而不是 404。
                List<RoomDTO> rooms = roomDao.findAvailableByHotelId(hotelId);
                // 返回筛选后的 JSON 数组；当前页面没有脚本直接调用这个接口，它主要面向 REST 客户端。
                writeJson(response, HttpServletResponse.SC_OK, rooms);
            } else {
                // 路径段数或第二段名字不认识（例如 /api/hotels/3/reviews、/api/hotels/3/rooms/extra）→ 404 {"message":"Resource not found"}。
                writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            }
        // 四个分支共用一个 try/catch：数据库异常统一包成 ServletException 抛给 BaseApiServlet，由基类记日志并返回 500 JSON，避免每个分支重复写错误处理。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // POST /api/hotels：新增一家酒店，仅管理员可用。
    // 步骤：① 只接受根路径（path 为 null 或 "/"），否则 404；② requireAdmin 校验登录与 ADMIN 角色，不通过时它已经写好 401/403 响应，这里直接 return；③ readJson 把请求体反序列化成 HotelDTO；④ 交给 HotelDao.insert 写库；⑤ 以 201 Created 返回补全了自增 hotelId 和 createdAt 的酒店 JSON。
    // 请求体字段（来自 admin-dashboard.js 的酒店表单）：hotelName、hotelNameZh、description、descriptionZh、address、addressZh、city、cityZh、country、countryZh、starRating、contactNumber、email、image。
    // 失败：未登录 401；已登录但不是 ADMIN 403；请求体是字面量 null 回 400 Validation Failed；空请求体或非法 JSON 会在 readJson 里抛 IOException，最终被基类兜底成 500；hotelName/address/city/country 这些数据库 NOT NULL 列缺失时会抛 SQLException 也变成 500（本接口没有做逐字段必填校验，靠管理页表单和 JS 兜底）。
    // 成功后页面表现：admin-dashboard.js 的 submitEntity 收到 201 后弹「酒店已创建」toast、关闭弹窗并延迟整页刷新，新酒店出现在列表里。
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        String path = request.getPathInfo();
        // 新增只允许 POST /api/hotels（或带尾斜杠），如果路径带了 id（POST /api/hotels/3）不属于新增语义，回 404。
        if (path != null && !path.equals("/")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // requireAdmin 返回 false 表示已经写好了 401（未登录）或 403（非 ADMIN）响应，调用方必须立刻 return，否则会继续执行并重复提交响应导致报错。
        // 注意 AuthorizationRules 在过滤器层只限制到「已登录」，CUSTOMER 调 POST /api/hotels 能通过过滤器，到这里才被 403 拦下——两层各管一段。
        if (!requireAdmin(request, response)) {
            return;
        }
        // readJson 是父类的泛型方法：传 HotelDTO.class 告诉 Jackson 要创建哪个类，它从请求体输入流读 JSON 并按字段名调用 setter 填充对象；JsonUtil 配置了忽略多余字段、支持日期类型，所以字段多了不会报错。
        // 为什么传 DTO 而不是手工 getParameter：这是 JSON 请求体（Content-Type: application/json），不是表单；用 DTO 可以一次拿到全部字段并自动做数字/日期类型转换。
        HotelDTO body = readJson(request, HotelDTO.class);
        // 请求体是字面量 null 时 Jackson 返回 null，这里回 400 Validation Failed；空请求体则会抛 IOException 变成 500，两种异常情况不同。
        if (body == null) {
            // Map.of 创建不可变的单键值映射（键和值都不能为 null），这里把错误描述为「request 字段缺失」；writeValidationError 输出 HTTP 400 和 {timestamp,status:400,error:"Validation Failed",errors:{request:"Request body is required"}}。
            // 这里写全限定名 java.util.Map.of 是因为文件顶部没有 import Map，功能与 import 后写 Map.of 完全一样。
            writeValidationError(response, java.util.Map.of("request", "Request body is required"));
            return;
        }
        try {
            // insert 会向 hotels 表写 15 列（hotel_id 由数据库自增），并用 RETURN_GENERATED_KEYS 读回新主键，返回一份带 hotelId、createdAt 的 HotelDTO；starRating 为 null 时默认 5.0。
            // HTTP 201 Created 表示「资源已创建」，比 200 更符合语义；响应 JSON 就是新建好的酒店对象。
            writeJson(response, HttpServletResponse.SC_CREATED, hotelDao.insert(body));
        // 数据库写入失败（例如必填列没有默认值且请求没传、字段超长）包成 ServletException，由基类转成 500。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // PUT /api/hotels/{id}：整行修改一家酒店，仅 ADMIN。
    // 步骤：parseSingleId 解析路径里的酒店 id（非法回 400）→ requireAdmin（401/403）→ readJson 读 HotelDTO（null 回 400）→ hotelDao.update 执行 UPDATE；返回 false 说明没有这个 id，回 404；返回 true 说明改到了，再用 findById 回读最新数据以 200 返回。
    // 请求体字段与 POST 相同；starRating 为 null 时 update 会写 SQL NULL，其他 NOT NULL 列如果传 null 会触发数据库约束错误变成 500。
    // 为什么改完还要 findById 回读：UPDATE 本身不返回行数据，回读能带回数据库当前真实值（包括 created_at 等没在请求里的字段），响应格式与 GET 详情一致。
    // 页面表现：admin-dashboard.js 编辑酒店弹窗提交后收到 200，弹「酒店已更新」并整页刷新。
    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        // parseSingleId 要求 pathInfo 恰好是 "/{id}" 一段；PUT /api/hotels 或 /api/hotels/3/rooms 都返回 null → 400 Invalid hotel id。
        Long hotelId = parseSingleId(request);
        // id 非法直接回 400，不进入权限判断和数据库操作。
        if (hotelId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
            return;
        }
        // 修改酒店同样只允许 ADMIN；普通顾客即使已登录也会收到 403 {"message":"Forbidden"}。
        if (!requireAdmin(request, response)) {
            return;
        }
        // 把请求体反序列化成 HotelDTO，后续整行覆盖 hotels 表的可编辑列。
        HotelDTO body = readJson(request, HotelDTO.class);
        // 请求体为 null 回 400 Validation Failed，与新增保持一致。
        if (body == null) {
            // 请求体为 null（字面量 null）时同样回 400 Validation Failed；PUT 是整行修改，没有请求体无法表达要改什么，所以直接拒绝。
            writeValidationError(response, java.util.Map.of("request", "Request body is required"));
            return;
        }
        try {
            // update 的 UPDATE 语句以 WHERE hotel_id = ? 结尾，executeUpdate 返回受影响行数；0 行说明数据库里没有这个 id（或值完全没变时 MySQL 驱动默认按匹配行数仍返回 1），所以 false 就回 404。
            if (!hotelDao.update(hotelId, body)) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Hotel not found with id: " + hotelId);
                return;
            }
            // orElseThrow() 在 Optional 为空时抛 NoSuchElementException（运行时异常），会走基类兜底成 500；正常刚更新成功的行一定查得到，这只是并发被删除时的极端兜底。
            writeJson(response, HttpServletResponse.SC_OK, hotelDao.findById(hotelId).orElseThrow());
        // 数据库异常包成 ServletException 交给基类变 500。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // DELETE /api/hotels/{id}：删除酒店，仅 ADMIN。
    // 步骤：parseSingleId 解析 id（非法 400）→ requireAdmin（401/403）→ hotelDao.deleteById；返回 false 说明 id 不存在回 404，成功回 204 No Content（无响应体）。
    // 如实说明真实限制：rooms、reviews、favorites、staff 等表都用外键引用 hotels.hotel_id 且没有级联删除，所以如果这家酒店下面还有房间、评价、收藏或员工，DELETE 会被数据库外键约束拒绝并抛 SQLException，最终变成 500；管理页删除按钮的 catch 会提示「删除失败」。正确做法是先清理关联数据再删酒店。
    // 页面表现：admin-dashboard.js 收到 204 后弹「酒店已删除」toast 并延迟刷新列表。
    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        // 从路径解析要删除的酒店 id；DELETE /api/hotels/abc 解析失败回 400。
        Long hotelId = parseSingleId(request);
        // id 非法直接 400 返回。
        if (hotelId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
            return;
        }
        // 删除是危险操作，必须 ADMIN；未登录 401、非管理员 403。
        if (!requireAdmin(request, response)) {
            return;
        }
        try {
            // executeUpdate 返回 0 表示没有这个 id 的行可删，回 404；返回大于 0 才继续回 204。
            if (!hotelDao.deleteById(hotelId)) {
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Hotel not found with id: " + hotelId);
                return;
            }
            // 204 表示删除成功且不需要返回内容；不写 JSON，前端 LUX.api 解析到 null 后只弹提示并刷新页面。
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        // 外键约束冲突等数据库错误在这里被包成 ServletException，最终由基类变成 500 JSON。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // 私有方法：处理 GET /api/hotels 列表查询，支持 ?city=、?country=、?search= 三个可选查询参数。
    // 参数含义：city 匹配酒店城市、country 匹配国家、search 匹配酒店英文名 hotel_name，都是「忽略大小写的包含匹配」（HotelDao 里会转小写并拼 %关键字%）。
    // 为什么没有单独返回类型：它直接把结果通过 writeJson 写到 response 里，所以返回 void。
    // 异常：SQLException 包成 ServletException 抛出，由基类统一 500。
    private void listHotels(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        // getParameter 读 URL 查询字符串里的参数（如 ?city=Shanghai）：没有这个参数返回 null；写成 ?city= 则返回空字符串 ""，二者不一样。
        String city = request.getParameter("city");
        // 同理读取国家筛选条件；参数名大小写敏感。
        String country = request.getParameter("country");
        // 读取关键字筛选条件；三个参数都是可选，不传就是 null。
        String search = request.getParameter("search");
        try {
            // 只要三个参数里任意一个不为 null 就走 search 动态拼条件；都没传（或只有别的参数）就走 findAll 查全部。
            // 细节：?city= 这种空串也算「不为 null」，会进入 search，但 HotelDao.normalize 对空串返回 null，相当于这个条件不参与过滤，最终仍返回全部酒店。
            List<HotelDTO> hotels = (city != null || country != null || search != null)
                    // search 在 Java 里用 StringBuilder 追加 AND LOWER(列) LIKE ?，值通过 PreparedStatement 绑定，不是把用户输入拼进 SQL，所以不会被 SQL 注入。
                    // search 和 findAll 都会带上子查询列 min_price（该酒店所有房间的最低每晚价格），页面卡片可以直接显示「¥xxx 起」。
                    ? hotelDao.search(city, country, search)
                    // 没有筛选条件时按 hotel_id 升序返回全部酒店，顺序稳定。
                    : hotelDao.findAll();
            // 把 List<HotelDTO> 序列化成 JSON 数组，HTTP 200 返回；没有酒店时是 []。
            writeJson(response, HttpServletResponse.SC_OK, hotels);
        // 列表查询的数据库异常包成 ServletException 交给基类变 500。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // 私有工具方法：用于 PUT / DELETE，把 pathInfo 解析成「恰好一段」的酒店 id，任何不合法形式返回 null。
    // 和 doGet 里的分段解析不同，这里不允许后面再跟 rooms 之类的子路径，因为修改和删除只针对酒店本身。
    private Long parseSingleId(HttpServletRequest request) {
        // 没有子路径（PUT/DELETE /api/hotels）时返回 null，调用方回 400。
        String path = request.getPathInfo();
        if (path == null || path.equals("/")) {
            return null;
        }
        String[] segments = path.substring(1).split("/");
        // 超过一段（如 /api/hotels/3/rooms）返回 null；恰好一段才交给 parseId 转数字。
        if (segments.length != 1) {
            return null;
        }
        // 复用 parseId 做数字转换，失败返回 null，解析逻辑只有一份。
        return parseId(segments[0]);
    }

    // 私有工具方法：把字符串转成 Long，成功返回数字，失败（NumberFormatException）返回 null。
    // 返回包装类 Long 而不是 long，才能用 null 表示解析失败；调用方统一判 null 回 400。
    private Long parseId(String value) {
        try {
            // Long.parseLong 接受可选正负号；"12abc"、""、"1.5" 都会抛 NumberFormatException。
            return Long.parseLong(value);
        // 捕获格式异常转成 null，不把 500 暴露给用户。
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // 私有鉴权方法：确认当前请求是管理员，返回 true 表示放行，false 表示已经写好错误响应、调用方应立即 return。
    // 为什么要它自己写响应再返回布尔值：doPost/doPut/doDelete 三个方法都需要同一套判断，抽出来避免重复；返回布尔值让调用方用 if (!requireAdmin(...)) return; 一行处理。
    // 判断顺序：先看 authUser 是否为 null（未登录 → 401），再看角色是否 ADMIN（不区分大小写，非 ADMIN → 403）。
    private boolean requireAdmin(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        // 读取 JwtAuthFilter 校验令牌后放进 request 属性 authUser 的登录用户；没带令牌或令牌失效时是 null。
        AuthUser authUser = authUser(request);
        // 未登录回 401 {"message":"Unauthorized"}。正常请求在过滤器层就会被拦，这里是 Servlet 自己的兜底判断。
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return false;
        }
        // 角色不是 ADMIN 回 403。为什么把常量 "ADMIN" 写在前面调用 equalsIgnoreCase：authUser.getRole() 万一是 null，常量在前不会空指针；忽略大小写是为了兼容数据里写成 admin 的情况。
        if (!"ADMIN".equalsIgnoreCase(authUser.getRole())) {
            // 403 Forbidden 表示「已登录但没权限」，和 401「没登录」区分开；页面脚本收到后 toast 显示 Forbidden。
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return false;
        }
        return true;
    }
}
