<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<div id="booking-wizard" class="max-w-7xl mx-auto px-6 py-12 grid grid-cols-1 lg:grid-cols-3 gap-12 min-h-[80vh]"
     data-today="${today}"
     data-booking-id="${empty bookingId ? '' : bookingId}"
     data-booking-total="${empty bookingTotal ? '' : bookingTotal}"
     data-booking-expired="${bookingExpired ? 'true' : 'false'}">
  <div class="lg:col-span-2 flex flex-col gap-8">
    <!-- 步骤进度条：wizardSteps 是服务端传入的 6 个 i18n key，按顺序渲染 -->
    <div id="wizard-progress" class="flex justify-between items-center bg-white p-6 rounded-2xl border border-gray-100 shadow-sm overflow-x-auto gap-4">
      <c:forEach var="stepLabel" items="${wizardSteps}" varStatus="s">
        <div class="flex items-center gap-2 text-xs shrink-0" data-progress="${s.index}">
          <span class="w-6 h-6 flex items-center justify-center rounded-full font-bold border ${s.index == 0 ? 'bg-primary border-primary text-white' : 'border-gray-200 text-gray-400'}">${s.index + 1}</span>
          <span class="font-bold ${s.index == 0 ? 'text-primary' : 'text-gray-400'}">${msg.t(stepLabel)}</span>
        </div>
      </c:forEach>
    </div>

    <div class="bg-white p-8 rounded-3xl border border-gray-100 shadow-xl flex-1 flex flex-col justify-between min-h-[400px]">
      <div>
        <!-- 第 1 步（data-step=0）核验入住/离店日期；续付已有订单时日期由服务端锁定并禁用 -->
        <div data-step="0" class="flex flex-col gap-6">
          <div>
            <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('book.step0Title')}</h3>
            <p class="text-xs text-gray-500 mt-1">${msg.t('book.step0Desc')}</p>
          </div>
          <c:if test="${not empty bookingId}">
            <div class="p-4 rounded-xl bg-amber-50 border border-amber-100 text-[11px] font-semibold text-amber-700 leading-relaxed">
              ${msg.fmt('book.resumeBanner', bookingId)}
            </div>
          </c:if>
          <c:if test="${bookingExpired}">
            <div class="p-4 rounded-xl bg-red-50 border border-red-100 text-[11px] font-semibold text-red-600 leading-relaxed">
              ${msg.t('book.expiredNotice')}
            </div>
          </c:if>
          <div class="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div class="flex flex-col gap-1.5">
              <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('book.checkIn')}</label>
              <div class="flex items-center gap-2.5 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl">
                <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-calendar"/></svg>
                <input type="date" id="book-check-in" required min="${today}" value="${checkIn}" ${not empty bookingId ? 'disabled' : ''} class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none disabled:text-gray-500" />
              </div>
            </div>
            <div class="flex flex-col gap-1.5">
              <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('book.checkOut')}</label>
              <div class="flex items-center gap-2.5 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl">
                <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-calendar"/></svg>
                <input type="date" id="book-check-out" required min="${empty checkIn ? today : checkIn}" value="${checkOut}" ${not empty bookingId ? 'disabled' : ''} class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none disabled:text-gray-500" />
              </div>
            </div>
          </div>
        </div>

        <!-- 第 2 步（data-step=1）住客人数与特殊需求备注；人数上限取房型的 capacity -->
        <div data-step="1" class="hidden flex-col gap-6">
          <div>
            <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('book.step1Title')}</h3>
            <p class="text-xs text-gray-500 mt-1">${msg.t('book.step1Desc')}</p>
          </div>
          <div class="flex flex-col gap-5">
            <div class="flex flex-col gap-1.5">
              <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('book.guestCount')}</label>
              <div class="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl">
                <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-user"/></svg>
                <select id="book-guests" ${not empty bookingId ? 'disabled' : ''} class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none text-gray-800 disabled:text-gray-500">
                  <c:forEach begin="1" end="${room.capacity}" var="n">
                    <option value="${n}" ${n == guests ? 'selected' : ''}>${n} ${msg.t(n == 1 ? 'unit.guest' : 'unit.guests')}</option>
                  </c:forEach>
                </select>
              </div>
            </div>
            <div class="flex flex-col gap-1.5">
              <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('book.notes')}</label>
              <textarea id="book-notes" rows="4" placeholder="${msg.t('book.notesPlaceholder')}" class="w-full p-4 bg-gray-50 border border-gray-100 rounded-xl text-xs focus:outline-none focus:border-primary focus:bg-white resize-none"></textarea>
            </div>
          </div>
        </div>

        <!-- 第 3 步（data-step=2）优惠码；续付已有订单时不提供输入框，直接展示锁定提示 -->
        <div data-step="2" class="hidden flex-col gap-6">
          <div>
            <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('book.step2Title')}</h3>
            <p class="text-xs text-gray-500 mt-1">${msg.t('book.step2Desc')}</p>
          </div>
          <c:choose>
            <c:when test="${not empty bookingId}">
              <div class="p-4 rounded-xl bg-primary/5 border border-primary/20 text-xs font-bold text-primary">
                ${msg.t('book.resumePromoLocked')}
              </div>
            </c:when>
            <c:otherwise>
              <form id="promo-form" class="flex gap-4 items-center">
                <div class="flex-1 flex items-center gap-2.5 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl">
                  <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-tag"/></svg>
                  <input type="text" id="promo-code" placeholder="${msg.t('book.promoPlaceholder')}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
                </div>
                <button type="submit" class="px-6 py-3.5 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold transition">${msg.t('book.apply')}</button>
              </form>
              <div id="promo-applied" class="hidden p-4 rounded-xl bg-primary/5 border border-primary/20 text-xs font-bold text-primary items-center justify-between">
                <span id="promo-applied-title"></span>
                <span id="promo-applied-off"></span>
              </div>
            </c:otherwise>
          </c:choose>
        </div>

        <!-- 第 4 步（data-step=3）选择支付方式：微信支付 / 支付宝 / 银联，选中态由脚本切换 -->
        <div data-step="3" class="hidden flex-col gap-6">
          <div>
            <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('book.step3Title')}</h3>
            <p class="text-xs text-gray-500 mt-1">${msg.t('book.step3Desc')}</p>
          </div>
          <div class="flex flex-col gap-3">
            <button type="button" data-method="WeChat Pay" data-class="bg-[#07C160] text-white" data-label="${msg.t('book.wechatPay')}" data-icon="i-wechat"
                    class="w-full px-4 py-3.5 rounded-xl flex items-center justify-center gap-2 font-bold text-sm transition bg-[#07C160] text-white ring-2 ring-offset-2 ring-primary/40">
              <svg class="w-6 h-6"><use href="#i-wechat"/></svg><span>${msg.t('book.wechatPay')}</span>
            </button>
            <button type="button" data-method="Alipay" data-class="bg-[#1677FF] text-white" data-label="${msg.t('book.alipay')}" data-icon="i-alipay"
                    class="w-full px-4 py-3.5 rounded-xl flex items-center justify-center gap-2 font-bold text-sm transition bg-[#1677FF] text-white opacity-80 hover:opacity-100">
              <svg class="w-6 h-6"><use href="#i-alipay"/></svg><span>${msg.t('book.alipay')}</span>
            </button>
            <button type="button" data-method="UnionPay" data-class="bg-[#E21836] text-white" data-label="${msg.t('book.unionPay')}" data-icon="i-unionpay-mono"
                    class="w-full px-4 py-3.5 rounded-xl flex items-center justify-center gap-2 font-bold text-sm transition bg-[#E21836] text-white opacity-80 hover:opacity-100">
              <svg class="h-6 w-auto" viewBox="0 0 256 160"><use href="#i-unionpay-mono"/></svg><span>${msg.t('book.unionPay')}</span>
            </button>
          </div>
        </div>

        <!-- 第 5 步（data-step=4）支付表单：银联卡字段与扫码面板按所选支付方式显隐 -->
        <div data-step="4" class="hidden flex-col gap-6">
          <form id="payment-form" class="flex flex-col gap-6">
            <div>
              <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('book.stepPayTitle')}</h3>
              <p class="text-xs text-gray-500 mt-1">${msg.t('book.stepPayDesc')}</p>
            </div>

            <div id="pay-method-badge" class="px-4 py-3 rounded-xl flex items-center justify-center gap-2 font-bold text-sm bg-[#07C160] text-white">
              <svg class="w-6 h-6"><use href="#i-wechat"/></svg><span>${msg.t('book.wechatPay')}</span>
            </div>

            <div id="unionpay-fields" class="hidden flex-col gap-4">
              <div class="flex flex-col gap-1.5">
                <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('book.cardholder')}</label>
                <input type="text" id="card-name" value="${fn:escapeXml(msg.name(viewUser.firstName, viewUser.lastName))}" class="px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl text-xs focus:outline-none focus:bg-white" />
              </div>
              <div class="flex flex-col gap-1.5">
                <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('book.unionPayCard')}</label>
                <div class="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl">
                  <svg class="icon w-4 h-4 text-gray-400 shrink-0"><use href="#i-credit-card"/></svg>
                  <input type="text" id="card-number" placeholder="6222 0000 0000 0000" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
                </div>
              </div>
              <div class="grid grid-cols-2 gap-4">
                <div class="flex flex-col gap-1.5">
                  <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('book.expiry')}</label>
                  <input type="text" id="card-expiry" placeholder="MM/YY" class="px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl text-xs focus:outline-none focus:bg-white text-center" />
                </div>
                <div class="flex flex-col gap-1.5">
                  <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('book.cvv')}</label>
                  <input type="password" id="card-cvv" placeholder="123" maxlength="3" class="px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl text-xs focus:outline-none focus:bg-white text-center" />
                </div>
              </div>
            </div>

            <div id="qr-panel" class="p-6 rounded-2xl border flex flex-col items-center gap-3 text-center bg-emerald-50/60 border-emerald-100">
              <svg class="icon w-28 h-28 text-gray-800"><use href="#i-qr-code"/></svg>
              <span id="qr-label" class="text-xs font-bold text-gray-800">${msg.fmt('book.scanToPay', msg.t('book.wechatPay'))}</span>
            </div>

            <button type="submit" id="pay-button" disabled class="w-full py-3.5 bg-secondary hover:bg-secondary-dark text-white text-xs font-bold rounded-xl transition shadow-md hover:shadow-lg mt-2 flex items-center justify-center gap-2">
              ${msg.t('book.processing')}
            </button>
          </form>
        </div>

        <!-- 第 6 步（data-step=5）预订完成与发票：单号、总价等由 booking-wizard.js 支付成功后回填 -->
        <div data-step="5" class="hidden flex-col gap-6 items-center text-center">
          <div class="w-16 h-16 bg-primary/10 rounded-full flex items-center justify-center text-primary"><svg class="icon w-10 h-10"><use href="#i-check-circle"/></svg></div>
          <div>
            <h3 class="font-serif text-3xl font-bold text-gray-900">${msg.t('book.confirmedTitle')}</h3>
            <p class="text-xs text-gray-400 mt-1">${msg.t('book.confirmedDesc')}</p>
          </div>

          <div class="w-full border border-gray-200 rounded-3xl p-6 text-left text-xs bg-gray-50 flex flex-col gap-4 mt-2">
            <div class="flex justify-between items-center pb-4 border-b border-gray-200">
              <div>
                <span class="font-serif font-bold text-gray-800 text-sm"><c:out value="${msg.hotelField(room, 'hotelName')}" /></span>
                <span class="block text-[9px] text-gray-400">${msg.fmt('book.roomNumber', room.roomNumber, msg.data(room.categoryName))}</span>
              </div>
              <div class="text-right">
                <span class="font-bold text-gray-700">${msg.t('book.receiptRef')}</span>
                <span id="invoice-ref" class="block font-mono text-[10px] text-gray-500"></span>
              </div>
            </div>

            <div class="grid grid-cols-2 gap-4 text-[11px]">
              <div>
                <span class="block text-gray-400 font-bold uppercase text-[9px]">${msg.t('book.guestDetails')}</span>
                <span id="invoice-guest" class="font-semibold"></span>
                <span id="invoice-email" class="block text-gray-500"></span>
              </div>
              <div>
                <span class="block text-gray-400 font-bold uppercase text-[9px]">${msg.t('book.resDates')}</span>
                <span id="invoice-dates" class="font-semibold"></span>
                <span id="invoice-nights" class="block text-gray-500"></span>
              </div>
            </div>

            <div class="border-t border-gray-200 pt-4 flex justify-between items-center text-sm font-bold text-primary">
              <span>${msg.t('book.totalSettled')}</span>
              <span id="invoice-total">¥0.00</span>
            </div>
          </div>

          <div class="flex gap-4 mt-4 w-full">
            <button type="button" id="invoice-print" class="flex-1 py-3 border border-gray-200 hover:bg-gray-50 text-gray-700 text-xs font-bold rounded-xl transition">${msg.t('book.print')}</button>
            <a href="${ctx}/dashboard" class="flex-1 py-3 bg-primary hover:bg-primary-dark text-white text-xs font-bold rounded-xl transition text-center">${msg.t('book.goDashboard')}</a>
          </div>
        </div>
      </div>

      <div id="wizard-actions" class="flex justify-between items-center border-t border-gray-50 pt-6 mt-8">
        <button type="button" id="wizard-back" disabled class="px-5 py-2.5 border border-gray-200 disabled:opacity-30 hover:bg-gray-50 text-gray-600 text-xs font-bold rounded-full transition flex items-center gap-1.5">
          <svg class="icon w-3.5 h-3.5"><use href="#i-arrow-left"/></svg>
          <span>${msg.t('book.back')}</span>
        </button>
        <button type="button" id="wizard-next" class="px-6 py-2.5 bg-primary hover:bg-primary-dark text-white text-xs font-bold rounded-full transition flex items-center gap-1.5 shadow-sm">
          <span>${msg.t('book.continue')}</span>
          <svg class="icon w-3.5 h-3.5"><use href="#i-arrow-right"/></svg>
        </button>
      </div>
    </div>
  </div>

  <!-- 右侧费用速览：房型、晚数、人数、折扣与预估总价，随向导输入实时更新 -->
  <div class="lg:col-span-1">
    <div class="sticky top-24 bg-white border border-gray-100 rounded-3xl p-6 shadow-xl flex flex-col gap-6">
      <h4 class="font-serif text-lg font-bold text-gray-900 border-b border-gray-100 pb-3">${msg.t('book.summary')}</h4>

      <div class="flex gap-3 items-center">
        <c:set var="roomImage" value="${empty room.image ? 'https://images.unsplash.com/photo-1596394516093-501ba68a0ba6?auto=format&fit=crop&w=200&q=75' : room.image}" />
        <img src="${fn:escapeXml(msg.img(roomImage))}" alt="${fn:escapeXml(room.roomNumber)}" loading="lazy" decoding="async" class="w-16 h-16 object-cover rounded-2xl" />
        <div>
          <span class="block font-bold text-gray-800 text-xs leading-snug"><c:out value="${msg.hotelField(room, 'hotelName')}" /></span>
          <span class="text-[10px] text-gray-400">${msg.fmt('book.suite', room.roomNumber, msg.data(room.categoryName))}</span>
        </div>
      </div>

      <div class="flex flex-col gap-3 text-xs text-gray-600 border-t border-b border-gray-100 py-4">
        <div class="flex justify-between">
          <span>${msg.t('book.ratePerNight')}</span>
          <span class="font-bold text-gray-800">¥${room.pricePerNight}</span>
        </div>
        <div class="flex justify-between">
          <span>${msg.t('book.stayDuration')}</span>
          <span class="font-bold text-gray-800"><span id="sum-days">0</span> ${msg.t('unit.nights')}</span>
        </div>
        <div class="flex justify-between">
          <span>${msg.t('book.guestCountLabel')}</span>
          <span class="font-bold text-gray-800"><span id="sum-guests">${guests}</span> <span id="sum-guest-unit">${msg.t(guests == 1 ? 'unit.guest' : 'unit.guests')}</span></span>
        </div>
        <div id="sum-discount-row" class="hidden justify-between text-primary font-bold">
          <span id="sum-discount-label"></span>
          <span id="sum-discount-pct"></span>
        </div>
      </div>

      <div class="flex justify-between items-center text-sm font-bold text-primary">
        <span>${msg.t('book.estimated')}</span>
        <span id="est-total" class="text-lg">¥0.00</span>
      </div>

      <div class="p-3 bg-gray-50 rounded-2xl text-[9px] text-gray-400 flex items-center gap-2 border border-gray-100">
        <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-shield"/></svg>
        <span>${msg.t('book.security')}</span>
      </div>
    </div>
  </div>
</div>

<script type="application/json" id="room-data">${msg.json(room)}</script>
<script src="${ctx}/assets/js/booking-wizard.js"></script>

<%@ include file="includes/footer.jspf" %>
</body>
</html>
