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

  <!-- OVERVIEW -->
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

  <!-- HOTELS -->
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

  <!-- ROOMS -->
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

  <!-- STAFF -->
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

  <!-- PROMOTIONS -->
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

<!-- ENTITY MODAL -->
<div id="entity-modal" class="hidden fixed inset-0 z-50 items-center justify-center p-6 bg-black/50 backdrop-blur-sm">
  <div class="w-full max-w-lg bg-white p-8 rounded-3xl shadow-2xl relative max-h-[85vh] overflow-y-auto text-xs lux-modal">
    <button type="button" id="modal-close" class="absolute top-6 right-6 text-gray-400 hover:text-gray-600 transition">
      <svg class="icon w-5 h-5"><use href="#i-x"/></svg>
    </button>
    <h3 id="modal-title" class="font-serif text-2xl font-bold text-gray-900 mb-6"></h3>

    <!-- HOTEL FORM -->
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

    <!-- ROOM FORM -->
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

    <!-- STAFF FORM -->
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

    <!-- PROMO FORM -->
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

<script>
  (function () {
    const revenueCard = document.getElementById('revenue-chart');
    const revenueDataNode = document.getElementById('revenue-data');
    const revenueAxisNode = document.getElementById('revenue-axis');
    const revenueSvg = document.getElementById('revenue-svg');
    const revenueTip = document.getElementById('revenue-tooltip');
    const SVG_NS = 'http://www.w3.org/2000/svg';

    function svgNode(name, attrs) {
      const node = document.createElementNS(SVG_NS, name);
      Object.keys(attrs).forEach(function (key) { node.setAttribute(key, attrs[key]); });
      return node;
    }

    // Fritsch-Carlson monotone cubic interpolation: like Recharts' "monotone",
    // it never overshoots, so long zero runs stay perfectly flat.
    function monotonePath(points) {
      if (!points.length) return '';
      if (points.length === 1) return 'M' + points[0].x + ' ' + points[0].y;
      const n = points.length;
      const dx = [];
      const slope = [];
      for (let i = 0; i < n - 1; i++) {
        dx[i] = points[i + 1].x - points[i].x;
        slope[i] = dx[i] === 0 ? 0 : (points[i + 1].y - points[i].y) / dx[i];
      }
      const tangent = new Array(n);
      tangent[0] = slope[0];
      tangent[n - 1] = slope[n - 2];
      for (let i = 1; i < n - 1; i++) {
        tangent[i] = slope[i - 1] * slope[i] <= 0 ? 0 : (slope[i - 1] + slope[i]) / 2;
      }
      for (let i = 0; i < n - 1; i++) {
        if (slope[i] === 0) {
          tangent[i] = 0;
          tangent[i + 1] = 0;
        } else {
          const a = tangent[i] / slope[i];
          const b = tangent[i + 1] / slope[i];
          const squared = a * a + b * b;
          if (squared > 9) {
            const scale = 3 / Math.sqrt(squared);
            tangent[i] = scale * a * slope[i];
            tangent[i + 1] = scale * b * slope[i];
          }
        }
      }
      let d = 'M' + points[0].x + ' ' + points[0].y;
      for (let i = 0; i < n - 1; i++) {
        const third = dx[i] / 3;
        d += ' C ' + (points[i].x + third) + ' ' + (points[i].y + tangent[i] * third)
          + ', ' + (points[i + 1].x - third) + ' ' + (points[i + 1].y - tangent[i + 1] * third)
          + ', ' + points[i + 1].x + ' ' + points[i + 1].y;
      }
      return d;
    }

    function showRevenueTip(point) {
      if (!revenueTip) return;
      revenueTip.textContent = point.month + ' · ' + LUX.money(point.value);
      revenueTip.classList.remove('hidden');
      const rect = revenueSvg.getBoundingClientRect();
      revenueTip.style.left = Math.max(4, Math.min(rect.width - revenueTip.offsetWidth - 4, point.x - revenueTip.offsetWidth / 2)) + 'px';
      revenueTip.style.top = Math.max(4, point.y - revenueTip.offsetHeight - 12) + 'px';
    }

    function renderRevenue() {
      if (!revenueCard || !revenueSvg || !revenueDataNode || !revenueAxisNode) return;
      const points = JSON.parse(revenueDataNode.textContent || '[]');
      const ticks = JSON.parse(revenueAxisNode.textContent || '[]');
      if (!points.length) return;
      const tickMax = Number(revenueCard.dataset.tickMax) || 1;
      const width = revenueSvg.clientWidth || revenueCard.clientWidth;
      const height = revenueSvg.clientHeight || revenueCard.clientHeight;
      if (!width || !height) return;
      while (revenueSvg.firstChild) revenueSvg.removeChild(revenueSvg.firstChild);

      // Recharts margins: YAxis 60 + chart margin 5 on the left, 5 on the
      // right, and the axis/legend space at the bottom. Points use the full
      // plot width, so the first and last month sit on the plot boundaries.
      const left = 65;
      const right = 5;
      const top = 6;
      const bottom = 51;
      const plotW = Math.max(10, width - left - right);
      const plotH = Math.max(10, height - top - bottom);
      const yOf = function (value) {
        return top + plotH * (1 - Math.min(Math.max(Number(value), 0), tickMax) / tickMax);
      };
      const coords = points.map(function (point, index) {
        const ratio = points.length === 1 ? 0.5 : index / (points.length - 1);
        return {
          x: left + plotW * ratio,
          y: yOf(point.revenue),
          month: point.month,
          value: Number(point.revenue || 0)
        };
      });

      ticks.forEach(function (tick) {
        const y = yOf(tick.value);
        revenueSvg.appendChild(svgNode('line', {
          x1: left, y1: y, x2: left + plotW, y2: y, stroke: '#f0f0f0', 'stroke-dasharray': '3 3'
        }));
        const label = svgNode('text', {
          x: left - 8, y: y + 4, 'text-anchor': 'end', fill: '#666666', 'font-size': 12, 'font-weight': 400
        });
        label.textContent = tick.label;
        revenueSvg.appendChild(label);
      });
      coords.forEach(function (point) {
        revenueSvg.appendChild(svgNode('line', {
          x1: point.x, y1: top, x2: point.x, y2: top + plotH, stroke: '#f0f0f0', 'stroke-dasharray': '3 3'
        }));
      });
      revenueSvg.appendChild(svgNode('line', {
        x1: left, y1: top, x2: left, y2: top + plotH, stroke: '#666666'
      }));
      revenueSvg.appendChild(svgNode('path', {
        d: monotonePath(coords), fill: 'none', stroke: '#263D35', 'stroke-width': 3,
        'stroke-linejoin': 'round', 'stroke-linecap': 'round'
      }));
      coords.forEach(function (point) {
        revenueSvg.appendChild(svgNode('circle', {
          cx: point.x, cy: point.y, r: 5, fill: '#ffffff', stroke: '#263D35', 'stroke-width': 2
        }));
        const label = svgNode('text', {
          x: point.x, y: top + plotH + 18, 'text-anchor': 'middle', fill: '#666666', 'font-size': 12, 'font-weight': 400
        });
        label.textContent = point.month;
        revenueSvg.appendChild(label);
        const hit = svgNode('circle', {
          cx: point.x, cy: point.y, r: 14, fill: 'transparent',
          'data-month': point.month, 'data-value': point.value, class: 'revenue-hit'
        });
        hit.addEventListener('mouseenter', function () { showRevenueTip(point); });
        hit.addEventListener('mouseleave', function () { if (revenueTip) revenueTip.classList.add('hidden'); });
        revenueSvg.appendChild(hit);
      });

      const legendY = height - 9;
      const legend = svgNode('g', {});
      legend.appendChild(svgNode('line', {
        x1: 0, y1: legendY, x2: 18, y2: legendY, stroke: '#263D35', 'stroke-width': 3
      }));
      legend.appendChild(svgNode('circle', {
        cx: 9, cy: legendY, r: 4, fill: '#ffffff', stroke: '#263D35', 'stroke-width': 2
      }));
      const legendLabel = svgNode('text', {
        x: 26, y: legendY + 4, fill: '#666666', 'font-size': 12, 'font-weight': 400
      });
      legendLabel.textContent = LUX.t('admin.chart.revenueName');
      legend.appendChild(legendLabel);
      revenueSvg.appendChild(legend);
      try {
        const box = legend.getBBox();
        legend.setAttribute('transform', 'translate(' + (width / 2 - (box.x + box.width / 2)) + ',0)');
      } catch (e) {
        // getBBox is unavailable while the panel is hidden; keep the default position.
      }
    }

    if (revenueCard) {
      renderRevenue();
      if ('ResizeObserver' in window) {
        let scheduled = false;
        new ResizeObserver(function () {
          if (scheduled) return;
          scheduled = true;
          requestAnimationFrame(function () {
            scheduled = false;
            renderRevenue();
          });
        }).observe(revenueCard);
      }
    }

    // Occupancy ring hover: map the pointer angle to a segment and show its value.
    const ring = document.getElementById('occupancy-ring');
    const ringWrap = ring ? ring.parentElement : null;
    const occupancyTip = document.getElementById('occupancy-tooltip');
    const occupancyNode = document.getElementById('occupancy-data');
    if (ring && ringWrap && occupancyTip && occupancyNode) {
      const rows = JSON.parse(occupancyNode.textContent || '[]');
      const total = rows.reduce(function (sum, row) { return sum + Number(row.value || 0); }, 0);
      ring.addEventListener('mousemove', function (event) {
        if (!total || !rows.length) return;
        const rect = ring.getBoundingClientRect();
        const wrapRect = ringWrap.getBoundingClientRect();
        const dx = event.clientX - (rect.left + rect.width / 2);
        const dy = event.clientY - (rect.top + rect.height / 2);
        let angle = Math.atan2(dy, dx) * 180 / Math.PI;
        if (angle < 0) angle += 360;
        let accumulated = 0;
        let hit = rows[rows.length - 1];
        for (let i = 0; i < rows.length; i++) {
          accumulated += Number(rows[i].value || 0) / total * 360;
          if (angle <= accumulated) { hit = rows[i]; break; }
        }
        occupancyTip.textContent = hit.label + ' · ' + hit.value + ' (' + hit.percent + '%)';
        occupancyTip.classList.remove('hidden');
        const x = event.clientX - rect.left + (rect.left - wrapRect.left);
        const y = event.clientY - rect.top + (rect.top - wrapRect.top);
        occupancyTip.style.left = Math.max(4, Math.min(wrapRect.width - occupancyTip.offsetWidth - 4, x + 12)) + 'px';
        occupancyTip.style.top = Math.max(4, Math.min(wrapRect.height - occupancyTip.offsetHeight - 4, y - occupancyTip.offsetHeight - 8)) + 'px';
      });
      ring.addEventListener('mouseleave', function () { occupancyTip.classList.add('hidden'); });
    }

    const tabs = document.querySelectorAll('[data-admin-tab]');
    const panels = document.querySelectorAll('[data-admin-panel]');
    tabs.forEach(function (tab) {
      tab.addEventListener('click', function () {
        tabs.forEach(function (other) {
          other.className = 'px-4 py-2.5 rounded-xl transition bg-gray-50 text-gray-600 hover:bg-gray-100';
        });
        tab.className = 'px-4 py-2.5 rounded-xl transition bg-primary text-white';
        panels.forEach(function (panel) {
          const active = panel.dataset.adminPanel === tab.dataset.adminTab;
          panel.classList.toggle('hidden', !active);
          panel.classList.toggle('flex', active);
          if (active) {
            panel.classList.remove('lux-fade-in');
            void panel.offsetWidth;
            panel.classList.add('lux-fade-in');
          }
        });
      });
    });

    const modal = document.getElementById('entity-modal');
    const title = document.getElementById('modal-title');
    const forms = {
      hotel: document.getElementById('hotel-form'),
      room: document.getElementById('room-form'),
      staff: document.getElementById('staff-form'),
      promo: document.getElementById('promo-form')
    };
    let currentType = null;
    let editingId = null;

    function value(id) { return document.getElementById(id).value; }
    function setValue(id, val) { document.getElementById(id).value = val == null ? '' : val; }
    function show(type) {
      currentType = type;
      Object.keys(forms).forEach(function (key) {
        const form = forms[key];
        form.classList.toggle('hidden', key !== type);
        form.classList.toggle('flex', key === type);
      });
      title.textContent = (editingId ? LUX.t('admin.form.edit') : LUX.t('admin.form.add')) + ' ' + LUX.t('admin.entity.' + type);
      modal.classList.remove('hidden');
      modal.classList.add('flex');
    }

    function close() {
      modal.classList.add('hidden');
      modal.classList.remove('flex');
      currentType = null;
      editingId = null;
    }
    document.getElementById('modal-close').addEventListener('click', close);

    function hotelLang(lang) {
      document.querySelectorAll('[data-hotel-lang]').forEach(function (button) {
        button.className = button.dataset.hotelLang === lang
          ? 'flex-1 py-2 rounded-lg font-bold transition bg-primary text-white shadow'
          : 'flex-1 py-2 rounded-lg font-bold transition text-gray-500 hover:bg-gray-100';
      });
      document.getElementById('hotel-fields-zh').classList.toggle('hidden', lang !== 'zh');
      document.getElementById('hotel-fields-en').classList.toggle('hidden', lang !== 'en');
      document.getElementById('hotel-fields-zh').classList.toggle('flex', lang === 'zh');
      document.getElementById('hotel-fields-en').classList.toggle('flex', lang === 'en');
      // Hidden native `required` fields must not block submitting in the other language.
      ['hotel-name-zh', 'hotel-city-zh', 'hotel-country-zh', 'hotel-address-zh'].forEach(function (id) {
        const field = document.getElementById(id);
        if (field) field.required = lang === 'zh';
      });
    }
    document.querySelectorAll('[data-hotel-lang]').forEach(function (button) {
      button.addEventListener('click', function () { hotelLang(button.dataset.hotelLang); });
    });

    function openHotel(entity) {
      editingId = entity ? entity.hotelId : null;
      setValue('hotel-name', entity ? (entity.hotelName || '') : '');
      setValue('hotel-name-zh', entity ? (entity.hotelNameZh || LUX.data(entity.hotelName)) : '');
      setValue('hotel-description', entity ? (entity.description || '') : '');
      setValue('hotel-description-zh', entity ? (entity.descriptionZh || LUX.data(entity.description)) : '');
      setValue('hotel-city', entity ? (entity.city || '') : '');
      setValue('hotel-city-zh', entity ? (entity.cityZh || LUX.data(entity.city)) : '');
      setValue('hotel-country', entity ? (entity.country || '') : '');
      setValue('hotel-country-zh', entity ? (entity.countryZh || LUX.data(entity.country)) : '');
      setValue('hotel-address', entity ? (entity.address || '') : '');
      setValue('hotel-address-zh', entity ? (entity.addressZh || LUX.data(entity.address)) : '');
      setValue('hotel-rating', entity ? entity.starRating : 5);
      setValue('hotel-phone', entity ? (entity.contactNumber || '') : '');
      setValue('hotel-email', entity ? (entity.email || '') : '');
      setValue('hotel-image', entity ? (entity.image || '') : '');
      hotelLang('zh');
      show('hotel');
    }

    function openRoom(entity) {
      editingId = entity ? entity.roomId : null;
      setValue('room-hotel-id', entity ? entity.hotelId : (document.querySelector('#room-hotel-id option') || {}).value);
      setValue('room-number', entity ? entity.roomNumber : '');
      setValue('room-floor', entity ? entity.floorNumber : 1);
      setValue('room-category', entity ? entity.categoryId : 1);
      setValue('room-price', entity ? entity.pricePerNight : 300);
      setValue('room-capacity', entity ? entity.capacity : 2);
      setValue('room-size', entity ? entity.roomSize : 300);
      setValue('room-status', entity ? entity.roomStatus : 'AVAILABLE');
      setValue('room-image', entity ? (entity.image || '') : '');
      show('room');
    }

    function openStaff(entity) {
      editingId = entity ? entity.staffId : null;
      setValue('staff-first-name', entity ? entity.firstName : '');
      setValue('staff-last-name', entity ? entity.lastName : '');
      setValue('staff-email', entity ? entity.email : '');
      setValue('staff-role', entity ? entity.role : '');
      setValue('staff-salary', entity ? entity.salary : '');
      setValue('staff-hotel-id', entity ? entity.assignedHotelId : (document.querySelector('#staff-hotel-id option') || {}).value);
      show('staff');
    }

    function openPromo(entity) {
      editingId = entity ? entity.promotionId : null;
      setValue('promo-title', entity ? entity.title : '');
      setValue('promo-discount', entity ? entity.discountPercentage : 10);
      setValue('promo-start', entity ? entity.startDate : '');
      setValue('promo-end', entity ? entity.endDate : '');
      setValue('promo-status', entity ? entity.status : 'ACTIVE');
      show('promo');
    }

    function entityJson(type, id) {
      const node = document.querySelector('script[data-entity-json="' + type + '-' + id + '"]');
      return node ? JSON.parse(node.textContent) : null;
    }

    document.querySelectorAll('[data-add-entity]').forEach(function (button) {
      button.addEventListener('click', function () {
        const type = button.dataset.addEntity;
        if (type === 'hotel') openHotel(null);
        else if (type === 'room') openRoom(null);
        else if (type === 'staff') openStaff(null);
        else openPromo(null);
      });
    });

    document.querySelectorAll('[data-edit-entity]').forEach(function (button) {
      button.addEventListener('click', function () {
        const type = button.dataset.editEntity;
        const entity = entityJson(type, button.dataset.entityId);
        if (!entity) return;
        if (type === 'hotel') openHotel(entity);
        else if (type === 'room') openRoom(entity);
        else if (type === 'staff') openStaff(entity);
        else openPromo(entity);
      });
    });

    forms.hotel.addEventListener('submit', async function (event) {
      event.preventDefault();
      const payload = {
        hotelName: value('hotel-name'),
        hotelNameZh: value('hotel-name-zh'),
        description: value('hotel-description'),
        descriptionZh: value('hotel-description-zh'),
        address: value('hotel-address'),
        addressZh: value('hotel-address-zh'),
        city: value('hotel-city'),
        cityZh: value('hotel-city-zh'),
        country: value('hotel-country'),
        countryZh: value('hotel-country-zh'),
        starRating: parseFloat(value('hotel-rating')) || 5,
        contactNumber: value('hotel-phone'),
        email: value('hotel-email'),
        image: value('hotel-image')
      };
      ['hotelName', 'description', 'address', 'city', 'country'].forEach(function (field) {
        if (!payload[field]) payload[field] = payload[field + 'Zh'] || '';
      });
      try {
        await LUX.api(editingId ? 'PUT' : 'POST', '/hotels' + (editingId ? '/' + editingId : ''), payload);
        LUX.toast(LUX.t(editingId ? 'admin.toast.hotelUpdated' : 'admin.toast.hotelCreated'), 'success');
        close();
        setTimeout(function () { window.location.reload(); }, 600);
      } catch (e) {
        LUX.toast(LUX.t('admin.toast.failed'), 'error');
      }
    });

    forms.room.addEventListener('submit', async function (event) {
      event.preventDefault();
      const payload = {
        hotelId: Number(value('room-hotel-id')),
        categoryId: Number(value('room-category')),
        roomNumber: value('room-number'),
        floorNumber: Number(value('room-floor')),
        capacity: Number(value('room-capacity')),
        pricePerNight: Number(value('room-price')),
        roomSize: Number(value('room-size')),
        image: value('room-image'),
        roomStatus: value('room-status')
      };
      try {
        await LUX.api(editingId ? 'PUT' : 'POST', '/rooms' + (editingId ? '/' + editingId : ''), payload);
        LUX.toast(LUX.t(editingId ? 'admin.toast.roomUpdated' : 'admin.toast.roomCreated'), 'success');
        close();
        setTimeout(function () { window.location.reload(); }, 600);
      } catch (e) {
        LUX.toast(LUX.t('admin.toast.failed'), 'error');
      }
    });

    forms.staff.addEventListener('submit', async function (event) {
      event.preventDefault();
      const payload = {
        firstName: value('staff-first-name'),
        lastName: value('staff-last-name'),
        email: value('staff-email'),
        role: value('staff-role'),
        salary: Number(value('staff-salary')),
        assignedHotelId: Number(value('staff-hotel-id'))
      };
      try {
        await LUX.api(editingId ? 'PUT' : 'POST', '/staff' + (editingId ? '/' + editingId : ''), payload);
        LUX.toast(LUX.t(editingId ? 'admin.toast.staffUpdated' : 'admin.toast.staffCreated'), 'success');
        close();
        setTimeout(function () { window.location.reload(); }, 600);
      } catch (e) {
        LUX.toast(e.message || LUX.t('admin.toast.failed'), 'error');
      }
    });

    forms.promo.addEventListener('submit', async function (event) {
      event.preventDefault();
      const payload = {
        title: value('promo-title').toUpperCase(),
        discountPercentage: Number(value('promo-discount')),
        startDate: value('promo-start'),
        endDate: value('promo-end'),
        status: value('promo-status')
      };
      try {
        await LUX.api(editingId ? 'PUT' : 'POST', '/promotions' + (editingId ? '/' + editingId : ''), payload);
        LUX.toast(LUX.t(editingId ? 'admin.toast.promoUpdated' : 'admin.toast.promoCreated'), 'success');
        close();
        setTimeout(function () { window.location.reload(); }, 600);
      } catch (e) {
        LUX.toast(LUX.t('admin.toast.failed'), 'error');
      }
    });

    const deleteConfig = {
      hotel: { path: '/hotels/', confirm: 'admin.confirm.deleteHotel', done: 'admin.toast.hotelDeleted' },
      room: { path: '/rooms/', confirm: 'admin.confirm.deleteRoom', done: 'admin.toast.roomDeleted' },
      staff: { path: '/staff/', confirm: 'admin.confirm.deleteStaff', done: 'admin.toast.staffRemoved' },
      promo: { path: '/promotions/', confirm: 'admin.confirm.deletePromo', done: 'admin.toast.promoDeleted' }
    };
    document.querySelectorAll('[data-delete-entity]').forEach(function (button) {
      button.addEventListener('click', async function () {
        const type = button.dataset.deleteEntity;
        const config = deleteConfig[type];
        if (!window.confirm(LUX.t(config.confirm))) return;
        try {
          await LUX.api('DELETE', config.path + button.dataset.entityId);
          LUX.toast(LUX.t(config.done), 'success');
          setTimeout(function () { window.location.reload(); }, 600);
        } catch (e) {
          LUX.toast(LUX.t('admin.toast.deleteFailed'), 'error');
        }
      });
    });
  })();
</script>

<%@ include file="includes/footer.jspf" %>
</body>
</html>
