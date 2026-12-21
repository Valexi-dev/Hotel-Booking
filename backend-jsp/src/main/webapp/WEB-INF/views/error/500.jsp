<%@ page contentType="text/html;charset=UTF-8" language="java" isErrorPage="true" %>
<%-- 页面指令：contentType 与 UTF-8 同上；isErrorPage="true" 表示这是错误页，容器会把触发的异常放进隐式对象 exception。本页只显示固定提示，没有把异常堆栈输出给用户，避免泄露服务器内部信息。 --%>
<%-- 【文件导读】500.jsp 是“服务异常”错误页，只能由容器转发进入。web.xml 里配了两条规则都指向它：<error-code>500</error-code> 和 <exception-type>java.lang.Throwable</exception-type>。 --%>
<%-- 什么情况会进来：Servlet 或 JSP 抛出未捕获的异常（例如 ViewServlet 把 SQLException 包成 ServletException 抛出、数据库连接失败、空指针），容器返回 500 并内部转发到本页；响应状态码仍是 500，只是响应体换成了这张友好页面。 --%>
<%-- 为什么不显示异常细节：堆栈信息只写进 Tomcat 日志供开发者排查，页面上只给“服务暂时不可用，请稍后重试”，既保护安全也避免吓到用户。 --%>
<%-- 页面结构和 404.jsp 相同：内联 CSS、居中卡片、大号“500”（中间的 0 是金色）、提示语、返回首页和查看服务状态两个链接；不依赖 head / navbar 等公共片段，因为出错时它们依赖的 request 属性可能根本没准备好。 --%>
<!DOCTYPE html>
<html lang="zh-CN">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>500 · 服务异常</title>
    <style>
        :root { --green: #263D35; --gold: #B49A72; --cream: #F3EFE6; }
        * { box-sizing: border-box; }
        body { margin: 0; min-height: 100vh; display: grid; place-items: center; background: var(--cream); color: #393832; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "Microsoft YaHei", sans-serif; }
        .card { width: min(460px, 92vw); text-align: center; background: #fff; border-radius: 24px; padding: 40px 32px; box-shadow: 0 24px 60px rgba(38,61,53,.12); }
        .code { font-family: Georgia, serif; font-size: 64px; color: var(--green); line-height: 1; }
        .gold { color: var(--gold); }
        p { color: #8a857c; font-size: 14px; margin: 16px 0 24px; }
        a { display: inline-block; padding: 10px 22px; border-radius: 999px; background: var(--green); color: #fff; text-decoration: none; font-size: 14px; }
    </style>
</head>
<body>
<div class="card">
    <div class="code">5<span class="gold">0</span>0</div>
    <%-- 固定提示文案：故意不拼接 exception.getMessage()，因为异常信息可能包含 SQL 语句、表名等内部细节；运维要看原因应查看服务器日志。 --%>
    <p>服务暂时不可用，请稍后重试。</p>
    <%-- 返回首页链接：同样用内置对象 pageContext 取上下文路径。错误页不是 ViewServlet 转发的，request 里没有 ${ctx}，所以不能写 ${ctx}/home。 --%>
    <a href="${pageContext.request.contextPath}/home">返回首页</a>
    <%-- “查看服务状态”链接到 /status，由独立于 ViewServlet 的 StatusServlet 渲染；即使业务页面出问题，状态页仍能告诉用户数据库是否可用。 --%>
    <div style="margin-top:14px;font-size:12px;"><a href="${pageContext.request.contextPath}/status" style="background:none;color:#806645;padding:0;">查看服务状态</a></div>
</div>
</body>
</html>
