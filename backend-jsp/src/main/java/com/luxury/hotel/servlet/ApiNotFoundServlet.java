package com.luxury.hotel.servlet;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * 兜底 Servlet：未映射的 /api/* 路径统一返回 JSON 格式的 404，而不是 Tomcat 默认的 HTML 错误页。
 */
// 【文件导读】ApiNotFoundServlet 是 /api/* 的兜底 Servlet，专门把「没有对应接口的 /api 路径」变成 JSON 格式的 404，而不是 Tomcat 默认的 HTML 错误页或 web.xml 里配置的 404.jsp 页面。
// 为什么它排在最后：web.xml 里先映射了 /api/health、/api/auth/*、/api/bookings/* 等更具体的地址，Tomcat 匹配 Servlet 时遵循「精确匹配优先、路径前缀匹配取最长」的规则，所以已知接口不会落到这里；只有 /api/unknown 这类没人认领的路径才进本类。
// 请求链路：/api/* 同样会先经过 JwtAuthFilter。未登录访问不存在的 /api/xxx 时，AuthorizationRules 因为该路径不在公开白名单而返回 401；已登录用户通过授权后才进本 Servlet 得到 404 JSON。
// 为什么单独写一个类而不继承 BaseApiServlet：这里不需要读请求体、写业务对象或转换 ApiException，只需要固定输出一行 404 JSON，直接继承 HttpServlet 更简单，也不用依赖 DataSource。
// 返回给谁：任何调用 /api/xxx 的页面脚本或客户端，收到 HTTP 404 和 {"message":"Resource not found"}，与其它接口的错误格式保持一致。
public class ApiNotFoundServlet extends HttpServlet {

    // 重写 service() 而不是 doGet/doPost：service 是所有 HTTP 方法的统一入口，不管客户端用 GET、POST、PUT、DELETE 还是 PATCH 访问不存在的接口，都会直接得到 404 JSON；如果只重写 doGet，POST 会走父类默认实现返回 405 或 HTML。
    // 方法签名里的 request 这次没有使用，只用到 response；throws ServletException, IOException 是父类签名要求的。
    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        // 先把 HTTP 状态码设为 404 Not Found，告诉浏览器和 LUX.api 请求的资源不存在。
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        response.setCharacterEncoding("UTF-8");
        // 设置响应字符编码和 Content-Type 为 JSON，必须在 getWriter() 之前调用，否则浏览器可能按 HTML 解析；这里虽然没有中文，但统一成 UTF-8 避免乱码。
        response.setContentType("application/json;charset=UTF-8");
        // response.getWriter() 返回字符输出流 PrintWriter，write 直接写出 JSON 字符串；Java 字符串里双引号要写成反斜杠加引号，实际输出是 {"message":"Resource not found"}。
        // 这个结构和 BaseApiServlet.writeError 生成的一样，前端 LUX.api 解析出 message 后抛出错误。
        response.getWriter().write("{\"message\":\"Resource not found\"}");
    }
}
