<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%-- 页面指令：响应类型 text/html、编码 UTF-8。本页不使用 taglibs.jspf / head.jspf / navbar.jspf 公共片段，而是自己写完整的 HTML 和样式，属于独立状态页。 --%>
<%-- 【文件导读】status.jsp 是“服务状态”页面：浏览器访问 /status 时由 web.xml 映射的 StatusServlet 处理——它从 ServletContext 取出 AppStatus 这个 JavaBean、执行 SELECT 1 探测数据库，再把 appStatus 和 dbStatus 放进 request 后转发到本页。 --%>
<%-- 为什么它不经过 ViewServlet：状态页要在数据库挂掉、业务页面都可能打不开的时候还能打开，所以走独立 Servlet，也不依赖 head / navbar 等公共片段和翻译词典，文案全部写死为中文。 --%>
<%-- 依赖的 request 属性：appStatus（JavaBean，含 appName、version、startTime 三个属性，来自 DataSourceListener 启动时放进 ServletContext 的全局对象）和 dbStatus（字符串 UP 或 DOWN）。 --%>
<%-- 用户看到：一张居中卡片，品牌方块标志、应用名称、版本号、启动时间、数据库状态徽章（UP 绿色 / DOWN 红色）、健康检查接口地址，以及底部一句“由 JSP 服务端渲染”的说明。 --%>
<%-- 和 /api/health 的区别：/api/health 是 HealthServlet 返回给程序看的 JSON；本页是给人看的 HTML。两者各自执行 SELECT 1，互不调用。 --%>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!DOCTYPE html>
<html lang="zh-CN">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <%-- EL 读取 JavaBean 属性：${appStatus.appName} 会去找 AppStatus 的 getAppName() 方法（JavaBean 规范：属性名 = 去掉 get 且首字母小写）。appStatus 是 request 属性，所以 EL 从 request 域取到对象再调 getter；即使为 null，EL 也只输出空串，不会抛异常。 --%>
    <title>${appStatus.appName} · 服务状态</title>
    <style>
        :root { --green: #263D35; --gold: #B49A72; --cream: #F3EFE6; --text: #393832; }
        * { box-sizing: border-box; }
        body { margin: 0; min-height: 100vh; display: grid; place-items: center; background: var(--cream); color: var(--text); font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "Microsoft YaHei", sans-serif; }
        .card { width: min(520px, 92vw); background: #fff; border-radius: 24px; padding: 36px; box-shadow: 0 24px 60px rgba(38,61,53,.12); }
        .brand { display: flex; align-items: center; gap: 12px; margin-bottom: 28px; }
        .mark { width: 44px; height: 44px; border-radius: 12px; background: var(--green); position: relative; }
        .mark::before { content: ""; position: absolute; left: 11px; right: 11px; bottom: 11px; top: 17px; border: 2px solid var(--gold); border-bottom: none; border-radius: 22px 22px 0 0; }
        h1 { margin: 0; font-family: Georgia, "Songti SC", serif; font-size: 24px; color: var(--green); }
        .sub { color: #8a857c; font-size: 12px; margin-top: 4px; }
        dl { display: grid; grid-template-columns: 110px 1fr; gap: 12px 16px; margin: 0; font-size: 14px; }
        dt { color: #8a857c; }
        dd { margin: 0; font-weight: 600; }
        .badge { display: inline-block; padding: 3px 10px; border-radius: 999px; font-size: 12px; }
        .up { background: #e7f1ec; color: #1f6b4f; }
        .down { background: #fbe9e7; color: #b23b2e; }
        .footer { margin-top: 28px; padding-top: 18px; border-top: 1px solid #eee8dc; font-size: 12px; color: #a39c90; }
        code { background: #f5f1e8; padding: 2px 6px; border-radius: 6px; font-size: 12px; }
    </style>
</head>
<body>
<div class="card">
    <div class="brand">
        <div class="mark"></div>
        <div>
            <h1>${appStatus.appName}</h1>
            <div class="sub">JSP · Servlet · JavaBean · JDBC</div>
        </div>
    </div>

    <%-- 下面的定义列表展示状态信息，数据全部来自 request 里的 appStatus JavaBean；版本号和启动时间由 DataSourceListener 在应用启动时写入，启动时间已格式化为“年-月-日 时:分:秒”。 --%>
    <dl>
        <dt>应用版本</dt>
        <%-- 版本号：调用 getVersion()，值来自 AppConfig 的配置（构建时写入，用于确认当前部署的是哪一版）。 --%>
        <dd>${appStatus.version}</dd>
        <dt>启动时间</dt>
        <%-- 启动时间：调用 getStartTime()，是应用这次启动的时刻，重启 Tomcat 后会变化。 --%>
        <dd>${appStatus.startTime}</dd>
        <dt>数据库</dt>
        <dd>
            <%-- JSTL 多分支标签 c:choose 相当于 if / else：c:when 的 test 为真就输出绿色 UP 徽章，否则走 c:otherwise 输出红色 DOWN 徽章。 --%>
            <%-- 条件里的 ${dbStatus eq 'UP'} 用 eq 比较字符串；dbStatus 由 StatusServlet 执行 SELECT 1 得出：能从连接池借到连接并查到一行就是 UP，出现任何异常只记日志并保持 DOWN，页面照样能打开。 --%>
            <c:choose>
                <c:when test="${dbStatus eq 'UP'}"><span class="badge up">UP</span></c:when>
                <c:otherwise><span class="badge down">DOWN</span></c:otherwise>
            </c:choose>
        </dd>
        <dt>健康检查</dt>
        <%-- 这一行只是提示运维：机器可读的健康检查接口是 GET /api/health（返回 JSON），而当前这个 /status 是给人看的页面，两者互不调用。 --%>
        <dd><code>GET /api/health</code></dd>
    </dl>

    <%-- 页面底部说明：本页 HTML 是在服务器上由 JSP 生成后整页返回的，浏览器只负责显示；这与主站其它页面“JSP 输出首屏、再由 app.js 调 REST 接口更新”的方式不同——状态页没有任何前端脚本。 --%>
    <div class="footer">此页面由 JSP 服务端渲染，数据来自 JavaBean 与 JDBC 连接检查。</div>
</div>
</body>
</html>
