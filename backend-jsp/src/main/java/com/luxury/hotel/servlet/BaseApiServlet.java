package com.luxury.hotel.servlet;

import com.luxury.hotel.exception.ApiException;
import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.util.JsonUtil;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 所有 JSON API Servlet 的基类：统一处理请求/响应 JSON 读写，
 * 并把业务异常 {@link ApiException} 转换成统一格式的错误响应体。
 */
// 【文件导读】BaseApiServlet 是主站所有 JSON 接口 Servlet 的公共父类，本身不映射任何 URL，而是把「读 JSON 请求体、写 JSON 响应、把异常变成错误 JSON」这三件重复事统一做好。
// 谁继承它：AuthServlet（/api/auth/*）、BookingServlet（/api/bookings/*）、AnalyticsServlet（/api/analytics/*）、HealthServlet（/api/health），以及用户、酒店、房间、支付、评价、收藏、通知、优惠活动、员工等接口。
// 请求怎么走到这里：浏览器里的页面脚本用 LUX.api(...) 发 fetch 请求 → JwtAuthFilter 先解析 Authorization 头里的 Bearer 令牌并做路由授权 → Tomcat 按 web.xml 映射找到具体 Servlet → 调用 HttpServlet.service() → 本类重写的 service() 先处理 PATCH 和统一异常，再交回父类分发给子类的 doGet/doPost/doPut/doPatch。
// 核心职责：① 重写 service()，让标准 HttpServlet 不支持的 PATCH 也能分发；② 捕获业务异常 ApiException，转成 {timestamp,status,error,message} 的 JSON；③ 捕获其它未知异常，未提交响应时返回 500 JSON，已提交则交给容器记日志；④ 提供 readJson/writeJson/writeError/writeErrorBody/writeValidationError 等工具方法给子类复用。
// 数据从哪来、交给谁：readJson 从请求体输入流用 Jackson 反序列化 DTO；writeJson 把 DTO、List、Map 序列化成 JSON 写回浏览器，页面脚本拿到后更新列表、弹提示或跳转；错误 JSON 里的 message 会被 app.js 的 LUX.api 取出来抛成 Error，再由页面 catch 后 toast 显示。
// 和对照版本的关系：这些响应结构（status/error/message、Validation Failed 的 errors 字段）刻意沿用原 Spring Boot 后端全局异常处理器的格式，前端 React 版本和 JSP 页面脚本才能用同一套解析逻辑。
// 阅读建议：先看 service() 的整体流程，再看 writeJson 和 writeErrorBody 的响应格式，最后看几个小工具方法。
public abstract class BaseApiServlet extends HttpServlet {

    // protected 表示这个字段子类也能直接用（子类里写 log.warn(...) 用的就是它）；static 表示属于类而不是某个对象，所有 Servlet 实例共用；final 表示引用不能再换。
    // Logger 来自 SLF4J，LoggerFactory.getLogger(BaseApiServlet.class) 按类名创建一个日志器，输出到 Tomcat 日志。为什么放在父类：子类直接继承，省掉重复声明，日志里也能统一看到接口层的报错。
    protected static final Logger log = LoggerFactory.getLogger(BaseApiServlet.class);

    // @Override 是注解，写在这里是告诉编译器「下面这个方法是在重写父类 HttpServlet 的 service 方法」；如果方法名或参数写错，编译就会报错，避免以为重写了其实没生效。
    // service() 是 HttpServlet 的总入口：Tomcat 收到请求后先调它，父类默认实现会根据 HTTP 方法（GET/POST/PUT/DELETE 等）去调对应的 doGet/doPost/doPut/doDelete。本类重写它，是为了在分发前后加统一的 PATCH 处理和异常兜底。
    // 参数 request 封装本次请求（方法、URL、请求头、请求体、参数），response 封装要写回浏览器的响应（状态码、响应头、响应体）；throws ServletException, IOException 是父类签名规定的受检异常，方法体里可能抛出。
    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        try {
            // 为什么要单独判断 PATCH：标准 HttpServlet 只认识 GET/POST/PUT/DELETE/HEAD/OPTIONS/TRACE，没有 doPatch 方法，父类 service() 收到 PATCH 会直接回 405；而通知「标记已读」等接口用 PATCH（见 app.js 里 LUX.api('PATCH', '/notifications/.../read')），所以这里手动把它转给 doPatch。
            // equalsIgnoreCase 忽略大小写，因为 HTTP 方法名大小写不敏感；判断通过后调用 doPatch 并 return，不再走父类默认分发。
            if ("PATCH".equalsIgnoreCase(request.getMethod())) {
                doPatch(request, response);
                return;
            }
            // 不是 PATCH 就交回父类的 service()，由它按请求方法调用子类重写的 doGet、doPost、doPut、doDelete 等；如果子类没重写某个方法，父类默认会返回 405 Method Not Allowed。
            // 注意这行在 try 里面：子类方法里抛出的 ApiException 或其它异常会一路冒泡回到下面的 catch。
            super.service(request, response);
        // catch 的顺序很重要：ApiException 是 RuntimeException 的子类，必须先于下面的 catch (Exception e) 写，否则会被当成普通异常变成 500。
        // 为什么要统一在这里接：Service 层发现业务规则不满足（未登录、越权、房间不存在、日期冲突等）直接 throw new ApiException(状态码, 提示语)，不用每个 Servlet 方法各自 try/catch，也不会把业务错误漏成 500。
        } catch (ApiException e) {
            // 把业务异常翻译成响应：e.getStatus() 是构造异常时传的状态码（400/401/403/404 等），reasonPhrase 把它换成 Bad Request 这类英文短语，e.getMessage() 是给用户看的提示语。
            // 例如 BookingService 抛 new ApiException(404, Booking not found with id: 7) → 浏览器收到 HTTP 404 和 JSON {timestamp, status:404, error:Not Found, message:Booking not found with id: 7}；页面脚本读 message 弹提示。
            writeErrorBody(response, e.getStatus(), reasonPhrase(e.getStatus()), e.getMessage());
        } catch (Exception e) {
            // isCommitted() 表示响应是否已经把响应头发给浏览器（例如已经调用过 getWriter().write/flush 或 forward）。一旦提交，状态码和响应头都改不了，再写 JSON 只会追加在已有内容后面把响应弄坏。
            // 所以这里分两种情况：还没提交，就记错误日志并写一个干净的 500 JSON；已经提交，就只能记日志后把异常重新抛给 Tomcat，由容器关闭这次响应，避免写出半截 JSON。
            // 老师可能追问：为什么不在 catch 里一律 writeError？答：响应已提交时 setStatus 不生效，硬写会破坏响应体，判断 isCommitted 是 Servlet 编程里处理异常的常规防御。
            if (response.isCommitted()) {
                // 这条日志会带上请求方法和 URI，方便在 Tomcat 日志里定位是哪个接口在写出响应后出错；重新抛出的 ServletException 会被容器记录并按 web.xml 的错误页配置处理。
                log.error("Unhandled API error after response commit: {} {}", request.getMethod(), request.getRequestURI(), e);
                throw new ServletException(e);
            }
            log.error("Unhandled API error: {} {}", request.getMethod(), request.getRequestURI(), e);
            // 未知异常（SQL 故障、空指针、JSON 解析失败等）统一返回 500 和固定文案 Internal server error，不把 Java 堆栈或 SQL 语句暴露给浏览器，真实原因只写进服务器日志。
            writeError(response, 500, "Internal server error");
        }
    }

    /**
     * 标准的 HttpServlet 不会把 PATCH 请求分发给子类，这里提供统一入口，子类可覆盖。
     */
    // doPatch 是给子类准备的默认实现：子类如果支持 PATCH（例如 NotificationServlet 的标记已读），就重写它；没重写时走这里返回 405 Method not allowed 的 JSON。
    // 为什么默认返回 JSON 而不是空响应：前端 LUX.api 收到非 2xx 会尝试解析 JSON 取 message，统一 JSON 让页面提示更一致。
    protected void doPatch(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        writeError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Method not allowed");
    }

    // readJson 是泛型方法：<T> T 表示「传进来什么类型，就返回什么类型」，调用时写 readJson(request, LoginRequest.class) 就得到 LoginRequest 对象。Class<T> type 是目标类的类对象，Jackson 靠它知道要创建哪个 DTO。
    // 实现：request.getInputStream() 拿到请求体字节流，JsonUtil.MAPPER.readValue(...) 用 Jackson 按字段名反序列化成 Java 对象。字段名对不上或格式错误会抛 IOException（JsonProcessingException 是它的子类），由调用方声明 throws 或最终被 service() 兜底成 500。
    // 请求体是字面量 null 时返回 null，所以子类通常还要判 body == null；请求体为空时 Jackson 会抛异常而不是返回 null。
    // 为什么要统一用 JsonUtil.MAPPER：它在 JsonUtil 里配置了支持 LocalDate/LocalDateTime、日期输出 ISO 字符串、忽略多余未知字段，所有接口行为一致。
    protected <T> T readJson(HttpServletRequest request, Class<T> type) throws IOException {
        return JsonUtil.MAPPER.readValue(request.getInputStream(), type);
    }

    // writeJson 是所有接口输出 JSON 的统一出口：先判响应有没有提交，没提交才设置 HTTP 状态码、字符编码 UTF-8、Content-Type 为 application/json;charset=UTF-8，最后用 Jackson 把 body（DTO、List、Map 都可以）写到 response.getWriter()。
    // 为什么要先 setCharacterEncoding/setContentType：告诉浏览器按 UTF-8 解析 JSON，中文酒店名、提示语才不会乱码；顺序必须在 getWriter() 之前设置才有效。
    // 如果已提交：只记一条 warn 日志并直接返回，不覆盖已有响应，防止把响应写坏。
    // 参数 status 是 HTTP 状态码（200/201/400/404/503 等），body 是要序列化的对象；JSON 键名来自 DTO 的 getter 名（如 getTotalAmount → totalAmount）或 Map 的键。
    protected void writeJson(HttpServletResponse response, int status, Object body) throws IOException {
        // 第二次出现 isCommitted 判断，是在真正写 JSON 之前再检查一次：调用 writeJson 的代码可能已经在别处写出过内容，这里兜底避免重复提交。
        if (response.isCommitted()) {
            log.warn("Response already committed; skipping JSON write.");
            return;
        }
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        // Jackson 把对象写成 JSON 文本并直接刷到响应输出流；写完后浏览器端 fetch 的 response.json() 就能解析出对象。
        JsonUtil.MAPPER.writeValue(response.getWriter(), body);
    }

    // writeError 是简版错误响应：只返回 {"message": 提示语} 一个字段，HTTP 状态码由 status 指定。
    // 为什么有两种错误格式：简单接口（AuthServlet、BookingServlet 的鉴权/参数错误）用这种，和 JwtAuthFilter、AuthorizationRules 自己写的 {"message": ...} 保持一致；需要 timestamp/error 的用下面的 writeErrorBody 或 writeValidationError。
    // Map.of 创建的是不可变 Map，键和值都不能为 null，所以 message 必须非空。
    protected void writeError(HttpServletResponse response, int status, String message) throws IOException {
        writeJson(response, status, Map.of("message", message));
    }

    /**
     * 通用错误响应体，字段结构沿用原 Spring 全局异常处理器的 {timestamp,status,error,message}。
     */
    // writeErrorBody 拼出和原 Spring 全局异常处理器同结构的错误体：用 LinkedHashMap 保证字段按 timestamp、status、error、message 的顺序输出，JSON 可读且前端兼容。
    // timestamp 用 LocalDateTime.now().toString() 生成 ISO 时间字符串；status 同时写进 JSON 和 HTTP 状态码；error 是原因短语；message 是具体提示。
    protected void writeErrorBody(HttpServletResponse response, int status, String error, String message)
            throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", status);
        body.put("error", error);
        body.put("message", message);
        writeJson(response, status, body);
    }

    /**
     * 参数校验失败的响应体，结构与原 Spring 的参数校验异常处理器保持一致。
     */
    // writeValidationError 专门给参数校验失败用：HTTP 400，JSON 里带 errors 字段，值是「字段名 → 错误提示」的 Map。
    // 例：注册时邮箱格式不对，返回 {timestamp, status:400, error:Validation Failed, errors:{email:Invalid email format}}；页面或接口调用方可以按字段名把错误提示放到对应输入框旁边。
    // 校验通过时 errors 是空 Map，调用方用 errors.isEmpty() 判断，所以这里只有在非空时才调用本方法。
    protected void writeValidationError(HttpServletResponse response, Map<String, String> errors) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", 400);
        body.put("error", "Validation Failed");
        body.put("errors", errors);
        writeJson(response, 400, body);
    }

    // dataSource() 从 ServletContext（整个 Web 应用共享的上下文）里取出 DataSource。这个属性是 DataSourceListener 在应用启动时创建 HikariCP 连接池后放进去的（web.xml 里配置的 listener）。
    // 子类在 init() 里调用它来 new 各种 Service/DAO；如果返回 null 说明连接池初始化失败，子类会抛 ServletException 阻止 Servlet 正常工作。
    // 为什么放 ServletContext 而不是每个 Servlet 自己建连接池：连接池全局只需要一个，所有请求共用，避免重复建池耗尽数据库连接。
    protected DataSource dataSource() {
        return (DataSource) getServletContext().getAttribute("dataSource");
    }

    /**
     * HTTP 状态码对应的原因短语，供错误响应体使用。
     */
    // reasonPhrase 用 switch 表达式（Java 14+ 的箭头写法，不需要每个 case 写 break）把数字状态码换成标准英文原因短语，例如 404 → Not Found、409 → Conflict、503 → Service Unavailable；没有列出的状态码统一回 Internal Server Error。
    // 它只用于 writeErrorBody 的 error 字段，不决定 HTTP 状态码本身。
    private static String reasonPhrase(int status) {
        return switch (status) {
            case 400 -> "Bad Request";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 409 -> "Conflict";
            case 503 -> "Service Unavailable";
            default -> "Internal Server Error";
        };
    }

    // authUser(request) 读取 JwtAuthFilter 校验令牌后放进请求属性 authUser 的登录用户对象（含 id、email、role，不含密码哈希）。
    // 没带令牌、令牌过期或用户被停用时，过滤器放进去的是 null，所以调用方拿到 null 要返回 401；因为是过滤器从数据库查出来的，浏览器无法通过改参数伪造身份。
    protected AuthUser authUser(HttpServletRequest request) {
        return (AuthUser) request.getAttribute("authUser");
    }
}
