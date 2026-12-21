<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%-- 页面指令：响应为 UTF-8 编码的 HTML；不写 pageEncoding 时按 contentType 中的 UTF-8 读取源码。 --%>
<%-- 【文件导读】about.jsp 是“关于我们”静态展示页：浏览器访问 /about 时，ViewServlet.doGet 分发到 simplePage(request, response, "nav.about", "about.jsp") 再转发进来。 --%>
<%-- simplePage() 只做两件事：调用 prepare() 准备公共属性（ctx、lang、htmlLang、msg、viewUser、currentPath 等），把 pageTitle 设为“关于我们 | 澜庭酒店”，然后转发到本页，不查询任何业务表。 --%>
<%-- 页面结构：taglibs 声明标签库、head 输出头部与资源、navbar 输出导航并打开 <main>、中间是一段居中的标题和介绍文字、footer 闭合 </main> 并输出页脚。 --%>
<%-- 用户看到：大标题“关于我们”和一段品牌介绍（文案来自 translations.json 的 about.title / about.desc，随语言切换变化），其余导航、页脚都是公共片段。 --%>
<%-- 和 REST 的关系：本页不调用任何接口、没有业务脚本，纯服务端渲染；老师如果问“静态页为什么也走 Servlet”，可以回答：统一经过 ViewServlet 才能拿到语言、登录态和公共属性，导航栏才能正确显示登录/未登录两种状态。 --%>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<div class="max-w-4xl mx-auto px-6 py-20 text-center flex flex-col gap-4">
  <%-- EL 表达式 ${msg.t('about.title')}：msg 是 ViewServlet 放进 request 的 Messages 对象，EL 会调用它的 t(String) 方法；当前是中文界面就返回“关于我们”，英文界面返回 About Our Heritage。 --%>
  <%-- EL 输出不会自动做 HTML 转义，但这里的文案来自受信任的词典文件而不是用户输入，所以可以直接输出；页面里凡是来自用户或数据库的文本都会改用 c:out 或 fn:escapeXml。 --%>
  <h1 class="font-serif text-4xl font-bold text-gray-900">${msg.t('about.title')}</h1>
  <%-- 正文段落同理，只是换了 key：about.desc 是一整段品牌介绍。点右上角语言按钮后，地址会带上 ?lang=en，ViewServlet.resolveLang() 记住语言并重新渲染本页，这里就会变成英文。 --%>
  <p class="text-sm text-gray-500 leading-relaxed max-w-xl mx-auto">${msg.t('about.desc')}</p>
</div>

<%-- 页脚片段：闭合 <main> 并输出页脚；本页随后补上 </body></html>，构成完整 HTML。 --%>
<%@ include file="includes/footer.jspf" %>
</body>
</html>
