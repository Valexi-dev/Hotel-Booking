<%@ page contentType="text/html;charset=UTF-8" language="java" %>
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

    <c:if test="${not empty loginError}">
      <div class="lux-shake p-4 mb-6 rounded-2xl bg-red-50 text-red-500 border border-red-100 text-xs text-center font-semibold">
        <c:out value="${loginError}" />
      </div>
    </c:if>

    <form id="login-form" method="post" action="${ctx}/login" class="flex flex-col gap-5">
      <input type="hidden" name="next" value="${fn:escapeXml(next)}" />

      <div class="flex flex-col gap-1.5">
        <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('login.email')}</label>
        <div class="flex items-center gap-3 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
          <svg class="icon w-4 h-4 text-gray-400 shrink-0"><use href="#i-mail"/></svg>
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
          <button type="button" data-password-toggle="login-password" class="text-gray-400 hover:text-gray-600 focus:outline-none transition shrink-0">
            <svg class="icon w-4 h-4"><use href="#i-eye"/></svg>
          </button>
        </div>
      </div>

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
  document.getElementById('login-form').addEventListener('submit', function () {
    const button = document.getElementById('login-submit');
    setTimeout(function () {
      button.innerHTML = '<span>' + LUX.escape(LUX.t('login.signingIn')) + '</span>';
      button.disabled = true;
    }, 10);
  });
</script>

<%@ include file="includes/footer.jspf" %>
</body>
</html>
