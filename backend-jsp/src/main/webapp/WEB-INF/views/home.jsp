<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%-- 【文件导读】home.jsp 是主站首页的服务端模板，负责把 ViewServlet 查好的酒店列表渲染成首屏横幅、搜索框、促销横幅、酒店卡片和服务优势四块内容。 --%>
<%-- 访问链路：浏览器打开 GET /home（或点导航栏“首页”、在首屏搜索框提交表单）→ web.xml 把 /home 映射给 viewServlet（ViewServlet）→ doGet() 的 switch 进入 home() → 用 hotelDao.findAll() 查 hotels 表全部酒店，再在 Java 内存里按城市和酒店名关键词过滤 → 把结果放进 request 属性后 forward（请求转发）到本文件。 --%>
<%-- 服务端渲染是什么：本文件在服务器上由 Tomcat 的 JSP 引擎执行，EL 表达式和 JSTL 标签先把真实数据算成纯 HTML 字符串，再一次性发给浏览器； --%>
<%-- 浏览器只负责显示，看不到任何 Java 代码。 --%>
<%-- 这和“先返回空页面、再由 JS 调接口画数据”的浏览器渲染不同。 --%>
<%-- 本页能用的 request 属性：hotels（List<HotelDTO>，过滤后的酒店）、cityQuery / searchQuery（搜索框回填文本）、pageTitle（浏览器标签标题）； --%>
<%-- 另外 ViewServlet.prepare() 给所有页面准备了 ctx（应用上下文路径）、lang / htmlLang（zh/en）、msg（Messages 文案工具）、currentPath、viewUser（当前登录用户，未登录为 null）、notifications / unreadCount（导航栏铃铛）。 --%>
<%-- Session 相关：登录用户存在 HttpSession 的 viewUser 属性里，未登录时为 null，所以首页本身不要求登录； --%>
<%-- 界面语言偏好也记在 Session 和 Cookie 里，由 ViewServlet.resolveLang() 解析。 --%>
<%-- 页面区块：① 首屏 hero 大图 + 城市/酒店名搜索表单； --%>
<%-- ② 注册引导促销横幅； --%>
<%-- ③ #hotels-section 酒店卡片列表（空结果时显示占位块）； --%>
<%-- ④ 服务优势四宫格； --%>
<%-- 最后静态包含 footer.jspf 收尾。 --%>
<%-- 按钮点完去哪：搜索表单是 method=get、action 指向 /home#hotels-section，提交后浏览器带着 ?city=...&search=... 重新请求 /home，由 ViewServlet.home 重新过滤并滚回本页酒店列表； --%>
<%-- 卡片“探索”链接指向 /hotels/{hotelId}，由 ViewServlet.hotelDetail 转发到 hotel-detail.jsp； --%>
<%-- 注册按钮跳 /register。 --%>
<%-- 本页没有收藏按钮，收藏在酒店详情页完成。 --%>
<%-- JSP 基础概念（首次出现）：EL 就是 ${...} 这种表达式，JSP 引擎会去 request/Session/页面作用域取属性，并调用对象的 getter 或方法，例如 ${hotel.starRating} 实际调用 hotel.getStarRating()； --%>
<%-- JSTL 是标准标签库，用 <c:if>、<c:choose>、<c:forEach>、<c:out> 等标签写循环和判断，避免在页面里写 Java 代码； --%>
<%-- <%@ include %> 是编译期静态包含，会把被包含文件原样拼进来。 --%>
<%-- 安全要点：来自数据库或用户输入的文字一律用 <c:out> 或 fn:escapeXml() 做 HTML 转义后再输出，防止内容里的尖括号、引号破坏页面结构或注入脚本（XSS）； --%>
<%-- ${msg.t(...)} 读的是内置词典 translations.json 里的固定文案，所以可以直接写。 --%>
<%-- 老师可能追问：首页为什么不在 SQL 里做搜索？——演示数据只有 8 家酒店，复用 hotelDao.findAll() 再在 Java 里同时匹配中英文字段最直接； --%>
<%-- 也会追问 forward 与 sendRedirect 的区别：forward 是服务器内部跳转，一次请求、地址栏不变、request 属性不丢； --%>
<%-- sendRedirect 是让浏览器再发一次新请求，地址栏会变、request 属性会丢。 --%>
<%@ include file="includes/taglibs.jspf" %>
<%-- 静态包含公共头部文件：编译时把 head.jspf 的源码直接拼到这里。 --%>
<%-- 它输出 <!DOCTYPE html> 和 <head>（标题取 pageTitle，样式表 app.css），并用内联脚本把服务端文案注入 window.LUX_I18N / window.LUX_DATA。 --%>
<%-- head.jspf 还会打开 <body>，把 ctx、lang、登录用户资料和 JWT（accessToken / refreshToken）写成 data-* 属性，最后引入 SVG 图标雪碧图 icons.svg 和全站脚本 app.js； --%>
<%-- app.js 会把 data-* 里的令牌写进 localStorage，供后续 REST 调用使用。 --%>
<%@ include file="includes/head.jspf" %>
<%-- 静态包含顶部导航栏：navbar.jspf 用 ${viewUser != null} 的 c:choose 切换“已登录（通知铃铛、控制台、退出）”与“未登录（登录、立即预订）”两套菜单； --%>
<%-- 语言切换按钮带 data-lang-toggle，由 app.js 监听，点击后先保存页面现场再带 ?lang= 参数整页刷新。 --%>
<%-- navbar.jspf 末尾打开 <main> 标签，由末尾 footer.jspf 开头的 </main> 闭合。 --%>
<%@ include file="includes/navbar.jspf" %>

<%-- 页面最外层容器； --%>
<%-- 下面按顺序是首屏横幅、促销横幅、酒店列表、服务优势四个区块，全部包在 head/navbar 与末尾 footer 之间。 --%>
<div class="w-full">
  <!-- 首屏横幅：背景大图 + 标题文案 + 城市/酒店名搜索表单，提交后回到本页并锚到酒店列表 -->
  <div class="relative h-[85vh] w-full flex items-center justify-center overflow-hidden">
    <div class="absolute inset-0">
      <%-- 首屏背景图：src 用 ${ctx} 拼出应用上下文路径下的图片地址（部署为根应用时 ctx 为空串，部署在子路径时也能正确加载）； --%>
      <%-- srcset 提供 1280w 和 1920w 两个候选、sizes=100vw 告诉浏览器图占满视口宽度，浏览器会按屏幕大小自动挑合适的一张； --%>
      <%-- fetchpriority=high 让首屏大图优先加载，alt 为空表示纯装饰图。 --%>
      <img src="${ctx}/assets/hero-lobby-1920.webp"
           srcset="${ctx}/assets/hero-lobby-1280.webp 1280w, ${ctx}/assets/hero-lobby-1920.webp 1920w"
           sizes="100vw" alt="" fetchpriority="high" decoding="async"
           class="w-full h-full object-cover transition-transform duration-[8000ms] scale-105" />
      <div class="absolute inset-0 bg-gradient-to-b from-black/35 to-black/55"></div>
    </div>

    <%-- 横幅文字与搜索区。 --%>
    <%-- ${msg.t('home.hero.badge')} 这类写法是 EL 调用 Java 方法：msg 是 ViewServlet.prepare() 放进 request 的 Messages 对象，t(key) 从 translations.json 取当前语言的文案（中文取 zh 表、英文取 en 表，漏译回退英文）； --%>
    <%-- msg.fmt(...) 还会把 {0}、{1} 占位符替换成实际参数。 --%>
    <div class="relative z-10 max-w-5xl mx-auto px-6 text-center text-white flex flex-col items-center gap-6">
      <span class="lux-hero-badge text-xs uppercase tracking-[0.3em] font-bold text-secondary-light bg-black/35 backdrop-blur-md px-4 py-1.5 rounded-full border border-white/10">
        ${msg.t('home.hero.badge')}
      </span>
      <h1 class="lux-hero-title font-serif text-4xl sm:text-6xl md:text-7xl font-bold leading-tight">
        ${msg.t('home.hero.title1')} <br />
        <span class="italic font-normal text-secondary-light">${msg.t('home.hero.title2')}</span>
      </h1>
      <p class="lux-hero-sub max-w-xl text-sm sm:text-base text-gray-200 font-light">${msg.t('home.hero.desc')}</p>

      <%-- 搜索表单：method=get 表示提交时把输入框的值拼成查询串（?city=...&search=...）附在地址后，浏览器整页跳转到 action 指定的 /home#hotels-section； --%>
      <%-- #hotels-section 是页面内锚点，跳转后浏览器自动滚到下方酒店列表。 --%>
      <%-- 为什么用 GET 不用 POST：搜索是只读查询、不改数据库，GET 地址可收藏可刷新； --%>
      <%-- 真正过滤发生在服务端 ViewServlet.home()，它读取 request.getParameter(city) 和 getParameter(search)，trim 后转小写做忽略大小写的包含匹配，再把匹配的酒店和原始关键词放进 request 属性转发回本页。 --%>
      <%-- 表单没有写操作，所以不存在 CSRF 风险。 --%>
      <form action="${ctx}/home#hotels-section" method="get"
            class="lux-hero-form w-full max-w-4xl mt-8 p-5 rounded-2xl glass backdrop-blur-xl shadow-2xl flex flex-col md:flex-row items-center gap-4 text-gray-800">
        <div class="w-full flex items-center gap-3 px-4 py-3 bg-white/60 rounded-xl border border-white/40">
          <svg class="icon w-5 h-5 text-primary shrink-0"><use href="#i-map-pin"/></svg>
          <div class="flex-1 text-left">
            <label class="block text-[10px] uppercase font-bold tracking-wider text-gray-500">${msg.t('home.search.destination')}</label>
            <%-- 目的地输入框：name=city 必须和 Servlet 里 request.getParameter(city) 的名字一致，提交后才会被读到； --%>
            <%-- value 回填 ${cityQuery}（Servlet 放回的原始搜索词，没搜过时为空串），用户能看到上次搜了什么。 --%>
            <%-- fn:escapeXml(cityQuery) 是 JSTL 函数，把 & < > 引号等转成 HTML 实体后再放进属性值：搜索词是用户自己输入的，如果包含双引号就能提前闭合 value 属性并注入内容，所以必须转义（XSS 防护）。 --%>
            <%-- placeholder 取词典文案，是固定文本。 --%>
            <input type="text" name="city" value="${fn:escapeXml(cityQuery)}" placeholder="${msg.t('home.search.destinationPlaceholder')}"
                   class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-500" />
          </div>
        </div>

        <div class="w-full flex items-center gap-3 px-4 py-3 bg-white/60 rounded-xl border border-white/40">
          <svg class="icon w-5 h-5 text-primary shrink-0"><use href="#i-search"/></svg>
          <div class="flex-1 text-left">
            <label class="block text-[10px] uppercase font-bold tracking-wider text-gray-500">${msg.t('home.search.hotelName')}</label>
            <%-- 酒店名关键词输入框：name=search 对应 ViewServlet.home() 里的 request.getParameter(search)，会和酒店名（英文名、中文名）做忽略大小写匹配； --%>
            <%-- value 同样用 fn:escapeXml 回填 ${searchQuery}。 --%>
            <%-- 两个输入框可以只填一个，也可以同时填（城市和关键词都匹配才显示）。 --%>
            <input type="text" name="search" value="${fn:escapeXml(searchQuery)}" placeholder="${msg.t('home.search.hotelPlaceholder')}"
                   class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-500" />
          </div>
        </div>

        <%-- 提交按钮：type=submit 点击后触发表单的 GET 跳转，不需要额外 JS。 --%>
        <%-- 按钮文字来自词典 home.search.button，前面的放大镜图标用 <use href=#i-search/> 引用 icons.svg 里定义好的 SVG 符号。 --%>
        <button type="submit" class="w-full md:w-auto py-3.5 px-10 md:ml-4 bg-primary hover:bg-primary-dark text-white font-bold rounded-xl text-xs flex items-center justify-center gap-2 transition-all duration-300 shadow-md hover:shadow-lg self-stretch md:self-auto">
          <svg class="icon w-4 h-4"><use href="#i-search"/></svg>
          <span>${msg.t('home.search.button')}</span>
        </button>
      </form>
    </div>
  </div>

  <!-- 促销横幅：文案与优惠码均取自 i18n，按钮引导用户注册 -->
  <%-- 促销横幅区块：文案全部来自词典 home.promo.*，其中展示的优惠码 home.promo.code 只是写在翻译文件里的宣传文字，并不是从 promotions 表查出来的真实活动； --%>
  <%-- 右侧按钮引导未注册用户去注册。 --%>
  <section class="max-w-7xl mx-auto px-6 py-12">
    <div class="bg-secondary/15 border border-secondary/20 rounded-3xl p-8 flex flex-col md:flex-row justify-between items-center gap-6">
      <div>
        <span class="text-[10px] uppercase tracking-[0.2em] font-bold text-secondary">${msg.t('home.promo.badge')}</span>
        <h3 class="font-serif text-2xl font-bold text-secondary-dark mt-1">${msg.t('home.promo.title')}</h3>
        <p class="text-xs text-gray-600 mt-1">
          ${msg.t('home.promo.descBefore')} <span class="font-bold text-secondary">${msg.t('home.promo.code')}</span> ${msg.t('home.promo.descAfter')}
        </p>
      </div>
      <%-- 普通超链接：点击后浏览器发 GET /register → ViewServlet.registerPage() 转发到 register.jsp 注册页； --%>
      <%-- 注册表单提交走 POST /register，成功后自动登录并用 sendRedirect 重定向回 /home?register=1，由 app.js 弹出注册成功提示。 --%>
      <a href="${ctx}/register" class="px-6 py-3 bg-secondary hover:bg-secondary-dark text-white text-xs font-bold rounded-full flex items-center gap-2 transition">
        <span>${msg.t('home.promo.signUp')}</span>
        <svg class="icon w-4 h-4"><use href="#i-arrow-right"/></svg>
      </a>
    </div>
  </section>

  <!-- 酒店列表：hotels 由服务端按城市/关键词过滤后传入；卡片用 lux-reveal 做入场动效 -->
  <%-- 酒店列表区，id=hotels-section 正是搜索表单 action 里的锚点。 --%>
  <%-- ${hotels} 是 ViewServlet.home() 过滤后的 List<HotelDTO>：没带搜索参数时是 hotels 表全部酒店，带参数时只包含城市和关键词都匹配的酒店； --%>
  <%-- 找不到时是空列表而不是 null。 --%>
  <section id="hotels-section" class="max-w-7xl mx-auto px-6 py-16">
    <div class="text-center md:text-left mb-12 flex flex-col md:flex-row md:items-end justify-between gap-4">
      <div>
        <span class="text-xs uppercase tracking-[0.25em] font-semibold text-secondary">${msg.t('home.section.badge')}</span>
        <h2 class="font-serif text-3xl sm:text-5xl font-bold mt-1 text-gray-900">${msg.t('home.section.title')}</h2>
      </div>
      <p class="max-w-sm text-xs text-gray-500">${msg.t('home.section.desc')}</p>
    </div>

    <%-- <c:choose> / <c:when> / <c:otherwise> 相当于服务端的 if / else if / else：标签在服务器上执行，只把命中的分支输出成 HTML。 --%>
    <%-- test=${empty hotels} 用 EL 的 empty 运算符判断 hotels 是否为 null 或空集合； --%>
    <%-- 为空时显示占位块（文案 home.empty.title / home.empty.desc），提示没有符合条件的酒店； --%>
    <%-- 否则进入 c:otherwise 渲染卡片网格。 --%>
    <c:choose>
      <c:when test="${empty hotels}">
        <div class="text-center py-20 bg-white rounded-3xl border border-dashed border-gray-200">
          <h4 class="font-serif text-xl text-gray-500 mb-2">${msg.t('home.empty.title')}</h4>
          <p class="text-xs text-gray-400">${msg.t('home.empty.desc')}</p>
        </div>
      </c:when>
      <c:otherwise>
        <%-- 有数据时的网格容器：手机 1 列、中等屏幕以上 3 列（Tailwind 的 grid-cols-1 md:grid-cols-3）。 --%>
        <%-- 下面 c:forEach 每循环一次输出一张酒店卡片，卡片数量等于 hotels 列表长度。 --%>
        <div class="grid grid-cols-1 md:grid-cols-3 gap-8">
          <%-- <c:forEach> 是服务端循环：items 是要遍历的列表 ${hotels}，var=hotel 表示每轮把当前 HotelDTO 起名叫 hotel 供内部 EL 使用； --%>
          <%-- varStatus=status 提供循环状态，status.index 从 0 开始计数。 --%>
          <%-- 本行 style 里的 --lux-delay: ${status.index * 100}ms 把序号乘 100 写进 CSS 变量，配合卡片上的 lux-reveal 类做依次延迟 0ms、100ms、200ms…的入场动效（由 app.js 的 IntersectionObserver 在卡片进入视口时触发）。 --%>
          <c:forEach var="hotel" items="${hotels}" varStatus="status">
            <div class="group bg-white rounded-3xl overflow-hidden shadow-md hover:shadow-xl border border-gray-50 transition-all duration-300 flex flex-col lux-reveal" style="--lux-delay: ${status.index * 100}ms">
              <div class="relative h-64 w-full overflow-hidden">
                <%-- <c:set> 定义一个只在本次页面渲染中有效的变量 hotelImage。 --%>
                <%-- EL 三元运算“条件 ? 值1 : 值2”：hotel.image 为空（null 或空串）时用 Unsplash 占位图，否则用 hotels.image 列里存的图片路径； --%>
                <%-- 这样某家酒店没配图时卡片也不会裂图。 --%>
                <c:set var="hotelImage" value="${empty hotel.image ? 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=800&q=75' : hotel.image}" />
                <%-- 卡片封面图：msg.img(...) 会把登记过的站内图片路径换成预生成的最大宽度 webp 地址（例如 /hotels/heguangli.jpg 换成 /hotels/heguangli-1600.webp），没登记的地址原样返回； --%>
                <%-- 外层 fn:escapeXml 负责属性转义。 --%>
                <%-- 注意紧跟其后的 <c:if> 直接写在 img 标签内部：它是 JSP 服务端标签，引擎先判断 msg.srcset(hotelImage) 是否非空（该图是否登记了多种宽度），非空才输出 srcset 属性，配合 sizes 让浏览器按屏幕宽度选图； --%>
                <%-- alt 用 msg.hotelField(hotel, 'hotelName') 按当前语言取酒店名并转义。 --%>
                <img src="${fn:escapeXml(msg.img(hotelImage))}"
                     <c:if test="${not empty msg.srcset(hotelImage)}">srcset="${fn:escapeXml(msg.srcset(hotelImage))}" sizes="(max-width: 640px) 100vw, (max-width: 1024px) 50vw, 33vw"</c:if>
                     alt="${fn:escapeXml(msg.hotelField(hotel, 'hotelName'))}" loading="lazy" decoding="async"
                     class="w-full h-full object-cover group-hover:scale-105 transition-transform duration-700 ease-out" />
                <div class="absolute inset-0 bg-gradient-to-t from-black/45 via-transparent to-transparent"></div>
                <%-- 左上角星级徽章：${hotel.starRating} 通过 EL 读取 HotelDTO 的 getStarRating()，值来自 hotels.star_rating（Double 类型，可能是 4.5、5 这样的数字）； --%>
                <%-- 该列为 NULL 时 EL 输出空字符串而不是报错。 --%>
                <div class="absolute top-4 left-4 bg-white/95 px-3 py-1.5 rounded-full shadow-md backdrop-blur-sm flex items-center gap-1.5 text-xs font-bold text-gray-800">
                  <svg class="icon w-3.5 h-3.5 fill-accent-gold text-accent-gold"><use href="#i-star"/></svg>
                  <span>${hotel.starRating}</span>
                </div>
              </div>

              <div class="p-6 flex-1 flex flex-col justify-between">
                <div>
                  <span class="text-[10px] uppercase font-bold tracking-widest text-secondary flex items-center gap-1">
                    <svg class="icon w-3 h-3 text-secondary"><use href="#i-map-pin"/></svg>
                    <%-- 城市/国家一行。 --%>
                    <%-- <c:out> 是 JSTL 的输出标签，默认 escapeXml=true，会把内容里的 & < > 引号转成 HTML 实体，比直接写 ${...} 安全，适合输出数据库里可能被管理员编辑过的文本。 --%>
                    <%-- msg.hotelField(hotel, 'city') 是 Messages 里的工具方法：中文界面优先读 cityZh 中文字段，为空或英文界面读 city，再通过 msg.data() 翻译数据值（例如城市名英文转中文）； --%>
                    <%-- 它内部用反射调用 getter，所以传字段名字符串即可。 --%>
                    <span><c:out value="${msg.hotelField(hotel, 'city')}" />, <c:out value="${msg.hotelField(hotel, 'country')}" /></span>
                  </span>
                  <%-- 酒店名称：用 <c:out> 输出 msg.hotelField(hotel, 'hotelName')（中文取 hotel_name_zh，英文取 hotel_name），转义后放进 h3 标题； --%>
                  <%-- 鼠标悬停时文字变主题色（group-hover 配合卡片上的 group 类）。 --%>
                  <h3 class="font-serif text-xl font-bold mt-2 text-gray-900 group-hover:text-primary transition-colors">
                    <c:out value="${msg.hotelField(hotel, 'hotelName')}" />
                  </h3>
                  <%-- 酒店简介：同样用 <c:out> 输出 msg.hotelField(hotel, 'description')（中文取 description_zh）； --%>
                  <%-- line-clamp-3 让超过 3 行的文字显示省略号，保持卡片高度整齐。 --%>
                  <p class="text-xs text-gray-500 leading-relaxed mt-2 line-clamp-3">
                    <c:out value="${msg.hotelField(hotel, 'description')}" />
                  </p>
                </div>

                <%-- 卡片底部价格与入口行。 --%>
                <%-- ${msg.t('home.card.from')} 是“起价”文案； --%>
                <%-- 下面 <c:if test=${hotel.minPrice != null}> 判断最低价是否存在：minPrice 是 HotelDao.findAll() 用子查询 SELECT MIN(price_per_night) 算出的该酒店最低房价，酒店还没有任何房间时为 null，页面就不显示价格。 --%>
                <%-- ${msg.amount(hotel.minPrice)} 调用 Messages.amount() 把 BigDecimal 格式化成带千分位、最多两位小数的数字（如 1,880），前面手动拼 ¥ 符号； --%>
                <%-- 不要用 msg.money()，因为它自带 ¥，会和这里的 ¥ 重复。 --%>
                <div class="border-t border-gray-100 pt-5 mt-5 flex items-center justify-between">
                  <span class="text-xs text-gray-400">
                    ${msg.t('home.card.from')}
                    <c:if test="${hotel.minPrice != null}">
                      <span class="ml-1 text-sm font-bold text-primary">¥${msg.amount(hotel.minPrice)}</span>
                    </c:if>
                  </span>
                  <%-- “探索”链接：${hotel.hotelId} 是 hotels.hotel_id 主键，拼成 GET /hotels/3 这样的地址。 --%>
                  <%-- 点击后 ViewServlet.doGet 收到 getServletPath() 为 /hotels、getPathInfo() 为 /3，判断路径最后一段没有扩展名后进入 hotelDetail()，查酒店、房型、评价并转发到 hotel-detail.jsp。 --%>
                  <%-- web.xml 把 /hotel/* 和 /hotels/* 都映射给同一个 viewServlet，所以 /hotel/3 也能打开详情页； --%>
                  <%-- 带扩展名的地址（如 /hotels/xxx.jpg）会被交回 Tomcat 默认 Servlet 当静态图片处理，不会当成酒店 id。 --%>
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
  <%-- 服务优势四宫格：纯静态展示区块，文案取词典 home.value.*，四个图标 #i-shield、#i-coffee、#i-dumbbell、#i-wifi 都引用 head.jspf 引入的 SVG 雪碧图； --%>
  <%-- 这里没有循环也没有数据库数据，直接写四个卡片。 --%>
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

<%-- 静态包含页脚：footer.jspf 第一行是 </main>，闭合 navbar.jspf 打开的 <main>； --%>
<%-- 随后输出页脚链接、联系方式、订阅表单和版权（版权年份用 ${msg.fmt('footer.copyright', msg.year())} 动态取当前年）。 --%>
<%-- 页脚订阅表单带 data-newsletter 属性，app.js 在页面加载后监听它的 submit：preventDefault 阻止真正提交，只弹一条订阅成功提示并清空输入框——系统并没有真正的邮件订阅后端接口。 --%>
<%-- 本文件最后两行 </body></html> 闭合 head.jspf 打开的标签。 --%>
<%@ include file="includes/footer.jspf" %>
</body>
</html>
