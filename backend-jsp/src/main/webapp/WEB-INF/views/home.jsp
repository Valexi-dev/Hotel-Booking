<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<div class="w-full">
  <!-- 首屏横幅：背景大图 + 标题文案 + 城市/酒店名搜索表单，提交后回到本页并锚到酒店列表 -->
  <div class="relative h-[85vh] w-full flex items-center justify-center overflow-hidden">
    <div class="absolute inset-0">
      <img src="${ctx}/assets/hero-lobby-1920.webp"
           srcset="${ctx}/assets/hero-lobby-1280.webp 1280w, ${ctx}/assets/hero-lobby-1920.webp 1920w"
           sizes="100vw" alt="" fetchpriority="high" decoding="async"
           class="w-full h-full object-cover transition-transform duration-[8000ms] scale-105" />
      <div class="absolute inset-0 bg-gradient-to-b from-black/35 to-black/55"></div>
    </div>

    <div class="relative z-10 max-w-5xl mx-auto px-6 text-center text-white flex flex-col items-center gap-6">
      <span class="lux-hero-badge text-xs uppercase tracking-[0.3em] font-bold text-secondary-light bg-black/35 backdrop-blur-md px-4 py-1.5 rounded-full border border-white/10">
        ${msg.t('home.hero.badge')}
      </span>
      <h1 class="lux-hero-title font-serif text-4xl sm:text-6xl md:text-7xl font-bold leading-tight">
        ${msg.t('home.hero.title1')} <br />
        <span class="italic font-normal text-secondary-light">${msg.t('home.hero.title2')}</span>
      </h1>
      <p class="lux-hero-sub max-w-xl text-sm sm:text-base text-gray-200 font-light">${msg.t('home.hero.desc')}</p>

      <form action="${ctx}/home#hotels-section" method="get"
            class="lux-hero-form w-full max-w-4xl mt-8 p-5 rounded-2xl glass backdrop-blur-xl shadow-2xl flex flex-col md:flex-row items-center gap-4 text-gray-800">
        <div class="w-full flex items-center gap-3 px-4 py-3 bg-white/60 rounded-xl border border-white/40">
          <svg class="icon w-5 h-5 text-primary shrink-0"><use href="#i-map-pin"/></svg>
          <div class="flex-1 text-left">
            <label class="block text-[10px] uppercase font-bold tracking-wider text-gray-500">${msg.t('home.search.destination')}</label>
            <input type="text" name="city" value="${fn:escapeXml(cityQuery)}" placeholder="${msg.t('home.search.destinationPlaceholder')}"
                   class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-500" />
          </div>
        </div>

        <div class="w-full flex items-center gap-3 px-4 py-3 bg-white/60 rounded-xl border border-white/40">
          <svg class="icon w-5 h-5 text-primary shrink-0"><use href="#i-search"/></svg>
          <div class="flex-1 text-left">
            <label class="block text-[10px] uppercase font-bold tracking-wider text-gray-500">${msg.t('home.search.hotelName')}</label>
            <input type="text" name="search" value="${fn:escapeXml(searchQuery)}" placeholder="${msg.t('home.search.hotelPlaceholder')}"
                   class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-500" />
          </div>
        </div>

        <button type="submit" class="w-full md:w-auto py-3.5 px-10 md:ml-4 bg-primary hover:bg-primary-dark text-white font-bold rounded-xl text-xs flex items-center justify-center gap-2 transition-all duration-300 shadow-md hover:shadow-lg self-stretch md:self-auto">
          <svg class="icon w-4 h-4"><use href="#i-search"/></svg>
          <span>${msg.t('home.search.button')}</span>
        </button>
      </form>
    </div>
  </div>

  <!-- 促销横幅：文案与优惠码均取自 i18n，按钮引导用户注册 -->
  <section class="max-w-7xl mx-auto px-6 py-12">
    <div class="bg-secondary/15 border border-secondary/20 rounded-3xl p-8 flex flex-col md:flex-row justify-between items-center gap-6">
      <div>
        <span class="text-[10px] uppercase tracking-[0.2em] font-bold text-secondary">${msg.t('home.promo.badge')}</span>
        <h3 class="font-serif text-2xl font-bold text-secondary-dark mt-1">${msg.t('home.promo.title')}</h3>
        <p class="text-xs text-gray-600 mt-1">
          ${msg.t('home.promo.descBefore')} <span class="font-bold text-secondary">${msg.t('home.promo.code')}</span> ${msg.t('home.promo.descAfter')}
        </p>
      </div>
      <a href="${ctx}/register" class="px-6 py-3 bg-secondary hover:bg-secondary-dark text-white text-xs font-bold rounded-full flex items-center gap-2 transition">
        <span>${msg.t('home.promo.signUp')}</span>
        <svg class="icon w-4 h-4"><use href="#i-arrow-right"/></svg>
      </a>
    </div>
  </section>

  <!-- 酒店列表：hotels 由服务端按城市/关键词过滤后传入；卡片用 lux-reveal 做入场动效 -->
  <section id="hotels-section" class="max-w-7xl mx-auto px-6 py-16">
    <div class="text-center md:text-left mb-12 flex flex-col md:flex-row md:items-end justify-between gap-4">
      <div>
        <span class="text-xs uppercase tracking-[0.25em] font-semibold text-secondary">${msg.t('home.section.badge')}</span>
        <h2 class="font-serif text-3xl sm:text-5xl font-bold mt-1 text-gray-900">${msg.t('home.section.title')}</h2>
      </div>
      <p class="max-w-sm text-xs text-gray-500">${msg.t('home.section.desc')}</p>
    </div>

    <c:choose>
      <c:when test="${empty hotels}">
        <div class="text-center py-20 bg-white rounded-3xl border border-dashed border-gray-200">
          <h4 class="font-serif text-xl text-gray-500 mb-2">${msg.t('home.empty.title')}</h4>
          <p class="text-xs text-gray-400">${msg.t('home.empty.desc')}</p>
        </div>
      </c:when>
      <c:otherwise>
        <div class="grid grid-cols-1 md:grid-cols-3 gap-8">
          <c:forEach var="hotel" items="${hotels}" varStatus="status">
            <div class="group bg-white rounded-3xl overflow-hidden shadow-md hover:shadow-xl border border-gray-50 transition-all duration-300 flex flex-col lux-reveal" style="--lux-delay: ${status.index * 100}ms">
              <div class="relative h-64 w-full overflow-hidden">
                <c:set var="hotelImage" value="${empty hotel.image ? 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=800&q=75' : hotel.image}" />
                <img src="${fn:escapeXml(msg.img(hotelImage))}"
                     <c:if test="${not empty msg.srcset(hotelImage)}">srcset="${fn:escapeXml(msg.srcset(hotelImage))}" sizes="(max-width: 640px) 100vw, (max-width: 1024px) 50vw, 33vw"</c:if>
                     alt="${fn:escapeXml(msg.hotelField(hotel, 'hotelName'))}" loading="lazy" decoding="async"
                     class="w-full h-full object-cover group-hover:scale-105 transition-transform duration-700 ease-out" />
                <div class="absolute inset-0 bg-gradient-to-t from-black/45 via-transparent to-transparent"></div>
                <div class="absolute top-4 left-4 bg-white/95 px-3 py-1.5 rounded-full shadow-md backdrop-blur-sm flex items-center gap-1.5 text-xs font-bold text-gray-800">
                  <svg class="icon w-3.5 h-3.5 fill-accent-gold text-accent-gold"><use href="#i-star"/></svg>
                  <span>${hotel.starRating}</span>
                </div>
              </div>

              <div class="p-6 flex-1 flex flex-col justify-between">
                <div>
                  <span class="text-[10px] uppercase font-bold tracking-widest text-secondary flex items-center gap-1">
                    <svg class="icon w-3 h-3 text-secondary"><use href="#i-map-pin"/></svg>
                    <span><c:out value="${msg.hotelField(hotel, 'city')}" />, <c:out value="${msg.hotelField(hotel, 'country')}" /></span>
                  </span>
                  <h3 class="font-serif text-xl font-bold mt-2 text-gray-900 group-hover:text-primary transition-colors">
                    <c:out value="${msg.hotelField(hotel, 'hotelName')}" />
                  </h3>
                  <p class="text-xs text-gray-500 leading-relaxed mt-2 line-clamp-3">
                    <c:out value="${msg.hotelField(hotel, 'description')}" />
                  </p>
                </div>

                <div class="border-t border-gray-100 pt-5 mt-5 flex items-center justify-between">
                  <span class="text-xs text-gray-400">
                    ${msg.t('home.card.from')}
                    <c:if test="${hotel.minPrice != null}">
                      <span class="ml-1 text-sm font-bold text-primary">¥${msg.amount(hotel.minPrice)}</span>
                    </c:if>
                  </span>
                  <a href="${ctx}/hotels/${hotel.hotelId}" class="px-5 py-2.5 bg-primary hover:bg-primary-dark text-white rounded-full text-xs font-bold transition flex items-center gap-1.5 shadow-sm group-hover:shadow">
                    <span>${msg.t('home.card.explore')}</span>
                    <svg class="icon w-3.5 h-3.5"><use href="#i-arrow-right"/></svg>
                  </a>
                </div>
              </div>
            </div>
          </c:forEach>
        </div>
      </c:otherwise>
    </c:choose>
  </section>

  <!-- 服务优势四宫格：静态展示，图标复用 head.jspf 引入的 SVG 雪碧图 -->
  <section class="bg-primary/5 py-20 my-12 border-t border-b border-primary/10">
    <div class="max-w-7xl mx-auto px-6 grid grid-cols-1 md:grid-cols-4 gap-8">
      <div class="text-center md:text-left flex flex-col items-center md:items-start gap-4">
        <div class="w-12 h-12 bg-primary/10 rounded-2xl flex items-center justify-center text-primary"><svg class="icon w-6 h-6"><use href="#i-shield"/></svg></div>
        <h4 class="font-serif text-lg font-bold text-gray-900">${msg.t('home.value.secureTitle')}</h4>
        <p class="text-xs text-gray-500 leading-relaxed">${msg.t('home.value.secureDesc')}</p>
      </div>
      <div class="text-center md:text-left flex flex-col items-center md:items-start gap-4">
        <div class="w-12 h-12 bg-primary/10 rounded-2xl flex items-center justify-center text-primary"><svg class="icon w-6 h-6"><use href="#i-coffee"/></svg></div>
        <h4 class="font-serif text-lg font-bold text-gray-900">${msg.t('home.value.amenitiesTitle')}</h4>
        <p class="text-xs text-gray-500 leading-relaxed">${msg.t('home.value.amenitiesDesc')}</p>
      </div>
      <div class="text-center md:text-left flex flex-col items-center md:items-start gap-4">
        <div class="w-12 h-12 bg-primary/10 rounded-2xl flex items-center justify-center text-primary"><svg class="icon w-6 h-6"><use href="#i-dumbbell"/></svg></div>
        <h4 class="font-serif text-lg font-bold text-gray-900">${msg.t('home.value.wellnessTitle')}</h4>
        <p class="text-xs text-gray-500 leading-relaxed">${msg.t('home.value.wellnessDesc')}</p>
      </div>
      <div class="text-center md:text-left flex flex-col items-center md:items-start gap-4">
        <div class="w-12 h-12 bg-primary/10 rounded-2xl flex items-center justify-center text-primary"><svg class="icon w-6 h-6"><use href="#i-wifi"/></svg></div>
        <h4 class="font-serif text-lg font-bold text-gray-900">${msg.t('home.value.wifiTitle')}</h4>
        <p class="text-xs text-gray-500 leading-relaxed">${msg.t('home.value.wifiDesc')}</p>
      </div>
    </div>
  </section>
</div>

<%@ include file="includes/footer.jspf" %>
</body>
</html>
