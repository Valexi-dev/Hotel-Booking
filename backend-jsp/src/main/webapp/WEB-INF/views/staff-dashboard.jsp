<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<c:choose>
  <c:when test="${accessDenied}">
    <div class="max-w-md mx-auto px-6 py-20 text-center flex flex-col items-center gap-4">
      <div class="w-16 h-16 bg-red-50 text-red-500 rounded-full flex items-center justify-center mb-2">
        <svg class="icon w-8 h-8"><use href="#i-clock"/></svg>
      </div>
      <h1 class="font-serif text-2xl font-bold text-gray-900">${msg.t('staff.accessDenied')}</h1>
      <p class="text-sm text-gray-500 leading-relaxed">${msg.t('staff.accessDeniedDesc')}</p>
    </div>
  </c:when>
  <c:otherwise>
    <div class="max-w-7xl mx-auto px-6 py-12 min-h-screen">
      <div class="flex flex-col md:flex-row items-center justify-between gap-6 mb-12 bg-white p-8 rounded-3xl border border-gray-100 shadow-sm">
        <div>
          <h1 class="font-serif text-3xl font-bold text-gray-900">${msg.t('staff.title')}</h1>
          <p class="text-xs text-gray-400 mt-1">${msg.t('staff.subtitle')}</p>
          <c:if test="${not empty staffHotel}">
            <p class="text-xs text-gray-500 mt-1 font-semibold">${msg.t('staff.assignedHotel')}<c:out value="${msg.hotelField(staffHotel, 'hotelName')}" /></p>
          </c:if>
        </div>
        <button type="button" id="staff-refresh" class="p-3 border border-gray-200 rounded-full hover:bg-gray-50 text-gray-500 transition" title="${msg.t('staff.refresh')}">
          <svg class="icon w-4 h-4"><use href="#i-refresh-cw"/></svg>
        </button>
      </div>

      <div class="flex flex-col md:flex-row gap-6 mb-8 justify-between items-center bg-white p-5 rounded-2xl border border-gray-100 shadow-sm">
        <div class="w-full md:w-96 flex items-center gap-2.5 px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
          <svg class="icon w-4 h-4 text-gray-400"><use href="#i-search"/></svg>
          <input id="staff-search" type="text" placeholder="${msg.t('staff.searchPlaceholder')}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400" />
        </div>

        <div class="flex gap-2">
          <button type="button" data-staff-tab="check-in" class="px-5 py-2.5 rounded-xl text-xs font-bold transition flex items-center gap-2 bg-primary text-white">
            <svg class="icon w-4 h-4"><use href="#i-log-in"/></svg>
            <span>${msg.t('staff.checkInTab')}</span>
          </button>
          <button type="button" data-staff-tab="check-out" class="px-5 py-2.5 rounded-xl text-xs font-bold transition flex items-center gap-2 bg-gray-50 text-gray-600 hover:bg-gray-100">
            <svg class="icon w-4 h-4"><use href="#i-log-out"/></svg>
            <span>${msg.t('staff.checkOutTab')}</span>
          </button>
        </div>
      </div>

      <!-- 入住面板：checkInList 由服务端传入，checkInBlocked 标记不可办理的订单及原因 -->
      <div data-staff-panel="check-in" class="flex flex-col gap-6">
        <c:if test="${empty checkInList}">
          <div class="text-center py-20 bg-white rounded-3xl border border-dashed border-gray-100 flex flex-col items-center gap-3">
            <svg class="icon w-10 h-10 text-gray-300"><use href="#i-clock"/></svg>
            <h4 class="font-serif text-lg text-gray-500">${msg.t('staff.noResults')}</h4>
            <p class="text-xs text-gray-400">${msg.t('staff.noResultsDesc')}</p>
          </div>
        </c:if>
        <div class="flex flex-col gap-6" data-staff-list>
          <c:forEach var="b" items="${checkInList}">
            <c:set var="guestName" value="${empty b.userFirstName ? b.userName : msg.name(b.userFirstName, b.userLastName)}" />
            <c:set var="checkInBlock" value="${checkInBlocked[b.bookingId]}" />
            <div data-staff-card data-search="${fn:toLowerCase(fn:escapeXml(guestName))} ${fn:toLowerCase(fn:escapeXml(b.userEmail))} ${fn:escapeXml(b.roomNumber)}"
                 class="bg-white rounded-3xl border border-gray-100 hover:shadow-lg transition p-6 flex flex-col md:flex-row justify-between items-center gap-6 shadow-sm">
              <div class="flex items-start gap-4">
                <div class="w-12 h-12 bg-primary/10 rounded-2xl flex items-center justify-center text-primary shrink-0"><svg class="icon w-6 h-6"><use href="#i-calendar"/></svg></div>
                <div>
                  <h4 class="font-serif text-lg font-bold text-gray-900"><c:out value="${guestName}" /></h4>
                  <span class="text-xs text-gray-400"><c:out value="${b.userEmail}" /> &bull; ${msg.fmt('detail.room', b.roomNumber)} (<c:out value="${msg.hotelField(b, 'hotelName')}" />)</span>
                  <div class="flex gap-4 text-[10px] font-bold text-gray-500 mt-2">
                    <span>${msg.fmt('staff.in', b.checkInDate)}</span>
                    <span>${msg.fmt('staff.out', b.checkOutDate)}</span>
                  </div>
                </div>
              </div>
              <div class="flex items-center gap-4">
                <div class="text-right">
                  <span class="block font-bold text-gray-900 text-sm">¥${b.totalAmount}</span>
                  <span class="text-[10px] uppercase font-bold tracking-wider text-primary">${msg.data(b.bookingStatus)}</span>
                  <c:if test="${not empty checkInBlock}">
                    <span class="block text-[10px] font-semibold text-red-500 mt-1">${checkInBlock}</span>
                  </c:if>
                </div>
                <button type="button" data-staff-action="${b.bookingId}" data-next-status="CHECKED_IN"
                        ${not empty checkInBlock ? 'disabled' : ''}
                        class="px-5 py-2.5 bg-primary hover:bg-primary-dark disabled:bg-gray-200 disabled:text-gray-400 disabled:cursor-not-allowed text-white rounded-xl text-xs font-bold transition flex items-center gap-1.5 shadow-sm">
                  <svg class="icon w-3.5 h-3.5"><use href="#i-check-circle"/></svg>
                  <span>${msg.t('staff.checkInBtn')}</span>
                </button>
              </div>
            </div>
          </c:forEach>
        </div>
        <div data-staff-empty class="hidden text-center py-20 bg-white rounded-3xl border border-dashed border-gray-100 flex-col items-center gap-3">
          <svg class="icon w-10 h-10 text-gray-300"><use href="#i-clock"/></svg>
          <h4 class="font-serif text-lg text-gray-500">${msg.t('staff.noResults')}</h4>
          <p class="text-xs text-gray-400">${msg.t('staff.noResultsDesc')}</p>
        </div>
      </div>

      <!-- 退房面板：checkOutList 由服务端传入，按钮把订单状态改为 COMPLETED -->
      <div data-staff-panel="check-out" class="hidden flex-col gap-6">
        <c:if test="${empty checkOutList}">
          <div class="text-center py-20 bg-white rounded-3xl border border-dashed border-gray-100 flex flex-col items-center gap-3">
            <svg class="icon w-10 h-10 text-gray-300"><use href="#i-clock"/></svg>
            <h4 class="font-serif text-lg text-gray-500">${msg.t('staff.noResults')}</h4>
            <p class="text-xs text-gray-400">${msg.t('staff.noResultsDesc')}</p>
          </div>
        </c:if>
        <div class="flex flex-col gap-6" data-staff-list>
          <c:forEach var="b" items="${checkOutList}">
            <c:set var="guestName" value="${empty b.userFirstName ? b.userName : msg.name(b.userFirstName, b.userLastName)}" />
            <div data-staff-card data-search="${fn:toLowerCase(fn:escapeXml(guestName))} ${fn:toLowerCase(fn:escapeXml(b.userEmail))} ${fn:escapeXml(b.roomNumber)}"
                 class="bg-white rounded-3xl border border-gray-100 hover:shadow-lg transition p-6 flex flex-col md:flex-row justify-between items-center gap-6 shadow-sm">
              <div class="flex items-start gap-4">
                <div class="w-12 h-12 bg-primary/10 rounded-2xl flex items-center justify-center text-primary shrink-0"><svg class="icon w-6 h-6"><use href="#i-calendar"/></svg></div>
                <div>
                  <h4 class="font-serif text-lg font-bold text-gray-900"><c:out value="${guestName}" /></h4>
                  <span class="text-xs text-gray-400"><c:out value="${b.userEmail}" /> &bull; ${msg.fmt('detail.room', b.roomNumber)} (<c:out value="${msg.hotelField(b, 'hotelName')}" />)</span>
                  <div class="flex gap-4 text-[10px] font-bold text-gray-500 mt-2">
                    <span>${msg.fmt('staff.in', b.checkInDate)}</span>
                    <span>${msg.fmt('staff.out', b.checkOutDate)}</span>
                  </div>
                </div>
              </div>
              <div class="flex items-center gap-4">
                <div class="text-right">
                  <span class="block font-bold text-gray-900 text-sm">¥${b.totalAmount}</span>
                  <span class="text-[10px] uppercase font-bold tracking-wider text-primary">${msg.data(b.bookingStatus)}</span>
                </div>
                <button type="button" data-staff-action="${b.bookingId}" data-next-status="COMPLETED"
                        class="px-5 py-2.5 bg-secondary hover:bg-secondary-dark text-white rounded-xl text-xs font-bold transition flex items-center gap-1.5 shadow-sm">
                  <svg class="icon w-3.5 h-3.5"><use href="#i-file-text"/></svg>
                  <span>${msg.t('staff.checkOutBtn')}</span>
                </button>
              </div>
            </div>
          </c:forEach>
        </div>
        <div data-staff-empty class="hidden text-center py-20 bg-white rounded-3xl border border-dashed border-gray-100 flex-col items-center gap-3">
          <svg class="icon w-10 h-10 text-gray-300"><use href="#i-clock"/></svg>
          <h4 class="font-serif text-lg text-gray-500">${msg.t('staff.noResults')}</h4>
          <p class="text-xs text-gray-400">${msg.t('staff.noResultsDesc')}</p>
        </div>
      </div>
    </div>

    <script>
      (function () {
        const search = document.getElementById('staff-search');
        const tabs = document.querySelectorAll('[data-staff-tab]');
        const panels = document.querySelectorAll('[data-staff-panel]');

        tabs.forEach(function (tab) {
          tab.addEventListener('click', function () {
            tabs.forEach(function (other) {
              other.className = 'px-5 py-2.5 rounded-xl text-xs font-bold transition flex items-center gap-2 bg-gray-50 text-gray-600 hover:bg-gray-100';
            });
            tab.className = 'px-5 py-2.5 rounded-xl text-xs font-bold transition flex items-center gap-2 bg-primary text-white';
            panels.forEach(function (panel) {
              const active = panel.dataset.staffPanel === tab.dataset.staffTab;
              panel.classList.toggle('hidden', !active);
              panel.classList.toggle('flex', active);
            });
          });
        });

        function applyFilter() {
          const query = search.value.trim().toLowerCase();
          panels.forEach(function (panel) {
            let visible = 0;
            panel.querySelectorAll('[data-staff-card]').forEach(function (card) {
              const match = !query || card.dataset.search.indexOf(query) !== -1;
              card.classList.toggle('hidden', !match);
              if (match) visible++;
            });
            const empty = panel.querySelector('[data-staff-empty]');
            if (empty) {
              empty.classList.toggle('hidden', visible > 0);
              empty.classList.toggle('flex', visible === 0);
            }
          });
        }
        search.addEventListener('input', applyFilter);

        document.getElementById('staff-refresh').addEventListener('click', function () {
          window.location.reload();
        });

        document.querySelectorAll('[data-staff-action]').forEach(function (button) {
          button.addEventListener('click', async function () {
            button.disabled = true;
            const next = button.dataset.nextStatus;
            try {
              await LUX.api('PUT', '/bookings/' + button.dataset.staffAction + '/status', { status: next });
              LUX.toast(LUX.t(next === 'CHECKED_IN' ? 'staff.checkInSuccess' : 'staff.checkOutSuccess'), 'success');
              setTimeout(function () { window.location.reload(); }, 600);
            } catch (e) {
              button.disabled = false;
              LUX.toast(LUX.t(next === 'CHECKED_IN' ? 'staff.checkInFailed' : 'staff.checkOutFailed'), 'error');
            }
          });
        });
      })();
    </script>
  </c:otherwise>
</c:choose>

<%@ include file="includes/footer.jspf" %>
</body>
</html>
