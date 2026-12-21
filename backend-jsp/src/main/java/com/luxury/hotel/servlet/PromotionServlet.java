package com.luxury.hotel.servlet;

import com.luxury.hotel.dto.PromotionDTO;
import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.service.PromotionService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

/**
 * /api/promotions/* 接口：包含促销码校验（GET /verify/{code}）以及管理员端的
 * 活动增删改查。
 */
// 【文件导读】PromotionServlet 是主站「优惠活动 / 优惠码」的 JSON 接口入口，web.xml 把 /api/promotions/* 映射到本类。数据在 promotions 表：promotion_id、title（活动标题，同时就是优惠码，没有单独的 code 列）、discount_percentage（折扣百分比，decimal(5,2)）、start_date、end_date、status（varchar(20)，管理端只提供 ACTIVE / EXPIRED）。
// 五条路由：① GET /api/promotions/verify/{code}：顾客在预订向导里校验优惠码，成功回 200 和 PromotionDTO，失败回 404（不存在或状态不是 ACTIVE）或 400（还没开始 / 已过期）；② GET /api/promotions（或 /）：管理员查全部活动，回 200 数组；③ POST /api/promotions（或 /）：管理员新增，回 201；④ PUT /api/promotions/{id}：管理员修改，回 200；⑤ DELETE /api/promotions/{id}：管理员删除，回 204。
// 页面里谁在调：① /book 预订向导第 3 步「优惠码」，booking-wizard.js 把输入 trim 并转大写后发 GET /promotions/verify/{code}，成功就在页面上显示「已应用 xx% 折扣」并按折扣重算总价，失败就清空优惠码、恢复原价并 toast 服务端提示；② 管理后台 /admin 的优惠券面板，admin-dashboard.js 用 LUX.api 发 POST/PUT /promotions 和 DELETE /promotions/{id}，成功后弹 toast 并整页刷新。管理页首屏的表格不是走 GET 接口，而是 ViewServlet.adminDashboard() 在服务器端直接调 PromotionService.getAllPromotions() 渲染 JSP。
// 权限与调用链：浏览器 fetch（Authorization: Bearer 访问令牌）→ CorsFilter → JwtAuthFilter 验签、查库得到 AuthUser 放进 request 属性 → AuthorizationRules：/api/promotions 开头要求角色为 ADMIN 或 CUSTOMER（未登录 401，STAFF 403），所以校验优惠码也需要登录，不是匿名接口 → Tomcat 分发到本类 → doGet/doPost/doPut/doDelete → PromotionService 用 JDBC 读写 promotions 表 → writeJson 或 setStatus 写响应。
// 本类不读 HttpSession，身份来自 JWT；页面路由（/book、/admin）才用 Session 保存登录快照。错误格式：本类自己判的鉴权和路径错误用 writeError 返回 {"message":"..."}；Service 抛的 ApiException 由 BaseApiServlet 转成 {timestamp,status,error,message}；请求体为字面量 null 用 writeValidationError 返回 400 + errors；数据库异常包成 ServletException，最终由基类变 500 JSON。
// 日期校验的真实边界（答辩重点）：verifyPromoCode 会检查今天是否在 start_date ~ end_date 之间（含两端），已过期还会把数据库 status 改成 EXPIRED 再回 400；但下单时 BookingService.findActivePromotion 只按 LOWER(title)=LOWER(?) AND status='ACTIVE' 查折扣，不检查日期。所以如果某个活动已经过期但一直没人调用 verify，数据库里 status 仍是 ACTIVE，绕过向导直接 POST /api/bookings 仍可能按它的折扣算钱；反过来，还没到开始日期但 status=ACTIVE 的活动，verify 会拒绝，而下单接口会接受。这是当前实现的真实限制，不要说成「下单时严格校验活动日期」。
// 另外两个限制：新增/修改接口没有校验「开始日期不能晚于结束日期」「折扣必须在合理范围」「标题不能重复」，只依赖管理页表单的 required 和下拉选项；直接调接口传 null 日期会在 Date.valueOf 处抛异常变成 500，标题重复能插入多条，verify 用 LIMIT 1 只会命中其中一条。
// 读代码顺序：先看 doGet 的 verify 分支和日期判断，再看 doPost/doPut/doDelete 的「解析 id → requireAdmin → 读 JSON → 调 Service」，最后看 parseSingleId 和 requireAdmin。
public class PromotionServlet extends BaseApiServlet {

    // promotionService 是优惠活动业务层对象，负责校验促销码、查询/新增/修改/删除活动；本类只做 HTTP 层的路径分发、鉴权和请求体反序列化。
    // 在 init() 里创建一次并被所有请求复用；PromotionService 只持有只读的 DataSource，没有请求级状态，所以 Servlet 单例并发调用安全。
    private PromotionService promotionService;

    // init() 由 Tomcat 在 Servlet 实例化后调用一次；@Override 表示重写父类 GenericServlet 的 init()。
    // 流程：从 ServletContext 取出 DataSourceListener 启动时放入的连接池 → 为 null 抛 ServletException → 否则 new PromotionService(dataSource) 保存。
    // 失败后果：连接池缺失时本 Servlet 初始化失败，所有优惠活动接口都会 500。
    @Override
    public void init() throws ServletException {
        // ServletContext 是应用级共享上下文，getAttribute 返回 Object，因此强转为 DataSource；连接池全局一份，Service 每次查询时自己借连接、用完自动归还。
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        // 构造器注入：把连接池交给 PromotionService 保存，Service 不自己创建连接池；这样 ViewServlet 也能用同一个连接池 new 一个 PromotionService 做首屏渲染，行为一致。
        promotionService = new PromotionService(dataSource);
    }

    // doGet 处理两种查询：GET /api/promotions/verify/{code} 校验优惠码（顾客和向导用）；GET /api/promotions 或 / 查询全部活动（仅管理员）。
    // 为什么先判 /verify/ 前缀：它和根路径列表的语义完全不同，而且校验优惠码不需要管理员；判断顺序先匹配更具体的 /verify/，再处理根路径列表。
    // 失败状态码：路径不认识 404 Resource not found；未登录由过滤器 401；STAFF 调 verify 被过滤器 403；非管理员调列表被 requireAdmin 403；优惠码不存在/非 ACTIVE 404；未开始/已过期 400；数据库异常最终 500。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // 以 /verify/ 开头表示校验优惠码：例如 GET /api/promotions/verify/WELCOME10 时 pathInfo 是 "/verify/WELCOME10"。
        // 这里没有调用 requireAdmin，因为普通顾客在下单前就要校验优惠码；但过滤器层仍然要求已登录且角色为 ADMIN 或 CUSTOMER。
        if (path != null && path.startsWith("/verify/")) {
            // "/verify/".length() 是 8，substring(8) 取出优惠码本身；Tomcat 已对路径做过 URL 解码，所以前端 encodeURIComponent 编码的空格等会还原。
            // 细节：如果请求 /api/promotions/verify/（后面为空），code 是空串 ""，Service 会按 LOWER(title)=LOWER('') 查不到，最终回 404；如果 code 里带首尾空格，本类和 Service 都不会 trim，也会查不到（向导提交前已经 trim 过）。
            String code = path.substring("/verify/".length());
            try {
                // verifyPromoCode 的校验顺序：先按 LOWER(title)=LOWER(?) 且 status='ACTIVE' 查活动 id（查不到抛 404 Promo code not found or is inactive.）→ 用 LocalDate.now() 比较日期：今天早于 start_date 抛 400 This promotion code is not active yet.；今天晚于 end_date 先把数据库 status 改成 EXPIRED 再抛 400 This promotion code has expired.；否则返回 PromotionDTO。
                // 成功时 200 返回 JSON，例如 {"promotionId":1,"title":"WELCOME10","discountPercentage":10.00,"startDate":"2026-12-01","endDate":"2026-12-31","status":"ACTIVE"}；向导用 title 和 discountPercentage 显示优惠并重算总价。
                // 日期例子（闭区间，开始日和结束日当天都算有效）：活动 2026-12-01 到 2026-12-31，今天 2026-12-21 → 200 通过；今天 2026-11-30 → 400 还没开始，数据库状态不变；今天 2027-01-01 → 数据库 status 被改成 EXPIRED 并回 400，之后再拿这个码校验会因 status 不是 ACTIVE 直接 404。
                // 失败时 ApiException 不会被本方法捕获，而是冒泡到 BaseApiServlet 转成 {timestamp,status,error,message}；向导 catch 后清空优惠码、恢复原价，并 toast 显示 message。
                writeJson(response, HttpServletResponse.SC_OK, promotionService.verifyPromoCode(code));
            // 校验优惠码时的数据库异常包成 ServletException 抛给基类，最终变 500 JSON。
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        // 根路径（GET /api/promotions 或 /api/promotions/）是管理端「查全部活动」，必须先过 requireAdmin。
        if (path == null || path.equals("/")) {
            // requireAdmin 返回 false 时已经写好 401（未登录）或 403（非管理员）响应，这里直接 return，不再查询。
            // 注意：顾客调用 /verify/ 不需要管理员，只有列表和增删改才要求 ADMIN。
            if (!requireAdmin(request, response)) {
                return;
            }
            try {
                // getAllPromotions 按 promotion_id 升序返回 List<PromotionDTO>；Service 的 map() 会根据今天日期把展示状态推导成 UPCOMING（未开始）或 EXPIRED（已过期），其余沿用数据库存储值，这种推导只影响返回的 JSON，不会写回数据库。
                writeJson(response, HttpServletResponse.SC_OK, promotionService.getAllPromotions());
            // 查列表的数据库异常包成 ServletException，由基类变 500。
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        // 既不是 /verify/ 开头也不是根路径（例如 GET /api/promotions/5）回 404 {"message":"Resource not found"}。
        writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
    }

    // POST /api/promotions：管理员新增优惠活动。
    // 步骤：只接受根路径（path 为 null 或 "/"），带子路径回 404 → requireAdmin（401/403）→ readJson 反序列化成 PromotionDTO（null 回 400）→ promotionService.createPromotion 插入并回读 → 201 Created 返回新活动 JSON。
    // 请求体字段（admin-dashboard.js 的优惠券表单）：title（JS 会先转大写）、discountPercentage（数字）、startDate、endDate（yyyy-MM-dd 字符串，Jackson 转 LocalDate）、status（ACTIVE 或 EXPIRED）。
    // 失败与边界：未登录 401；非 ADMIN 403；请求体字面量 null 回 400 Validation Failed；空请求体或非法 JSON 抛 IOException 最终 500；Service 里 status 为 null 时默认 ACTIVE，但 startDate/endDate 为 null 会在 Date.valueOf 抛 NullPointerException 变成 500；不校验开始日是否早于结束日、折扣是否在 0~100、标题是否重复。
    // 成功后页面表现：admin-dashboard.js 的 submitEntity 收到 201 后弹「优惠券已创建」、关闭弹窗并延迟整页刷新。
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // 新增只允许 POST /api/promotions（或带尾斜杠）；如果路径带了 id 之类的内容（POST /api/promotions/3）不属于新增语义，回 404。
        if (path != null && !path.equals("/")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // 新增活动仅管理员可做；AuthorizationRules 在过滤器层只限制到 ADMIN/CUSTOMER，CUSTOMER 能通过过滤器但会在这里被 403 拦下。
        if (!requireAdmin(request, response)) {
            return;
        }
        // readJson 是父类提供的泛型方法，用 Jackson 把请求体 JSON 转成 PromotionDTO：title/status 是字符串，discountPercentage 是 BigDecimal，startDate/endDate 是 LocalDate（JsonUtil 注册了 JavaTimeModule，能识别 "2026-12-01" 这种 ISO 日期字符串）。
        PromotionDTO body = readJson(request, PromotionDTO.class);
        // 请求体是字面量 null 时 Jackson 返回 null，回 400 Validation Failed；空请求体则会在 readJson 里抛 IOException 变成 500。
        if (body == null) {
            // Map.of 创建不可变单键映射；writeValidationError 输出 HTTP 400 和 {timestamp,status:400,error:"Validation Failed",errors:{request:"Request body is required"}}。
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        try {
            // createPromotion 把 title、discountPercentage、startDate、endDate、status 插入 promotions 表（status 为空时默认 ACTIVE），再用自增主键回读完整活动，HTTP 201 返回。
            // 返回的 status 可能被 map() 按日期推导成 UPCOMING（例如新活动开始日在明天，即使数据库存的是 ACTIVE，接口返回也是 UPCOMING），页面据此显示不同颜色的状态徽章。
            writeJson(response, HttpServletResponse.SC_CREATED, promotionService.createPromotion(body));
        // 数据库异常（如列超长、约束失败）包成 ServletException，最终由基类变 500 JSON。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // PUT /api/promotions/{id}：管理员修改优惠活动。
    // 步骤：parseSingleId 解析路径里的活动 id（非法回 400）→ requireAdmin（401/403）→ readJson 读 PromotionDTO（null 回 400）→ promotionService.updatePromotion；Service 先 SELECT 1 确认活动存在（不存在抛 404），再 UPDATE 全部业务字段并回读 → 200 返回更新后的活动。
    // 请求体字段与新增相同；区别是更新时 status 直接取请求里的值，没有默认值：如果直接调接口不传 status，数据库 status 列 NOT NULL 会报 SQLException，最终变成 500；管理页的下拉框只提供 ACTIVE 和 EXPIRED，所以页面提交不会缺。
    // 同样没有校验日期先后、折扣范围和标题唯一性；startDate/endDate 为 null 时 Date.valueOf 抛异常变 500。
    // 页面表现：admin-dashboard.js 编辑优惠券提交后收到 200，弹「优惠券已更新」并整页刷新。
    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // parseSingleId 要求 pathInfo 恰好是 "/{id}" 一段；PUT /api/promotions 或 /api/promotions/1/2 都返回 null，调用方回 400。
        Long promotionId = parseSingleId(request.getPathInfo());
        // id 非法直接回 400 Invalid promotion id，不进入权限判断和数据库操作。
        if (promotionId == null) {
            // 400 表示客户端传的路径参数不合法，和 404「活动不存在」区分开。
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid promotion id");
            return;
        }
        // 修改活动仅 ADMIN；非管理员收到 403 {"message":"Forbidden"}。
        if (!requireAdmin(request, response)) {
            return;
        }
        // 把请求体反序列化成 PromotionDTO，用于整行覆盖活动字段。
        PromotionDTO body = readJson(request, PromotionDTO.class);
        // 请求体为 null 回 400 Validation Failed，与新增一致。
        if (body == null) {
            // 参数校验失败统一回 400 + errors 结构。
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        try {
            // updatePromotion 成功返回更新后重新查出的 PromotionDTO；活动不存在时 Service 抛 ApiException(404, "Promotion not found with id: 数字")，由基类转成 404 错误体。
            writeJson(response, HttpServletResponse.SC_OK,
                    promotionService.updatePromotion(promotionId, body));
        // 数据库异常包成 ServletException，最终由基类记日志并回 500 JSON。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // DELETE /api/promotions/{id}：管理员删除优惠活动。
    // 步骤：parseSingleId 解析 id（非法回 400）→ requireAdmin（401/403）→ promotionService.deletePromotion 执行物理 DELETE；删除 0 行说明活动不存在，Service 抛 ApiException(404)，由基类转成 404；成功回 204 No Content（无响应体）。
    // 为什么可以物理删除：bookings 表不记录用过哪个优惠码，promotions 也没有被其他表外键引用，删掉不会破坏历史订单；但历史订单上的折扣金额已经算进 total_amount，不受影响。
    // 页面表现：admin-dashboard.js 确认弹窗后发 DELETE，收到 204 弹「优惠券已删除」并延迟刷新列表。
    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // 从路径解析要删除的活动 id；DELETE /api/promotions/abc 解析失败返回 null。
        Long promotionId = parseSingleId(request.getPathInfo());
        // id 非法回 400 Invalid promotion id。
        if (promotionId == null) {
            // 与 PUT 使用同样的错误提示，方便前端统一处理。
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid promotion id");
            return;
        }
        // 删除活动仅 ADMIN；未登录 401、非管理员 403。
        if (!requireAdmin(request, response)) {
            return;
        }
        try {
            // deletePromotion 执行 DELETE FROM promotions WHERE promotion_id = ?，executeUpdate 返回 0 时抛 ApiException(404, "Promotion not found with id: 数字")；否则正常返回，Servlet 回 204。
            promotionService.deletePromotion(promotionId);
            // 204 No Content 表示删除成功且没有响应体；前端 LUX.api 解析到 null 后只弹成功提示并刷新页面。
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        // 数据库异常包成 ServletException，最终由基类变 500 JSON。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // 私有工具方法：把 pathInfo 解析成「恰好一段」的活动 id，任何不合法形式返回 null，由 doPut/doDelete 回 400。
    // 返回包装类 Long 而不是基本类型 long，是为了用 null 表示「解析失败」；和 doGet 的 /verify/{code} 不同，这里只接受纯数字 id。
    private Long parseSingleId(String path) {
        // 没有 id 的情况：path 为 null（PUT/DELETE /api/promotions）、长度不足 2（只有 "/" 或空串）或者就是 "/"，一律返回 null。
        if (path == null || path.length() < 2 || path.equals("/")) {
            return null;
        }
        // substring(1) 去掉开头斜杠，split("/") 拆成字符串数组："/3" → ["3"]，"/3/4" → ["3","4"]。
        String[] segments = path.substring(1).split("/");
        // 必须恰好一段："/3/4" 这种多段路径返回 null → 400；"/3/" 末尾空段被 split 默认丢弃，等价于 "/3"。
        if (segments.length != 1) {
            return null;
        }
        try {
            // 把第一段转成 long；"abc"、"1.5"、"" 会抛 NumberFormatException，被下面的 catch 转成 null。
            return Long.parseLong(segments[0]);
        // 捕获数字格式异常并返回 null，把非法输入归为客户端 400 问题而不是 500。
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // 私有鉴权方法：确认当前用户是管理员。返回 true 放行；返回 false 表示已写好 401 或 403 响应，调用方应立即 return。
    // 为什么只声明 throws IOException：方法体只调用 writeError 写 JSON，不访问数据库，不会抛 ServletException。
    // 本类有四处调用：doGet 查全部活动、doPost 新增、doPut 修改、doDelete 删除；/verify/ 校验优惠码不走它，只要求过滤器层的已登录 ADMIN/CUSTOMER。
    private boolean requireAdmin(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // 读取 JwtAuthFilter 校验 JWT 后放进 request 属性的登录用户；令牌缺失、过期或用户被停用时是 null。
        AuthUser authUser = authUser(request);
        // 未登录回 401 {"message":"Unauthorized"}，调用方收到 false 后直接返回。
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return false;
        }
        // 角色不是 ADMIN 回 403 {"message":"Forbidden"}；常量 "ADMIN" 写在前面调用 equalsIgnoreCase 可以避免 getRole() 为 null 时空指针，并忽略大小写。
        if (!"ADMIN".equalsIgnoreCase(authUser.getRole())) {
            // 403 表示「已登录但权限不足」，和 401「未登录/令牌无效」区分；前端 LUX.api 会把 message 取出抛成 Error 并 toast 显示。
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return false;
        }
        return true;
    }
}
