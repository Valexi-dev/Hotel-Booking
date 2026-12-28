<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%-- 第 1 行 page 指令声明输出 HTML、编码 UTF-8；下面三行 include 是静态包含，Tomcat 把 taglibs.jspf（声明 c 与 fn 标签库）、head.jspf（head、样式、app.js、把登录用户与令牌写进 body 的 data-* 属性）、navbar.jspf（顶部导航并打开 main）合并进本页。 --%>
<%-- 本文件里的 JSP 专用注释标记都是服务端注释，翻译阶段就被丢弃，浏览器看不到；EL 写 ${...}，JSTL 标签以 c: 开头，都在服务器端执行。 --%>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<%-- 【文件导读】这是前台工作台 JSP，页面地址 GET /staff。 --%>
<%-- 访问流程：/staff 由 web.xml 交给 viewServlet → ViewServlet.staffDashboard()。守卫：未登录重定向 /login?next=...；角色不是 STAFF 也不是 ADMIN 的顾客重定向 /home；员工还要用登录邮箱到 staff 表里找对应员工，且岗位 role 必须包含 receptionist（前台接待），否则把 accessDenied 设为 true，页面只显示无权访问卡片。管理员看全部订单；前台只查所属酒店（assigned_hotel）的订单，并在页头显示酒店名。 --%>
<%-- request 属性：prepare() 给的公共属性（ctx、msg、viewUser、lang、notifications、unreadCount、pageTitle）；staffDashboard() 额外放 accessDenied、staffHotel、checkInList（状态 CONFIRMED 待入住的订单）、checkOutList（状态 CHECKED_IN 已入住待退房的订单）、checkInBlocked（订单号 → 不能办入住的原因文案）。Session 里是 viewUser 和 viewLang。 --%>
<%-- 页面区块与按钮：无权访问提示；页头标题、所属酒店、刷新按钮 #staff-refresh；搜索框 #staff-search 与「办理入住/办理退房」两个标签；入住面板列出待入住订单，每张卡片有禁用逻辑和「办理入住」按钮（data-next-status=CHECKED_IN）；退房面板列出在住订单，按钮 data-next-status=COMPLETED。 --%>
<%-- 操作与数据刷新：页面底部内联脚本处理标签切换、按姓名/邮箱/房号在浏览器本地过滤卡片、刷新按钮 reload；点办理入住/退房时调用 LUX.api('PUT', '/bookings/{id}/status', {status: 下一个状态})，即 PUT /api/bookings/{id}/status（带 JWT），由 BookingServlet.doPut → BookingService.updateBookingStatus 在事务里按状态机改状态并刷新房间房态，成功后 600 毫秒 reload，让 ViewServlet 重新查库生成两张新清单。 --%>
<%-- 为什么按钮禁用由服务端算：ViewServlet 按四条规则（房间维修中、今天早于入住日、今天不早于退房日、同房间已有其他在住客人）算出 checkInBlocked，JSP 据此显示原因并禁用按钮；但后端 BookingService 在状态流转时还会再校验一次，防止绕过页面直接调接口。 --%>
<%-- 老师可能追问：页面里的搜索是查数据库吗？——不是，搜索只遍历当前已渲染卡片的 data-search 属性做子串匹配，不发请求；要拿最新数据要点刷新按钮重新请求 /staff。 --%>
<c:choose>
  <%-- c:choose/c:when/c:otherwise 是 JSTL 的多分支判断。这里先判断 accessDenied：为 true 时只输出一张居中提示卡，不渲染任何订单数据——此时 ViewServlet 并没有查订单，避免无权限员工看到业务数据。 --%>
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
    <%-- 进入 c:otherwise 说明有权限：输出工作台主体。标题和副标题来自 msg.t(...)，语言由 Servlet 根据 ?lang=、Session、Cookie 决定。 --%>
    <div class="max-w-7xl mx-auto px-6 py-12 min-h-screen">
      <div class="flex flex-col md:flex-row items-center justify-between gap-6 mb-12 bg-white p-8 rounded-3xl border border-gray-100 shadow-sm">
        <div>
          <h1 class="font-serif text-3xl font-bold text-gray-900">${msg.t('staff.title')}</h1>
          <p class="text-xs text-gray-400 mt-1">${msg.t('staff.subtitle')}</p>
          <%-- c:if 只在 staffHotel 不为空时输出所属酒店一行：管理员没有所属酒店（staffHotel 为 null）所以不显示；前台接待有值，用 msg.hotelField(staffHotel, 'hotelName') 取当前语言酒店名并用 c:out 转义。 --%>
          <c:if test="${not empty staffHotel}">
            <p class="text-xs text-gray-500 mt-1 font-semibold">${msg.t('staff.assignedHotel')}<c:out value="${msg.hotelField(staffHotel, 'hotelName')}" /></p>
          </c:if>
        </div>
        <%-- 刷新按钮不调接口，点击时执行 window.location.reload()，让浏览器重新请求 /staff；服务端会重新查订单和房态，重新计算 checkInBlocked，这是页面更新数据的主要方式。 --%>
        <button type="button" id="staff-refresh" class="p-3 border border-gray-200 rounded-full hover:bg-gray-50 text-gray-500 transition" title="${msg.t('staff.refresh')}">
          <svg class="icon w-4 h-4"><use href="#i-refresh-cw"/></svg>
        </button>
      </div>

      <div class="flex flex-col md:flex-row gap-6 mb-8 justify-between items-center bg-white p-5 rounded-2xl border border-gray-100 shadow-sm">
        <div class="w-full md:w-96 flex items-center gap-2.5 px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
          <svg class="icon w-4 h-4 text-gray-400"><use href="#i-search"/></svg>
          <%-- 搜索框是纯前端过滤：卡片上的 data-search 属性在渲染时写好了小写化的住客姓名、邮箱、房号，输入时脚本监听 input 事件逐张卡片做 indexOf 包含匹配，不向服务器发请求。 --%>
          <input id="staff-search" type="text" placeholder="${msg.t('staff.searchPlaceholder')}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400" />
        </div>

        <div class="flex gap-2">
          <%-- 两个标签按钮用 data-staff-tab 区分 check-in 与 check-out，默认入住标签是主色激活；下方两个面板用 data-staff-panel 对应，由底部脚本切换 hidden/flex。 --%>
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
      <c:if test="${not empty staffHotel and not empty staffRooms}">
        <details class="bg-white rounded-2xl border border-gray-100 p-5 mb-8 text-xs">
          <summary class="font-bold text-primary cursor-pointer">${msg.t('staff.roomControl')}</summary>
          <div class="flex flex-wrap gap-2 items-center mt-3">
            <select id="staff-room" aria-label="${msg.t('staff.roomControl')}" class="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
              <c:forEach var="room" items="${staffRooms}">
                <option value="${room.roomId}" data-source="${room.roomStatusSource}" data-status="${room.roomStatus}">
                  <c:out value="${room.roomNumber}"/> · ${room.roomStatus eq 'AVAILABLE' ? msg.t('staff.roomReady') : msg.data(room.roomStatus)}
                  <c:if test="${room.roomStatusSource eq 'ADMIN'}"> · ${msg.t('admin.rooms.fixed')}</c:if>
                </option>
              </c:forEach>
            </select>
            <button type="button" data-room-set="AVAILABLE" class="px-4 py-2.5 bg-primary text-white rounded-xl disabled:opacity-50">${msg.t('staff.roomReady')}</button>
            <button type="button" data-room-set="BOOKED" class="px-4 py-2.5 bg-primary text-white rounded-xl disabled:opacity-50">${msg.data('BOOKED')}</button>
            <span id="staff-room-hint" class="text-gray-500" role="status"></span>
          </div>
        </details>
      </c:if>


      <!-- 入住面板：checkInList 由服务端传入，checkInBlocked 标记不可办理的订单及原因 -->
      <%-- 入住面板：checkInList 是 ViewServlet 放进 request 的待入住订单列表（状态为 CONFIRMED）。面板里分三块：服务端空列表提示、卡片列表 data-staff-list、搜索无结果时才显示的 data-staff-empty 占位块。 --%>
      <div data-staff-panel="check-in" class="flex flex-col gap-6">
        <%-- 当 checkInList 为空时，服务器直接输出「暂无结果」虚线框，不输出任何卡片；如果列表非空，这个 c:if 不输出，下面的 c:forEach 逐条渲染卡片。 --%>
        <c:if test="${empty checkInList}">
          <div class="text-center py-20 bg-white rounded-3xl border border-dashed border-gray-100 flex flex-col items-center gap-3">
            <svg class="icon w-10 h-10 text-gray-300"><use href="#i-clock"/></svg>
            <h4 class="font-serif text-lg text-gray-500">${msg.t('staff.noResults')}</h4>
            <p class="text-xs text-gray-400">${msg.t('staff.noResultsDesc')}</p>
          </div>
        </c:if>
        <div class="flex flex-col gap-6" data-staff-list>
          <%-- 循环变量 b 是 BookingDTO（由 bookings 与 users、rooms、hotels 表 JOIN 得到）。 --%>
          <%-- guestName 的取值：userFirstName 为空时退回 userName，否则用 msg.name(userFirstName, userLastName) 按语言拼姓名。checkInBlock 从 Map 里按键取值：EL 写 checkInBlocked[b.bookingId]，等价于调用 Map.get(订单号)，取不到就是 null，表示可以办理。 --%>
          <%-- data-search 里用 fn:toLowerCase(fn:escapeXml(...)) 先把姓名/邮箱/房号做 HTML 转义再转小写，供搜索脚本匹配；转义是为了防止住客姓名里的引号破坏属性。 --%>
          <c:forEach var="b" items="${checkInList}">
            <c:set var="guestName" value="${empty b.userFirstName ? b.userName : msg.name(b.userFirstName, b.userLastName)}" />
            <c:set var="checkInBlock" value="${checkInBlocked[b.bookingId]}" />
            <div data-staff-card data-search="${fn:toLowerCase(fn:escapeXml(guestName))} ${fn:toLowerCase(fn:escapeXml(b.userEmail))} ${fn:escapeXml(b.roomNumber)}"
                 class="bg-white rounded-3xl border border-gray-100 hover:shadow-lg transition p-6 flex flex-col md:flex-row justify-between items-center gap-6 shadow-sm">
              <div class="flex items-start gap-4">
                <div class="w-12 h-12 bg-primary/10 rounded-2xl flex items-center justify-center text-primary shrink-0"><svg class="icon w-6 h-6"><use href="#i-calendar"/></svg></div>
                <div>
                  <%-- 住客姓名和邮箱是用户注册时自己填的，属于不可信数据，必须用 c:out 做 HTML 转义输出，否则恶意姓名可能注入脚本（XSS）。房号用 msg.fmt('detail.room', b.roomNumber)，酒店名用 msg.hotelField 取并 c:out 转义；&bull; 是 HTML 实体圆点。 --%>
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
                  <%-- 金额直接输出 BigDecimal，状态徽章用 msg.data(bookingStatus) 翻成中文。若 checkInBlock 不为空，就在下方用红字显示不能办理的原因（维修中、未到入住日、已过退房日、房间仍被占用之一）。 --%>
                  <%-- 按钮上的 disabled 用 EL 三目运算拼出：不能办理时输出 disabled 属性让按钮变灰不可点，能办理则输出空串。 --%>
                  <span class="block font-bold text-gray-900 text-sm">¥${b.totalAmount}</span>
                  <span class="text-[10px] uppercase font-bold tracking-wider text-primary">${msg.data(b.bookingStatus)}</span>
                  <c:if test="${staffRoomsById[b.roomId].roomStatusSource eq 'ADMIN'}">
                    <span class="block text-[10px] text-gray-500">${msg.t('admin.rooms.fixed')} · ${msg.data(staffRoomsById[b.roomId].roomStatus)}</span>
                  </c:if>
                  <c:if test="${not empty checkInBlock}">
                    <span class="block text-[10px] font-semibold text-red-500 mt-1">${checkInBlock}</span>
                  </c:if>
                </div>
                <%-- 办理入住按钮带两个数据属性：data-staff-action 是订单号，data-next-status 是目标状态 CHECKED_IN；底部脚本读它们拼出 PUT /api/bookings/{id}/status 的地址和请求体。 --%>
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
      <%-- 退房面板初始带 hidden 隐藏，点「办理退房」标签才显示。checkOutList 是状态为 CHECKED_IN 的订单；退房按钮把状态改成 COMPLETED。 --%>
      <%-- 如实说明：服务端对退房只校验状态机 CHECKED_IN → COMPLETED，不再校验日期；入住时才额外校验入住窗口、房间非维修、同房间无其他在住客人。 --%>
      <div data-staff-panel="check-out" class="hidden flex-col gap-6">
        <%-- 退房清单为空时同样输出服务端空状态提示块。 --%>
        <c:if test="${empty checkOutList}">
          <div class="text-center py-20 bg-white rounded-3xl border border-dashed border-gray-100 flex flex-col items-center gap-3">
            <svg class="icon w-10 h-10 text-gray-300"><use href="#i-clock"/></svg>
            <h4 class="font-serif text-lg text-gray-500">${msg.t('staff.noResults')}</h4>
            <p class="text-xs text-gray-400">${msg.t('staff.noResultsDesc')}</p>
          </div>
        </c:if>
        <div class="flex flex-col gap-6" data-staff-list>
          <%-- 逐条渲染待退房卡片；姓名回退规则、data-search、转义方式与入住面板一致。退房卡片不显示 checkInBlock，因为该 Map 只针对待入住订单计算。 --%>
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
                  <c:if test="${staffRoomsById[b.roomId].roomStatusSource eq 'ADMIN'}">
                    <span class="block text-[10px] text-gray-500">${msg.t('admin.rooms.fixed')} · ${msg.data(staffRoomsById[b.roomId].roomStatus)}</span>
                  </c:if>
                </div>
                <%-- 退房按钮的 data-next-status 是 COMPLETED，样式用次色；点击后同样由脚本发 PUT /api/bookings/{id}/status，成功刷新后订单从退房清单消失。 --%>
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

    <%-- 内联脚本放在有权限分支的末尾，此时上面的输入框、标签、卡片都已输出到页面。整段是立即执行函数，运行在浏览器端；它使用 app.js 在 head.jspf 里加载的全局 LUX 工具对象。 --%>
    <script>
      (function () {
        <%-- 取搜索框、标签按钮和面板集合。标签点击：先把所有标签样式重置为灰底，再把当前标签设为主色；然后遍历面板，按 dataset.staffPanel 与 dataset.staffTab 是否相等切换 hidden 和 flex 类，实现两个面板互斥显示。 --%>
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

        <%-- 本地搜索函数：把输入转小写去空格；对每个面板里的每张 data-staff-card 卡片，判断 data-search 是否包含关键词（关键词为空则全部匹配），用 classList.toggle('hidden', !match) 控制显隐并统计可见数量。 --%>
        <%-- 如果某面板可见数量为 0，就把它的 data-staff-empty 占位块显示出来（去掉 hidden 加 flex），否则隐藏。输入框的 input 事件（每敲一个字）触发 applyFilter；注意初始时如果服务端列表本身为空，显示的是 JSP 里 c:if 输出的空状态，data-staff-empty 只在输入过滤后才切换。 --%>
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

        <%-- 刷新按钮点击直接 window.location.reload()，重新请求 /staff 让服务器重算清单和禁用原因。 --%>
        document.getElementById('staff-refresh').addEventListener('click', function () {
          window.location.reload();
        });

        const roomPicker = document.getElementById('staff-room');
        if (roomPicker) {
          const hint = document.getElementById('staff-room-hint');
          const actions = document.querySelectorAll('[data-room-set]');
          function refreshRoomControls() {
            const room = roomPicker.selectedOptions[0].dataset;
            const locked = room.source === 'ADMIN';
            const active = room.source === 'AUTO' && room.status !== 'AVAILABLE';
            actions.forEach(function (button) {
              button.disabled = locked || active || room.status === button.dataset.roomSet;
            });
            hint.textContent = locked ? LUX.t('staff.roomLocked') : (active ? LUX.t('staff.roomActive') : '');
          }
          roomPicker.addEventListener('change', refreshRoomControls);
          refreshRoomControls();
          actions.forEach(function (button) {
            button.addEventListener('click', async function () {
              roomPicker.disabled = true;
              actions.forEach(function (action) { action.disabled = true; });
              try {
                await LUX.api('PATCH', '/rooms/' + roomPicker.value + '/status', { status: button.dataset.roomSet });
                window.location.reload();
              } catch (e) {
                roomPicker.disabled = false;
                hint.textContent = LUX.t('staff.roomConflict');
              }
            });
          });
        }

        <%-- 入住/退房按钮共用这段逻辑：点击后先 disabled 防重复提交；从 data-next-status 取目标状态；await LUX.api('PUT', '/bookings/' + 订单号 + '/status', {status: next})。LUX.api 会带上 localStorage 里保存的 Bearer 访问令牌，实际请求地址是 /api/bookings/{id}/status。 --%>
        <%-- 服务端 BookingServlet.doPut 先校验必须是 ADMIN 或 STAFF，再交给 BookingService.updateBookingStatus：事务里锁订单和房间、按状态机校验（CONFIRMED 才能转 CHECKED_IN，CHECKED_IN 才能转 COMPLETED，非法流转返回 400）、刷新自动房态并保留管理员指定的状态。成功按 next 弹入住/退房成功提示，600 毫秒后 reload；失败恢复按钮并弹对应的失败提示（这里没展示后端具体 message，只用了固定文案）。 --%>
        <%-- 老师可能追问：按钮已经禁用了，为什么后端还要校验？——前端禁用只是体验，用户可以改请求或直接调接口；真正的状态机和日期校验必须在服务端 Service 里完成。 --%>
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

<%-- 先由 </c:otherwise>、</c:choose> 结束权限分支，再包含 footer.jspf 关闭 main 并输出页脚，最后 </body></html>。 --%>
<%@ include file="includes/footer.jspf" %>
</body>
</html>
