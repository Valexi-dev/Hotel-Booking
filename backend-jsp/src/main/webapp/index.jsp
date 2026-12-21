<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%-- 页面指令：声明响应为 UTF-8 的 HTML。本页没有 <html>、没有 include，也不输出任何可见内容，只做一次“入口转发”。 --%>
<%-- 【文件导读】index.jsp 是 Web 应用的“默认首页入口”。web.xml 的 <welcome-file-list><welcome-file>index.jsp</welcome-file></welcome-file-list> 规定：浏览器访问应用根路径（如 http://localhost:8080/，或部署在子路径时的 /hotel/）时，Tomcat 自动把 index.jsp 当作欢迎页处理。 --%>
<%-- 它只有一行有效动作：<jsp:forward page="/home" />，这是 JSP 标准动作里的“服务器端转发”，效果等价于在 Servlet 里写 request.getRequestDispatcher("/home").forward(request, response)。 --%>
<%-- 转发目标 /home 在 web.xml 里映射给 ViewServlet，所以最终由 ViewServlet.home() 查酒店列表并转发 home.jsp，用户看到的是首页。地址栏通常仍停留在根路径，因为转发发生在服务器内部，浏览器并不知道中间经过了 index.jsp 和 ViewServlet 两步。 --%>
<%-- 和 <%@ include %> 的区别：include 是编译期把另一个文件的内容拼进来，forward 是运行期把请求交给另一个资源处理——前者是“拼代码”，后者是“转交请求”。 --%>
<%-- 为什么不让 / 直接映射给 ViewServlet：web.xml 里 / 是默认匹配规则，映射给 ViewServlet 会抢走所有静态资源（CSS、JS、图片）；用欢迎页加转发既保留静态资源由 Tomcat 默认 Servlet 处理，又能让根路径进入首页。 --%>
<jsp:forward page="/home" />
