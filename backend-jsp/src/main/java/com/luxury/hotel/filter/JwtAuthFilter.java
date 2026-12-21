package com.luxury.hotel.filter;

import com.luxury.hotel.config.AppConfig;
import com.luxury.hotel.dao.UserAuthDao;
import com.luxury.hotel.security.AuthUser;
import com.luxury.hotel.security.AuthorizationRules;
import com.luxury.hotel.security.JwtUtil;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Optional;

/**
 * JWT 认证过滤器：解析 Authorization 头中的 Bearer 令牌，通过 JDBC 查出用户身份，
 * 把 AuthUser 放入请求属性，然后交给 {@link AuthorizationRules} 做路由级授权。
 */
// 【文件导读】JwtAuthFilter 是 REST 接口的“认证过滤器”：从请求头 Authorization: Bearer 令牌里认出当前用户，把 AuthUser 放进 request 属性，再交给 AuthorizationRules 做路由级授权。
// 拦截范围：web.xml 里 filter-name 是 jwtAuthFilter，url-pattern 是 /api/*，所以只拦截 /api/* 开头的接口请求；页面路由（/home、/login、/admin、/dashboard、/staff、/book 等）完全不经过它——那些页面靠 ViewServlet 读 Session 里的 ViewUser 做守卫。
// 在请求链中的位置：所有请求先过 CorsFilter（映射 /*，处理跨域头，OPTIONS 预检直接返回）→ 再到 JwtAuthFilter（只匹配 /api/*）→ 通过后进入具体 API Servlet（AuthServlet、HotelServlet、RoomServlet、BookingServlet 等）。两个过滤器都在 web.xml 里用 filter-mapping 声明，声明顺序就是执行顺序。
// 它做的六件事：① init() 里从 ServletContext 取连接池 dataSource，创建 UserAuthDao 和 JwtUtil（拿不到就记日志，之后请求返回 503）；② 从 Authorization 头解析 Bearer 令牌；③ 用 JwtUtil.validate 验签查过期，再用 getEmail 取邮箱；④ 用 UserAuthDao.findByEmail 从 users 表查最新身份，只有查到且 ACTIVE 才算登录用户；⑤ 把 AuthUser 和 authError 放进 request 属性；⑥ 调 AuthorizationRules.enforce 判断能否放行，允许才 chain.doFilter 进 Servlet。
// 放行与拒绝一览：公开路径（/api/auth/*、/api/health、GET /api/hotels、GET /api/rooms、GET /api/reviews/hotel/、GET /api/bookings/check、GET /api/bookings/availability、GET /api/users/profile-image/）没带令牌也放行，authUser 为 null；受保护路径没带令牌或令牌无效/过期 → AuthorizationRules 写 401；令牌有效但用户被停用或已删除 → authError 记录原因、authUser 仍为 null，受保护路径同样 401；角色不够 → 403；认证服务本身不可用（连接池缺失或查库 SQLException）→ 503 Authentication service unavailable。
// 为什么令牌无效时不直接在这里回 401：公开路径也可能带着过期令牌访问（例如浏览器 localStorage 里残留旧令牌时浏览酒店列表），所以这里只记录 authError、把 authUser 置空，由 AuthorizationRules 决定是否拦截——公开路径照样能看，受保护路径才返回 401。
// 对照版本：backend/ 的 Spring 版也有 security/JwtAuthFilter，但它继承 Spring 的 OncePerRequestFilter 并往 SecurityContext 里塞认证对象；JSP 版是标准 Servlet Filter，身份放在 request 属性 authUser 里，交给 AuthorizationRules 手写规则判断。
// 老师可能追问：Session 和 JWT 有什么区别？（详细回答见 JwtUtil 文件导读）本过滤器只负责 JWT 接口鉴权，页面 Session 由 ViewServlet 负责，两套机制共存。
public class JwtAuthFilter implements Filter {

    // SLF4J 日志器：private 只本类使用，static 全类共用，final 引用不可换；init 失败和查库异常时用它把错误和堆栈写进服务器日志，不把内部细节返回给浏览器。
    private static final Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);

    // 认证专用的精简用户查询对象：只按邮箱查 users 表的 id、email、role、status、first_name、last_name，不加载密码哈希。在 init() 里创建，只持有连接池引用、没有请求级状态，所有请求线程共用一个实例是安全的。
    private UserAuthDao userAuthDao;
    // JWT 工具对象：在 init() 里用 AppConfig 的密钥和访问/刷新有效期创建；只保存密钥和过期毫秒数，没有请求级状态，多线程共享安全。
    private JwtUtil jwtUtil;

    @Override
    // 过滤器初始化方法：容器在应用启动、处理第一个请求前调用一次（@Override 表示重写 Filter 接口的 init）。参数 filterConfig 用来拿到 ServletContext。
    // 这里准备好后续每个请求都要用的 userAuthDao 和 jwtUtil，避免在 doFilter 里反复创建。
    public void init(FilterConfig filterConfig) {
        // 从全局 ServletContext 取 DataSourceListener 启动时放入的连接池；属性名 dataSource 是全项目约定。取出来是 Object，因为属性可以放任何对象。
        Object dataSource = filterConfig.getServletContext().getAttribute("dataSource");
        // instanceof 模式匹配（Java 16+）：先判断对象是不是 DataSource 接口的实现（实际是 HikariDataSource），是就直接绑定成变量 ds，省去强制类型转换；不是（包括 null）就进 else。
        if (dataSource instanceof DataSource ds) {
            this.userAuthDao = new UserAuthDao(ds);
            this.jwtUtil = new JwtUtil(
                    AppConfig.jwtSecret(),
                    AppConfig.jwtExpirationMs(),
                    AppConfig.jwtRefreshExpirationMs()
            );
        } else {
            // 连接池没准备好时不在这里抛异常让整个应用起不来，而是记错误日志、让两个字段保持 null；之后每个 /api/* 请求会在 doFilter 里得到 503。这样页面路由至少还能打开，问题也能在日志里看到。
            log.error("DataSource is not available; JWT filter will reject API requests.");
        }
    }

    @Override
    // 每个匹配 /api/* 的请求都进入这里。参数是通用 Servlet 请求/响应和过滤器链；先转成 HTTP 接口，再依次完成：检查依赖是否就绪 → 解析令牌 → 验签并查库得到 authUser 或 authError → 写 request 属性 → AuthorizationRules.enforce 授权 → 通过才 chain.doFilter。
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        // 依赖未就绪（init 时没取到连接池）→ 返回 503 Authentication service unavailable 并直接 return。这属于“故障关闭”：认证服务不可用时宁可拒绝请求，也不放行未鉴权的访问。
        if (userAuthDao == null || jwtUtil == null) {
            writeError(httpResponse, 503, "Authentication service unavailable");
            return;
        }

        AuthUser authUser = null;
        String authError = null;
        // 从 Authorization 头取 Bearer 令牌；没带、格式不对或为空都返回 null。authUser 初始为 null 表示“未认证”，authError 初始为 null 表示“还没出错”——没带令牌不算错误，只是匿名访问。
        String token = parseToken(httpRequest);

        // 只有带了令牌才去验证；没带令牌直接跳到后面写属性（authUser=null、authError=null），公开路径放行，受保护路径由 AuthorizationRules 返回 401。
        if (token != null) {
            // 验签并检查是否过期；通过后从令牌取出邮箱，再按邮箱查数据库拿最新身份。validate 只保证令牌本身有效，用户是否仍存在、是否启用还要看下面的查询结果。
            if (jwtUtil.validate(token)) {
                String email = jwtUtil.getEmail(token);
                try {
                    // Optional 是 Java 用来表达“可能有值、也可能没有”的容器：查到用户是 Optional.of(AuthUser)，查不到是 Optional.empty()，强迫调用方显式处理“查不到”的情况，比直接返回 null 更不容易忘判空。
                    // findByEmail 只查身份需要的 6 列，不查密码哈希。
                    Optional<AuthUser> found = userAuthDao.findByEmail(email);
                    // 两个条件同时满足才算有效登录：用户存在（isPresent），并且账号状态为 ACTIVE（isActive）。满足才把查到的 AuthUser 赋给 authUser；否则记录 authError = User is inactive or not found。
                    // 为什么每请求都查库：JWT 里只有邮箱，账号被管理员停用或删除后，旧令牌在过期前仍能通过验签，这一步查库就能立刻把它挡掉。
                    if (found.isPresent() && found.get().isActive()) {
                        authUser = found.get();
                    } else {
                        authError = "User is inactive or not found";
                    }
                // 查用户时数据库出异常（连接池耗尽、超时、SQL 故障等）→ 记错误日志并返回 503 Authentication service unavailable。
                // 为什么是 503 而不是 401：这是认证依赖故障，不是用户令牌无效；回 503 不会误导前端以为登录失效而清掉令牌，稍后重试即可。
                } catch (SQLException e) {
                    log.error("Failed to load authenticated user", e);
                    writeError(httpResponse, 503, "Authentication service unavailable");
                    return;
                }
            } else {
                // 令牌验签失败或已过期时记录原因，authUser 保持 null；不在这里直接写 401，是为了让公开路径即使带着过期令牌也能正常访问。
                authError = "Invalid or expired token";
            }
        }

        // 无论是否登录都把 authUser 放进 request 属性（可能为 null），这样 Servlet 用 authUser(request) 取时一定有属性可读、null 就代表未认证。request 属性只在本次请求内有效，请求结束即销毁，不会跨请求串用户。
        httpRequest.setAttribute("authUser", authUser);
        // 已认证时再放三个便捷属性 authUserId、authEmail、authRole，方便后续代码直接按名字取。如实说明：当前主站代码里真正被读取的是 authUser（BaseApiServlet.authUser() 和 AuthorizationRules），这三个单值属性目前没有其它调用方。
        if (authUser != null) {
            httpRequest.setAttribute("authUserId", authUser.getId());
            httpRequest.setAttribute("authEmail", authUser.getEmail());
            httpRequest.setAttribute("authRole", authUser.getRole());
        }
        // 记录认证失败原因（令牌无效/过期，或用户被停用/不存在），放在 request 属性 authError 里供调试或后续扩展读取；响应里不会直接把 authError 返回给浏览器，AuthorizationRules 只回固定文案 Unauthorized，避免泄露内部细节。
        if (authError != null) {
            httpRequest.setAttribute("authError", authError);
        }

        // 路由级授权：公开路径直接放行；受保护路径检查 authUser 是否为空（401）以及角色是否允许（403）。enforce 返回 false 说明错误 JSON 已经写好，这里直接 return，不再进入 Servlet。
        if (!AuthorizationRules.enforce(httpRequest, httpResponse)) {
            return;
        }

        // 认证和授权都通过，把请求交给过滤器链的下一环（这里是目标 API Servlet）。Servlet 内部可以用 authUser(request) 拿到当前用户，继续做更细的角色和归属校验（例如要求 ADMIN、只能改自己的订单等）。
        chain.doFilter(request, response);
    }

    // 从请求头提取令牌的私有方法。参数 request 是本次 HTTP 请求；返回令牌字符串；没带 Authorization 头、不是 Bearer 格式或令牌为空都返回 null。
    // 浏览器端 app.js 的 LUX.api 在有登录用户时加请求头 Authorization: Bearer <accessToken>，没有登录用户时不带这个头。
    private String parseToken(HttpServletRequest request) {
        // 读取 Authorization 请求头，例如 Authorization: Bearer eyJhbGciOiJIUzI1NiJ9...；头不存在时返回 null。
        String header = request.getHeader("Authorization");
        // 必须是 Bearer 认证方案，前缀大小写敏感且 Bearer 后面有一个空格；substring(7) 跳过这 7 个字符取出令牌，trim() 去掉首尾多余空格，空串返回 null。
        // 为什么只认 Bearer：这是 HTTP 规范里携带 JWT 的常见方式，令牌不放在 URL 参数里，避免被日志或浏览器历史记录泄露。
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            return token.isEmpty() ? null : token;
        }
        return null;
    }

    // 写错误 JSON 的辅助方法（本类只用来回 503）：设置状态码、UTF-8、Content-Type 为 application/json;charset=UTF-8，再写出 {"message":"..."}。
    // 这里用字符串拼接是因为消息都是代码里的固定英文常量、不含用户输入，不需要额外转义；格式与 AuthorizationRules 用 Jackson 写的 401/403 一致，前端 LUX.api 统一读 message 字段。
    private void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"message\":\"" + message + "\"}");
    }
}
