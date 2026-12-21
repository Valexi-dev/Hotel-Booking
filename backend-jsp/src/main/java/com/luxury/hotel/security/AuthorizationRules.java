package com.luxury.hotel.security;

import com.luxury.hotel.util.JsonUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Map;

/**
 * 路由级授权规则：与原 Spring SecurityConfig 中声明的访问策略保持一致。
 * 先放行公开路径，再要求已认证身份，最后按角色判断是否允许访问。
 */
// 【文件导读】AuthorizationRules 是 REST 接口的路由级“门卫规则表”：JwtAuthFilter 解析完令牌后调用 enforce，决定这次请求能不能进到具体 Servlet。
// 对照版本：它对应原 Spring Boot 版 backend/src/main/java/com/luxury/hotel/config/SecurityConfig.java 里 authorizeHttpRequests 的访问策略——Spring 用 requestMatchers + permitAll/hasRole 声明式配置，本类用 Java if 手写同一套规则。
// 在请求链中的位置：页面脚本 LUX.api 发 /api/... 请求 → CorsFilter（映射 /*，处理跨域头和 OPTIONS 预检）→ JwtAuthFilter（映射 /api/*，解析 Authorization: Bearer 令牌、查库、把 AuthUser 放进 request 属性）→ 本类 enforce → 通过才 chain.doFilter 进入目标 Servlet；页面路由 /home、/login、/admin 等不经过本类，由 ViewServlet 用 Session 里的 ViewUser 做守卫。
// 判定三步：① 先看 isPublic(method, path)，公开路径直接放行、不要求令牌；② 不是公开路径但 request 属性 authUser 为 null → 写 401 {"message":"Unauthorized"} 并返回 false；③ 已登录再看 isAllowed(path, role)，角色不允许 → 写 403 {"message":"Forbidden"} 并返回 false；都通过返回 true。
// 公开路径（isPublic）：/api/auth/ 开头（注册、登录、刷新、登出，所有方法）；/api/health（所有方法）；以及仅限 GET 的 /api/hotels 开头、/api/rooms 开头、/api/reviews/hotel/ 开头、/api/bookings/check、/api/bookings/availability、/api/users/profile-image/ 开头（头像图片给匿名访客看）。
// 角色权限矩阵（isAllowed，按路径前缀判断）：ADMIN 可访问全部；CUSTOMER（顾客）可访问 /api/bookings/**、/api/payments/**、/api/reviews/**、/api/promotions/**、/api/notifications/**、/api/favorites/**、/api/users/**，不能访问 /api/analytics/** 和 /api/staff/**；STAFF（前台员工）可访问 /api/bookings/**、/api/notifications/**、/api/favorites/**、/api/users/**、/api/rooms/** 等“其余接口”，但被明确挡在 /api/analytics/**、/api/staff/**（仅 ADMIN）以及 /api/payments/**、/api/reviews/**、/api/promotions/**（仅 ADMIN 或 CUSTOMER）之外。
// 路由级放行不等于业务层完全放行：本类只按“路径 + 角色”粗筛，更细的归属和角色限制还在 Servlet/Service 里——例如 /api/users/** 对本类来说“已登录即可”，但 UsersServlet 的客户列表和删除要求 ADMIN；/api/rooms/** 的 POST/PUT/DELETE 在 RoomServlet 里要求 ADMIN，PATCH /{id}/status 要求 ADMIN 或 STAFF；/api/bookings/** 里改状态要求 ADMIN 或 STAFF、取消要求本人；/api/reviews 删除要求 ADMIN；/api/users/profile 只操作自己的资料。
// 和 Spring 版的细微差异（如实说明）：JSP 版把 GET /api/bookings/availability 也列为公开（酒店详情页未登录访客也能点“查询空房”），而 Spring SecurityConfig 只放行了 /api/bookings/check；另外未匹配的 /api/** 虽然由 ApiNotFoundServlet 兜底，但过滤器先执行，未登录访问未知 /api 路径会先得到 401 而不是 404。
// 失败响应：401 表示“没登录或令牌无效”，前端 app.js 收到 401 且本地有 refreshToken 时会自动调 /api/auth/refresh 换新令牌后重试一次；403 表示“已登录但角色不够”，不会自动刷新，页面把 message 用 toast 提示。
public final class AuthorizationRules {

    // 类声明成 final（不能被继承）且构造器私有：这是一个工具类，所有方法都是 static，直接用 AuthorizationRules.enforce(...) 调用，不需要也不能 new；私有构造器阻止外部实例化。
    private AuthorizationRules() {
    }

    // 授权入口：JwtAuthFilter 在每个 /api/* 请求解析完令牌后调用。
    // 参数 request 是本次请求（用来取路径、方法和属性 authUser）；response 用于在拒绝时写 401/403 的 JSON 错误体。
    // 返回值 boolean：true 表示允许继续 chain.doFilter 进入 Servlet；false 表示已经写出错误响应，调用方必须直接 return，不能再往下走。
    // 关键步骤：算出去掉上下文路径后的应用内路径 → 公开路径放行 → 取 authUser 判空（401）→ 按角色判断（403）→ 通过。
    public static boolean enforce(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // getRequestURI() 返回带上下文路径的地址（例如应用部署在 /hotel-booking 时是 /hotel-booking/api/staff/1），substring 从上下文路径长度处截断，得到应用内路径 /api/staff/1，与 web.xml 里 url-pattern 的口径一致。
        // getMethod() 取 HTTP 方法（GET/POST/PUT/DELETE/PATCH），后面公开路径要区分只读 GET 和写操作。
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String method = request.getMethod();

        // 第一步：公开路径直接放行，不管有没有登录。所以未登录访客也能浏览酒店、房间、酒店评价、查询空房、注册登录。
        if (isPublic(method, path)) {
            return true;
        }

        // 从请求属性取 JwtAuthFilter 放入的登录用户。request.setAttribute 存的是 Object，所以这里用 (AuthUser) 强制类型转换；没带令牌、令牌无效/过期、用户被停用或查不到时，这个属性是 null。
        AuthUser user = (AuthUser) request.getAttribute("authUser");
        // 第二步：受保护路径但未认证 → 401 Unauthorized。这里不区分“没带令牌”还是“令牌过期”，统一 401，前端据此触发刷新令牌流程。
        if (user == null) {
            writeError(response, 401, "Unauthorized");
            return false;
        }

        // 第三步：已登录但角色不允许 → 403 Forbidden，响应体 message 是 Forbidden，表示身份有效但权限不足（例如顾客访问 /api/staff、员工访问 /api/payments）。
        if (!isAllowed(path, user.getRole())) {
            writeError(response, 403, "Forbidden");
            return false;
        }
        return true;
    }

    // 判断是否公开路径。参数 method 是 HTTP 方法、path 是应用内路径；返回 true 表示不需要令牌。
    // 顺序有讲究：先判断所有方法都公开的认证接口和健康检查，再要求必须是 GET 才检查只读资源清单——这样 POST /api/rooms、DELETE /api/reviews/1 这类写操作不会被误放行。
    private static boolean isPublic(String method, String path) {
        // /api/auth/register、/login、/refresh、/logout 都公开，因为登录前用户本来就没有令牌。注意前缀带结尾斜杠：路径恰好是 /api/auth 时不算公开（该请求进 AuthServlet 后 pathInfo 为 null 会返回 404，但未登录时过滤器会先给出 401）。
        if (path.startsWith("/api/auth/")) {
            return true;
        }
        // 健康检查接口 /api/health 公开且不看 HTTP 方法，供部署工具或运维探测服务与数据库是否正常。
        if (path.equals("/api/health")) {
            return true;
        }
        // 不是 GET 的请求到这里一律不公开（返回 false，继续走后面的登录与角色校验）。equalsIgnoreCase 忽略大小写比较 HTTP 方法名。
        if (!"GET".equalsIgnoreCase(method)) {
            return false;
        }
        // 公开的只读 GET 清单：酒店列表/详情/房型（/api/hotels...）、房间列表/详情（/api/rooms...）、按酒店查评价（/api/reviews/hotel/{id}）、单房可订检查（/api/bookings/check）、整店可订查询（/api/bookings/availability）、头像图片读取（/api/users/profile-image/...）。
        // 注意 hotels 和 rooms 用的是 startsWith 前缀匹配，凡是该前缀开头的路径都会命中；/api/reviews/hotel/ 与 /api/users/profile-image/ 带结尾斜杠，只放行对应的子路径。头像上传是 POST，不在这里，仍要求登录。
        return path.startsWith("/api/hotels")
                || path.startsWith("/api/rooms")
                || path.startsWith("/api/reviews/hotel/")
                || path.equals("/api/bookings/check")
                || path.equals("/api/bookings/availability")
                || path.startsWith("/api/users/profile-image/");
    }

    // 判断已登录用户的角色能否访问该路径。参数 role 来自 AuthUser.getRole()（users.role 的 ADMIN/CUSTOMER/STAFF）；返回 true 允许、false 拒绝（由 enforce 写 403）。
    // 实现是按路径前缀分组的白名单：先处理限制最严的 /api/analytics 和 /api/staff，再处理允许顾客和管理员的 payments/reviews/promotions，其余路径默认只要登录就放行。
    private static boolean isAllowed(String path, String role) {
        // role 为 null 说明身份数据不完整，按“最小权限”原则直接拒绝，避免 null 参与比较或后续逻辑出错。
        if (role == null) {
            return false;
        }
        // 把角色统一转成大写再比较，避免数据库里存成小写 admin 时判断失败；后面都用 ADMIN/CUSTOMER 字符串的 equals 比较。
        String normalized = role.toUpperCase();

        // 后台统计（/api/analytics）和员工管理（/api/staff）只允许 ADMIN：这两类数据最敏感（营收、客户数、员工薪资）。
        // 路径既判断带斜杠的子路径，也判断不带斜杠的根路径（如 /api/staff 本身），因为 getPathInfo 为 null 时请求路径可能是后者。
        if (path.startsWith("/api/analytics/") || path.equals("/api/analytics")
                || path.startsWith("/api/staff/") || path.equals("/api/staff")) {
            return "ADMIN".equals(normalized);
        }
        // 支付接口只允许 ADMIN 或 CUSTOMER。如实说明：STAFF 不在这里的白名单里，所以员工账号直接调 /api/payments 会得到 403；前台工作台办理入住/退房走的是 /api/bookings 状态接口，不调用支付接口。
        if (path.startsWith("/api/payments/") || path.equals("/api/payments")) {
            return "ADMIN".equals(normalized) || "CUSTOMER".equals(normalized);
        }
        // 评价接口只允许 ADMIN 或 CUSTOMER。公开的 GET /api/reviews/hotel/{id} 已在 isPublic 提前放行，不会走到这里；POST /api/reviews 提交评价、DELETE /api/reviews/{id} 删除评价在这里要求角色是顾客或管理员（删除时 ReviewServlet 还会再要求 ADMIN）。
        if (path.startsWith("/api/reviews/") || path.equals("/api/reviews")) {
            return "ADMIN".equals(normalized) || "CUSTOMER".equals(normalized);
        }
        // 优惠活动接口只允许 ADMIN 或 CUSTOMER，STAFF 被拒绝。
        if (path.startsWith("/api/promotions/") || path.equals("/api/promotions")) {
            return "ADMIN".equals(normalized) || "CUSTOMER".equals(normalized);
        }
        // 预订、通知、收藏、用户等其余接口：只要已登录即放行，具体归属由业务层再校验。
        // 所以 /api/bookings/**（含 /my、/{id}、/{id}/status、/{id}/cancel）、/api/notifications/**、/api/favorites/**、/api/users/**、/api/rooms/** 的非 GET 请求、/api/hotels/** 的非 GET 请求等，在这一层只要求“已登录”，由对应 Servlet/Service 继续判断角色和归属（如 RoomServlet.requireAdmin、UsersServlet.requireAdmin、BookingServlet 判断本人订单）。
        return true;
    }

    // 写 JSON 错误响应：设置 HTTP 状态码（401 或 403）、字符编码 UTF-8、Content-Type 为 application/json;charset=UTF-8，然后用 JsonUtil.MAPPER 把 Map.of("message", message) 序列化成 {"message":"..."} 写入响应体。
    // 为什么用 Jackson 而不是手拼字符串：统一转义规则，避免消息里有引号时拼出非法 JSON；这里消息都是固定英文常量，两种写法效果一样。
    // 调用时机在过滤器阶段、Servlet 还没运行，响应未提交，所以 setStatus 和 setHeader 都能正常生效。
    private static void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(JsonUtil.MAPPER.writeValueAsString(Map.of("message", message)));
    }
}
