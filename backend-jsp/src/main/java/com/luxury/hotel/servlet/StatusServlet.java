package com.luxury.hotel.servlet;

import com.luxury.hotel.bean.AppStatus;
import com.luxury.hotel.config.AppConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 服务端渲染的状态页：向 JSP 传应用信息与数据库连通状态，
 * 用于演示 JSP + JavaBean 的取数方式。
 */
// 【文件导读】StatusServlet 是「服务状态页」的页面路由，不是 JSON 接口：web.xml 把 /status 映射给它，访问 http://.../status 时由它准备数据并转发到 /WEB-INF/views/status.jsp 做服务端渲染。
// 它做两件事：① 从 ServletContext 取出应用信息 JavaBean（AppStatus：应用名、版本、启动时间），取不到就现场兜底构造一个；② 执行 SELECT 1 探测数据库连通性，得到 UP 或 DOWN；然后把 appStatus、dbStatus 放进 request 属性，转发给 status.jsp。
// 调用链：浏览器地址栏 GET /status → 因为路径不在 /api/* 下，JwtAuthFilter 不处理（status.jsp 也没有登录要求，是公开状态页）→ Tomcat 按 web.xml 调用本类 doGet → 取全局数据、探测数据库 → request.getRequestDispatcher(...).forward(...) 在服务器内部把请求交给 JSP → status.jsp 用 EL ${appStatus.appName}、${appStatus.version}、${appStatus.startTime}、${dbStatus} 渲染 HTML 返回浏览器。
// 数据从哪来：appStatus 来自 DataSourceListener 启动时放进 ServletContext 的 AppStatus（JavaBean，私有字段 + getter，EL 通过 getAppName() 这类方法取值）；dbStatus 由本类用连接池借连接执行 SELECT 1 得出。
// 和 /api/health 的区别：/api/health 是 HealthServlet 返回的纯 JSON 机器可读接口（同样会探测数据库），/status 是给人看的 HTML 页面（JSP + JavaBean 演示）；两者互不调用。
// 为什么继承 HttpServlet 而不是 BaseApiServlet：父类 BaseApiServlet 是给 JSON API 用的（提供 writeJson/readJson、统一 JSON 错误），本类只转发 JSP，不需要 JSON 工具；直接继承 HttpServlet 更简单，也正好演示最基础的 Servlet 生命周期。
// 异常与失败后果：数据库探测失败只记日志并把 dbStatus 保持 DOWN，页面仍能正常打开；如果转发 JSP 失败（JSP 编译错误等）会抛 ServletException/IOException，由容器按 web.xml 的 500 错误页处理。
public class StatusServlet extends HttpServlet {

    // doGet 处理 GET /status。@Override 表示重写父类 HttpServlet 的 doGet；protected 是父类规定的可见性；参数 request/response 分别封装请求和响应；throws ServletException, IOException 是父类签名要求声明的受检异常。
    // 执行步骤：① 取应用状态 JavaBean，取不到就兜底创建；② 默认 dbStatus=DOWN，有连接池就借连接执行 SELECT 1，成功改为 UP，任何异常只记日志不抛出；③ 把两个对象放进 request 属性；④ 转发到 /WEB-INF/views/status.jsp。
    // 为什么用 forward 而不是 sendRedirect：forward 是服务器内部转发，浏览器地址栏仍是 /status，且 request 属性能被 JSP 读到；sendRedirect 会让浏览器重新发一次请求，属性丢失且 URL 变化。
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        // ServletContext 是整个 Web 应用共享的全局域，DataSourceListener 启动时把 new AppStatus(应用名, 版本, 启动时间) 以属性名 appStatus 放进去；这里按名字取出来并强制转换为 AppStatus。
        // 为什么要强制转换：getAttribute 的返回类型是 Object（任何对象都能放进去），必须转回具体类型才能调用 getter；如果属性名写错或监听器没执行，取到的是 null。
        AppStatus appStatus = (AppStatus) getServletContext().getAttribute("appStatus");
        // 兜底分支：正常启动时 appStatus 一定存在；如果取不到（例如监听器启动失败或属性被清掉），这里用 AppConfig 的配置现场构造一个，保证页面不会因为空指针打不开。
        // 注意兜底对象只放进本次 request，不写回 ServletContext，所以每次请求都会重新生成启动时间——这是异常情况下的降级行为。
        if (appStatus == null) {
            // 调用 AppStatus 的三参构造器：AppConfig.appName() 读应用名（可被环境变量 APP_NAME 覆盖，默认「澜庭酒店」），AppConfig.appVersion() 读版本号（默认 0.0.1-SNAPSHOT），第三个参数是当前时间格式化后的字符串。
            appStatus = new AppStatus(
                    AppConfig.appName(),
                    AppConfig.appVersion(),
                    // LocalDateTime.now() 取服务器当前日期时间；DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss") 定义格式，format 后得到类似 2026-12-21 10:30:00 的字符串。
                    // 为什么存字符串而不是日期对象：AppStatus 的 startTime 是 String 字段，页面直接显示即可，不用在 JSP 里再格式化。
                    LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
            );
        }

        // 先假定数据库不可用（DOWN），只有探测成功才改成 UP。这种「默认失败、成功才改」的写法能保证连接池为 null、借连接超时、SQL 出错时页面都如实显示 DOWN。
        String dbStatus = "DOWN";
        // 从 ServletContext 取全局 HikariCP 连接池；dataSource != null 才尝试探测，避免连接池未初始化时抛空指针。
        DataSource dataSource = (DataSource) getServletContext().getAttribute("dataSource");
        if (dataSource != null) {
            // try-with-resources：圆括号里声明的 Connection、PreparedStatement、ResultSet 会在 try 块结束时自动 close()，即使中途抛异常也会关；关闭顺序与声明相反（先 ResultSet，再 PreparedStatement，最后把 Connection 归还连接池），避免连接泄漏把连接池耗尽。
            // SELECT 1 是最轻量的连通性探测 SQL：不需要任何业务表，数据库能执行并返回一行就说明连接可用；它不读任何业务数据。
            // PreparedStatement 是预编译语句对象，executeQuery() 执行查询返回 ResultSet 结果集；这里没有 ? 占位符和用户输入，不涉及 SQL 注入。
            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement("SELECT 1");
                 ResultSet rs = statement.executeQuery()) {
                // rs.next() 把游标移到第一行，返回 true 表示有结果行；SELECT 1 正常会返回一行，于是把 dbStatus 改成 UP。若没返回行（几乎不会发生），保持 DOWN。
                if (rs.next()) {
                    dbStatus = "UP";
                }
            // 捕获所有 Exception（数据库连不上、连接池超时、SQL 异常等）：只记录日志，不改变 dbStatus（保持 DOWN），也不把异常抛出去。为什么不让状态页 500：状态页的用途正是让运维在数据库挂掉时还能看到页面和 DOWN 标识。
            } catch (Exception e) {
                // log 是父类 GenericServlet 提供的日志方法，会把消息和异常堆栈写到 Servlet 容器的日志（Tomcat 日志）里，方便排查数据库为什么连不上；页面上不会显示异常细节。
                log("Database status check failed", e);
            }
        }

        // 把 JavaBean 放进 request 域（每次请求一份，只在本次请求转发过程中可见）；status.jsp 里用 EL 表达式 ${appStatus.appName} 读取时，EL 会自动找 AppStatus 的 getAppName() 方法，这就是「JavaBean + EL」的取值方式。
        // 下面一行把字符串 UP/DOWN 以属性名 dbStatus 放进 request；JSP 用 c:choose 判断 ${dbStatus eq 'UP'} 决定显示绿色还是红色徽章。
        request.setAttribute("appStatus", appStatus);
        request.setAttribute("dbStatus", dbStatus);
        // getRequestDispatcher 拿到指向 /WEB-INF/views/status.jsp 的转发器，forward 在服务器内部把同一个 request/response 交给 JSP 继续处理；/WEB-INF 下的 JSP 不能被浏览器直接访问，只能通过 Servlet 转发进入，这是一种常见的安全组织方式。
        // 页面最终看到：标题和版本、启动时间来自 appStatus，数据库一栏显示 UP（绿）或 DOWN（红），底部说明这是 JSP 服务端渲染、数据来自 JavaBean 与 JDBC 连接检查。
        request.getRequestDispatcher("/WEB-INF/views/status.jsp").forward(request, response);
    }
}
