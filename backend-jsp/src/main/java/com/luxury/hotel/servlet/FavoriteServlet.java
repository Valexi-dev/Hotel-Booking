package com.luxury.hotel.servlet;

import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.service.FavoriteService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;

/**
 * /api/favorites/* 接口：查询当前用户的收藏酒店、新增收藏与取消收藏，均需登录。
 */
// 【文件导读】FavoriteServlet 是主站「收藏 / 心愿单」功能的 JSON 接口入口，在 web.xml 里用 /api/favorites/* 映射到本类。
// 三条路由：① GET /api/favorites（或 /api/favorites/）返回当前登录用户收藏的酒店 id 数组；② POST /api/favorites/{hotelId} 新增收藏；③ DELETE /api/favorites/{hotelId} 取消收藏。注意 {hotelId} 放在 URL 路径里，不是查询参数，也不是请求体。
// 页面里谁在调：酒店详情页 /hotel/{id} 右上角的爱心按钮（hotel-detail.jsp 底部脚本）根据 dataset.favorite 决定调 POST 还是 DELETE，请求写成 LUX.api('POST', '/favorites/' + hotelId)；LUX.api 会自动在前面拼上 ctx + '/api'，所以最终打到 /api/favorites/{hotelId}。成功后会切换爱心图标颜色并弹 toast。
// 首屏爱心亮不亮不是走这里：ViewServlet.hotelDetail() 在服务器端直接调用 FavoriteService.getFavoriteHotelIds() 算出 isFavorite 放进 request 属性，hotel-detail.jsp 用它渲染初始状态；GET /api/favorites 主要给 REST 客户端或对照版本用。
// 调用链：浏览器 fetch（带 Authorization: Bearer 访问令牌）→ CorsFilter → JwtAuthFilter 验签并查库把 AuthUser 放进 request 属性 authUser → AuthorizationRules 检查（收藏接口不公开，但任何已登录角色都放行）→ BaseApiServlet.service() 分发 → 本类的 doGet/doPost/doDelete → FavoriteService 用 JDBC 读写 favorites、users、hotels 表 → writeJson 写 JSON 或 setStatus 写空响应。
// JWT 与 Session 的区别（本文件用到的身份机制）：主站 REST 接口不用 HttpSession 记登录状态，而是页面登录后把 accessToken 存在浏览器 localStorage，每次 fetch 由 LUX.api 塞进 Authorization 头；JwtAuthFilter 验签后用令牌里的邮箱查 users 表得到 AuthUser。Session 是服务器内存里的会话、靠 Cookie 里的 JSESSIONID 找回，页面路由 ViewServlet 会用到它；本类完全不读 Session。
// 失败会怎样：未登录由 JwtAuthFilter 直接回 401；本类里 authUser 为空也会回 401 兜底；路径里的酒店 id 不是数字回 400；酒店不存在时 FavoriteService 抛 ApiException(404)，由 BaseApiServlet 统一转成 {timestamp,status,error,message} 的 JSON；数据库故障抛 SQLException，被本类包成 ServletException，最终由 BaseApiServlet 兜底成 500 JSON。
// 读代码顺序：先看 init() 怎么拿到连接池，再看 doGet / doPost / doDelete 三个入口的「校验 → 调 Service → 写响应」，最后看私有方法 parseSingleId 如何从路径里拆出酒店 id。
public class FavoriteServlet extends BaseApiServlet {

    // 字段 favoriteService 是业务层对象，本类不直接写 SQL，所有收藏逻辑都委托给它。
    // 为什么不在字段声明时 new：Servlet 要等 Tomcat 调用 init() 时才拿得到 ServletContext 里的 DataSource，而且一个 Servlet 实例会被所有请求共用，所以在 init() 里创建一次、之后复用。
    // private 表示只有本类内部能访问；它不是 static，每个 Servlet 实例各持有一份，但 FavoriteService 本身没有可变字段，多线程并发调用是安全的。
    private FavoriteService favoriteService;

    // init() 是 Servlet 的生命周期方法：Tomcat 在第一次需要这个 Servlet 时创建一个实例并调用一次 init()，之后每个请求只调用 service()（再分发到 doGet 等）。
    // @Override 是注解，表示这里重写了父类 GenericServlet 的 init()；写错方法签名编译器会报错，避免「以为初始化了其实没生效」。
    // DataSource 是数据库连接池接口；DataSourceListener 在 Web 应用启动时创建 HikariCP 连接池并放进 ServletContext 属性 dataSource，这里把它取出来交给 FavoriteService。若取不到就抛 ServletException，Tomcat 会标记该 Servlet 初始化失败，访问收藏接口会得到 500，而不是运行到一半才空指针。
    @Override
    public void init() throws ServletException {
        // getServletContext() 拿到整个 Web 应用共享的上下文（所有 Servlet 共用），getAttribute("dataSource") 取出启动时放进去的连接池对象；因为属性类型是 Object，所以要强制转换成 DataSource。
        // 为什么放 ServletContext：连接池全局只需要一个，所有请求共用；如果每个 Servlet 各建一个池，连接数很快耗尽。
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        // 构造器注入：把连接池作为参数传给 FavoriteService 的构造器，Service 只保存引用、不自己创建连接池，方便统一管理连接，也方便测试时换成测试数据源。
        favoriteService = new FavoriteService(dataSource);
    }

    // GET /api/favorites 的处理入口：返回当前用户的收藏酒店 id 列表。
    // 为什么是 protected：HttpServlet 的 doGet 本来就是 protected，Tomcat 通过父类 service() 在同一个继承体系里调用它，外部代码不需要直接调；改成 public 也能编译，但 protected 更符合 Servlet 规范。
    // 参数 request 封装本次请求（URL、请求头、令牌解析后的 authUser 等），response 封装要写回浏览器的状态码与响应体；throws IOException/ServletException 是父类签名规定的受检异常。
    // 成功响应：HTTP 200，JSON 数组，例如 [3, 1]（按收藏时间从新到旧）；没有收藏时是 []。失败响应：路径多写了子路径回 404 {"message":"Resource not found"}；未登录回 401 {"message":"Unauthorized"}；数据库出错最终回 500。
    // 注：当前前端页面首屏不直接调这个 GET，而是由 ViewServlet 在服务器端调 Service 算 isFavorite；这个接口保持与原 Spring 版一致，方便 REST 客户端查询。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // request.getPathInfo() 是「URL 去掉 Servlet 映射前缀 /api/favorites 之后剩下的部分」：请求 /api/favorites 时是 null，请求 /api/favorites/ 时是 "/"，请求 /api/favorites/5 时是 "/5"。
        // 列表接口只接受不带 id 的路径，所以只要 path 非 null 且不是 "/"，就当成不存在的资源直接回 404，避免把 /api/favorites/5 误当成查询单个收藏。
        if (path != null && !path.equals("/")) {
            // writeError 是父类 BaseApiServlet 提供的小工具：把 HTTP 状态码设为 SC_NOT_FOUND（404），并写回 {"message":"Resource not found"} 的 JSON。页面脚本 LUX.api 收到非 2xx 会取 message 抛成 Error。
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // 取当前登录用户：父类的 authUser(request) 只是读 request 属性 authUser，这个对象是 JwtAuthFilter 验完 Bearer 令牌后查 users 表放进去的（含 id、email、role），浏览器无法靠改参数伪造。
        // 未登录为什么还在这里判一次：正常请求已被过滤器 401 拦下，但 Servlet 自己再判一次是防御性写法，防止以后调整过滤器映射或别处直接复用代码时把 null 传进 Service 导致空指针。
        // 为什么不从请求参数或 Session 取邮箱：参数可以随便改，Session 里是页面路由用的登录快照；REST 接口只信过滤器验证过的令牌身份。
        AuthUser authUser = authUser(request);
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        try {
            // writeJson 由父类提供：设置 HTTP 200、UTF-8 编码和 application/json，再用 Jackson 把返回值序列化成 JSON 写回浏览器。
            // 这里返回的是 FavoriteService.getFavoriteHotelIds(邮箱) 的结果 List<Long>：集合里装的是酒店 id，序列化后就是 JSON 数字数组，如 [3, 1]；页面或客户端拿到后可直接 includes(当前酒店id) 判断爱心状态。
            writeJson(response, HttpServletResponse.SC_OK,
                    favoriteService.getFavoriteHotelIds(authUser.getEmail()));
        // SQLException 是 JDBC 的受检异常，表示数据库连不上、SQL 执行失败等底层故障。这里不自己写 500 响应，而是包成 ServletException 往上抛，最终由 BaseApiServlet.service() 的 catch (Exception e) 记日志并返回统一的 500 {"message":"Internal server error"}，不把 SQL 细节暴露给浏览器。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // POST /api/favorites/{hotelId} 的处理入口：把路径里的酒店加入当前用户的收藏。
    // 为什么用 POST 且把 id 放路径：这是 REST 风格的「在收藏集合下创建一个成员」；请求体为空，不需要 JSON。
    // 响应约定：成功只设 HTTP 200 空响应体（页面脚本不读返回值，只根据是否抛错来切换爱心）；未登录 401；hotelId 缺失、多段或不是数字回 400 {"message":"Invalid hotel id"}；用户或酒店不存在时 Service 抛 404 JSON；数据库异常最终 500。
    // 幂等性：同一用户对同一酒店重复 POST 不会报错，也不会插入第二条记录（Service 先查再插，表上还有唯一索引兜底）。
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        // doPost 的登录兜底：没有有效令牌时直接 401 返回，不往下解析路径、不碰数据库。
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        // 从路径里解析酒店 id：parseSingleId 会处理 null、"/"、多余斜杠、非数字等情况，解析失败返回 null。
        Long hotelId = parseSingleId(request.getPathInfo());
        // 解析失败（例如 POST /api/favorites/abc 或 /api/favorites/1/2）回 400 并结束；不把非法字符串带进 Service 和 SQL。
        if (hotelId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
            return;
        }
        try {
            // 把邮箱和酒店 id 交给 FavoriteService.addFavorite：它先用邮箱查用户 id，再确认酒店存在，最后向 favorites 表插入一行（user_id + hotel_id 上有唯一索引 uk_favorites_user_hotel）。
            // 为什么传邮箱而不是 user_id：身份来自 JWT 里的邮箱，Service 内部 JOIN users 换算成数字 id，避免信任浏览器传来的用户 id。
            favoriteService.addFavorite(authUser.getEmail(), hotelId);
            // 成功只需设置 HTTP 200 状态码，不写响应体：SC_OK 就是 200。前端 LUX.api 看到 response.ok 且文本为空，返回 null，hotel-detail.jsp 的脚本随即把爱心点亮并弹「已收藏」提示。
            response.setStatus(HttpServletResponse.SC_OK);
        // 数据库异常统一包成 ServletException 交给基类变 500。注意 Service 里的「用户不存在」「酒店不存在」抛的是 ApiException（运行时异常），不会被这里捕获，而是直接冒泡到 BaseApiServlet 转成 404 JSON。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // DELETE /api/favorites/{hotelId} 的处理入口：取消当前用户对某家酒店的收藏。
    // 响应约定：成功回 HTTP 204 No Content（SC_NO_CONTENT，表示成功但没有响应体），页面脚本收到后把爱心从红色变回空心并弹「已取消收藏」；未登录 401；hotelId 非法 400；数据库异常最终 500。
    // 幂等性：删除本来就没收藏的酒店不会报错，DELETE 影响 0 行也算成功；所以网络重试或重复点击取消不会出现错误提示。
    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        AuthUser authUser = authUser(request);
        // doDelete 的登录兜底：未登录直接 401，保证只能取消自己的收藏（Service 的 DELETE 语句同时限定 hotel_id 和按邮箱查出的 user_id）。
        if (authUser == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
            return;
        }
        // 同样从路径解析酒店 id：DELETE /api/favorites/7 → pathInfo 是 "/7" → 得到 7L；DELETE /api/favorites/ → pathInfo 是 "/" → 得到 null → 400。
        Long hotelId = parseSingleId(request.getPathInfo());
        // 非法 id 回 400 Invalid hotel id，和 doPost 保持一致的错误口径。
        if (hotelId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid hotel id");
            return;
        }
        try {
            // 委托 FavoriteService.removeFavorite 执行 DELETE FROM favorites WHERE hotel_id = ? AND user_id = (SELECT id FROM users WHERE email = ?)，只删当前用户自己的那条收藏，不会误删别人的记录。
            favoriteService.removeFavorite(authUser.getEmail(), hotelId);
            // 204 表示「成功且没有内容」，比 200 更准确地表达删除成功且不需要返回数据；Servlet 不写任何响应体，前端 LUX.api 拿到 null，脚本只做界面切换。
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        // 数据库出错同样包成 ServletException 交给基类记日志并回 500 JSON。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // 私有工具方法：把路径信息（如 "/7"）解析成酒店 id；任何不合法形式统一返回 null，由调用方回 400。
    // 返回值用包装类 Long 而不是基本类型 long，因为要能表示「解析失败 / 没有 id」这个 null 状态。
    // 为什么单独抽方法：doPost 和 doDelete 都需要同样的解析规则，抽出来避免复制粘贴、保证两条路由的校验口径一致。
    private Long parseSingleId(String path) {
        // 三种「没有 id」的情况：path 为 null（请求 /api/favorites）、长度不足 2（只有 "/" 或空串）、或者就是 "/"。例如 POST /api/favorites 会走到这里回 400 Invalid hotel id。
        if (path == null || path.length() < 2 || path.equals("/")) {
            return null;
        }
        // substring(1) 去掉开头的斜杠（"/7" → "7"），split("/") 按斜杠拆成字符串数组（Java 数组是定长容器，这里长度最多是段数）。
        // 为什么不用 Integer.parseInt 直接转：先拆段可以检查是不是只有一段，避免把 "/7/8" 这种多段路径误当成 id。
        String[] segments = path.substring(1).split("/");
        // 必须恰好一段才合法："/7/8" 拆出两段返回 null → 400；注意 "/7/" 末尾空段会被 split 默认丢弃，等价于 "/7"。
        if (segments.length != 1) {
            return null;
        }
        try {
            // Long.parseLong 把字符串转成 long 数值；如果用户手改 URL 写成 /api/favorites/abc，会抛 NumberFormatException，由下面的 catch 转成 null。负数如 -1 能被解析，但后续 Service 查不到酒店会按 404 处理。
            return Long.parseLong(segments[0]);
        // 捕获数字格式异常并返回 null，不把异常抛出去变成 500——非法输入属于客户端问题，应该回 400。
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
