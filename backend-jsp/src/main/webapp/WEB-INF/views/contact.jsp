<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<div class="max-w-4xl mx-auto px-6 py-20 text-center flex flex-col gap-4">
  <h1 class="font-serif text-4xl font-bold text-gray-900">${msg.t('contact.title')}</h1>
  <p class="text-sm text-gray-500 leading-relaxed">${msg.t('contact.desc')} <span class="font-bold text-primary">+86 138 6888 7722</span></p>
  <p class="text-xs text-gray-400">${msg.t('contact.hours')}</p>
</div>

<%@ include file="includes/footer.jspf" %>
</body>
</html>
