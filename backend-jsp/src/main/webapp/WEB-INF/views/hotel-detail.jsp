<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<c:choose>
  <c:when test="${hotel == null}">
    <div class="max-w-7xl mx-auto px-6 py-20 text-center">
      <h3 class="font-serif text-2xl text-gray-500">${msg.t('detail.notFound')}</h3>
      <a href="${ctx}/home" class="inline-block mt-4 px-6 py-2.5 bg-primary text-white rounded-full">${msg.t('detail.backHome')}</a>
    </div>
  </c:when>
  <c:otherwise>
    <div class="w-full min-h-screen">
      <!-- 顶部横幅：酒店大图与名称/星级/评价数，右上角为收藏、分享按钮 -->
      <div class="relative h-[50vh] w-full">
        <c:set var="bannerImage" value="${empty hotel.image ? 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=1600&q=75' : hotel.image}" />
        <img src="${fn:escapeXml(msg.img(bannerImage))}" alt="${fn:escapeXml(msg.hotelField(hotel, 'hotelName'))}"
             fetchpriority="high" decoding="async" class="w-full h-full object-cover" />
        <div class="absolute inset-0 bg-gradient-to-t from-black/60 via-transparent to-black/25"></div>

        <div class="absolute bottom-10 left-0 w-full">
          <div class="max-w-7xl mx-auto px-6 flex flex-col md:flex-row md:items-end justify-between gap-6 text-white">
            <div>
              <span class="text-[10px] uppercase font-bold tracking-[0.25em] text-secondary-light bg-black/30 backdrop-blur-sm px-3.5 py-1.5 rounded-full border border-white/10">
                <c:out value="${msg.hotelField(hotel, 'city')}" />, <c:out value="${msg.hotelField(hotel, 'country')}" />
              </span>
              <h1 class="font-serif text-3xl sm:text-5xl font-bold mt-4 leading-tight"><c:out value="${msg.hotelField(hotel, 'hotelName')}" /></h1>
              <div class="flex items-center gap-4 mt-3 text-sm">
                <div class="flex items-center gap-1.5 text-accent-gold font-bold">
                  <svg class="icon w-4 h-4 fill-accent-gold"><use href="#i-star"/></svg>
                  <span>${msg.fmt('detail.rating', hotel.starRating)}</span>
                </div>
                <div class="w-1.5 h-1.5 bg-white/40 rounded-full"></div>
                <span class="text-gray-300">${msg.fmt('detail.reviewsCount', reviews.size())}</span>
              </div>
            </div>

            <div class="flex gap-3">
              <button type="button" id="favorite-btn" data-favorite="${isFavorite}" data-hotel-id="${hotel.hotelId}"
                      aria-label="${isFavorite ? msg.t('detail.favoriteRemove') : msg.t('detail.favoriteAdd')}"
                      title="${isFavorite ? msg.t('detail.favoriteRemove') : msg.t('detail.favoriteAdd')}"
                      class="p-3 bg-white/10 hover:bg-white/20 disabled:opacity-50 backdrop-blur-md rounded-full border border-white/10 transition text-white">
                <svg id="favorite-icon" class="icon w-5 h-5 ${isFavorite ? 'text-red-500 fill-current' : ''}"><use href="#i-heart"/></svg>
              </button>
              <button type="button" id="share-btn" aria-label="${msg.t('detail.share')}" title="${msg.t('detail.share')}"
                      class="p-3 bg-white/10 hover:bg-white/20 backdrop-blur-md rounded-full border border-white/10 transition text-white">
                <svg class="icon w-5 h-5"><use href="#i-share-2"/></svg>
              </button>
            </div>
          </div>
        </div>
      </div>

      <div class="max-w-7xl mx-auto px-6 py-12 grid grid-cols-1 lg:grid-cols-3 gap-12">
        <div class="lg:col-span-2 flex flex-col gap-8">
          <!-- 标签页按钮：data-tab 与下方 data-panel 一一对应，切换逻辑在本页内联脚本中 -->
          <div id="rooms-section" class="flex border-b border-gray-100 gap-6 text-sm font-bold pb-2 overflow-x-auto">
            <button type="button" data-tab="rooms" class="pb-3 transition-all shrink-0 border-b-2 border-primary text-primary">${msg.t('detail.tab.rooms')}</button>
            <button type="button" data-tab="overview" class="pb-3 transition-all shrink-0 text-gray-400 hover:text-gray-800">${msg.t('detail.tab.overview')}</button>
            <button type="button" data-tab="amenities" class="pb-3 transition-all shrink-0 text-gray-400 hover:text-gray-800">${msg.t('detail.tab.amenities')}</button>
            <button type="button" data-tab="reviews" class="pb-3 transition-all shrink-0 text-gray-400 hover:text-gray-800">${msg.t('detail.tab.reviews')}</button>
          </div>

          <!-- 房型面板：rooms 由服务端传入；状态徽章与预订按钮会按可订查询结果实时改写 -->
          <div data-panel="rooms" class="flex flex-col gap-6">
            <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('detail.roomsTitle')}</h3>
            <c:choose>
              <c:when test="${empty rooms}">
                <div class="p-10 text-center bg-white rounded-3xl border border-dashed border-gray-100">
                  <p class="text-gray-400 text-xs">${msg.t('detail.noRooms')}</p>
                </div>
              </c:when>
              <c:otherwise>
                <c:forEach var="room" items="${rooms}">
                  <div class="bg-white rounded-3xl overflow-hidden border border-gray-100 hover:shadow-lg transition flex flex-col md:flex-row shadow-sm">
                    <div class="md:w-64 h-48 md:h-auto overflow-hidden relative">
                      <c:set var="roomImage" value="${empty room.image ? 'https://images.unsplash.com/photo-1566665797739-1674de7a421a?auto=format&fit=crop&w=600&q=75' : room.image}" />
                      <img src="${fn:escapeXml(msg.img(roomImage))}" alt="${fn:escapeXml(room.roomNumber)}" loading="lazy" decoding="async" class="w-full h-full object-cover" />
                      <span class="absolute top-4 left-4 bg-primary text-white text-[10px] font-bold px-3 py-1 rounded-full">${msg.fmt('detail.room', room.roomNumber)}</span>
                    </div>

                    <div class="p-6 flex-1 flex flex-col justify-between gap-4">
                      <div>
                        <div class="flex justify-between items-start gap-4">
                          <h4 class="font-serif text-lg font-bold text-gray-900">${msg.data(room.categoryName)}</h4>
                          <div class="text-right">
                            <span class="text-xl font-bold text-primary">¥${room.pricePerNight}</span>
                            <span class="block text-[9px] text-gray-400 font-semibold uppercase">${msg.t('detail.perNight')}</span>
                          </div>
                        </div>

                        <div class="flex gap-4 text-xs text-gray-400 font-semibold mt-2">
                          <span class="flex items-center gap-1"><svg class="icon w-3.5 h-3.5"><use href="#i-compass"/></svg> ${msg.fmt('detail.sqft', room.roomSize)}</span>
                          <span class="flex items-center gap-1"><svg class="icon w-3.5 h-3.5"><use href="#i-layers"/></svg> ${msg.fmt('detail.floor', room.floorNumber)}</span>
                          <span class="flex items-center gap-1"><svg class="icon w-3.5 h-3.5"><use href="#i-user"/></svg> ${msg.fmt('detail.maxGuests', room.capacity)}</span>
                        </div>

                        <div class="flex flex-wrap gap-1.5 mt-3">
                          <c:forEach var="a" items="${room.amenities}">
                            <span class="text-[10px] px-2 py-0.5 bg-gray-100 text-gray-500 rounded-full font-medium">${msg.data(a)}</span>
                          </c:forEach>
                        </div>
                      </div>

                      <div class="flex justify-between items-center border-t border-gray-50 pt-4">
                        <span data-room-status-label="${room.roomId}" data-initial-status="${room.roomStatus}"
                              class="text-[10px] font-bold uppercase tracking-wider ${room.roomStatus eq 'AVAILABLE' ? 'text-primary' : 'text-amber-500'}">${msg.data(room.roomStatus)}</span>
                        <button type="button" data-book-room="${room.roomId}" data-room-capacity="${room.capacity}"
                                data-maintenance="${room.roomStatus eq 'MAINTENANCE'}"
                                ${room.roomStatus eq 'MAINTENANCE' ? 'disabled' : ''}
                                class="px-6 py-2 bg-secondary hover:bg-secondary-dark disabled:bg-gray-200 text-white rounded-full text-xs font-bold transition shadow-sm">
                          <span data-room-button-label="${room.roomId}">${room.roomStatus eq 'MAINTENANCE' ? msg.t('detail.unavailable') : msg.t('detail.bookRoom')}</span>
                        </button>
                      </div>
                    </div>
                  </div>
                </c:forEach>
              </c:otherwise>
            </c:choose>
          </div>

          <!-- 概览面板：酒店简介与地址/电话/邮箱，文字均按当前语言做字典翻译 -->
          <div data-panel="overview" class="hidden flex-col gap-6 text-sm text-gray-600 leading-relaxed bg-white p-8 rounded-3xl border border-gray-50">
            <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('detail.aboutTitle')}</h3>
            <p><c:out value="${msg.hotelField(hotel, 'description')}" /></p>
            <div class="grid grid-cols-1 md:grid-cols-2 gap-4 border-t border-gray-100 pt-6 mt-2 text-xs">
              <div class="flex items-center gap-3">
                <div class="w-9 h-9 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><svg class="icon w-4 h-4"><use href="#i-map-pin"/></svg></div>
                <div><span class="block font-bold text-gray-800">${msg.t('detail.address')}</span><span><c:out value="${msg.hotelField(hotel, 'address')}" /></span></div>
              </div>
              <div class="flex items-center gap-3">
                <div class="w-9 h-9 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><svg class="icon w-4 h-4"><use href="#i-phone"/></svg></div>
                <div><span class="block font-bold text-gray-800">${msg.t('detail.contactNumber')}</span><span><c:out value="${hotel.contactNumber}" /></span></div>
              </div>
              <div class="flex items-center gap-3">
                <div class="w-9 h-9 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><svg class="icon w-4 h-4"><use href="#i-mail"/></svg></div>
                <div><span class="block font-bold text-gray-800">${msg.t('detail.email')}</span><span><c:out value="${hotel.email}" /></span></div>
              </div>
              <div class="flex items-center gap-3">
                <div class="w-9 h-9 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><svg class="icon w-4 h-4"><use href="#i-sparkles"/></svg></div>
                <div><span class="block font-bold text-gray-800">${msg.t('detail.serviceRating')}</span><span>${msg.t('detail.fiveStar')}</span></div>
              </div>
            </div>
          </div>

          <!-- 设施面板：amenityHighlights 为服务端从各房型设施汇总出的亮点列表 -->
          <div data-panel="amenities" class="hidden bg-white p-8 rounded-3xl border border-gray-50">
            <h3 class="font-serif text-2xl font-bold text-gray-900 mb-6">${msg.t('detail.amenitiesTitle')}</h3>
            <div class="grid grid-cols-2 md:grid-cols-4 gap-6 text-xs text-gray-700">
              <c:forEach var="amenity" items="${amenityHighlights}">
                <div class="flex flex-col items-center gap-2 p-4 bg-primary/5 rounded-2xl border border-primary/5 text-center">
                  <svg class="icon w-6 h-6 text-primary"><use href="#i-sparkles"/></svg>
                  <span class="font-semibold">${msg.data(amenity)}</span>
                </div>
              </c:forEach>
            </div>
          </div>

          <!-- 评价面板：reviews 列表，按 rating 渲染星级，昵称取不到姓名时回退为用户名 -->
          <div data-panel="reviews" class="hidden flex-col gap-6">
            <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('detail.reviewsTitle')}</h3>
            <c:choose>
              <c:when test="${empty reviews}">
                <div class="p-8 text-center bg-white rounded-3xl border border-gray-50">
                  <p class="text-gray-400 text-xs">${msg.t('detail.noReviews')}</p>
                </div>
              </c:when>
              <c:otherwise>
                <div class="flex flex-col gap-4">
                  <c:forEach var="r" items="${reviews}">
                    <c:set var="reviewerName" value="${empty r.userFirstName ? r.userName : msg.name(r.userFirstName, r.userLastName)}" />
                    <div class="bg-white p-6 rounded-3xl border border-gray-50 shadow-sm flex flex-col gap-3">
                      <div class="flex justify-between items-start gap-4">
                        <div class="flex items-center gap-3">
                          <div class="w-10 h-10 bg-primary/10 text-primary font-bold rounded-full flex items-center justify-center text-sm uppercase">
                            <c:out value="${fn:toUpperCase(fn:substring(reviewerName, 0, 1))}" />
                          </div>
                          <div>
                            <span class="block font-bold text-gray-800 text-xs"><c:out value="${reviewerName}" /></span>
                            <span class="text-[10px] text-gray-400">${msg.date(r.createdDate)}</span>
                          </div>
                        </div>
                        <div class="flex gap-0.5 text-accent-gold">
                          <c:forEach begin="1" end="${r.rating}">
                            <svg class="icon w-3.5 h-3.5 fill-accent-gold"><use href="#i-star"/></svg>
                          </c:forEach>
                        </div>
                      </div>
                      <p class="text-xs text-gray-600 leading-relaxed"><c:out value="${r.comment}" /></p>
                    </div>
                  </c:forEach>
                </div>
              </c:otherwise>
            </c:choose>
          </div>
        </div>

        <!-- 侧栏查询框：选择日期与人数后调用可订接口，刷新各房型的状态徽章与预订按钮 -->
        <div class="lg:col-span-1">
          <div class="sticky top-24 p-6 bg-white rounded-3xl border border-gray-100 shadow-xl flex flex-col gap-6">
            <div>
              <h3 class="font-serif text-xl font-bold text-gray-900">${msg.t('detail.checkAvailability')}</h3>
              <p class="text-xs text-gray-500 mt-1">${msg.t('detail.bestPrice')}</p>
            </div>

            <form id="availability-form" data-hotel-id="${hotel.hotelId}" class="flex flex-col gap-4">
              <div class="flex flex-col gap-1.5">
                <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('detail.checkIn')}</label>
                <div class="flex items-center gap-2 px-4 py-3 bg-gray-50 rounded-xl border border-gray-100">
                  <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-calendar"/></svg>
                  <input type="date" id="check-in" required min="${today}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
                </div>
              </div>
              <div class="flex flex-col gap-1.5">
                <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('detail.checkOut')}</label>
                <div class="flex items-center gap-2 px-4 py-3 bg-gray-50 rounded-xl border border-gray-100">
                  <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-calendar"/></svg>
                  <input type="date" id="check-out" required min="${today}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
                </div>
              </div>
              <div class="flex flex-col gap-1.5">
                <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('detail.guests')}</label>
                <div class="flex items-center gap-2 px-4 py-3 bg-gray-50 rounded-xl border border-gray-100">
                  <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-user"/></svg>
                  <select id="guests" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none text-gray-800">
                    <c:forEach begin="1" end="4" var="n">
                      <option value="${n}">${n} ${msg.t(n == 1 ? 'unit.guest' : 'unit.guests')}</option>
                    </c:forEach>
                  </select>
                </div>
              </div>
              <button type="submit" id="availability-btn" class="w-full py-3.5 bg-primary hover:bg-primary-dark disabled:bg-gray-200 text-white rounded-xl text-xs font-bold transition flex items-center justify-center gap-2 shadow-md hover:shadow-lg mt-2">
                ${msg.t('detail.checkDates')}
              </button>
            </form>

            <div id="availability-result" class="hidden p-4 rounded-2xl text-center text-xs font-semibold border"></div>

            <div class="border-t border-gray-100 pt-4 text-[10px] text-gray-400 flex flex-col gap-2">
              <span class="flex items-center gap-1.5"><svg class="icon w-3.5 h-3.5 text-primary"><use href="#i-shield"/></svg> ${msg.t('detail.freeCancel')}</span>
              <span class="flex items-center gap-1.5"><svg class="icon w-3.5 h-3.5 text-primary"><use href="#i-sparkles"/></svg> ${msg.t('detail.welcomeDrink')}</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <script type="application/json" id="hotel-data">${msg.json(hotel)}</script>
    <script>
      (function () {
        const ctx = LUX.ctx;
        const activeClasses = ['border-b-2', 'border-primary', 'text-primary'];
        const inactiveClasses = ['text-gray-400', 'hover:text-gray-800'];
        document.querySelectorAll('[data-tab]').forEach(function (tab) {
          tab.addEventListener('click', function () {
            document.querySelectorAll('[data-tab]').forEach(function (other) {
              other.classList.remove.apply(other.classList, activeClasses);
              other.classList.add.apply(other.classList, inactiveClasses);
            });
            document.querySelectorAll('[data-panel]').forEach(function (panel) {
              panel.classList.add('hidden');
              panel.classList.remove('flex');
            });
            tab.classList.remove.apply(tab.classList, inactiveClasses);
            tab.classList.add.apply(tab.classList, activeClasses);
            const panel = document.querySelector('[data-panel="' + tab.dataset.tab + '"]');
            if (panel) {
              panel.classList.remove('hidden');
              if (tab.dataset.tab === 'rooms' || tab.dataset.tab === 'overview' || tab.dataset.tab === 'reviews') {
                panel.classList.add('flex');
              }
              panel.classList.remove('lux-fade-in');
              void panel.offsetWidth;
              panel.classList.add('lux-fade-in');
            }
          });
        });

        const favoriteBtn = document.getElementById('favorite-btn');
        if (favoriteBtn) {
          favoriteBtn.addEventListener('click', async function () {
            const user = LUX.user();
            if (!user) {
              LUX.toast(LUX.t('detail.favoriteLoginRequired'), 'info');
              setTimeout(function () { window.location.href = ctx + '/login'; }, 700);
              return;
            }
            const isFavorite = favoriteBtn.dataset.favorite === 'true';
            favoriteBtn.disabled = true;
            try {
              if (isFavorite) {
                await LUX.api('DELETE', '/favorites/' + favoriteBtn.dataset.hotelId);
                favoriteBtn.dataset.favorite = 'false';
                document.getElementById('favorite-icon').classList.remove('text-red-500', 'fill-current');
                LUX.toast(LUX.t('detail.favoriteRemoved'), 'info');
              } else {
                await LUX.api('POST', '/favorites/' + favoriteBtn.dataset.hotelId);
                favoriteBtn.dataset.favorite = 'true';
                document.getElementById('favorite-icon').classList.add('text-red-500', 'fill-current');
                LUX.toast(LUX.t('detail.favoriteAdded'), 'success');
              }
            } catch (e) {
              LUX.toast(e.message || LUX.t('detail.favoriteFailed'), 'error');
            } finally {
              favoriteBtn.disabled = false;
            }
          });
        }

        const shareBtn = document.getElementById('share-btn');
        if (shareBtn) {
          shareBtn.addEventListener('click', async function () {
            const hotel = JSON.parse(document.getElementById('hotel-data').textContent);
            const shareData = { title: hotel.hotelName, text: hotel.description, url: window.location.href };
            try {
              if (navigator.share) {
                await navigator.share(shareData);
              } else {
                await navigator.clipboard.writeText(window.location.href);
                LUX.toast(LUX.t('detail.shareCopied'), 'success');
              }
            } catch (e) {
              if (e.name !== 'AbortError') LUX.toast(LUX.t('detail.shareFailed'), 'error');
            }
          });
        }

        const form = document.getElementById('availability-form');
        const result = document.getElementById('availability-result');
        const button = document.getElementById('availability-btn');
        const checkIn = document.getElementById('check-in');
        const checkOut = document.getElementById('check-out');
        const guestsSelect = document.getElementById('guests');

        function setResult(state, html) {
          const base = 'p-4 rounded-2xl text-center text-xs font-semibold border';
          if (state === 'ok') {
            result.className = base + ' bg-primary/5 text-primary border-primary/20';
          } else if (state === 'off') {
            result.className = base + ' bg-red-50 text-red-500 border-red-100';
          } else if (state === 'error') {
            result.className = base + ' bg-amber-50 text-amber-600 border-amber-100';
          } else {
            result.className = 'hidden ' + base;
          }
          result.innerHTML = html;
        }

        function reasonLabel(reason) {
          if (reason === 'MAINTENANCE') return LUX.t('detail.reasonMaintenance');
          if (reason === 'CAPACITY') return LUX.t('detail.reasonCapacity');
          return LUX.t('detail.reasonBooked');
        }

        function applyRoomState(room) {
          const label = document.querySelector('[data-room-status-label="' + room.roomId + '"]');
          const bookButton = document.querySelector('[data-book-room="' + room.roomId + '"]');
          if (!label || !bookButton) return;
          const text = bookButton.querySelector('[data-room-button-label]');
          if (room.available) {
            label.textContent = LUX.t('detail.roomAvailable');
            label.className = 'text-[10px] font-bold uppercase tracking-wider text-primary';
            bookButton.disabled = false;
            if (text) text.textContent = LUX.t('detail.bookRoom');
          } else {
            label.textContent = reasonLabel(room.reason);
            label.className = 'text-[10px] font-bold uppercase tracking-wider text-red-500';
            bookButton.disabled = true;
            if (text) text.textContent = LUX.t('detail.unavailable');
          }
        }

        function resetRooms() {
          document.querySelectorAll('[data-room-status-label]').forEach(function (label) {
            const initial = label.dataset.initialStatus || 'AVAILABLE';
            label.textContent = LUX.data(initial);
            label.className = 'text-[10px] font-bold uppercase tracking-wider ' +
              (initial === 'AVAILABLE' ? 'text-primary' : 'text-amber-500');
          });
          document.querySelectorAll('[data-book-room]').forEach(function (bookButton) {
            const maintenance = bookButton.dataset.maintenance === 'true';
            bookButton.disabled = maintenance;
            const text = bookButton.querySelector('[data-room-button-label]');
            if (text) text.textContent = LUX.t(maintenance ? 'detail.unavailable' : 'detail.bookRoom');
          });
        }

        // 请求失败时不能显示成「有房」，必须标记为可订状态未知。
        function markRoomsUnknown() {
          document.querySelectorAll('[data-room-status-label]').forEach(function (label) {
            if (label.dataset.initialStatus === 'MAINTENANCE') {
              label.textContent = LUX.data('MAINTENANCE');
              label.className = 'text-[10px] font-bold uppercase tracking-wider text-amber-500';
            } else {
              label.textContent = LUX.t('detail.availabilityUnknown');
              label.className = 'text-[10px] font-bold uppercase tracking-wider text-gray-400';
            }
          });
          document.querySelectorAll('[data-book-room]').forEach(function (bookButton) {
            const maintenance = bookButton.dataset.maintenance === 'true';
            bookButton.disabled = maintenance;
            const text = bookButton.querySelector('[data-room-button-label]');
            if (text) text.textContent = LUX.t(maintenance ? 'detail.unavailable' : 'detail.bookRoom');
          });
        }

        let availabilitySeq = 0;

        function invalidateAvailability() {
          // 序号自增让所有在途请求立即失效：连它的 finally 也不能再启用按钮
          // 或用旧结果覆盖更新的状态。
          availabilitySeq++;
          resetRooms();
          setResult('hidden', '');
          button.disabled = false;
          button.textContent = LUX.t('detail.checkDates');
        }

        if (checkOut && checkIn) {
          checkIn.addEventListener('change', function () {
            checkOut.min = checkIn.value || '${today}';
            invalidateAvailability();
          });
        }
        if (checkOut) {
          checkOut.addEventListener('change', invalidateAvailability);
        }
        if (guestsSelect) {
          guestsSelect.addEventListener('change', invalidateAvailability);
        }
        if (form) {
          form.addEventListener('submit', async function (event) {
            event.preventDefault();
            if (!checkIn.value || !checkOut.value) return;
            const requestSeq = ++availabilitySeq;
            button.disabled = true;
            button.textContent = LUX.t('detail.checking');
            setResult('hidden', '');
            try {
              const query = '/bookings/availability?hotelId=' + encodeURIComponent(form.dataset.hotelId) +
                '&checkIn=' + encodeURIComponent(checkIn.value) +
                '&checkOut=' + encodeURIComponent(checkOut.value) +
                '&guests=' + encodeURIComponent(guestsSelect ? guestsSelect.value : '1');
              const data = await LUX.api('GET', query);
              if (requestSeq !== availabilitySeq) return;
              if (!data || !Array.isArray(data.rooms)) {
                throw new Error('Invalid availability response');
              }
              data.rooms.forEach(applyRoomState);
              if (data.availableRooms > 0) {
                setResult('ok', '<div><span>' + LUX.escape(LUX.t('detail.availableSummary', {
                  available: data.availableRooms,
                  total: data.totalRooms
                })) + '</span><span class="block font-normal text-[10px] text-gray-500 mt-0.5">' +
                  LUX.escape(LUX.t('detail.availableSub')) + '</span></div>');
              } else {
                setResult('off', '<span>' + LUX.escape(LUX.t('detail.noneAvailableMsg')) + '</span>');
              }
            } catch (e) {
              if (requestSeq !== availabilitySeq) return;
              markRoomsUnknown();
              setResult('error', '<span>' + LUX.escape(LUX.t('detail.availabilityFailed')) + '</span>');
            } finally {
              if (requestSeq === availabilitySeq) {
                button.disabled = false;
                button.textContent = LUX.t('detail.checkDates');
              }
            }
          });
        }

        document.querySelectorAll('[data-book-room]').forEach(function (bookButton) {
          bookButton.addEventListener('click', function () {
            const params = new URLSearchParams({
              roomId: bookButton.dataset.bookRoom,
              checkIn: checkIn ? checkIn.value : '',
              checkOut: checkOut ? checkOut.value : '',
              guests: document.getElementById('guests').value
            });
            window.location.href = ctx + '/book?' + params.toString();
          });
        });

        // 与 React 版详情页保持一致：数据就绪约 300 毫秒后平滑滚动到房型列表。
        // 语言切换触发的还原会保留自己的滚动位置，此时跳过自动滚动。
        setTimeout(function () {
          if (window.LUX_SUPPRESS_AUTO_SCROLL) return;
          const section = document.getElementById('rooms-section');
          if (section) section.scrollIntoView({ behavior: 'smooth', block: 'start' });
        }, 300);
      })();
    </script>
  </c:otherwise>
</c:choose>

<%@ include file="includes/footer.jspf" %>
</body>
</html>
