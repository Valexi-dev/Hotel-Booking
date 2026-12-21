<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%-- 页面指令：contentType="text/html;charset=UTF-8" 告诉浏览器返回的是 UTF-8 编码的 HTML；language="java" 表示页面脚本用 Java（默认值，写出来更清楚）。 --%>
<%-- 这里没有显式写 pageEncoding：按 JSP 规范，容器会沿用 contentType 里声明的 UTF-8 来读取本文件源码，所以文件里的中文不会乱码。 --%>
<%-- 【文件导读】login.jsp 是主站的登录页视图：浏览器地址栏 GET /login 时，ViewServlet.loginPage() 把请求转发到这里渲染。 --%>
<%-- 整页由四个“静态包含”片段拼成：taglibs.jspf 声明 JSTL 标签库、head.jspf 输出头部与 body 开头、navbar.jspf 输出顶部导航并打开 <main>；页面末尾的 footer.jspf 闭合 <main> 并输出页脚，最后由本页补上 </body></html>。 --%>
<%-- <%@ include file="..." %> 是编译期静态包含：Tomcat 先把被包含文件原样拼进本 JSP，再一起编译成一个 Servlet，所以片段里能直接用到本页的 request 属性。 --%>
<%-- 本页依赖的 request 属性（都由 ViewServlet 在转发前放入）：ctx=上下文路径、lang=当前语言、htmlLang=html 标签的 lang 值、msg=文案工具对象、pageTitle=浏览器标题、viewUser=当前登录用户（本页恒为 null）、next=登录后要回去的地址、loginError=登录失败提示、email=失败时回填的邮箱。 --%>
<%-- 用户看到：居中的白色卡片、品牌标志、邮箱和密码输入框、眼睛形状的“显示密码”按钮、登录按钮，底部有“没有账号？立即注册”链接；登录失败时卡片上方出现一条红色抖动提示。 --%>
<%-- 提交流程：表单以 POST 提交到 ${ctx}/login → ViewServlet.doPost → loginSubmit() 校验 → 成功则建立 Session、签发 JWT 并按角色重定向（管理员 /admin、员工 /staff、顾客回到 next 或 /home）；重定向地址带 ?login=1，app.js 读到后弹出“登录成功”提示。 --%>
<%-- 如实说明：右上角“忘记密码？”只是 href="#" 的占位链接，系统没有找回密码流程；已登录用户再访问 /login 会被 loginPage() 直接重定向到自己的控制台，看不到本页。 --%>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<div class="w-full min-h-[80vh] flex items-center justify-center px-6 py-12 bg-luxury-bg">
  <div class="w-full max-w-md p-8 bg-white rounded-3xl border border-gray-100 shadow-xl lux-scale-in">
    <div class="flex flex-col items-center gap-2 mb-8 text-center">
      <img src="${ctx}/brand/logo-mark.webp" alt="${msg.t('brand.name')}" class="w-14 h-14 object-contain" />
      <h2 class="font-serif text-3xl font-bold text-gray-900 mt-2">${msg.t('login.title')}</h2>
      <p class="text-xs text-gray-400">${msg.t('login.subtitle')}</p>
    </div>

    <%-- c:if 是 JSTL 的条件标签，相当于 Java 的 if；test 里写 EL 表达式：not empty loginError 表示“request 作用域里存在 loginError 且不是空串”。 --%>
    <%-- loginError 只在登录失败时由 ViewServlet.forwardLoginError() 放入 request；正常打开登录页时它是 null，这整段红条就不会输出。 --%>
    <%-- EL 查找属性时会依次扫描 page→request→session→application 四个域，这里属性在 request 域，所以 ${loginError} 能直接取到；c:out 会把文本里的 < > & 等转义成实体，避免提示文案破坏页面结构。 --%>
    <%-- lux-shake 是样式表里的抖动动画类，让错误提示出现时更醒目；服务器失败时用的是“转发”而不是“重定向”，所以 request 属性还在，错误才显示得出来。 --%>
    <c:if test="${not empty loginError}">
      <div class="lux-shake p-4 mb-6 rounded-2xl bg-red-50 text-red-500 border border-red-100 text-xs text-center font-semibold">
        <c:out value="${loginError}" />
      </div>
    </c:if>

    <%-- 表单三要素：method="post" 把字段放在请求体里提交（密码不会出现在地址栏和浏览器历史）；action="${ctx}/login" 是提交目标，${ctx} 来自 request 属性，部署在根路径时为空串，实际就是 POST /login。 --%>
    <%-- web.xml 把 /login 映射给 ViewServlet：doGet 显示本页，doPost 交给 loginSubmit()。这里用传统表单而不是 fetch，是为了浏览器禁用脚本时也能登录；提交成功后服务器用“重定向”跳走，刷新页面不会重复提交。 --%>
    <%-- 表单里 name="email"、name="password"、name="next" 三个字段名必须和 ViewServlet 里 request.getParameter("email") 等写法完全一致，否则服务器收不到值。 --%>
    <form id="login-form" method="post" action="${ctx}/login" class="flex flex-col gap-5">
      <%-- 隐藏域：把 next 随表单一起提交给服务器，但页面上看不见。next 来自“未登录被拦下”的场景——例如直接点 /book?roomId=3，ViewServlet.redirectLogin() 会跳到 /login?next=%2Fbook%3FroomId%3D3，loginPage() 再把它放进 request 的 next 属性。 --%>
      <%-- fn:escapeXml 是 JSTL 函数库里的 HTML 转义工具，把 next 里的引号、尖括号、& 转成实体，防止恶意构造的参数撑破 value 属性（XSS）。 --%>
      <%-- 服务端登录成功后并不会无条件跳 next：safeNext() 只接受以单个 / 开头的站内路径，//evil.com 或 https://... 一律退回 /home，防止被利用做开放重定向；管理员和员工固定去自己的控制台，不采用 next。 --%>
      <input type="hidden" name="next" value="${fn:escapeXml(next)}" />

      <div class="flex flex-col gap-1.5">
        <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('login.email')}</label>
        <div class="flex items-center gap-3 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
          <svg class="icon w-4 h-4 text-gray-400 shrink-0"><use href="#i-mail"/></svg>
          <%-- type="email" 让浏览器校验邮箱格式并弹出合适的手机键盘；required 是 HTML5 必填，空着点登录浏览器会直接拦下。这些只是体验层校验，服务端 loginSubmit() 仍会再判一次空值，不能只靠前端。 --%>
          <%-- name="email" 对应 request.getParameter("email")；value 回填 ${email}，只有登录失败转发回来时 ViewServlet 才设置它，方便用户改一下再试，${fn:escapeXml(email)} 同样做转义。 --%>
          <%-- 为什么密码框没有 value 回填：密码属于敏感信息，失败后让用户重新输入是基本安全习惯。 --%>
          <input type="email" name="email" required value="${fn:escapeXml(email)}" placeholder="name@example.com"
                 class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400" />
        </div>
      </div>

      <div class="flex flex-col gap-1.5">
        <div class="flex justify-between items-center">
          <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('login.password')}</label>
          <a href="#" class="text-[10px] font-bold text-primary hover:underline">${msg.t('login.forgot')}</a>
        </div>
        <div class="flex items-center gap-3 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
          <svg class="icon w-4 h-4 text-gray-400 shrink-0"><use href="#i-lock"/></svg>
          <input id="login-password" type="password" name="password" required placeholder="••••••••"
                 class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400" />
          <%-- 这是“显示/隐藏密码”按钮：type="button" 很关键，否则表单里的 button 默认是提交按钮，点一下就把表单提交了。 --%>
          <%-- data-password-toggle="login-password" 是给 app.js 的暗号：initToggles() 会找到带这个属性的按钮，点击时把 id 为 login-password 的输入框在 password 和 text 两种 type 之间切换，并换成睁眼/闭眼图标。整个过程只在浏览器里改属性，不会发请求给服务器。 --%>
          <button type="button" data-password-toggle="login-password" class="text-gray-400 hover:text-gray-600 focus:outline-none transition shrink-0">
            <svg class="icon w-4 h-4"><use href="#i-eye"/></svg>
          </button>
        </div>
      </div>

      <%-- type="submit" 的按钮会触发上面 form 的提交，把 email、password、next 三个字段 POST 到 /login；按钮文字 ${msg.t('login.signIn')} 是从 translations.json 取出的当前语言文案。 --%>
      <button type="submit" id="login-submit" class="w-full py-4 bg-primary hover:bg-primary-dark text-white rounded-xl font-bold text-xs flex items-center justify-center gap-2 transition shadow-md hover:shadow-lg mt-2">
        <span>${msg.t('login.signIn')}</span>
        <svg class="icon w-4 h-4"><use href="#i-arrow-right"/></svg>
      </button>
    </form>

    <div class="border-t border-gray-100 mt-8 pt-6 text-center text-xs text-gray-500">
      ${msg.t('login.noAccount')}
      <a href="${ctx}/register" class="font-bold text-primary hover:underline">${msg.t('login.registerNow')}</a>
    </div>
  </div>
</div>

<script>
  <%-- 这段内联脚本只做“提交后的按钮反馈”，不负责真正的登录。表单 submit 事件触发后，用 setTimeout(..., 10) 延迟 10 毫秒再执行：先让浏览器把原生表单提交发出去，再把按钮文字换成“登录中…”并禁用。 --%>
  <%-- 为什么要延迟：如果同步立刻禁用提交按钮，个别浏览器会中断正在进行的表单提交；延后 10ms 既不影响提交，又能防止用户连点造成重复登录请求。 --%>
  <%-- 按钮没有 name 属性，被禁用不影响提交的数据。LUX.escape 对文案做转义，LUX.t 从 head.jspf 注入的 window.LUX_I18N 取当前语言文案。 --%>
  <%-- 登录成功与否由服务器决定：成功会 302 重定向到控制台并弹 toast，失败则转发回本页显示红条，按钮随页面重新加载恢复原样。 --%>
  document.getElementById('login-form').addEventListener('submit', function () {
    const button = document.getElementById('login-submit');
    setTimeout(function () {
      button.innerHTML = '<span>' + LUX.escape(LUX.t('login.signingIn')) + '</span>';
      button.disabled = true;
    }, 10);
  });
</script>

<%-- 包含页脚片段：footer.jspf 开头先输出 </main> 闭合 navbar.jspf 里打开的 <main>，再输出深色页脚；它不输出 </body></html>，所以本页在它之后补上这两行收尾。 --%>
<%-- 因为是静态包含，片段里的 ${ctx}、${msg} 等 EL 仍然在“本页这次请求”的上下文中求值，和直接写在这里效果一样。 --%>
<%@ include file="includes/footer.jspf" %>
</body>
</html>
