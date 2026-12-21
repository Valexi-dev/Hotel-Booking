package com.luxury.hotel.filter;

import com.luxury.hotel.config.AppConfig;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 跨域过滤器：作用等同于原 Spring 的 CorsConfigurationSource。
 * 允许来源取自配置项 APP_CORS_ALLOWED_ORIGINS（可用逗号分隔多个，或配置为 *），
 * 同时处理浏览器的 OPTIONS 预检请求。
 */
// 【文件导读】CorsFilter 是跨域（CORS，Cross-Origin Resource Sharing）过滤器，作用等同于原 Spring Boot 版的 CorsConfigurationSource（对照版本：backend/.../config/SecurityConfig.java 里的 corsConfigurationSource Bean）。
// 在请求链中的位置：web.xml 里声明为 corsFilter，url-pattern 是 /*，排在 jwtAuthFilter 之前，所以所有请求（包括 /api/* 和页面路由）都先经过它，再进 JwtAuthFilter 和目标 Servlet。
// 它做什么：① 读取请求头 Origin，判断来源是否在允许名单里，是就回写 Access-Control-Allow-Origin 等响应头，告诉浏览器“允许这个来源的脚本读取响应”；② 统一设置允许的方法、允许的请求头、允许脚本读取的响应头以及预检缓存时间；③ 遇到浏览器的 OPTIONS 预检请求直接回 204 并结束，不再往下走。
// 允许来源从哪来：AppConfig.corsAllowedOrigins()——先读 APP_CORS_ALLOWED_ORIGINS，没配再读旧键 CORS_ALLOWED_ORIGINS，默认 http://localhost:5173（React 对照版的开发服务器）。配置成 * 表示放行所有来源，否则按逗号拆成集合精确匹配。
// 为什么 JSP 主站页面正常访问不依赖它：页面和 /api 接口同源（都在同一个 Tomcat 地址下），同源请求不需要 CORS；这个过滤器主要给 React 对照版（5173 端口）或其它域名的前端调接口时用。
// 实现接口说明：implements Filter 表示这是一个 Servlet 过滤器，容器在启动时调用一次 init()，之后每个匹配的请求调用 doFilter()；FilterChain chain 代表“过滤器链的下一环”，调用 chain.doFilter 才会继续往后走，不调用就直接返回则请求到此为止。
public class CorsFilter implements Filter {

    // 允许跨域的来源集合（如 http://localhost:5173），在 init() 里从配置拆分出来；Set 不允许重复，HashSet 查找某个来源是否在名单里很快。只在 init() 写一次，之后只读，多线程共享安全。
    private Set<String> allowedOrigins;
    // 是否允许任意来源（配置值为 * 时为 true）；为 true 时不再逐项比对集合，任何 Origin 都放行。
    private boolean allowAll;

    @Override
    // 过滤器初始化方法：容器在应用启动、处理第一个请求前调用一次（@Override 表示重写 Filter 接口的 init，写错方法名编译会报错）。参数 filterConfig 是容器传入的过滤器配置，本方法没有用到它，配置来源是 AppConfig。
    // 如果这里抛异常，Tomcat 会认为过滤器不可用，相关请求都会失败，所以只做简单解析。
    public void init(FilterConfig filterConfig) {
        // 读取允许来源配置字符串；AppConfig 保证默认至少是 http://localhost:5173，但这里仍做了 null 判断以防配置被改成 null。
        String configured = AppConfig.corsAllowedOrigins();
        // 去掉首尾空格后正好等于 * 就视为“放行所有来源”；否则按名单精确匹配。
        allowAll = configured != null && configured.trim().equals("*");
        // 创建空集合，下面把逗号分隔的来源逐个放进去。
        allowedOrigins = new HashSet<>();
        // Arrays.stream(configured.split("\\s*,\\s*")) 把配置按逗号拆成数组（正则 \s*,\s* 同时去掉逗号两边空格）；filter(value -> !value.isBlank()) 跳过空项；forEach(allowedOrigins::add) 是方法引用写法，等价于对每个值调用 allowedOrigins.add(value)。
        // 举例：配置 http://localhost:5173, http://localhost:3000 拆成两个来源分别入集合；配置为空字符串时集合为空，等于不允许任何跨域来源。
        if (!allowAll) {
            Arrays.stream(configured.split("\\s*,\\s*"))
                    .filter(value -> !value.isBlank())
                    .forEach(allowedOrigins::add);
        }
    }

    @Override
    // 每个匹配 /* 的请求都会进入这里。参数是 Servlet 规范给的通用请求/响应接口，先强制转换成 HTTP 专用接口（HttpServletRequest/HttpServletResponse）才能读写请求头和响应头。
    // 处理顺序：判断并回写允许跨域的响应头 → 设置通用 CORS 头 → 如果是 OPTIONS 预检请求直接回 204 结束 → 否则 chain.doFilter 放行给下一个过滤器。
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        // 向下转型：容器传进来的实际对象就是 HTTP 请求/响应，转成 HTTP 接口后才能调用 getHeader、setHeader、getMethod 等方法。
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        // Origin 是浏览器在跨域请求和 POST 等请求上自动加上的请求头，值是发起页面的协议+域名+端口（如 http://localhost:5173）。同源普通 GET 可能没有这个头，此时 origin 为 null，后面不会加 Allow-Origin 头，也不需要加。
        String origin = httpRequest.getHeader("Origin");
        // 只有来源在允许名单里（或配置为 *）才回写跨域响应头；不在名单里就不加 Allow-Origin，浏览器收到响应后会阻止页面脚本读取响应内容——这就是“拒绝跨域”的实际效果。
        if (origin != null && (allowAll || allowedOrigins.contains(origin))) {
            // 把请求里的 Origin 原样回写到 Access-Control-Allow-Origin。为什么回写具体来源而不是 *：下面要带 Access-Control-Allow-Credentials: true（允许浏览器携带凭据），CORS 规范禁止凭据模式下使用 *，必须回写具体来源。
            // Vary: Origin 告诉浏览器和缓存：同一个 URL 对不同 Origin 的响应头不同，缓存要按 Origin 区分，避免把允许 A 来源的响应缓存后错发给 B 来源。
            httpResponse.setHeader("Access-Control-Allow-Origin", origin);
            httpResponse.setHeader("Vary", "Origin");
            httpResponse.setHeader("Access-Control-Allow-Credentials", "true");
        }

        // 下面四个头无论来源是否命中都会设置：
        // Allow-Methods 声明允许的 HTTP 方法（包含本系统用到的 PATCH，如标记通知已读、修改房态）；Allow-Headers 声明浏览器可以携带的请求头，其中 Authorization 是放行 JWT 令牌的关键，Content-Type 用于 JSON 请求体；Expose-Headers 允许页面脚本读取响应里的 Authorization 头；Max-Age 3600 表示浏览器可以缓存预检结果 3600 秒（1 小时），期间同类请求不用再发 OPTIONS。
        httpResponse.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, PATCH, OPTIONS");
        httpResponse.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type, Cache-Control, X-Requested-With");
        httpResponse.setHeader("Access-Control-Expose-Headers", "Authorization");
        httpResponse.setHeader("Access-Control-Max-Age", "3600");

        // OPTIONS 预检请求：浏览器在发带 Authorization 头或 JSON 体的跨域请求前，会先发一个不带业务数据的 OPTIONS 问“允不允许”。
        // 这里直接设置 204 No Content 并 return，不调用 chain.doFilter——预检请求本来就不是业务请求，如果继续往下走，JwtAuthFilter 会因没有令牌把它拦成 401，浏览器就会认为跨域失败；同时也省掉一次无意义的后续处理。
        if ("OPTIONS".equalsIgnoreCase(httpRequest.getMethod())) {
            httpResponse.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }

        // 不是预检请求就放行：把请求和响应原样交给过滤器链的下一环（对本项目来说下一个是 JwtAuthFilter，或者不在 /api/* 时直接到 Servlet）。
        chain.doFilter(request, response);
    }
}
