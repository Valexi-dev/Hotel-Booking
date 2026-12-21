<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%-- 页面指令：声明响应类型为 text/html、字符集 UTF-8；不写 pageEncoding 时容器沿用 contentType 里的 UTF-8 读取本文件源码，所以页面里的中文不会乱码。 --%>
<%-- 【文件导读】register.jsp 是注册页视图：GET /register 由 ViewServlet.registerPage() 转发进来，表单 POST /register 由 ViewServlet.registerSubmit() 处理。 --%>
<%-- 页面结构与 login.jsp 一样：四个静态包含片段（taglibs / head / navbar / footer）加中间的表单卡片；head 提供样式和 app.js，navbar 根据 viewUser 显示登录或未登录菜单。 --%>
<%-- 依赖的 request 属性：ctx、lang、htmlLang、msg、pageTitle、viewUser（本页为 null）、registerError（注册失败提示）、formFirstName / formLastName / formEmail / formPhone（失败时回填的输入值，由 ViewServlet.retainRegisterForm() 放入）。 --%>
<%-- 用户看到：姓、名两列并排，下面是邮箱、电话、密码（带眼睛按钮）和注册按钮；失败时顶部出现红色错误条，已填过的内容保留，密码不保留。 --%>
<%-- 提交流程：POST /register → doPost → registerSubmit() 用 ValidationUtil 校验（必填、邮箱格式、密码 6~40 位、手机号不超过 20 位）→ 查邮箱是否重复 → BCrypt 哈希密码 → 以 CUSTOMER 角色写入 users 表 → 自动建立会话并重定向到 /home?register=1，app.js 弹出注册成功提示。 --%>
<%-- 如实说明：邮箱重复时提示沿用接口原文 Error: Email is already in use!，没有翻成中文；注册只能创建顾客账号，管理员和员工账号由数据库初始化或后台维护，页面上没有角色选择。 --%>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<div class="w-full min-h-[90vh] flex items-center justify-center px-6 py-12 bg-luxury-bg">
  <div class="w-full max-w-md p-8 bg-white rounded-3xl border border-gray-100 shadow-xl lux-scale-in">
    <div class="flex flex-col items-center gap-2 mb-8 text-center">
      <img src="${ctx}/brand/logo-mark.webp" alt="${msg.t('brand.name')}" class="w-14 h-14 object-contain" />
      <h2 class="font-serif text-3xl font-bold text-gray-900 mt-2">${msg.t('register.title')}</h2>
      <p class="text-xs text-gray-400">${msg.t('register.subtitle')}</p>
    </div>

    <%-- JSTL 条件标签：只有 registerError 非空时才输出这条红色提示。registerError 来自 ViewServlet.forwardRegisterError()，可能是经 translateValidation() 翻译的中文校验提示，也可能是邮箱重复的英文提示。 --%>
    <%-- c:out 负责 HTML 转义，避免错误文本里的特殊字符被当成标签解析；条件不成立时 registerError 只是 null，EL 不会报错。 --%>
    <c:if test="${not empty registerError}">
      <div class="lux-shake p-4 mb-6 rounded-2xl bg-red-50 text-red-500 border border-red-100 text-xs text-center font-semibold">
        <c:out value="${registerError}" />
      </div>
    </c:if>

    <%-- 注册表单：method="post" 提交到 ${ctx}/register，对应 ViewServlet.doPost 里的 /register 分支。和登录一样走传统表单提交，成功后被重定向，刷新不会重复注册。 --%>
    <%-- 字段名 firstName、lastName、email、phone、password 必须和 registerSubmit() 里 request.getParameter(...) 的名字一致，服务器就是靠这些 name 把表单值装进 RegisterRequest 的。 --%>
    <form method="post" action="${ctx}/register" class="flex flex-col gap-4">
      <div class="grid grid-cols-2 gap-4">
        <div class="flex flex-col gap-1.5">
          <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.firstName')}</label>
          <div class="flex items-center gap-2.5 px-3.5 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
            <svg class="icon w-3.5 h-3.5 text-gray-400 shrink-0"><use href="#i-user"/></svg>
            <%-- 名字输入框：required 让浏览器阻止空提交；value 用 ${formFirstName} 回填——只有服务端校验失败转发回来时 ViewServlet 才设置这个属性，正常打开注册页时是空串，输入框显示 placeholder 里的 John。 --%>
            <%-- fn:escapeXml 会把值里的引号、尖括号转义，防止用户输入的特殊字符破坏 HTML 属性。 --%>
            <input type="text" name="firstName" required value="${fn:escapeXml(formFirstName)}" placeholder="John"
                   class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400" />
          </div>
        </div>
        <div class="flex flex-col gap-1.5">
          <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.lastName')}</label>
          <div class="flex items-center gap-2.5 px-3.5 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
            <svg class="icon w-3.5 h-3.5 text-gray-400 shrink-0"><use href="#i-user"/></svg>
            <input type="text" name="lastName" required value="${fn:escapeXml(formLastName)}" placeholder="Doe"
                   class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400" />
          </div>
        </div>
      </div>

      <div class="flex flex-col gap-1.5">
        <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.email')}</label>
        <div class="flex items-center gap-3 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
          <svg class="icon w-3.5 h-3.5 text-gray-400 shrink-0"><use href="#i-mail"/></svg>
          <input type="email" name="email" required value="${fn:escapeXml(formEmail)}" placeholder="john.doe@example.com"
                 class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400" />
        </div>
      </div>

      <div class="flex flex-col gap-1.5">
        <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.phone')}</label>
        <div class="flex items-center gap-3 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
          <svg class="icon w-3.5 h-3.5 text-gray-400 shrink-0"><use href="#i-phone"/></svg>
          <%-- 手机号输入框：type="tel" 在手机上会弹出数字键盘；它没有 required，因为手机号是可选项，服务端规则只要求不超过 20 位。 --%>
          <input type="tel" name="phone" value="${fn:escapeXml(formPhone)}" placeholder="+86 138 1234 5678"
                 class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400" />
        </div>
      </div>

      <div class="flex flex-col gap-1.5">
        <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.password')}</label>
        <div class="flex items-center gap-3 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
          <svg class="icon w-3.5 h-3.5 text-gray-400 shrink-0"><use href="#i-lock"/></svg>
          <%-- 密码框：placeholder 的提示文案来自词典（中文是“至少 6 个字符”），服务端实际规则是 6 到 40 个字符。密码没有回填 value，注册失败后需要重新输入。 --%>
          <%-- 旁边的眼睛按钮带 data-password-toggle="register-password"，由 app.js 统一切换明文/密文显示，本页不需要另写脚本。 --%>
          <input id="register-password" type="password" name="password" required placeholder="${msg.t('register.passwordPlaceholder')}"
                 class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400" />
          <button type="button" data-password-toggle="register-password" class="text-gray-400 hover:text-gray-600 focus:outline-none transition shrink-0">
            <svg class="icon w-3.5 h-3.5"><use href="#i-eye"/></svg>
          </button>
        </div>
      </div>

      <%-- 提交按钮：点击后先触发下面的内联校验脚本，校验通过才真正 POST 到服务器；按钮文字是词典里的 register.submit（中文“注册”）。 --%>
      <button type="submit" id="register-submit" class="w-full py-3.5 bg-primary hover:bg-primary-dark text-white rounded-xl font-bold text-xs flex items-center justify-center gap-2 transition shadow-md hover:shadow-lg mt-2">
        <span>${msg.t('register.submit')}</span>
        <svg class="icon w-4 h-4"><use href="#i-arrow-right"/></svg>
      </button>
    </form>

    <div class="border-t border-gray-100 mt-6 pt-5 text-center text-xs text-gray-500">
      ${msg.t('register.hasAccount')}
      <a href="${ctx}/login" class="font-bold text-primary hover:underline">${msg.t('register.signIn')}</a>
    </div>
  </div>
</div>

<script>
  <%-- 内联脚本分两步：① 在表单 submit 事件里检查密码长度，少于 6 位就调用 event.preventDefault() 取消这次提交，并用 LUX.toast 弹出一条红色错误提示，避免白跑一趟服务器； --%>
  <%-- ② 长度合格则照常提交，10 毫秒后把按钮改成“创建中…”并禁用，防止连点重复注册。这里的 6 位只是前端提前提醒，服务端 ValidationUtil 仍会独立校验 6~40 位，不能只信浏览器。 --%>
  <%-- 选择器 form[action$="/register"] 表示“action 属性以 /register 结尾的表单”，即使应用部署在非根路径（ctx 不为空）也能选中；LUX.toast 是 app.js 提供的右上角提示条工具，第二个参数 error 让它显示红色。 --%>
  const registerForm = document.querySelector('form[action$="/register"]');
  const registerPassword = document.getElementById('register-password');
  registerForm.addEventListener('submit', function (event) {
    if (registerPassword.value.length < 6) {
      event.preventDefault();
      LUX.toast(LUX.t('register.passwordShort'), 'error');
      return;
    }
    const button = document.getElementById('register-submit');
    setTimeout(function () {
      button.innerHTML = '<span>' + LUX.escape(LUX.t('register.creating')) + '</span>';
      button.disabled = true;
    }, 10);
  });
</script>

<%-- 页脚片段：先闭合 navbar.jspf 打开的 <main>，再输出页脚；本页最后两行 </body></html> 由 register.jsp 自己补上。 --%>
<%@ include file="includes/footer.jspf" %>
</body>
</html>
