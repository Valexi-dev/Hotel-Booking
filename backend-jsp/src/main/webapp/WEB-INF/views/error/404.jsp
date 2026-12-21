<%@ page contentType="text/html;charset=UTF-8" language="java" isErrorPage="true" %>
<%-- 页面指令里多了 isErrorPage="true"：声明本页是“错误页”，容器转发过来时会额外提供隐式对象 exception。404 通常由 sendError 触发，此时 exception 为 null，本页只显示固定文案，也没有使用它。 --%>
<%-- 【文件导读】404.jsp 是“页面不存在”错误页，放在 WEB-INF 下，浏览器不能直接访问；当请求返回 404 时，Tomcat 按 web.xml 的 <error-page><error-code>404</error-code><location>/WEB-INF/views/error/404.jsp</location> 在服务器内部转发到本页。 --%>
<%-- 哪些情况会触发：① 访问了没有映射的地址（如 /not-exist），由容器默认 Servlet 返回 404；② ViewServlet.doGet 的 switch 落到 default 分支，调用 response.sendError(404)，例如未匹配的页面路径。 --%>
<%-- 例外：/api/* 开头的未知地址由 ApiNotFoundServlet 返回 JSON 格式的 404，不会渲染本页，因为 /api/* 有专门的 Servlet 映射。 --%>
<%-- 为什么不用公共片段：错误页可能在任何页面出错时被调用，此时 ViewServlet.prepare() 没有执行，${ctx}、${msg} 这些 request 属性都不存在，所以这里只依赖 JSP 内置对象 pageContext，并用内联 CSS 保证不依赖外部样式也能正常显示。 --%>
<%-- 用户看到：米色背景、居中白色卡片、大号“404”字样（中间的 0 是金色）、“你访问的页面不存在，或已被移动。”，下面两个链接：返回首页 /home 和查看服务状态 /status。 --%>
<!DOCTYPE html>
<html lang="zh-CN">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>404 · 页面不存在</title>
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
    <div class="code">4<span class="gold">0</span>4</div>
    <p>你访问的页面不存在，或已被移动。</p>
    <%-- ${pageContext.request.contextPath} 是 JSP 内置对象 pageContext 取到的“应用上下文路径”：部署在根路径时是空串，部署成 /hotel 时是 /hotel。错误页没有经过 ViewServlet，拿不到 ${ctx}，所以这里直接用内置对象拼链接。 --%>
    <%-- 点击后是浏览器发起的一次全新 GET 请求，不是转发；拼上上下文路径，部署在子路径下时链接才不会指错地方。 --%>
    <a href="${pageContext.request.contextPath}/home">返回首页</a>
    <%-- 第二个链接指向 /status 状态页，由 StatusServlet 处理，方便用户或运维在页面打不开时顺手确认数据库是否正常。内联 style 覆盖了上面 a 标签的胶囊按钮样式，让它显示成普通小字链接。 --%>
    <div style="margin-top:14px;font-size:12px;"><a href="${pageContext.request.contextPath}/status" style="background:none;color:#806645;padding:0;">查看服务状态</a></div>
</div>
</body>
</html>
