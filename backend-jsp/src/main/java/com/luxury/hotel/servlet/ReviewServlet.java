package com.luxury.hotel.servlet;

import com.luxury.hotel.dto.ReviewDTO;
import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.service.ReviewService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

/**
 * /api/reviews/* 接口：按酒店查询评价（公开）、登录用户提交评价、管理员删除评价。
 */
// 【文件导读】ReviewServlet 是主站「评价接口 /api/reviews/*」的入口，对应 web.xml 里 reviewServlet 的 <url-pattern>/api/reviews/*</url-pattern>。它只做三件事：按酒店查评价（公开）、登录用户提交评价、管理员删除评价。
// URL 与动作对照：① GET /api/reviews/hotel/{hotelId} → 公开查询某酒店的全部评价（最新在前），返回 200 + JSON 数组；② POST /api/reviews → 已登录用户提交评价，返回 201 + 新评价 JSON；③ DELETE /api/reviews/{reviewId} → 仅 ADMIN 删除评价，成功返回 204 空响应；其它路径/方法返回 404 或由父类返回 405。
// 调用链：浏览器脚本 LUX.api(...) 发 fetch → JwtAuthFilter 解析 Authorization 头里的 Bearer 令牌、查出 AuthUser 放进 request 属性 → AuthorizationRules 做路由级授权（GET /api/reviews/hotel/ 是公开路径；其它 /api/reviews/ 只放行 ADMIN 与 CUSTOMER）→ Tomcat 按 web.xml 找到本 Servlet → 父类 BaseApiServlet.service() 统一处理 PATCH 和异常 → 分发到本类 doGet/doPost/doDelete。
// 职责边界：本类只负责「看路径、验身份/角色、读请求体、调 Service、写响应」；真正的业务规则（必须有该酒店 COMPLETED 订单才能评价、增删评价后重算酒店平均星级、事务提交回滚）都在 ReviewService 里，数据库访问用 JDBC 操作 reviews / users / hotels / bookings / rooms 表。
// 数据从哪来、交给谁：查询结果 List<ReviewDTO> 由 writeJson 序列化成 JSON 给浏览器脚本；提交评价时请求体 JSON（userId、hotelId、rating、comment）由 Jackson 反序列化成 ReviewDTO 交给 ReviewService.submitReview；注意酒店详情页 /hotel/{id} 的「住客评价」面板首屏并不走本接口，而是 ViewServlet.hotelDetail 直接调 ReviewService 后把结果放进 request 属性 reviews 交给 hotel-detail.jsp。
// JWT 与 Session 的区别（本文件会反复用到 authUser(request)）：JWT 是登录后由 AuthServlet/ViewServlet 签发给浏览器、存在 localStorage 里的令牌，每次请求放在 Authorization: Bearer 头里，服务器不保存登录状态，靠签名校验身份；Session 是 Tomcat 在服务端保存的会话（JSESSIONID Cookie 对应），页面导航（ViewServlet）用它。本类是 REST 接口，身份来自 JWT 过滤器放进去的 AuthUser，拿不到就是 null，要返回 401。
// 阅读建议：先看 init() 怎么拿到连接池并创建 ReviewService，再看 doGet（公开查询）、doPost（提交）、doDelete（管理员删除），最后看两个解析路径的小工具方法。
public class ReviewServlet extends BaseApiServlet {

    // reviewService：评价业务对象，在 init() 里 new 出来，之后所有请求共用这一个实例。为什么可以共用：ReviewService 只持有连接池引用、没有保存任何与单个请求有关的数据，每次调用都从连接池临时借连接，所以多个用户同时访问也不会串数据。
    // private 表示只有本类内部能访问；不加 static，是因为每个 Servlet 实例在 init() 里各自赋值一次，Tomcat 保证 init() 先于任何请求执行。
    // 为什么要通过 Service 而不是直接在 Servlet 里写 SQL：Servlet 只关心 HTTP（路径、状态码、JSON），业务规则和事务放在 ReviewService，页面路由（ViewServlet）和 REST 接口（本类）可以复用同一套规则。
    private ReviewService reviewService;

    // init() 是 Servlet 的生命周期方法：Tomcat 创建 ReviewServlet 实例后、处理第一个请求之前调用一次。@Override 是注解，表示重写父类 HttpServlet 的 init()；写错方法签名时编译会报错，避免以为初始化了其实没执行。
    // 这里做依赖准备：从 ServletContext 取出全局连接池，再构造 ReviewService。若这里抛 ServletException，Tomcat 会把该 Servlet 标记为不可用，后续访问 /api/reviews/* 都会失败（500），属于启动阶段就暴露配置问题。
    @Override
    public void init() throws ServletException {
        // ServletContext 是整个 Web 应用共享的全局域，DataSourceListener 在应用启动时把 HikariCP 连接池以属性名 dataSource 放进去；这里取出并强制转换成 DataSource 接口类型（只关心「借连接」能力）。
        // 紧接着的 if (dataSource == null) 是防御：连接池没初始化成功时直接抛 ServletException("DataSource is not available")，而不是让后面每个请求都空指针变成 500。
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        // 构造器注入的手工写法：把连接池交给 ReviewService，它内部用 JDBC 查 reviews、users、hotels、bookings、rooms 表。Service 不自己创建连接池，方便测试时替换数据源。
        reviewService = new ReviewService(dataSource);
    }

    // doGet 只处理一种 URL：GET /api/reviews/hotel/{hotelId}。request 封装本次请求，response 封装要写回浏览器的状态码与 JSON；protected 表示只有父类/同包/子类能调用，Tomcat 通过父类 service() 调它。
    // 失败情况：hotelId 不是数字 → 400 {"message":"Invalid hotel id"}；路径不是 /hotel/ 开头 → 404 {"message":"Resource not found"}；数据库出错 → 抛 ServletException 走 500。
    // 注意这个接口不校验酒店是否存在：酒店 id 不存在时 ReviewService 只是查不到评价，返回 200 + 空数组 []，而不是 404。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // pathInfo 是「通配符 * 匹配掉的部分」：web.xml 把 /api/reviews/* 映射给本 Servlet，所以请求 /api/reviews/hotel/3 时 getPathInfo() 返回 /hotel/3；请求 /api/reviews 本身时返回 null。本类靠它区分不同动作，这是 Servlet 时代的手写路由方式。
        String path = request.getPathInfo();
        // 只有以 /hotel/ 开头的路径才是查询某酒店的评价；先判 path != null 避免空指针。GET /api/reviews 或 GET /api/reviews/123 都不会进这个分支，会落到方法末尾的 404。
        if (path != null && path.startsWith("/hotel/")) {
            // 把 /hotel/ 后面的部分截出来交给 parseId 转成 Long（例如 /hotel/3 → "3" → 3L）。用包装类 Long 而不是基本类型 long，是因为解析失败时可以返回 null 表示「非法」，基本类型装不了 null。
            Long hotelId = parseId(path.substring("/hotel/".length()));
            // 解析失败（比如 /hotel/abc 或 /hotel/）就返回 400 Bad Request，提示 Invalid hotel id；这是调用方参数错误，不是服务器错误。
            if (hotelId == null) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
                return;
            }
            try {
                // 成功时调用 ReviewService.getReviewsByHotelId 查该酒店评价（SQL 里 JOIN users 带出评价人姓名与头像，按 created_date 倒序），再由父类 writeJson 以 HTTP 200、Content-Type application/json;charset=UTF-8 写出 JSON 数组。
                // 返回的每个元素字段：reviewId、userId、userName、userFirstName、userLastName、userImage、hotelId、rating、comment、createdDate；没有评价时是空数组 []。
                writeJson(response, HttpServletResponse.SC_OK, reviewService.getReviewsByHotelId(hotelId));
            } catch (SQLException e) {
                throw new ServletException(e);
            }
            return;
        }
        // GET 路径不是 /hotel/{id} 时统一 404。SC_NOT_FOUND 是 HttpServletResponse 里的常量，值就是 404；writeError 由父类提供，输出 {"message":"Resource not found"}。
        writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
    }

    // doPost 处理 POST /api/reviews：登录用户提交一条评价。执行顺序：校验路径 → 取 JWT 身份（未登录 401）→ 读请求体（缺失 400）→ 调 ReviewService.submitReview（业务校验失败抛 ApiException，由父类转成 400/404 JSON）→ 成功返回 201。
    // 请求体示例：{"userId":3,"hotelId":1,"rating":5,"comment":"房间很干净"}。为什么是 201 Created 而不是 200：201 语义是「资源已创建」，并返回创建后的完整评价（带 reviewId 和 createdDate）。
    // 页面效果：顾客控制台 /dashboard 的评价弹窗提交成功后弹「评价已提交」toast 并关闭弹窗，但页面不会自动刷新，要重新打开酒店详情页才能看到新评价；酒店平均星级已经被重算。
    // 如实说明：Service 层没有比对请求体里的 userId 与 JWT 里的登录用户是否一致，也没有校验 rating 必须在 1~5，这是沿用原接口约定的当前实现。
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // POST /api/reviews 时 pathInfo 是 / 或 null（取决于请求是否带尾部斜杠），都允许；如果写成 /api/reviews/xxx 这种带多余子路径的地址就返回 404，避免请求被误解成别的动作。
        if (path != null && !path.equals("/")) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // authUser(request) 是父类方法：读取 JwtAuthFilter 校验 Bearer 令牌后放进 request 属性 authUser 的登录用户（含 id、email、role，不含密码哈希）。没带令牌、令牌过期或用户被停用时这里是 null——所以下面要判空返回 401 Unauthorized。
        // 为什么不能信请求体里的 userId：身份必须来自服务端过滤器验证过的令牌，请求体是浏览器可以随便改的；不过当前实现只验证了「已登录」，并未把 userId 与登录者 id 比对（见方法说明里的如实说明）。
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        // readJson 是父类的泛型方法：用 Jackson 把请求体 JSON 按字段名反序列化成 ReviewDTO；ReviewDTO 是只有私有字段 + getter/setter 的 JavaBean，Jackson 靠 setter 把 userId、hotelId、rating、comment 写进去。
        // 请求体是字面量 null 时返回 null，所以下面判 body == null → 400 Validation Failed（errors 里 request 字段提示 Request body is required）；如果 JSON 格式本身非法，Jackson 抛 IOException，由父类 service() 兜底成 500。
        ReviewDTO body = readJson(request, ReviewDTO.class);
        if (body == null) {
            writeValidationError(response, Map.of("request", "Request body is required"));
            return;
        }
        try {
            // 把 DTO 交给 ReviewService.submitReview：它在同一个事务里校验「该用户在该酒店有 COMPLETED 订单」、插入评价、重算并更新 hotels.star_rating，最后返回重新查出的完整 ReviewDTO。成功这里用 201 Created 写回 JSON。
            // 失败情况（由 Service 抛 ApiException，父类统一转 JSON）：没有已完成入住 → 400；userId 不存在或酒店不存在 → 404；数据库异常 → 500。页面脚本 LUX.api 收到非 2xx 会把 message 取出来抛 Error，页面 catch 后 toast 显示。
            writeJson(response, HttpServletResponse.SC_CREATED, reviewService.submitReview(body));
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // doDelete 处理 DELETE /api/reviews/{reviewId}：只有 ADMIN 能删。检查顺序：先看身份与角色（未登录或非管理员一律 403 Forbidden），再解析路径里的评价 id（非法 400），最后调 ReviewService.deleteReview（事务内删除评价并重算酒店星级），成功返回 204 No Content（无响应体）。
    // 为什么非管理员返回 403 而不是 401：JwtAuthFilter/AuthorizationRules 已经挡掉了未登录（401）和 STAFF 等角色（403）；能进到这里还可能是 authUser 为 null（例如直接单测或过滤器配置变化），所以这里把「未登录」也归到 403，结果都是拒绝。
    // 后台页面目前没有评价管理按钮，这个接口主要用于接口工具/演示调用；删除后重新打开对应酒店详情页，评价列表会少一条，星级按剩余评价重算。
    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        // 角色判断：authUser 为 null 或角色不是 ADMIN（equalsIgnoreCase 忽略大小写）就拒绝。为什么要 Servlet 里再判一次：AuthorizationRules 只允许 ADMIN/CUSTOMER 访问 /api/reviews/，但 CUSTOMER 提交评价也走同一前缀，所以「只有管理员能删」这条规则必须在这里明确写出来。
        // 小细节：authUser 为 null 时这里返回 403 而不是 401，和 doPost 的 401 不同；正常经过过滤器时未登录请求早在 AuthorizationRules 就被拦成 401 了，所以实际浏览器几乎碰不到这个分支。
        if (authUser == null || !"ADMIN".equalsIgnoreCase(authUser.getRole())) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden");
            return;
        }
        // 从路径里解析评价 id：/api/reviews/5 → pathInfo 是 /5 → parseSingleId 得到 5L；/api/reviews/ 或 /api/reviews/5/6 或非数字都返回 null，下面回 400 Invalid review id。
        Long reviewId = parseSingleId(request.getPathInfo());
        if (reviewId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid review id");
            return;
        }
        try {
            // 调用 Service 删除：先查这条评价属于哪个酒店（查不到抛 404 ApiException），再 DELETE 评价、重算该酒店平均星级，两步在同一事务里提交。注意这里没有把 Service 的返回值写回浏览器，删除成功只回状态码。
            reviewService.deleteReview(reviewId);
            // 204 No Content 表示「成功且没有响应体」，比 200 更贴合 DELETE 的语义。这里直接 setStatus 而不是 writeJson，所以浏览器收到的响应体是空的；页面脚本 LUX.api 对 204 解析 text 得到空串后返回 null，不会报错。
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // parseSingleId：把形如 /5 的单段路径解析成 Long。步骤：path 为 null、长度不足 2（只有 "/"）或正好是 "/" 都视为没有 id；substring(1) 去掉开头的斜杠后按 / 拆分，段数必须恰好 1 段，多于 1 段（如 /5/6）返回 null；最后交给 parseId 转数字。
    // 为什么要限制段数：防止 /5/status 这类多段路径被误当成 id=5 处理；返回 null 让调用方统一回 400。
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

    // parseId：Long.parseLong(value) 把字符串转成长整数；NumberFormatException 是数字格式错误（空串、字母、超出范围）时抛出的运行时异常，这里捕获后返回 null，把「非法 id」变成普通返回值而不是 500。
    // 返回包装类 Long 而不是 long，就是为了能表达「解析失败」这个额外的 null 状态。
    private Long parseId(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
