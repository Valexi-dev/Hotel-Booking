<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%-- 页面指令：声明 text/html 与 UTF-8 编码；本页没有直接写 taglib 指令，标签库统一由下一行包含的 taglibs.jspf 引入。 --%>
<%-- 【文件导读】contact.jsp 是“联系我们”页：访问 /contact 时，ViewServlet.doGet 的 /contact 分支调用 simplePage(request, response, "nav.contact", "contact.jsp") 转发进来。 --%>
<%-- 和 about.jsp 一样是纯展示页：simplePage() 调 prepare() 准备 ctx、lang、htmlLang、msg、viewUser 等公共属性，并把标题设为“联系我们 | 澜庭酒店”，不查数据库。 --%>
<%-- 用户看到：标题、一句引导语、加粗的电话号码 +86 138 6888 7722，以及“前台 24 小时服务”的说明；这些文字都来自 translations.json 的 contact.title / contact.desc / contact.hours。 --%>
<%-- 如实说明：本页没有留言表单，也不提交任何数据；电话号码是直接写在页面里的固定文案，和页脚里显示的是同一个号码。 --%>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<div class="max-w-4xl mx-auto px-6 py-20 text-center flex flex-col gap-4">
  <%-- 标题文案 ${msg.t('contact.title')}：msg 由 ViewServlet.prepare() 放进 request，EL 通过调用 t() 方法取当前语言文案；英文界面会显示 Contact Reservations。 --%>
  <h1 class="font-serif text-4xl font-bold text-gray-900">${msg.t('contact.title')}</h1>
  <%-- 引导语和电话号码：前面是词典里的 contact.desc，后面 span 里的号码是写死的 HTML 文本，不来自数据库。想改联系方式要同时改这里和页脚 footer.jspf 里的硬编码，这是演示项目的简化做法。 --%>
  <p class="text-sm text-gray-500 leading-relaxed">${msg.t('contact.desc')} <span class="font-bold text-primary">+86 138 6888 7722</span></p>
  <%-- 服务时间说明：contact.hours 中文为“我们的康提前台 24 小时为您服务”，同样来自词典，因此切换语言会一起变化。 --%>
  <p class="text-xs text-gray-400">${msg.t('contact.hours')}</p>
</div>

<%-- 页脚片段：闭合 navbar 打开的 <main> 并输出页脚；随后两行结束 body 和 html。 --%>
<%@ include file="includes/footer.jspf" %>
</body>
</html>
