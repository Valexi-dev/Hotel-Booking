<%@ page contentType="text/html;charset=UTF-8" language="java" %>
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

    <c:if test="${not empty registerError}">
      <div class="lux-shake p-4 mb-6 rounded-2xl bg-red-50 text-red-500 border border-red-100 text-xs text-center font-semibold">
        <c:out value="${registerError}" />
      </div>
    </c:if>

    <form method="post" action="${ctx}/register" class="flex flex-col gap-4">
      <div class="grid grid-cols-2 gap-4">
        <div class="flex flex-col gap-1.5">
          <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.firstName')}</label>
          <div class="flex items-center gap-2.5 px-3.5 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
            <svg class="icon w-3.5 h-3.5 text-gray-400 shrink-0"><use href="#i-user"/></svg>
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
          <input type="tel" name="phone" value="${fn:escapeXml(formPhone)}" placeholder="+86 138 1234 5678"
                 class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400" />
        </div>
      </div>

      <div class="flex flex-col gap-1.5">
        <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.password')}</label>
        <div class="flex items-center gap-3 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
          <svg class="icon w-3.5 h-3.5 text-gray-400 shrink-0"><use href="#i-lock"/></svg>
          <input id="register-password" type="password" name="password" required placeholder="${msg.t('register.passwordPlaceholder')}"
                 class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400" />
          <button type="button" data-password-toggle="register-password" class="text-gray-400 hover:text-gray-600 focus:outline-none transition shrink-0">
            <svg class="icon w-3.5 h-3.5"><use href="#i-eye"/></svg>
          </button>
        </div>
      </div>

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

<%@ include file="includes/footer.jspf" %>
</body>
</html>
