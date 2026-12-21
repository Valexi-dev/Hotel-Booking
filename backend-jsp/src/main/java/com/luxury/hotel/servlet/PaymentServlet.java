package com.luxury.hotel.servlet;

import com.luxury.hotel.dto.PaymentRequest;
import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.service.PaymentService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * /api/payments/* 接口：提交支付、按订单查询支付记录、管理员查看全部支付与退款。
 */
// 【文件导读】PaymentServlet 是主站「支付」的 JSON 接口入口，web.xml 把 /api/payments/* 映射到本类。它本身只做路由、权限和参数预检，真正的支付规则和事务都在 PaymentService 里完成。
// 路由一览（这是 REST 接口，返回 JSON，不是页面路由；页面 /book 由 ViewServlet 渲染 JSP）：
// ① POST /api/payments（或带尾斜杠）：提交支付。请求体是 JSON：bookingId、amount、paymentMethod，银联方式还会带 cardNumber、cvv、expiryDate；成功回 201 和 PaymentDTO（含 paymentId、transactionId、paymentStatus=COMPLETED、paymentDate）；仅登录的 ADMIN/CUSTOMER 可调。
// ② GET /api/payments（或 /api/payments/）：管理员查看全部支付记录，回 200 和 PaymentDTO 数组；仅 ADMIN，非管理员 403。
// ③ GET /api/payments/booking/{bookingId}：按订单号查支付记录，回 200 和单条 PaymentDTO；找不到时由 Service 抛 404。注意这里没有校验订单归属，任何已登录的 ADMIN/CUSTOMER 知道 bookingId 就能查到（Service 注释也如实说明了）。
// ④ POST /api/payments/{paymentId}/refund：管理员退款，成功回 200 和状态为 REFUNDED 的 PaymentDTO，同时 Service 会把订单改为 CANCELLED、刷新房态并给用户发退款通知。
// 页面里谁在调：/book 预订向导第 5 步「确认支付」由 booking-wizard.js 触发，先 POST /api/bookings 建一笔 PENDING 订单（续付时复用已有订单），再 POST /payments 提交 {bookingId, amount, paymentMethod, cardNumber, cvv, expiryDate}；成功后把返回的 transactionId 填进收据编号并切到收据步骤，失败时保留 pendingBooking 可原地重试。管理后台页面目前没有退款按钮，GET 列表、按订单查、退款三个接口主要供 REST 客户端调用。
// 权限与调用链：浏览器 fetch（Authorization: Bearer 访问令牌）→ CorsFilter → JwtAuthFilter 验签、查库把 AuthUser 放进 request 属性 → AuthorizationRules：/api/payments 开头要求角色为 ADMIN 或 CUSTOMER（未登录 401，STAFF 403）→ BaseApiServlet.service() → 本类 doGet/doPost → PaymentService（借连接、关自动提交开事务、行锁订单、业务校验、写 payments/bookings/rooms/notifications、提交或回滚）→ writeJson 写 JSON。
// 身份机制说明：本类不读 HttpSession；登录身份来自 JWT 令牌解析出的 authUser，Service 用 authUser.getId() 校验「只能付自己的订单」。页面路由靠 Session 保存 ViewUser，两者不要混为一谈。
// 异常与状态码口径：参数缺失或业务规则不满足时，Service 抛 ApiException（400/401/403/404），BaseApiServlet 统一转成 {timestamp,status,error,message}；本类自己的参数预检用 writeValidationError 返回 400 和 errors 字段；SQLException 被本类包成 ServletException，最终由基类兜底成 500 {"message":"Internal server error"}。
// 重要前提：这是模拟支付，没有接银行或第三方网关，不会真的扣钱；支付成功只是通过校验后改数据库。
// 读代码顺序：先看 doGet 的三条分支，再看 doPost 如何区分「提交支付」与「退款」，然后重点看 processPayment 的参数校验，最后看 parseId 和 requireAdmin 两个工具方法。
public class PaymentServlet extends BaseApiServlet {

    // paymentService 是支付业务层对象，封装了支付、退款、查全部支付、按订单查支付等逻辑；本类只负责 HTTP 层的路径分发、鉴权和请求体预检。
    // 在 init() 里创建一次、之后所有请求复用；PaymentService 内部只持有 DataSource 和 NotificationDao 两个只读引用，没有请求级可变状态，因此 Servlet 单例并发调用是安全的。
    private PaymentService paymentService;

    // init() 由 Tomcat 在 Servlet 实例化后调用一次；@Override 注解表示重写父类 GenericServlet 的 init()，签名写错会编译失败。
    // 步骤：从 ServletContext 取 DataSourceListener 启动时放好的连接池 → 为 null 抛 ServletException → 否则 new PaymentService(dataSource) 保存。
    // 失败后果：连接池不可用时本 Servlet 初始化失败，支付相关接口全部 500。
    @Override
    public void init() throws ServletException {
        // ServletContext 是应用级共享上下文，属性取出的是 Object，需要强转为 javax.sql.DataSource；连接池全局唯一，Service 每次 dataSource.getConnection() 借连接、用完自动归还。
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        // 构造器注入连接池：PaymentService 的构造器里还会顺手 new 一个 NotificationDao(dataSource)，让支付成功/退款时的站内通知能和支付更新共用同一个事务连接。
        paymentService = new PaymentService(dataSource);
    }

    // doGet 处理两种查询：根路径 GET /api/payments 查全部支付（仅 ADMIN）；GET /api/payments/booking/{bookingId} 按订单查支付（已登录的 ADMIN/CUSTOMER 都可）。
    // 为什么用 getPathInfo 判断：它等于 URL 去掉 /api/payments 后的剩余部分，根路径时是 null 或 "/"，按订单查时是 "/booking/7"。
    // 失败状态码：未登录 401、非 ADMIN 查列表 403、bookingId 非法 400、支付记录不存在 404（Service 抛 ApiException）、其它路径 404 Resource not found、数据库异常最终 500。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // 根路径（GET /api/payments 或 /api/payments/）是「查全部支付」，属于管理端能力，必须先过 requireAdmin。
        if (path == null || path.equals("/")) {
            // requireAdmin 返回 false 时已经写好 401（未登录）或 403（非管理员）的 JSON 响应，这里立刻 return，避免继续查询并重复写响应。
            if (!requireAdmin(request, response)) {
                return;
            }
            try {
                // getAllPayments 返回 List<PaymentDTO>，按 payment_id 升序查整张 payments 表（没有分页，数据量大时需要注意）；writeJson 以 HTTP 200 返回 JSON 数组。
                writeJson(response, HttpServletResponse.SC_OK, paymentService.getAllPayments());
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        // 以 /booking/ 开头的路径走「按订单查支付」：例如 GET /api/payments/booking/7 时 path 是 "/booking/7"。
        if (path.startsWith("/booking/")) {
            // "/booking/".length() 是 9，substring(9) 取订单号部分；"/booking/7" → "7"，"/booking/abc" → "abc" 转数字失败返回 null。
            Long bookingId = parseId(path.substring("/booking/".length()));
            // 订单号非法（空、非数字、带多余斜杠）回 400 Invalid booking id，不查数据库。
            if (bookingId == null) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid booking id");
                return;
            }
            try {
                // getPaymentByBookingId 返回 PaymentDTO，成功时 200 返回 JSON，例如 {"paymentId":5,"bookingId":7,"amount":900.00,"paymentMethod":"WeChat Pay","transactionId":"TXN-...","paymentStatus":"COMPLETED","paymentDate":"2026-12-21T10:20:00"}。
                // 找不到支付记录时 Service 抛 ApiException(404, "Payment not found for booking id: 7")，不会走到这行 writeJson，而是由 BaseApiServlet 转成 404 错误体。
                // 权限提醒：本分支没有调 requireAdmin，也没有比对订单是否属于当前用户；过滤器只保证调用者是已登录的 ADMIN 或 CUSTOMER。
                writeJson(response, HttpServletResponse.SC_OK,
                        paymentService.getPaymentByBookingId(bookingId));
            // 数据库异常包成 ServletException 抛给 BaseApiServlet，最终变 500 JSON。ApiException 是运行时异常，不在这里被捕获，会直接冒泡到基类按 404 处理。
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        // 既不是根路径也不是 /booking/ 开头（例如 GET /api/payments/5）回 404 {"message":"Resource not found"}。
        writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
    }

    // doPost 处理两种写操作：根路径 POST /api/payments 提交支付；POST /api/payments/{paymentId}/refund 管理员退款。
    // 注意处理顺序：先解析 refund 路径里的 paymentId 并校验（非法回 400），再调 requireAdmin 校验管理员（401/403），最后才调用 Service；所以已登录顾客对 /api/payments/abc/refund 会先收到 400，对合法 id 才收到 403。
    // 边界情况如实说明：如果 POST /api/payments/refund（没有 paymentId），path 恰好是 "/refund"，substring(1, 0) 会抛 StringIndexOutOfBoundsException，被基类兜底成 500；正常调用都会带 id。
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // 根路径就是提交支付，交给私有方法 processPayment 处理并直接 return，不再看后面的退款分支。
        if (path == null || path.equals("/")) {
            // 把「预检 + 调 PaymentService.processPayment + 写 201 响应」抽到私有方法里，避免 doPost 过长；它自己会处理所有响应，本方法调用后直接 return。
            processPayment(request, response);
            return;
        }
        // 以 /refund 结尾的路径是退款，例如 /api/payments/5/refund；用 endsWith 而不是精确匹配，是因为前面还有变动的 paymentId。
        if (path.endsWith("/refund")) {
            // 以 "/5/refund" 为例：长度 9，减 "/refund".length()（7）得 2，substring(1, 2) 正好取出 "5"，即去掉开头斜杠和结尾的 /refund。
            String idPart = path.substring(1, path.length() - "/refund".length());
            // 把截出来的字符串转成数字，失败返回 null。
            Long paymentId = parseId(idPart);
            // paymentId 非法（如 /abc/refund、/5/6/refund）回 400 Invalid payment id。
            if (paymentId == null) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid payment id");
                return;
            }
            // 退款是管理员操作：未登录 401、已登录但不是 ADMIN 403；普通顾客不能自己调退款，取消订单走的是 /api/bookings/{id}/cancel。
            if (!requireAdmin(request, response)) {
                return;
            }
            try {
                // refundPayment 在一个事务里校验：支付存在且为 COMPLETED、对应订单处于 PENDING 或 CONFIRMED；然后支付改 REFUNDED、订单改 CANCELLED、刷新房态、写退款通知。成功回 200 和更新后的 PaymentDTO。
                // 失败情况：支付不存在 404；支付不是 COMPLETED 或订单已入住/已完成/已取消时 Service 抛 ApiException(400)；数据库异常最终 500。
                writeJson(response, HttpServletResponse.SC_OK, paymentService.refundPayment(paymentId));
            // 退款时的数据库异常包成 ServletException，由基类记日志并回 500 JSON；Service 内部已先回滚事务，不会留下「支付已退款但订单没取消」的半成品。
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        // POST 到既不是根路径也不以 /refund 结尾的路径（如 /api/payments/5）回 404 Resource not found。
        writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
    }

    // 私有方法：处理 POST /api/payments 提交支付，负责 HTTP 层的登录兜底、请求体反序列化和必填字段预检，然后把真正的业务交给 PaymentService.processPayment。
    // 参数 request/response 就是本次请求和响应；没有返回值，结果直接写到 response：成功 201 + PaymentDTO JSON，预检失败 400 + Validation Failed JSON，业务失败由 Service 抛 ApiException 交给基类。
    // 为什么 Servlet 和 Service 都做一遍参数校验：Servlet 这层是为了尽早给前端明确的字段级错误（errors 里能指出是 bookingId 还是 amount 缺了），Service 那层是防止别的调用方绕过 Servlet 直接把空值带进 SQL。
    private void processPayment(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        // readJson 是父类提供的泛型方法，用 Jackson 把请求体 JSON 反序列化成 PaymentRequest：bookingId 转 Long、amount 转 BigDecimal（精确十进制，适合金额）、paymentMethod/cardNumber/cvv/expiryDate 转字符串。
        // 前端 booking-wizard.js 发的 amount 是 Number(Number(total).toFixed(2))，JSON 里是数字，Jackson 能直接转 BigDecimal；多余的未知字段会被 JsonUtil 的配置忽略。
        // 如果请求体为空或不是合法 JSON，readJson 会抛 IOException，最终由基类兜底成 500；只有字面量 null 才会返回 null 走到下一个 if。
        PaymentRequest body = readJson(request, PaymentRequest.class);
        // 请求体是字面量 null 时回 400 Validation Failed，errors 里写 request: Request body is required。
        if (body == null) {
            // Map.of 创建不可变的单键值 Map，writeValidationError 输出 HTTP 400 和 {timestamp,status:400,error:"Validation Failed",errors:{request:"Request body is required"}}。
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        // 为什么用 LinkedHashMap 而不是 Map.of：这里要逐个 put 多个字段错误，Map.of 不可变且不能后加；LinkedHashMap 保留插入顺序，输出 JSON 时错误字段按 bookingId、amount、paymentMethod 的固定顺序排列，方便阅读和测试。
        // 泛型 <String, String> 表示键和值都是字符串：键是字段名，值是给用户看的英文提示。
        Map<String, String> errors = new LinkedHashMap<>();
        // bookingId 是支付哪一笔订单，不能为空；为空就记一条字段错误，继续检查其他字段，一次性把所有缺失项都告诉前端。
        if (body.getBookingId() == null) {
            errors.put("bookingId", "Booking ID is required");
        }
        // amount 是用户确认的支付金额，不能为空；注意这里只查 null，金额是否与订单总额一致由 PaymentService 拿数据库里的 total_amount 用 compareTo 校验。
        if (body.getAmount() == null) {
            errors.put("amount", "Amount is required");
        }
        // 支付方式不能为 null 也不能是纯空白：trim() 去掉首尾空格后 isEmpty() 判断是否为空串；只填空格会命中第二个条件。
        if (body.getPaymentMethod() == null || body.getPaymentMethod().trim().isEmpty()) {
            errors.put("paymentMethod", "Payment method is required");
        }
        // errors 非空说明至少缺一个必填字段，回 400 Validation Failed 并结束，不再调用 Service；例如请求体 {"amount":900,"paymentMethod":" "} 会得到 errors:{"bookingId":"Booking ID is required","paymentMethod":"Payment method is required"}。
        // 前端 booking-wizard.js 的 catch 会把错误响应里的 message 或 error 弹成 toast，并恢复支付按钮让用户重试。
        if (!errors.isEmpty()) {
            writeValidationError(response, errors);
            return;
        }
        try {
            // 把请求体和当前用户交给 PaymentService.processPayment，成功返回重新从数据库读出的 PaymentDTO，以 HTTP 201 Created 返回。
            // Service 里会依次校验：订单存在、属于当前用户（否则 403）、状态为 PENDING（否则 400）、入住日不早于今天（否则 400）、提交金额等于数据库订单总额（否则 400）、房间不是维修中（否则 400）、所选日期段没有其他有效订单冲突（否则 400）、银联卡号至少 13 位且 CVV 至少 3 位（否则 400）。
            // 校验通过后在同一事务里：锁订单行 → 把订单从 PENDING 改为 CONFIRMED → 插入或复用 payments 行并置为 COMPLETED、生成 TXN- 开头的模拟交易号 → 刷新房态 → 写一条 Booking Payment Confirmed 通知并清理旧的待支付通知 → 提交；任何一步失败都整体回滚。
            // 例子：订单 7 总额 900.00，前端传 amount=900 且选择 WeChat Pay → 201 返回 transactionId 如 TXN-3F2A9C1B-7D4，向导把它填进收据编号；若前端传 amount=1 → 400 Payment amount does not match booking total amount of: 900.00；若这笔订单已 CONFIRMED → 400 Payment can only be processed for PENDING bookings.；若登录用户不是下单人 → 403 You can only pay for your own bookings.
            // 老师可能追问：前端向导已经校验过金额和银联卡号，为什么服务端还要再查？答：浏览器里的校验和请求参数都能被改，只有数据库里加行锁后读到的订单金额、状态、归属才可信；前端校验只是提升体验，服务端校验才是最后防线。
            // 老师可能追问：这里真的扣钱了吗？答：没有，这是模拟支付，不连银行或第三方网关；银联只检查卡号/CVV 长度，卡号和 CVV 不写进 payments 表、请求结束即丢弃，expiryDate 前端会传但服务端未校验。
            writeJson(response, HttpServletResponse.SC_CREATED, paymentService.processPayment(body, authUser));
        // 数据库异常包成 ServletException 抛给基类，最终回 500 JSON；业务规则失败抛的 ApiException 不会进这里，而是由 BaseApiServlet 按 400/403/404 返回。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // 私有工具方法：把路径里取出的字符串转成 Long，成功返回数字，NumberFormatException 时返回 null。
    // 返回包装类 Long 而不是 long，是为了用 null 表示「不是合法数字」，调用方据此回 400。
    private Long parseId(String value) {
        try {
            // Long.parseLong 要求整个字符串都是数字（可带正负号），"7/extra"、"abc"、"" 都会抛异常。
            return Long.parseLong(value);
        // 捕获数字格式异常并返回 null，把非法输入归为客户端 400 问题而不是服务器 500。
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // 私有鉴权方法：确认当前用户是管理员。返回 true 放行；返回 false 表示已写好 401 或 403 响应，调用方应立即 return。
    // 为什么这里只声明 throws IOException：方法体里只调用 writeError 写 JSON，可能抛 IOException；它不做数据库操作，不需要 ServletException。
    // 本类有两处调用：doGet 查全部支付、doPost 退款；按订单查支付和提交支付不走它，而是靠过滤器保证已登录的 ADMIN/CUSTOMER。
    private boolean requireAdmin(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // 从 request 属性取 JwtAuthFilter 验证令牌后放进去的登录用户（含 id、email、role）。正常请求在过滤器层已保证是 ADMIN 或 CUSTOMER，这里再判一次 null 是 Servlet 自己的兜底。
        // 读取过滤器解析 JWT 后放入 request 的 AuthUser；令牌缺失、过期或用户被停用时为 null。
        AuthUser authUser = authUser(request);
        // 未登录回 401 {"message":"Unauthorized"}；此时不会读请求体，也不会碰数据库。
        // 未登录回 401 {"message":"Unauthorized"}，调用方收到 false 后直接返回。
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return false;
        }
        // 角色不是 ADMIN 回 403 {"message":"Forbidden"}；常量 "ADMIN" 写在前面可以避免 authUser.getRole() 为 null 时的空指针，equalsIgnoreCase 忽略大小写。
        if (!"ADMIN".equalsIgnoreCase(authUser.getRole())) {
            // 403 表示「身份有效但权限不够」，与 401「没有有效身份」区分；前端 LUX.api 会把 message 取出来抛成 Error。
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return false;
        }
        return true;
    }
}
