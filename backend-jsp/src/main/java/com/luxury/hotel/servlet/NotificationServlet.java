package com.luxury.hotel.servlet;

import com.luxury.hotel.dao.NotificationDao;
import com.luxury.hotel.dto.NotificationDTO;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Optional;

/**
 * /api/notifications/* 接口：按用户查询站内通知、单条标记已读以及全部标记已读。
 */
// 【文件导读】NotificationServlet 是主站「站内通知」的 JSON 接口入口，web.xml 把 /api/notifications/* 映射到本类。通知数据存在 notifications 表（notification_id、user_id、title、message、read_status、created_at），由下单、支付、取消、退款等业务在同一个事务里写入，本类只负责「查」和「标已读」。
// 三条路由：① GET /api/notifications/user/{userId}：查某用户全部通知，按创建时间倒序，返回 NotificationDTO 数组；② PATCH /api/notifications/{notificationId}/read：把单条通知标为已读，返回更新后的通知；③ POST /api/notifications/user/{userId}/read-all：把某用户所有通知标为已读，返回 200 空响应。
// 页面里谁在调：app.js 的 initNotifications() 在用户已登录时每 10 秒调一次 loadNotifications()，发 GET /notifications/user/{userId} 刷新导航栏铃铛的红点数字和下拉列表；点某条通知右侧的对勾按钮发 PATCH /notifications/{id}/read；点「全部已读」发 POST /notifications/user/{userId}/read-all。这里的 userId 来自浏览器 localStorage 里的登录用户对象（LUX.user().userId）。
// 首屏数据不是走这里：ViewServlet.prepare() 每次渲染页面前直接调用 NotificationDao.findByUserId()，把通知列表和未读数放进 request 属性，navbar.jspf 用 JSTL 循环渲染下拉列表；本接口负责之后的轮询刷新和已读操作。
// 调用链：浏览器 fetch（Authorization: Bearer 访问令牌）→ CorsFilter → JwtAuthFilter 验签查库把 AuthUser 放进 request 属性 → AuthorizationRules（通知接口不公开，但任何已登录角色都放行）→ BaseApiServlet.service()（PATCH 请求由它手动转给 doPatch）→ 本类 doGet/doPatch/doPost → NotificationDao 用 JDBC 读写 notifications 表 → writeJson 或 setStatus 写响应。
// 如实说明权限边界：本类只靠过滤器保证「已登录」，没有校验路径里的 userId / notificationId 是否属于当前登录用户；也就是说，任何已登录用户只要改 URL 里的数字，理论上能读到或改掉别人的通知。正常页面只用自己 localStorage 里的 userId，不会触发；答辩被问到应承认这是简化实现，生产环境应在 Service 里比对 authUser.getId()。
// PATCH 与 Session/JWT：PATCH 是 HTTP 的「局部更新」方法，标准 HttpServlet 没有 doPatch，BaseApiServlet 重写 service() 手动把 PATCH 分发给本类的 doPatch；身份仍来自 JWT，不依赖 HttpSession。
// 失败口径：未登录由过滤器回 401；路径格式不对回 404 {"message":"Resource not found"}；id 不是数字回 400 {"message":"Invalid user id"} 或 Invalid notification id；单条通知不存在回 404 {timestamp,status,error,message}；数据库异常包成 ServletException，最终由基类变 500 JSON。
public class NotificationServlet extends BaseApiServlet {

    // notificationDao 是 notifications 表的访问对象；本类不直接写 SQL，查询和标记已读都委托给它。
    // 在 init() 里创建一次并复用：Servlet 实例是单例（所有请求共用一个对象），DAO 没有可变字段，因此并发安全。
    private NotificationDao notificationDao;

    // init() 由 Tomcat 在 Servlet 首次可用时调用一次；@Override 表示重写父类 GenericServlet 的 init()。
    // 步骤：从 ServletContext 取出 DataSourceListener 启动时放进去的连接池 → 为 null 抛 ServletException 让初始化失败 → 否则 new NotificationDao(dataSource) 保存。
    // 失败后果：连接池缺失时本 Servlet 初始化失败，所有 /api/notifications/* 请求都会 500。
    @Override
    public void init() throws ServletException {
        // ServletContext 是整个 Web 应用共享的上下文，getAttribute 返回 Object，所以强制转换成 DataSource；连接池全局唯一，由 DataSourceListener 在应用启动时创建。
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource == null) {
            throw new ServletException("DataSource is not available");
        }
        // 构造器注入连接池：NotificationDao 只保存引用，每次查询时自己 dataSource.getConnection() 借连接，用完由 try-with-resources 自动归还。
        notificationDao = new NotificationDao(dataSource);
    }

    // GET /api/notifications/user/{userId}：查询指定用户的通知列表。
    // 路径解析：request.getPathInfo() 是去掉 /api/notifications 后的部分，例如请求 /api/notifications/user/7 时 pathInfo 是 "/user/7"；必须以 "/user/" 开头，否则回 404。
    // 成功响应：HTTP 200，JSON 数组，按 created_at 从新到旧排序，例如 [{"notificationId":105,"userId":7,"title":"Booking Payment Confirmed","message":"Your payment of ¥900.00 ...","readStatus":false,"createdAt":"2026-12-21T10:15:30"}, ...]；该用户没有通知时返回 []，用户不存在也返回 []（没有额外查 users 表）。
    // 失败响应：路径不是 /user/ 开头 404 Resource not found；id 不是数字 400 Invalid user id；数据库异常最终 500。
    // 轮询表现：app.js 拿到数组后过滤出 readStatus 为 false 的通知，更新铃铛红点数字和下拉列表；请求失败时 catch 里静默忽略，继续显示服务端已渲染的旧列表。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // 为什么要求 /user/ 前缀：通知是按用户查的，把路径固定成 /user/{userId} 能表达层级关系；不带用户 id 或前缀不对（如 /api/notifications、/api/notifications/7）都当作资源不存在回 404。
        // startsWith 区分大小写，/User/7 也会 404。
        if (path == null || !path.startsWith("/user/")) {
            // writeError 是 BaseApiServlet 的工具方法：设置 HTTP 404 并写回 {"message":"Resource not found"}；前端 LUX.api 收到非 2xx 会取 message 抛成 Error。
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // "/user/".length() 是 6，substring(6) 取 /user/ 后面的部分："/user/7" 得到 "7"，"/user/7/extra" 得到 "7/extra"，再交给 parseId 转数字；转不了返回 null。
        Long userId = parseId(path.substring("/user/".length()));
        // userId 为 null（例如 /api/notifications/user/abc 或 /user/）回 400 Invalid user id；包装类 Long 的 null 正好表示「解析失败」。
        if (userId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid user id");
            return;
        }
        try {
            // findByUserId 用 SELECT ... FROM notifications WHERE user_id = ? ORDER BY created_at DESC 查全部通知，并把每行映射成 NotificationDTO（read_status 的 bit(1) 用 getBoolean 读成 true/false，created_at 的 Timestamp 转 LocalDateTime）。
            // writeJson 设置 200、UTF-8 和 application/json，再用 Jackson 把 List<NotificationDTO> 序列化成 JSON 数组写回浏览器。
            writeJson(response, HttpServletResponse.SC_OK, notificationDao.findByUserId(userId));
        // SQLException 是 JDBC 受检异常；这里包成 ServletException 往上抛，由 BaseApiServlet.service() 的 catch (Exception e) 记日志并返回 500 {"message":"Internal server error"}。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // PATCH /api/notifications/{notificationId}/read：把单条通知标记为已读。
    // 为什么重写 doPatch：Tomcat 调用的 HttpServlet 没有 doPatch 方法，是父类 BaseApiServlet 在 service() 里发现请求方法是 PATCH 后手动调用本方法的；@Override 在这里其实重写的是 BaseApiServlet 定义的 doPatch（默认实现回 405）。
    // 路径解析：pathInfo 形如 "/12/read"，先检查以 "/read" 结尾，再用 substring(1, path.length() - "/read".length()) 去掉开头的斜杠和结尾的 /read，得到 "12" 并转成数字。
    // 成功响应：HTTP 200，返回更新后的 NotificationDTO（readStatus 变成 true）；失败：路径不以 /read 结尾 404；id 不是数字 400；通知不存在 404 {timestamp,status,error,message}；数据库异常最终 500。
    // 页面表现：app.js 点击对勾按钮 → PATCH 成功 → 立即重新 loadNotifications() 刷新铃铛；失败则 toast 显示服务端 message。
    // 边界情况如实说明：如果直接发 PATCH /api/notifications/read（没有 id），path 恰好是 "/read"，substring(1, 0) 会抛 StringIndexOutOfBoundsException，被基类兜底成 500；正常前端只发 /{id}/read，不会触发。
    @Override
    protected void doPatch(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // path 为 null（PATCH /api/notifications）或不以 /read 结尾（例如 /api/notifications/12）都回 404 Resource not found。
        if (path == null || !path.endsWith("/read")) {
            // 路径不符合 /{id}/read 模式时回 404，提示资源不存在。
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // substring(1, path.length() - 5)：以 "/12/read" 为例，长度 8，减 5 得 3，substring(1,3) 正好是 "12"。
        // 如果中间夹了斜杠或字母（如 "/abc/read"、"/user/7/read"），parseId 会返回 null 并回 400。
        Long notificationId = parseId(path.substring(1, path.length() - "/read".length()));
        // id 解析失败回 400 Invalid notification id，不进入数据库操作。
        if (notificationId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid notification id");
            return;
        }
        try {
            // NotificationDao.markRead 分两步：先执行 UPDATE notifications SET read_status = 1 WHERE notification_id = ?，如果受影响行数为 0 就返回 Optional.empty()；否则再用一条查询把这一行读出来映射成 NotificationDTO 返回。
            // Optional 是「可能有值也可能没有」的容器：这里用 empty 表示「没有这条通知」，用有值表示更新成功后的通知；调用方用 isEmpty()/get() 区分两种情况，不用自己判 null。
            // 注意 markRead 的两条 SQL 各自自动提交、不是同一个事务，但只是「改已读 + 回读」，影响很小。
            Optional<NotificationDTO> updated = notificationDao.markRead(notificationId);
            // 通知不存在 → 回 404；错误体用 writeErrorBody，结构与原 Spring 版一致：{timestamp,status:404,error:"Not Found",message:"Notification not found with id: 12"}。
            if (updated.isEmpty()) {
                // writeErrorBody 由父类提供，会按 timestamp、status、error、message 顺序输出字段，message 里拼上请求的 notificationId 方便排查。
                writeErrorBody(response, HttpServletResponse.SC_NOT_FOUND, "Not Found",
                        "Notification not found with id: " + notificationId);
                return;
            }
            // updated.get() 从 Optional 取出更新后的 NotificationDTO，以 HTTP 200 返回 JSON；前端其实只用「有没有成功」来决定刷新，但返回最新对象方便其他客户端直接更新界面。
            writeJson(response, HttpServletResponse.SC_OK, updated.get());
        // 数据库异常包成 ServletException，最终由基类转成 500 JSON。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // POST /api/notifications/user/{userId}/read-all：把某个用户的所有通知一次性标为已读。
    // 路径解析：必须同时以 "/user/" 开头、以 "/read-all" 结尾，形如 "/user/7/read-all"；用 substring("/user/".length(), path.length() - "/read-all".length()) 截出中间的 userId 再转数字。
    // 成功响应：HTTP 200，不写响应体（只 setStatus）；失败：路径不匹配 404；userId 不是数字 400；数据库异常最终 500。用户没有通知时 UPDATE 影响 0 行也算成功，返回 200（幂等）。
    // 页面表现：app.js 点铃铛下拉框的「全部已读」→ POST 成功 → 重新 loadNotifications() 清空红点和列表，并 toast 提示「已清空全部通知」。
    // 边界情况如实说明：如果缺 userId 直接发 POST /api/notifications/user/read-all，substring(6, 5) 会越界抛 StringIndexOutOfBoundsException，被基类兜底成 500；正常前端始终带 userId。
    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        String path = request.getPathInfo();
        // 路径必须同时满足两个条件：前缀 /user/ 和 后缀 /read-all；用 || 连接表示任一不满足就 404。
        if (path == null || !path.startsWith("/user/") || !path.endsWith("/read-all")) {
            // 不符合 /user/{userId}/read-all 模式的请求回 404。
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            return;
        }
        // 以 "/user/7/read-all" 为例：长度 16，减 "/read-all".length()（9）得 7，substring(6, 7) 正好取到 "7"。
        // 取出的字符串交给 parseId，转不了数字就回 400。
        Long userId = parseId(path.substring("/user/".length(), path.length() - "/read-all".length()));
        // userId 解析失败（例如 /user/abc/read-all）回 400 Invalid user id。
        if (userId == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid user id");
            return;
        }
        try {
            // markAllRead 执行 UPDATE notifications SET read_status = 1 WHERE user_id = ?，不区分原来是否已读；没有可更新的行也不报错，所以重复调用安全。
            notificationDao.markAllRead(userId);
            // 只回 200 状态码、不写响应体：前端 LUX.api 读到空文本返回 null，app.js 收到后不依赖返回值，直接重新拉取通知列表并弹提示。
            response.setStatus(HttpServletResponse.SC_OK);
        // 数据库异常包成 ServletException，最终由基类记日志并返回 500 JSON。
        } catch (SQLException e) {
            throw new ServletException(e);
        }
    }

    // 私有工具方法：把路径里截出来的字符串转成 Long，成功返回数字，遇到非数字（NumberFormatException）返回 null。
    // 为什么返回包装类 Long：null 可以表示「解析失败」，基本类型 long 做不到；三个入口方法都靠判 null 来返回 400。
    private Long parseId(String value) {
        try {
            // Long.parseLong 只接受纯数字（可带正负号）；"12a"、""、"1.0" 都会抛 NumberFormatException，被下一行 catch 接住。
            return Long.parseLong(value);
        // 捕获格式异常并返回 null，让调用方按「参数非法」回 400，而不是 500。
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
