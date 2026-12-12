<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<div class="max-w-7xl mx-auto px-6 pt-3 pb-12 min-h-screen">
  <div class="flex flex-col md:flex-row items-center justify-between gap-6 mb-6 bg-white py-5 px-5 rounded-3xl border border-gray-100 shadow-sm">
    <div>
      <h1 class="font-serif text-3xl font-bold text-gray-900">${msg.t('admin.title')}</h1>
      <p class="text-xs text-gray-400 mt-1">${msg.t('admin.subtitle')}</p>
    </div>
    <div class="flex flex-wrap gap-2 text-xs font-bold">
      <button type="button" data-admin-tab="overview" class="px-4 py-2.5 rounded-xl transition bg-primary text-white">${msg.t('admin.tab.overview')}</button>
      <button type="button" data-admin-tab="hotels" class="px-4 py-2.5 rounded-xl transition bg-gray-50 text-gray-600 hover:bg-gray-100">${msg.t('admin.tab.hotels')}</button>
      <button type="button" data-admin-tab="rooms" class="px-4 py-2.5 rounded-xl transition bg-gray-50 text-gray-600 hover:bg-gray-100">${msg.t('admin.tab.rooms')}</button>
      <button type="button" data-admin-tab="staff" class="px-4 py-2.5 rounded-xl transition bg-gray-50 text-gray-600 hover:bg-gray-100">${msg.t('admin.tab.staff')}</button>
      <button type="button" data-admin-tab="promotions" class="px-4 py-2.5 rounded-xl transition bg-gray-50 text-gray-600 hover:bg-gray-100">${msg.t('admin.tab.promotions')}</button>
    </div>
  </div>

  <script type="application/json" id="occupancy-data">${msg.json(occupancy)}</script>
  <script type="application/json" id="revenue-data">${msg.json(revenuePoints)}</script>
  <script type="application/json" id="revenue-axis">${msg.json(revenueAxis)}</script>

  <!-- 概览面板：5 个 KPI 指标卡、营收折线图、入住率环图；数据来自 analytics 与下面三个 JSON 脚本块 -->
  <div data-admin-panel="overview" class="flex flex-col gap-10">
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

    <div class="grid grid-cols-1 lg:grid-cols-3 gap-8">
      <div class="lg:col-span-2 bg-white p-6 rounded-3xl border border-gray-100 shadow-sm">
        <h3 class="font-serif text-lg font-bold text-gray-800 mb-6 flex items-center gap-2">
          <svg class="icon w-5 h-5 text-primary"><use href="#i-trending-up"/></svg>
          <span>${msg.t('admin.chart.revenue')}</span>
        </h3>
        <!-- 营收折线图容器：曲线由 admin-dashboard.js 用 SVG 绘制，点位与纵轴刻度取自上面的两个 JSON 脚本块 -->
        <div class="w-full h-80 text-xs relative" id="revenue-chart" data-tick-max="${revenueTickMax}">
          <svg id="revenue-svg" class="w-full h-full" role="img" aria-label="${msg.t('admin.chart.revenue')}"></svg>
          <div id="revenue-tooltip" role="tooltip"
               class="hidden absolute z-20 pointer-events-none bg-white border border-gray-100 shadow-xl rounded-xl px-3 py-2 text-[10px] font-semibold text-gray-700"></div>
        </div>
      </div>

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
              <c:forEach var="segment" items="${occupancySegments}">
                <circle cx="100" cy="100" r="70" fill="none" stroke="${segment.color}" stroke-width="20"
                        stroke-dasharray="${segment.dash}" stroke-dashoffset="${segment.offset}" />
              </c:forEach>
            </svg>
            <div id="occupancy-tooltip" role="tooltip"
                 class="hidden absolute z-20 pointer-events-none bg-white border border-gray-100 shadow-xl rounded-xl px-2.5 py-1.5 text-[10px] font-semibold text-gray-700 whitespace-nowrap"></div>
          </div>
          <div class="flex flex-wrap justify-center gap-x-3 gap-y-1 w-full">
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
  <div data-admin-panel="hotels" class="hidden flex-col gap-6">
    <div class="flex justify-between items-center bg-white p-5 rounded-2xl border border-gray-100 shadow-sm">
      <div>
        <h3 class="font-serif text-xl font-bold text-gray-900">${msg.t('admin.hotels.title')}</h3>
        <p class="text-[10px] text-gray-400 mt-0.5">${msg.t('admin.hotels.desc')}</p>
      </div>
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
          <c:forEach var="r" items="${rooms}">
            <tr class="border-b border-gray-50 hover:bg-gray-50 transition">
              <td class="p-4 font-bold text-gray-800">${msg.fmt('admin.rooms.suiteLabel', r.roomNumber)}</td>
              <td class="p-4 text-gray-500">${msg.data(r.hotelName)}</td>
              <td class="p-4 text-gray-500">${msg.data(r.categoryName)}</td>
              <td class="p-4 font-bold text-primary">¥${r.pricePerNight}</td>
              <td class="p-4">
                <span class="px-2 py-0.5 rounded-full text-[9px] font-bold ${r.roomStatus eq 'AVAILABLE' ? 'bg-primary/10 text-primary' : 'bg-amber-100 text-amber-600'}">${msg.data(r.roomStatus)}</span>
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
<div id="entity-modal" class="hidden fixed inset-0 z-50 items-center justify-center p-6 bg-black/50 backdrop-blur-sm">
  <div class="w-full max-w-lg bg-white p-8 rounded-3xl shadow-2xl relative max-h-[85vh] overflow-y-auto text-xs lux-modal">
    <button type="button" id="modal-close" class="absolute top-6 right-6 text-gray-400 hover:text-gray-600 transition">
      <svg class="icon w-5 h-5"><use href="#i-x"/></svg>
    </button>
    <h3 id="modal-title" class="font-serif text-2xl font-bold text-gray-900 mb-6"></h3>

    <!-- 酒店表单：中英文两组字段，通过上方语言切换按钮控制显隐 -->
    <form id="hotel-form" class="hidden flex-col gap-4">
      <div class="flex gap-2 p-1 bg-gray-50 rounded-xl">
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
      <button type="submit" class="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">${msg.t('admin.form.saveHotel')}</button>
    </form>

    <!-- 房型表单：所属酒店与房型分类的下拉选项由服务端 hotels / categories 渲染 -->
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
          <option value="AVAILABLE">${msg.data('AVAILABLE')}</option>
          <option value="BOOKED">${msg.data('BOOKED')}</option>
          <option value="MAINTENANCE">${msg.data('MAINTENANCE')}</option>
        </select>
      </div>
      <div class="flex flex-col gap-1">
        <label class="text-[9px] uppercase font-bold text-gray-400">${msg.t('admin.form.imageUrl')}</label>
        <input type="text" id="room-image" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
      </div>
      <button type="submit" class="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">${msg.t('admin.form.saveRoom')}</button>
    </form>

    <!-- 员工表单：角色为固定枚举，所属酒店下拉同样由服务端 hotels 渲染 -->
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
      <button type="submit" class="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">${msg.t('admin.form.saveStaff')}</button>
    </form>

    <!-- 优惠券表单：有效期区间与状态（ACTIVE/EXPIRED） -->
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
      <button type="submit" class="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">${msg.t('admin.form.savePromo')}</button>
    </form>
  </div>
</div>

<script src="${ctx}/assets/js/admin-dashboard.js"></script>

<%@ include file="includes/footer.jspf" %>
</body>
</html>
