<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%-- 第 1 行 page 指令声明输出 HTML、编码 UTF-8；下面三行 include 是静态包含：taglibs.jspf 声明 c（JSTL 核心标签）与 fn（函数）前缀，head.jspf 输出 head、样式、app.js 并注入 window.LUX_I18N/LUX_DATA，navbar.jspf 输出导航并打开 main。 --%>
<%-- 本文件所有 JSP 专用注释标记都是服务端注释，只在服务器端存在；${...} 是 EL，c: 开头是 JSTL 标签，都在服务器端求值后再把 HTML 发给浏览器。 --%>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<%-- 【文件导读】这是管理员后台 JSP，页面地址 GET /admin。 --%>
<%-- 访问流程：/admin → web.xml 的 viewServlet → ViewServlet.adminDashboard()。守卫：未登录重定向到 /login?next=...；已登录但角色不是 ADMIN 重定向回 /home；通过后调用 analyticsService.getDashboardAnalytics() 汇总 KPI 与图表原始数据，DashboardCharts 再算折线点位、纵轴刻度、入住率百分比与圆环虚线段，然后把 hotels/rooms/staff/promos/categories 等列表放进 request，最后请求转发到本 JSP（地址栏仍是 /admin，WEB-INF 下的 JSP 不能直接访问）。 --%>
<%-- request 属性：公共属性 ctx、msg、viewUser、lang、notifications、unreadCount、pageTitle（prepare() 准备）；analytics（DashboardAnalyticsDTO：totalHotels、totalRooms、totalCustomers、totalBookings、totalRevenue、activePromotions、revenueByMonth、occupancyRates）；hotels、rooms、staff、promos 四个表格列表；revenuePoints、revenueAxis、revenueTickMax、occupancy、occupancySegments 图表数据；categories（写死的 5 个房型分类）。Session 里是 viewUser 和 viewLang。 --%>
<%-- 页面区块：顶部标题和 5 个标签（overview 概览、hotels 酒店、rooms 房型、staff 员工、promotions 优惠券）；三个 type=application/json 的数据块；概览面板的 5 张 KPI 卡、营收折线图、入住率环图与图例；四个管理面板的表格与新增/编辑/删除按钮；每行实体对应一个隐藏 JSON 数据块；最下方是四类实体共用的弹窗表单。 --%>
<%-- 脚本与接口：页面底部引入 admin-dashboard.js。它读取 JSON 数据块，用 SVG 画营收折线图（单调三次插值，窗口大小变化时用 ResizeObserver 重绘）；入住率环图由 JSP 在服务端直接输出 SVG 圆弧，脚本只负责鼠标悬浮提示；五个标签的切换也在该文件里。新增/编辑/删除通过 LUX.api 调 REST 接口 /api/hotels、/api/rooms、/api/staff、/api/promotions（POST/PUT/DELETE，带 JWT），成功后弹提示、关弹窗、约 600 毫秒后 reload，让 /admin 重新查库统计并重绘页面。 --%>
<%-- 概念：服务端渲染指本页第一次打开时，KPI 数字、表格行、圆环 SVG 都已在服务器生成；浏览器端脚本只做交互与折线图绘制。请求转发（forward）是服务器内部转交，地址栏不变、request 属性可用；重定向（sendRedirect）是让浏览器重新请求新地址，用于未登录或角色不符的拦截。 --%>
<%-- 老师可能追问：为什么不给图表单独开接口？——数据在打开页面时已经由 Servlet 一次查好并序列化进页面，省掉二次请求；但代价是增删改后必须整页刷新，数据才会更新。 --%>
<div class="max-w-7xl mx-auto px-6 pt-3 pb-12 min-h-screen">
  <div class="flex flex-col md:flex-row items-center justify-between gap-6 mb-6 bg-white py-5 px-5 rounded-3xl border border-gray-100 shadow-sm">
    <div>
      <h1 class="font-serif text-3xl font-bold text-gray-900">${msg.t('admin.title')}</h1>
      <p class="text-xs text-gray-400 mt-1">${msg.t('admin.subtitle')}</p>
    </div>
    <div class="flex flex-wrap gap-2 text-xs font-bold">
      <%-- 五个标签按钮用 data-admin-tab 标记（overview/hotels/rooms/staff/promotions），默认概览是主色激活样式。点击事件在 admin-dashboard.js 里绑定：切换按钮样式，并按 data-admin-panel 显示对应面板、隐藏其余面板。app.js 的语言切换现场还原也认识 data-admin-tab，切语言刷新后会点回原来的标签。 --%>
      <button type="button" data-admin-tab="overview" class="px-4 py-2.5 rounded-xl transition bg-primary text-white">${msg.t('admin.tab.overview')}</button>
      <button type="button" data-admin-tab="hotels" class="px-4 py-2.5 rounded-xl transition bg-gray-50 text-gray-600 hover:bg-gray-100">${msg.t('admin.tab.hotels')}</button>
      <button type="button" data-admin-tab="rooms" class="px-4 py-2.5 rounded-xl transition bg-gray-50 text-gray-600 hover:bg-gray-100">${msg.t('admin.tab.rooms')}</button>
      <button type="button" data-admin-tab="staff" class="px-4 py-2.5 rounded-xl transition bg-gray-50 text-gray-600 hover:bg-gray-100">${msg.t('admin.tab.staff')}</button>
      <button type="button" data-admin-tab="promotions" class="px-4 py-2.5 rounded-xl transition bg-gray-50 text-gray-600 hover:bg-gray-100">${msg.t('admin.tab.promotions')}</button>
    </div>
  </div>

  <%-- 这三个 type=application/json 的 script 块是「数据块」而不是可执行脚本：浏览器不会执行它，也不会显示在页面上，只把 JSON 文本放在 DOM 里供脚本读取。 --%>
  <%-- msg.json(...) 用 Jackson 把 Java 列表/Map 序列化成 JSON，并把 <、>、& 替换成 \u003c 这类 Unicode 转义，防止数据里出现 </script> 提前闭合标签造成 XSS。 --%>
  <%-- occupancy-data 存入住率明细行（key、label、value、percent、color），供图例和悬浮提示使用；revenue-data 存折线图数据点（month、revenue）；revenue-axis 存纵轴刻度行（value、label，从上到下排列）。admin-dashboard.js 用 JSON.parse(node.textContent) 读出来。 --%>
  <script type="application/json" id="occupancy-data">${msg.json(occupancy)}</script>
  <script type="application/json" id="revenue-data">${msg.json(revenuePoints)}</script>
  <script type="application/json" id="revenue-axis">${msg.json(revenueAxis)}</script>

  <!-- 概览面板：5 个 KPI 指标卡、营收折线图、入住率环图；数据来自 analytics 与下面三个 JSON 脚本块 -->
  <%-- 概览面板默认显示，其余四个面板初始带 hidden 隐藏。面板里先是 KPI 卡片网格，再是左右两栏的图表区。 --%>
  <div data-admin-panel="overview" class="flex flex-col gap-10">
    <%-- 五张 KPI 卡分别读 analytics 的 totalHotels、totalRooms、totalCustomers、totalBookings、totalRevenue：EL 的 analytics.totalHotels 会调用 DashboardAnalyticsDTO 的 getTotalHotels()。总营收用 msg.money(...) 格式化成带千分位、两位小数的人民币金额。 --%>
    <%-- 如实说明：analytics 里还有 activePromotions（生效优惠券数），但本页 KPI 卡没有展示它；数字由 AnalyticsService 用 SQL 聚合算好，JSP 只负责显示。 --%>
    <div class="grid grid-cols-2 md:grid-cols-5 gap-6">
      <div class="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
        <div class="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><svg class="icon w-5 h-5"><use href="#i-building"/></svg></div>
        <div><span class="block text-[10px] uppercase font-bold text-gray-400">${msg.t('admin.kpi.hotels')}</span><span class="text-xl font-bold text-gray-900">${analytics.totalHotels}</span></div>
      </div>
      <div class="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
        <div class="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><svg class="icon w-5 h-5"><use href="#i-bed"/></svg></div>
        <div><span class="block text-[10px] uppercase font-bold text-gray-400">${msg.t('admin.kpi.rooms')}</span><span class="text-xl font-bold text-gray-900">${analytics.totalRooms}</span></div>
      </div>
      <div class="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
        <div class="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><svg class="icon w-5 h-5"><use href="#i-user"/></svg></div>
        <div><span class="block text-[10px] uppercase font-bold text-gray-400">${msg.t('admin.kpi.customers')}</span><span class="text-xl font-bold text-gray-900">${analytics.totalCustomers}</span></div>
      </div>
      <div class="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
        <div class="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><svg class="icon w-5 h-5"><use href="#i-shield-check"/></svg></div>
        <div><span class="block text-[10px] uppercase font-bold text-gray-400">${msg.t('admin.kpi.bookings')}</span><span class="text-xl font-bold text-gray-900">${analytics.totalBookings}</span></div>
      </div>
      <div class="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
        <div class="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><svg class="icon w-5 h-5"><use href="#i-coins"/></svg></div>
        <div><span class="block text-[10px] uppercase font-bold text-gray-400">${msg.t('admin.kpi.revenue')}</span><span class="text-base lg:text-lg font-bold text-gray-900 whitespace-nowrap">${msg.money(analytics.totalRevenue)}</span></div>
      </div>
    </div>

    <%-- 图表区：左边占两栏的是营收折线图卡片，右边占一栏的是入住率环图卡片。 --%>
    <div class="grid grid-cols-1 lg:grid-cols-3 gap-8">
      <div class="lg:col-span-2 bg-white p-6 rounded-3xl border border-gray-100 shadow-sm">
        <h3 class="font-serif text-lg font-bold text-gray-800 mb-6 flex items-center gap-2">
          <svg class="icon w-5 h-5 text-primary"><use href="#i-trending-up"/></svg>
          <span>${msg.t('admin.chart.revenue')}</span>
        </h3>
        <!-- 营收折线图容器：曲线由 admin-dashboard.js 用 SVG 绘制，点位与纵轴刻度取自上面的两个 JSON 脚本块 -->
        <%-- 营收折线图容器：data-tick-max 是服务端算出的纵轴上界（DashboardCharts.revenueTickMax），脚本用它把金额换算成像素高度：y = 顶部 + 绘图高度 × (1 - 营收 / 上界)。 --%>
        <%-- 里面的 svg#revenue-svg 初始是空的，页面加载后 admin-dashboard.js 读取 revenue-data 与 revenue-axis 两个 JSON 块，在 SVG 里动态创建网格线、坐标文字、平滑曲线、圆点和月份标签；下面的 tooltip div 初始 hidden，鼠标移到圆点附近时显示「月份 · 金额」。用 SVG 画图的好处是矢量缩放不糊，且可以直接用 DOM 事件做交互。 --%>
        <div class="w-full h-80 text-xs relative" id="revenue-chart" data-tick-max="${revenueTickMax}">
          <svg id="revenue-svg" class="w-full h-full" role="img" aria-label="${msg.t('admin.chart.revenue')}"></svg>
          <div id="revenue-tooltip" role="tooltip"
               class="hidden absolute z-20 pointer-events-none bg-white border border-gray-100 shadow-xl rounded-xl px-3 py-2 text-[10px] font-semibold text-gray-700"></div>
        </div>
      </div>

      <%-- 入住率环图卡片：与折线图不同，这里的 SVG 圆弧是 JSP 在服务端用 occupancySegments 直接渲染出来的，浏览器拿到时已经画好；脚本只监听鼠标移动，按指针角度换算出对应分类并显示 tooltip。卡片底部图例由 occupancy 列表生成，颜色和环图分段一致。 --%>
      <div class="lg:col-span-1 bg-white p-6 rounded-3xl border border-gray-100 shadow-sm flex flex-col justify-between">
        <h3 class="font-serif text-lg font-bold text-gray-800 mb-4 flex items-center gap-2">
          <svg class="icon w-5 h-5 text-primary"><use href="#i-bed"/></svg>
          <span>${msg.t('admin.chart.occupancy')}</span>
        </h3>
        <div class="w-full h-64 text-xs flex flex-col items-center justify-center gap-1">
          <div class="relative flex-1 w-full flex items-center justify-center">
            <!-- 入住率环图：每一段圆弧的角度与偏移由服务端在 occupancySegments 中算好 -->
            <svg id="occupancy-ring" width="200" height="200" viewBox="0 0 200 200"
                 class="max-h-full w-auto" role="img" aria-label="${msg.t('admin.chart.occupancy')}">
              <circle cx="100" cy="100" r="70" fill="none" stroke="#e5e7eb" stroke-width="20" />
              <%-- 每个 segment 是服务端算好的一段圆弧参数 {color, dash, offset}。这里每段都是同一个半径 70 的圆，靠 stroke-dasharray 把圆周切成「实线长度 + 剩余空白」，再用 stroke-dashoffset（负值）把实线顺时针挪到该段的起点，多段拼起来就是环形图；每段之间留 5 度缺口。 --%>
              <%-- 举例：两类各 1 间房时，圆周长约 439.8，每段弧长约 219.9，扣掉缺口后实线约 213.8，第一段 offset 是 0、第二段是 -219.9。数量为 0 的分类不生成弧段，但图例里仍会显示。 --%>
              <c:forEach var="segment" items="${occupancySegments}">
                <circle cx="100" cy="100" r="70" fill="none" stroke="${segment.color}" stroke-width="20"
                        stroke-dasharray="${segment.dash}" stroke-dashoffset="${segment.offset}" />
              </c:forEach>
            </svg>
            <div id="occupancy-tooltip" role="tooltip"
                 class="hidden absolute z-20 pointer-events-none bg-white border border-gray-100 shadow-xl rounded-xl px-2.5 py-1.5 text-[10px] font-semibold text-gray-700 whitespace-nowrap"></div>
          </div>
          <div class="flex flex-wrap justify-center gap-x-3 gap-y-1 w-full">
            <%-- 图例循环：每行一个小色块（style 里的 background 用 row.color）和翻译后的分类名 row.label（如可预订、已预订、已入住、维护中）。percent 字段只在悬浮提示里用，图例不显示百分比。 --%>
            <c:forEach var="row" items="${occupancy}">
              <div class="flex items-center gap-1.5 text-xs text-gray-600">
                <span class="w-3 h-3 rounded-sm shrink-0" style="background:${row.color}"></span>
                <span>${row.label}</span>
              </div>
            </c:forEach>
          </div>
        </div>
      </div>
    </div>
  </div>

  <!-- 酒店管理面板：hotels 列表与新增/编辑/删除入口，操作统一走实体弹窗 -->
  <%-- 酒店管理面板：hotels 是 hotelDao.findAll() 查出的 HotelDTO 列表。面板顶部是标题和「新增酒店」按钮，下面是表格。表格没有写空列表提示行，列表为空时 tbody 里就是空的；所有新增/编辑/删除都交给 admin-dashboard.js 处理。 --%>
  <div data-admin-panel="hotels" class="hidden flex-col gap-6">
    <div class="flex justify-between items-center bg-white p-5 rounded-2xl border border-gray-100 shadow-sm">
      <div>
        <h3 class="font-serif text-xl font-bold text-gray-900">${msg.t('admin.hotels.title')}</h3>
        <p class="text-[10px] text-gray-400 mt-0.5">${msg.t('admin.hotels.desc')}</p>
      </div>
      <%-- 新增按钮带 data-add-entity=hotel，脚本点击后调用 openHotel(null)：把表单清空/填默认值（默认 5 星、中文标签），再显示酒店表单弹窗。 --%>
      <button type="button" data-add-entity="hotel" class="px-4 py-2 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold flex items-center gap-1.5 transition shadow">
        <svg class="icon w-4 h-4"><use href="#i-plus"/></svg><span>${msg.t('admin.hotels.add')}</span>
      </button>
    </div>

    <div class="bg-white rounded-3xl border border-gray-100 shadow-sm overflow-hidden overflow-x-auto text-xs">
      <table class="w-full text-left border-collapse">
        <thead>
          <tr class="bg-gray-50 border-b border-gray-100 font-bold text-gray-500 uppercase tracking-wider">
            <th class="p-4">${msg.t('admin.hotels.name')}</th>
            <th class="p-4">${msg.t('admin.hotels.location')}</th>
            <th class="p-4">${msg.t('admin.hotels.rating')}</th>
            <th class="p-4">${msg.t('admin.hotels.contact')}</th>
            <th class="p-4 text-right">${msg.t('admin.actions')}</th>
          </tr>
        </thead>
        <tbody>
          <%-- 逐行渲染酒店：图片地址用 msg.img(h.image)（空值给占位图、登记过的本地图换成优化后的 webp），图片和酒店名属性用 fn:escapeXml 转义；酒店名、城市、国家用 msg.hotelField 按当前语言取中文字段；评分、联系电话直接输出。 --%>
          <%-- 每行末尾两个图标按钮分别带 data-edit-entity=hotel 与 data-delete-entity=hotel，并用 data-entity-id 存酒店号，脚本靠这两个属性知道操作哪类实体、哪一行。 --%>
          <c:forEach var="h" items="${hotels}">
            <tr class="border-b border-gray-50 hover:bg-gray-50 transition">
              <td class="p-4 font-bold text-gray-800 flex items-center gap-3">
                <img src="${fn:escapeXml(msg.img(h.image))}" alt="${fn:escapeXml(h.hotelName)}" loading="lazy" decoding="async" class="w-10 h-10 object-cover rounded-xl" />
                <span><c:out value="${msg.hotelField(h, 'hotelName')}" /></span>
              </td>
              <td class="p-4 text-gray-500"><c:out value="${msg.hotelField(h, 'city')}" />, <c:out value="${msg.hotelField(h, 'country')}" /></td>
              <td class="p-4 font-bold text-accent-gold flex items-center gap-1"><svg class="icon w-3.5 h-3.5 fill-accent-gold"><use href="#i-star"/></svg> ${h.starRating}</td>
              <td class="p-4 text-gray-500">${h.contactNumber}</td>
              <td class="p-4 text-right">
                <div class="flex justify-end gap-2">
                  <%-- 编辑按钮：脚本在页面底部对应的 script[data-entity-json=hotel-编号] 数据块里读出这家酒店的完整 JSON，填进弹窗表单（英文列缺失时用 LUX.data 把中文翻成英文回填），不需要再发一次 GET 请求。删除按钮则先弹确认框，确认后调 DELETE /api/hotels/{id}，成功提示并刷新页面。 --%>
                  <button type="button" data-edit-entity="hotel" data-entity-id="${h.hotelId}" class="p-2 border border-gray-200 rounded-full hover:bg-gray-100 text-gray-500 transition"><svg class="icon w-3.5 h-3.5"><use href="#i-edit"/></svg></button>
                  <button type="button" data-delete-entity="hotel" data-entity-id="${h.hotelId}" class="p-2 border border-red-100 rounded-full hover:bg-red-50 text-red-500 transition"><svg class="icon w-3.5 h-3.5"><use href="#i-trash"/></svg></button>
                </div>
              </td>
            </tr>
          </c:forEach>
        </tbody>
      </table>
    </div>
  </div>

  <!-- 房型管理面板：rooms 列表，状态徽章按 roomStatus（AVAILABLE/BOOKED/MAINTENANCE）区分配色 -->
  <%-- 房型管理面板：rooms 来自 roomDao.findAll()，每行显示房号、所属酒店、房型分类、每晚价格、房态和操作按钮。酒店名与分类名用 msg.data(...) 翻译。 --%>
  <div data-admin-panel="rooms" class="hidden flex-col gap-6">
    <div class="flex justify-between items-center bg-white p-5 rounded-2xl border border-gray-100 shadow-sm">
      <div>
        <h3 class="font-serif text-xl font-bold text-gray-900">${msg.t('admin.rooms.title')}</h3>
        <p class="text-[10px] text-gray-400 mt-0.5">${msg.t('admin.rooms.desc')}</p>
      </div>
      <button type="button" data-add-entity="room" class="px-4 py-2 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold flex items-center gap-1.5 transition shadow">
        <svg class="icon w-4 h-4"><use href="#i-plus"/></svg><span>${msg.t('admin.rooms.add')}</span>
      </button>
    </div>

    <div class="bg-white rounded-3xl border border-gray-100 shadow-sm overflow-hidden overflow-x-auto text-xs">
      <table class="w-full text-left border-collapse">
        <thead>
          <tr class="bg-gray-50 border-b border-gray-100 font-bold text-gray-500 uppercase tracking-wider">
            <th class="p-4">${msg.t('admin.rooms.suite')}</th>
            <th class="p-4">${msg.t('admin.rooms.branch')}</th>
            <th class="p-4">${msg.t('admin.rooms.category')}</th>
            <th class="p-4">${msg.t('admin.rooms.price')}</th>
            <th class="p-4">${msg.t('admin.rooms.status')}</th>
            <th class="p-4 text-right">${msg.t('admin.actions')}</th>
          </tr>
        </thead>
        <tbody>
          <%-- 逐行渲染房间：msg.fmt('admin.rooms.suiteLabel', r.roomNumber) 拼出「套房 xxx」样式文案；价格直接输出 pricePerNight；房态徽章只区分 AVAILABLE 为绿色、其余（BOOKED、MAINTENANCE、OCCUPIED）都为琥珀色。schema 里 rooms.room_status 有四个枚举值，本页把非可预订状态统一用同一种颜色，答辩时如实说明即可。 --%>
          <%-- 编辑/删除按钮的 data-entity-id 是 roomId，脚本据此找到 room-编号 的 JSON 数据块，或调 DELETE /api/rooms/{id}。 --%>
          <c:forEach var="r" items="${rooms}">
            <tr class="border-b border-gray-50 hover:bg-gray-50 transition">
              <td class="p-4 font-bold text-gray-800">${msg.fmt('admin.rooms.suiteLabel', r.roomNumber)}</td>
              <td class="p-4 text-gray-500">${msg.data(r.hotelName)}</td>
              <td class="p-4 text-gray-500">${msg.data(r.categoryName)}</td>
              <td class="p-4 font-bold text-primary">¥${r.pricePerNight}</td>
              <td class="p-4">
                <%-- 徽章样式用 EL 三目运算在两组 CSS 类之间选择；文字用 msg.data 把英文枚举翻译成中文（如 AVAILABLE→可预订、BOOKED→已预订、OCCUPIED→已入住、MAINTENANCE→维护中）。 --%>
                <span class="px-2 py-0.5 rounded-full text-[9px] font-bold ${r.roomStatus eq 'AVAILABLE' ? 'bg-primary/10 text-primary' : 'bg-amber-100 text-amber-600'}">${msg.data(r.roomStatus)}</span>
                <c:if test="${r.roomStatusSource ne 'AUTO'}">
                  <span class="text-[10px] text-gray-500">${r.roomStatusSource eq 'ADMIN' ? msg.t('admin.rooms.fixed') : msg.t('admin.rooms.staff')}</span>
                </c:if>
              </td>
              <td class="p-4 text-right">
                <div class="flex justify-end gap-2">
                  <button type="button" data-edit-entity="room" data-entity-id="${r.roomId}" class="p-2 border border-gray-200 rounded-full hover:bg-gray-100 text-gray-500 transition"><svg class="icon w-3.5 h-3.5"><use href="#i-edit"/></svg></button>
                  <button type="button" data-delete-entity="room" data-entity-id="${r.roomId}" class="p-2 border border-red-100 rounded-full hover:bg-red-50 text-red-500 transition"><svg class="icon w-3.5 h-3.5"><use href="#i-trash"/></svg></button>
                </div>
              </td>
            </tr>
          </c:forEach>
        </tbody>
      </table>
    </div>
  </div>

  <!-- 员工管理面板：staff 列表，含所属酒店与薪资 -->
  <%-- 员工管理面板：staff 来自 staffService.getAllStaff()，列包含姓名、邮箱、岗位、所属酒店、薪资和操作。岗位与酒店名经 msg.data 翻译；新增员工时后端 StaffService 会在同一事务里同时写 staff 表和 users 表并创建 STAFF 登录账号。 --%>
  <div data-admin-panel="staff" class="hidden flex-col gap-6">
    <div class="flex justify-between items-center bg-white p-5 rounded-2xl border border-gray-100 shadow-sm">
      <div>
        <h3 class="font-serif text-xl font-bold text-gray-900">${msg.t('admin.staff.title')}</h3>
        <p class="text-[10px] text-gray-400 mt-0.5">${msg.t('admin.staff.desc')}</p>
      </div>
      <button type="button" data-add-entity="staff" class="px-4 py-2 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold flex items-center gap-1.5 transition shadow">
        <svg class="icon w-4 h-4"><use href="#i-plus"/></svg><span>${msg.t('admin.staff.add')}</span>
      </button>
    </div>

    <div class="bg-white rounded-3xl border border-gray-100 shadow-sm overflow-hidden overflow-x-auto text-xs">
      <table class="w-full text-left border-collapse">
        <thead>
          <tr class="bg-gray-50 border-b border-gray-100 font-bold text-gray-500 uppercase tracking-wider">
            <th class="p-4">${msg.t('admin.staff.employee')}</th>
            <th class="p-4">${msg.t('admin.staff.email')}</th>
            <th class="p-4">${msg.t('admin.staff.role')}</th>
            <th class="p-4">${msg.t('admin.staff.location')}</th>
            <th class="p-4">${msg.t('admin.staff.salary')}</th>
            <th class="p-4 text-right">${msg.t('admin.actions')}</th>
          </tr>
        </thead>
        <tbody>
          <%-- 逐行渲染员工：姓名用 msg.name 拼、邮箱用 c:out 转义，薪资直接输出 salary。编辑/删除按钮 data-entity-id 是 staffId，对应 staff-编号 的 JSON 数据块与 DELETE /api/staff/{id}。 --%>
          <c:forEach var="member" items="${staff}">
            <tr class="border-b border-gray-50 hover:bg-gray-50 transition">
              <td class="p-4 font-bold text-gray-800"><c:out value="${msg.name(member.firstName, member.lastName)}" /></td>
              <td class="p-4 text-gray-500"><c:out value="${member.email}" /></td>
              <td class="p-4 text-gray-500">${msg.data(member.role)}</td>
              <td class="p-4 text-gray-500">${msg.data(member.assignedHotelName)}</td>
              <td class="p-4 font-semibold text-gray-700">¥${member.salary}</td>
              <td class="p-4 text-right">
                <div class="flex justify-end gap-2">
                  <button type="button" data-edit-entity="staff" data-entity-id="${member.staffId}" class="p-2 border border-gray-200 rounded-full hover:bg-gray-100 text-gray-500 transition"><svg class="icon w-3.5 h-3.5"><use href="#i-edit"/></svg></button>
                  <button type="button" data-delete-entity="staff" data-entity-id="${member.staffId}" class="p-2 border border-red-100 rounded-full hover:bg-red-50 text-red-500 transition"><svg class="icon w-3.5 h-3.5"><use href="#i-trash"/></svg></button>
                </div>
              </td>
            </tr>
          </c:forEach>
        </tbody>
      </table>
    </div>
  </div>

  <!-- 优惠券管理面板：promos 列表，状态徽章按 status（ACTIVE/EXPIRED）区分配色 -->
  <%-- 优惠券管理面板：promos 来自 promotionService.getAllPromotions()。promotions 表里 title 同时就是优惠码（没有单独 code 列），discount_percentage 是折扣百分比，start_date/end_date 是有效期，status 管理端只提供 ACTIVE / EXPIRED 两个值。 --%>
  <div data-admin-panel="promotions" class="hidden flex-col gap-6">
    <div class="flex justify-between items-center bg-white p-5 rounded-2xl border border-gray-100 shadow-sm">
      <div>
        <h3 class="font-serif text-xl font-bold text-gray-900">${msg.t('admin.promos.title')}</h3>
        <p class="text-[10px] text-gray-400 mt-0.5">${msg.t('admin.promos.desc')}</p>
      </div>
      <button type="button" data-add-entity="promo" class="px-4 py-2 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold flex items-center gap-1.5 transition shadow">
        <svg class="icon w-4 h-4"><use href="#i-plus"/></svg><span>${msg.t('admin.promos.add')}</span>
      </button>
    </div>

    <div class="bg-white rounded-3xl border border-gray-100 shadow-sm overflow-hidden overflow-x-auto text-xs">
      <table class="w-full text-left border-collapse">
        <thead>
          <tr class="bg-gray-50 border-b border-gray-100 font-bold text-gray-500 uppercase tracking-wider">
            <th class="p-4">${msg.t('admin.promos.code')}</th>
            <th class="p-4">${msg.t('admin.promos.discount')}</th>
            <th class="p-4">${msg.t('admin.promos.from')}</th>
            <th class="p-4">${msg.t('admin.promos.to')}</th>
            <th class="p-4">${msg.t('admin.promos.status')}</th>
            <th class="p-4 text-right">${msg.t('admin.actions')}</th>
          </tr>
        </thead>
        <tbody>
          <%-- 逐行渲染优惠活动：标题用等宽字体显示，折扣后面拼 %，起止日期直接输出 LocalDate，状态徽章 ACTIVE 绿色、其他（EXPIRED）红色并用 msg.data 翻译。编辑/删除按钮 data-entity-id 是 promotionId，对应 promo-编号 的 JSON 数据块与 DELETE /api/promotions/{id}。 --%>
          <c:forEach var="p" items="${promos}">
            <tr class="border-b border-gray-50 hover:bg-gray-50 transition">
              <td class="p-4 font-mono font-bold text-primary flex items-center gap-2"><svg class="icon w-3.5 h-3.5"><use href="#i-tag"/></svg> ${p.title}</td>
              <td class="p-4 font-bold text-gray-800">${p.discountPercentage}%</td>
              <td class="p-4 text-gray-500">${p.startDate}</td>
              <td class="p-4 text-gray-500">${p.endDate}</td>
              <td class="p-4">
                <span class="px-2 py-0.5 rounded-full text-[9px] font-bold ${p.status eq 'ACTIVE' ? 'bg-primary/10 text-primary' : 'bg-red-50 text-red-500'}">${msg.data(p.status)}</span>
              </td>
              <td class="p-4 text-right">
                <div class="flex justify-end gap-2">
                  <button type="button" data-edit-entity="promo" data-entity-id="${p.promotionId}" class="p-2 border border-gray-200 rounded-full hover:bg-gray-100 text-gray-500 transition"><svg class="icon w-3.5 h-3.5"><use href="#i-edit"/></svg></button>
                  <button type="button" data-delete-entity="promo" data-entity-id="${p.promotionId}" class="p-2 border border-red-100 rounded-full hover:bg-red-50 text-red-500 transition"><svg class="icon w-3.5 h-3.5"><use href="#i-trash"/></svg></button>
                </div>
              </td>
            </tr>
          </c:forEach>
        </tbody>
      </table>
    </div>
  </div>
</div>

<%-- 页面主容器结束后，这里有四组隐藏的 JSON 数据块：每张酒店、房间、员工、优惠券各对应一个 script[data-entity-json=类型-编号]，内容是该实体的完整 JSON（由 msg.json 序列化并转义尖括号和 &）。 --%>
<%-- 用途：点编辑按钮时脚本直接按类型和编号找到对应数据块，JSON.parse 后回填弹窗，避免再请求一次详情接口；这些块同样不会被浏览器执行或显示。下面四个 c:forEach 分别遍历 hotels、rooms、staff、promos，写法相同。 --%>
<c:forEach var="h" items="${hotels}">
  <script type="application/json" data-entity-json="hotel-${h.hotelId}">${msg.json(h)}</script>
</c:forEach>
<c:forEach var="r" items="${rooms}">
  <script type="application/json" data-entity-json="room-${r.roomId}">${msg.json(r)}</script>
</c:forEach>
<c:forEach var="member" items="${staff}">
  <script type="application/json" data-entity-json="staff-${member.staffId}">${msg.json(member)}</script>
</c:forEach>
<c:forEach var="p" items="${promos}">
  <script type="application/json" data-entity-json="promo-${p.promotionId}">${msg.json(p)}</script>
</c:forEach>

<!-- 实体弹窗：酒店 / 房型 / 员工 / 优惠四类表单共用一个容器，由 admin-dashboard.js 依据实体类型切换显隐 -->
<%-- 实体弹窗：酒店、房型、员工、优惠四类表单共用一个遮罩容器，初始 hidden。脚本的 show(type) 会显示对应表单（移除 hidden 加 flex）、隐藏另外三个，并把标题改成「新增/编辑 + 实体名」；close() 隐藏弹窗并清空 currentType 和 editingId。 --%>
<%-- 关闭方式只有右上角的 #modal-close 按钮，点遮罩空白处不会关闭；弹窗内容区限制最大高度并可滚动。 --%>
<div id="entity-modal" class="hidden fixed inset-0 z-50 items-center justify-center p-6 bg-black/50 backdrop-blur-sm">
  <div class="w-full max-w-lg bg-white p-8 rounded-3xl shadow-2xl relative max-h-[85vh] overflow-y-auto text-xs lux-modal">
    <button type="button" id="modal-close" class="absolute top-6 right-6 text-gray-400 hover:text-gray-600 transition">
      <svg class="icon w-5 h-5"><use href="#i-x"/></svg>
    </button>
    <h3 id="modal-title" class="font-serif text-2xl font-bold text-gray-900 mb-6"></h3>

    <!-- 酒店表单：中英文两组字段，通过上方语言切换按钮控制显隐 -->
    <%-- 酒店表单：字段分中文组（#hotel-fields-zh）和英文组（#hotel-fields-en），由上面的语言切换按钮控制显隐。中文组输入框带 required，英文组没有；脚本 hotelLang(lang) 会同步把中文组四个必填字段的 required 设为当前语言是否为 zh，避免隐藏的必填字段阻止表单提交。 --%>
    <%-- 提交时脚本拼出包含中英文字段的 JSON（hotelName/hotelNameZh、description/descriptionZh、address/addressZh、city/cityZh、country/countryZh、starRating、contactNumber、email、image），若英文列为空就用中文列回填，保证英文列非空；editingId 为空发 POST /api/hotels，否则发 PUT /api/hotels/{id}。成功弹提示、关闭弹窗、600 毫秒后刷新；失败只弹通用的失败提示，没有展示后端具体 message。 --%>
    <form id="hotel-form" class="hidden flex-col gap-4">
      <div class="flex gap-2 p-1 bg-gray-50 rounded-xl">
        <%-- 语言切换按钮带 data-hotel-lang=zh 或 en，点击只在前端切换两组字段显示和必填状态，不涉及服务器请求；弹窗每次打开默认回到中文组。 --%>
        <button type="button" data-hotel-lang="zh" class="flex-1 py-2 rounded-lg font-bold transition bg-primary text-white shadow">中文</button>
        <button type="button" data-hotel-lang="en" class="flex-1 py-2 rounded-lg font-bold transition text-gray-500 hover:bg-gray-100">English</button>
      </div>
      <div id="hotel-fields-zh" class="flex flex-col gap-4">
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.hotelName')}</label>
          <input type="text" id="hotel-name-zh" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
        </div>
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.description')}</label>
          <textarea rows="3" id="hotel-description-zh" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl resize-none"></textarea>
        </div>
        <div class="grid grid-cols-2 gap-4">
          <div class="flex flex-col gap-1">
            <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.city')}</label>
            <input type="text" id="hotel-city-zh" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
          </div>
          <div class="flex flex-col gap-1">
            <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.country')}</label>
            <input type="text" id="hotel-country-zh" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
          </div>
        </div>
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.address')}</label>
          <input type="text" id="hotel-address-zh" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
        </div>
      </div>
      <%-- 英文组初始 hidden。编辑已有酒店时，脚本优先用实体的英文列，缺失时用 LUX.data 把中文列对照翻译成英文；提交时英文列仍为空则用中文列的值兜底，所以不会因为没填英文导致数据库 NOT NULL 报错。 --%>
      <div id="hotel-fields-en" class="hidden flex-col gap-4">
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">Hotel Name</label>
          <input type="text" id="hotel-name" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
        </div>
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">Description</label>
          <textarea rows="3" id="hotel-description" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl resize-none"></textarea>
        </div>
        <div class="grid grid-cols-2 gap-4">
          <div class="flex flex-col gap-1">
            <label class="text-[9px] uppercase font-bold text-gray-400">City</label>
            <input type="text" id="hotel-city" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
          </div>
          <div class="flex flex-col gap-1">
            <label class="text-[9px] uppercase font-bold text-gray-400">Country</label>
            <input type="text" id="hotel-country" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
          </div>
        </div>
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">Street Address</label>
          <input type="text" id="hotel-address" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
        </div>
      </div>
      <div class="grid grid-cols-2 gap-4">
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.starRating')}</label>
          <input type="number" step="0.1" max="5" min="1" id="hotel-rating" value="5" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
        </div>
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.phone')}</label>
          <input type="text" id="hotel-phone" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
        </div>
      </div>
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.email')}</label>
        <input type="email" id="hotel-email" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
      </div>
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.image')}</label>
        <input type="text" id="hotel-image" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
      </div>
      <%-- 保存酒店按钮：表单 submit 事件被 admin-dashboard.js 拦截并 preventDefault，先由浏览器校验带 required 的可见字段，再由脚本发请求。成功后的 reload 会让 /admin 重新执行 adminDashboard()，KPI、表格和 JSON 数据块都会更新。 --%>
      <button type="submit" class="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">${msg.t('admin.form.saveHotel')}</button>
    </form>

    <!-- 房型表单：所属酒店与房型分类的下拉选项由服务端 hotels / categories 渲染 -->
    <%-- 房型表单：所属酒店下拉选项由服务端 hotels 渲染，分类下拉选项由 categories 渲染；其余字段为房号、楼层、价格、容量、面积、房态、图片地址。 --%>
    <%-- 提交时脚本把 hotelId、categoryId、floorNumber、capacity、pricePerNight、roomSize 转成 Number，payload 字段名与 RoomServlet 接收的 RoomDTO 对齐；editingId 为空 POST /api/rooms，否则 PUT /api/rooms/{id}。成功弹提示、关闭并刷新；失败只弹通用失败提示。 --%>
    <form id="room-form" class="hidden flex-col gap-4">
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.branch')}</label>
        <select id="room-hotel-id" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
          <c:forEach var="h" items="${hotels}"><option value="${h.hotelId}"><c:out value="${msg.hotelField(h, 'hotelName')}" /></option></c:forEach>
        </select>
      </div>
      <div class="grid grid-cols-2 gap-4">
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.suiteNumber')}</label>
          <input type="text" id="room-number" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
        </div>
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.floor')}</label>
          <input type="number" id="room-floor" required value="1" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
        </div>
      </div>
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.category')}</label>
        <select id="room-category" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
          <%-- 分类选项来自 request 属性 categories，由 ViewServlet.categories() 写死生成 5 条（categoryId 1~5：Standard Room 到 Presidential Penthouse），并不是从 room_categories 表实时查询的演示配置；文字经 msg.data 翻译。 --%>
          <c:forEach var="category" items="${categories}"><option value="${category.categoryId}">${msg.data(category.categoryName)}</option></c:forEach>
        </select>
      </div>
      <div class="grid grid-cols-3 gap-4">
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.price')}</label>
          <input type="number" id="room-price" required value="300" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
        </div>
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.capacity')}</label>
          <input type="number" id="room-capacity" required value="2" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
        </div>
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.size')}</label>
          <input type="number" id="room-size" required value="300" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
        </div>
      </div>
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.roomStatus')}</label>
        <select id="room-status" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
          <option value="AUTO">${msg.t('admin.form.roomAuto')}</option>
          <option id="keep-staff-status" value="KEEP" hidden>${msg.t('admin.form.roomKeepStaff')}</option>
          <option value="AVAILABLE">${msg.data('AVAILABLE')}</option>
          <option value="OCCUPIED">${msg.data('OCCUPIED')}</option>
          <option value="BOOKED">${msg.data('BOOKED')}</option>
          <option value="MAINTENANCE">${msg.data('MAINTENANCE')}</option>
        </select>
        <p class="text-[10px] text-gray-500">${msg.t('admin.form.roomStatusHint')}</p>
      </div>
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.imageUrl')}</label>
        <input type="text" id="room-image" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
      </div>
      <%-- 保存房型按钮：由脚本拦截提交，按新增/编辑分别调 POST /api/rooms 或 PUT /api/rooms/{id}；后端 RoomServlet 要求 ADMIN 角色，并校验房间号在同一酒店内唯一、酒店与分类存在，失败时页面只显示通用失败提示。 --%>
      <button type="submit" class="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">${msg.t('admin.form.saveRoom')}</button>
    </form>

    <!-- 员工表单：角色为固定枚举，所属酒店下拉同样由服务端 hotels 渲染 -->
    <%-- 员工表单：姓名、邮箱、岗位、薪资、所属酒店。岗位是固定枚举下拉（Receptionist 前台接待、Housekeeper 保洁、Chef 厨师、Security 保安），页面显示用 msg.data 翻译后的文字，提交的 option value 是英文原值；所属酒店下拉选项来自 hotels。 --%>
    <%-- 提交时 salary 和 assignedHotelId 用 Number 转换，发 POST /api/staff 或 PUT /api/staff/{id}；这个表单的失败分支会优先弹后端返回的 e.message（比如邮箱已被占用），与酒店/房型/优惠表单不同。 --%>
    <form id="staff-form" class="hidden flex-col gap-4">
      <div class="grid grid-cols-2 gap-4">
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.firstName')}</label>
          <input type="text" id="staff-first-name" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
        </div>
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.lastName')}</label>
          <input type="text" id="staff-last-name" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
        </div>
      </div>
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.email')}</label>
        <input type="email" id="staff-email" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
      </div>
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.role')}</label>
        <%-- 岗位下拉第一项 value 为空，配合 required 让用户必须选择一个岗位；后四项的值是英文枚举，后端按它判断该员工能不能进前台工作台（role 含 receptionist 才行）。 --%>
        <select id="staff-role" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-xs font-semibold focus:outline-none">
          <option value="">${msg.t('admin.form.selectRole')}</option>
          <option value="Receptionist">${msg.data('Receptionist')}</option>
          <option value="Housekeeper">${msg.data('Housekeeper')}</option>
          <option value="Chef">${msg.data('Chef')}</option>
          <option value="Security">${msg.data('Security')}</option>
        </select>
      </div>
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.salary')}</label>
        <input type="number" id="staff-salary" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
      </div>
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.assignedHotel')}</label>
        <select id="staff-hotel-id" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
          <c:forEach var="h" items="${hotels}"><option value="${h.hotelId}"><c:out value="${msg.hotelField(h, 'hotelName')}" /></option></c:forEach>
        </select>
      </div>
      <%-- 保存员工按钮：新增时 StaffService 在同一事务里写 staff 表并创建 STAFF 登录账号（初始密码由服务端生成/处理，密码用 BCrypt 存储），删除员工时会同时删除对应账号；成功后刷新页面重新拉取员工列表。 --%>
      <button type="submit" class="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">${msg.t('admin.form.saveStaff')}</button>
    </form>

    <!-- 优惠券表单：有效期区间与状态（ACTIVE/EXPIRED） -->
    <%-- 优惠券表单：标题（即优惠码）、折扣百分比、生效日期、失效日期、状态（ACTIVE / EXPIRED）。日期输入框 type=date，提交的值是 yyyy-MM-dd 字符串，正好对应后端 LocalDate。 --%>
    <%-- 提交时脚本把 title 转成大写（toUpperCase）后再发送，保证优惠码大小写统一；发 POST /api/promotions 或 PUT /api/promotions/{id}，后端 PromotionServlet 只允许 ADMIN。注意这里的状态是管理员手动选的，顾客端校验优惠码时还会额外比较当前日期是否在起止日期之间。 --%>
    <form id="promo-form" class="hidden flex-col gap-4">
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.couponTitle')}</label>
        <input type="text" id="promo-title" required placeholder="${msg.t('admin.form.couponPlaceholder')}" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl font-mono text-center font-bold text-primary" />
      </div>
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.discountPct')}</label>
        <input type="number" id="promo-discount" required value="10" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
      </div>
      <div class="grid grid-cols-2 gap-4">
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.validFrom')}</label>
          <input type="date" id="promo-start" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
        </div>
        <div class="flex flex-col gap-1">
          <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.validTo')}</label>
          <input type="date" id="promo-end" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
        </div>
      </div>
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.status')}</label>
        <select id="promo-status" required class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
          <option value="ACTIVE">${msg.data('ACTIVE')}</option>
          <option value="EXPIRED">${msg.data('EXPIRED')}</option>
        </select>
      </div>
      <%-- 保存优惠券按钮：提交被脚本接管，成功后弹提示、关闭弹窗并刷新；失败只弹通用失败提示。整个弹窗的所有表单都没有写 action，统一走 LUX.api 的 JSON 请求。 --%>
      <button type="submit" class="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">${msg.t('admin.form.savePromo')}</button>
    </form>
  </div>
</div>

<%-- 在页面末尾才引入外部脚本 admin-dashboard.js：此时上面的面板、JSON 数据块和弹窗都已经在 DOM 里，脚本立即执行时能拿到所有节点；${ctx} 是应用上下文路径，浏览器随后向服务器请求这个静态 JS 文件。 --%>
<%-- 该脚本负责：读取 JSON 块并用 SVG 画营收折线图（含 ResizeObserver 自适应重绘）、给入住率环图绑定悬浮提示、五个标签切换、实体弹窗的打开/回填/提交、删除确认与请求。脚本里调用的 LUX 来自 head.jspf 引入的 app.js。 --%>
<%-- 删除逻辑在脚本的 deleteConfig 里按类型映射路径和文案：hotel→/hotels/、room→/rooms/、staff→/staff/、promo→/promotions/，确认后发 DELETE 请求，成功提示并 600 毫秒后刷新；如果后端因外键约束拒绝删除（例如酒店下还有房间），页面只显示通用的删除失败提示。 --%>
<script src="${ctx}/assets/js/admin-dashboard.js?v=room-status-2"></script>

<%-- footer.jspf 关闭 navbar 打开的 main 并输出页脚与订阅表单，最后 </body></html>。服务器把所有 EL、JSTL 求值完，连同内联 JSON 和脚本引用一起发给浏览器。 --%>
<%@ include file="includes/footer.jspf" %>
</body>
</html>
