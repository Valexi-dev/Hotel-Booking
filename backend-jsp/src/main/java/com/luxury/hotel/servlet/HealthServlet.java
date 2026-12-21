package com.luxury.hotel.servlet;

import com.luxury.hotel.config.AppConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 公开的健康检查接口：探测数据库连通性并返回应用名称与版本，供状态页与部署探活使用。
 */
// 【文件导读】HealthServlet 是公开的健康检查接口 GET /api/health，在 web.xml 里用精确路径 /api/health 映射；AuthorizationRules 也把它列为公开路径，所以不需要登录、不带 JWT 也能访问。
// 它做一件事：试着从连接池借一条连接执行 SELECT 1，能查到结果就认为数据库可用，然后把应用名、版本、当前时间和数据库状态拼成 JSON 返回；数据库不可用时返回 HTTP 503。
// 调用方：status.jsp 页面上标注了 GET /api/health 供人工或探活工具检查；运维/部署平台的健康探针、负载均衡器也可以定时请求它，靠 200 和 503 判断实例是否要摘除。
// 注意区分：/status 是 StatusServlet 返回的 HTML 状态页（用 JSP + JavaBean 渲染，给浏览器看）；/api/health 是纯 JSON 的机器可读接口，两者都会执行 SELECT 1，但互不调用。
// 返回给谁：JSON 对象，字段 status、database（都是 UP 或 DOWN）、app、version、timestamp；数据库不可用时多一个 message: Database unavailable，HTTP 状态码为 503 Service Unavailable。
public class HealthServlet extends BaseApiServlet {

    // doGet 只处理 GET /api/health：没有任何请求参数，也不需要登录。方法签名里的 java.io.IOException 直接写了全限定名，是因为本文件没有 import java.io.IOException，这样写等同于 import 后写 IOException。
    // 步骤：默认 databaseUp=false → 取连接池 → 非空则借连接执行 SELECT 1 → 根据查询结果设置 databaseUp → 组装有序 Map → 调用父类 writeJson 输出（数据库正常 200，否则 503）。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws java.io.IOException {
        // boolean 是基本类型，只有 true/false 两个值；先设为 false 是「默认不健康」的保守策略：只要连接池不存在或查询过程出任何异常，最终都会返回 DOWN 和 503，不会误报健康。
        boolean databaseUp = false;
        try {
            // dataSource() 是继承自 BaseApiServlet 的方法，从 ServletContext 取 DataSourceListener 创建的连接池；如果应用启动时连接池没建起来，这里得到 null。
            DataSource dataSource = dataSource();
            // 连接池为空就不尝试查库，databaseUp 保持 false，最后返回 503 和 Database unavailable。
            if (dataSource != null) {
                // try-with-resources：圆括号里依次声明 Connection、PreparedStatement、ResultSet 三个资源，用分号分隔；代码块结束时（无论正常还是抛异常）会按相反顺序自动调用 close()，把连接还给连接池，ResultSet 和 Statement 也一并关闭，不会泄漏数据库资源。
                // SELECT 1 是最轻量的连通性探测：不读任何业务表，只要数据库能响应就说明连接可用；用 PreparedStatement 预编译执行。
                try (Connection connection = dataSource.getConnection();
                     PreparedStatement statement = connection.prepareStatement("SELECT 1");
                     ResultSet rs = statement.executeQuery()) {
                    // ResultSet 是查询结果游标，rs.next() 把游标移到第一行并返回是否有一行；SELECT 1 正常执行时一定返回一行 1，所以 next() 为 true → 数据库 UP；如果结果集为空则保持 false。
                    databaseUp = rs.next();
                }
            }
        // catch (Exception e) 把连接超时、SQL 异常、连接池关闭等所有错误都接住，只记一条 warn 日志（包含异常信息），不往外抛。
        // 为什么健康检查不抛异常：如果这里把异常抛出去，请求会变成 500 或错误页，调用方拿不到结构化的 DOWN 状态；统一走下面的 503 JSON，监控和页面都能稳定解析。
        } catch (Exception e) {
            log.warn("Database health check failed: {}", e.getMessage());
        }

        // Map<String, Object> 是键为字符串、值为任意对象的 Map；LinkedHashMap 会保持 put 的插入顺序，所以 JSON 字段顺序固定为 status、database、app、version、timestamp（数据库挂时再追加 message），方便人工阅读和日志比对。
        Map<String, Object> body = new LinkedHashMap<>();
        // status 和 database 都根据 databaseUp 输出 UP 或 DOWN；用三元运算符 databaseUp ? UP : DOWN 选择字符串。
        body.put("status", databaseUp ? "UP" : "DOWN");
        body.put("database", databaseUp ? "UP" : "DOWN");
        // app 和 version 来自 AppConfig：先读 JVM 系统属性，再读环境变量，最后用默认值（应用名默认「澜庭酒店」，版本默认 0.0.1-SNAPSHOT）；下一行的 timestamp 用 Instant.now() 生成 UTC 的 ISO-8601 时间字符串。
        body.put("app", AppConfig.appName());
        body.put("version", AppConfig.appVersion());
        body.put("timestamp", Instant.now().toString());
        // 只有数据库不可用时才追加 message 字段，说明原因；正常时 JSON 更简洁。
        if (!databaseUp) {
            body.put("message", "Database unavailable");
        }

        // 调用父类 writeJson 输出 JSON：数据库正常用 200 OK，不可用用 503 Service Unavailable。探活工具通常把 2xx 当作健康、其它状态码当作不健康并告警或摘除实例；writeJson 会自动设置 UTF-8、application/json 并序列化整个 Map。
        writeJson(response, databaseUp ? 200 : 503, body);
    }
}
