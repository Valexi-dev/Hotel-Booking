<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<div class="max-w-7xl mx-auto px-6 py-12 grid grid-cols-1 lg:grid-cols-3 gap-12 min-h-[80vh]">
  <div class="lg:col-span-2 flex flex-col gap-8">
    <!-- PROGRESS -->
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
        <!-- STEP 0 -->
        <div data-step="0" class="flex flex-col gap-6">
          <div>
            <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('book.step0Title')}</h3>
            <p class="text-xs text-gray-500 mt-1">${msg.t('book.step0Desc')}</p>
          </div>
          <div class="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div class="flex flex-col gap-1.5">
              <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('book.checkIn')}</label>
              <div class="flex items-center gap-2.5 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl">
                <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-calendar"/></svg>
                <input type="date" id="book-check-in" required min="${today}" value="${checkIn}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
              </div>
            </div>
            <div class="flex flex-col gap-1.5">
              <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('book.checkOut')}</label>
              <div class="flex items-center gap-2.5 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl">
                <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-calendar"/></svg>
                <input type="date" id="book-check-out" required min="${empty checkIn ? today : checkIn}" value="${checkOut}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
              </div>
            </div>
          </div>
        </div>

        <!-- STEP 1 -->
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
                <select id="book-guests" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none text-gray-800">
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

        <!-- STEP 2 -->
        <div data-step="2" class="hidden flex-col gap-6">
          <div>
            <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('book.step2Title')}</h3>
            <p class="text-xs text-gray-500 mt-1">${msg.t('book.step2Desc')}</p>
          </div>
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
        </div>

        <!-- STEP 3 -->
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
              <svg class="h-6 w-auto"><use href="#i-unionpay-mono"/></svg><span>${msg.t('book.unionPay')}</span>
            </button>
          </div>
        </div>

        <!-- STEP 4 -->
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

        <!-- STEP 5 -->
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

  <!-- SUMMARY -->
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
<script>
  (function () {
    const room = JSON.parse(document.getElementById('room-data').textContent);
    const checkIn = document.getElementById('book-check-in');
    const checkOut = document.getElementById('book-check-out');
    const guests = document.getElementById('book-guests');
    const promoInput = document.getElementById('promo-code');
    const payButton = document.getElementById('pay-button');
    const user = LUX.user();
    let step = 0;
    let days = 0;
    let total = 0;
    let discount = null;
    let promoCode = '';
    let paymentMethod = 'WeChat Pay';
    let processing = false;

    const methodMeta = {
      'WeChat Pay': { cls: 'bg-[#07C160] text-white', label: LUX.t('book.wechatPay'), icon: 'i-wechat', wallet: LUX.t('book.wechatPay'), qr: 'bg-emerald-50/60 border-emerald-100' },
      'Alipay': { cls: 'bg-[#1677FF] text-white', label: LUX.t('book.alipay'), icon: 'i-alipay', wallet: LUX.t('book.alipay'), qr: 'bg-blue-50/60 border-blue-100' },
      'UnionPay': { cls: 'bg-[#E21836] text-white', label: LUX.t('book.unionPay'), icon: 'i-unionpay-mono', wallet: LUX.t('book.unionPay'), qr: '' }
    };

    function money(value) {
      return '¥' + Number(value || 0).toFixed(2);
    }

    function calculate() {
      if (!checkIn.value || !checkOut.value) {
        days = 0;
      } else {
        const diff = new Date(checkOut.value).getTime() - new Date(checkIn.value).getTime();
        days = Math.ceil(diff / 86400000);
        if (days < 0) days = 0;
      }
      const base = Number(room.pricePerNight || 0) * days;
      total = discount ? base * (1 - Number(discount.discountPercentage) / 100) : base;
      document.getElementById('sum-days').textContent = days;
      document.getElementById('est-total').textContent = money(total);
      const count = Number(guests.value || 1);
      document.getElementById('sum-guests').textContent = count;
      document.getElementById('sum-guest-unit').textContent = LUX.t(count === 1 ? 'unit.guest' : 'unit.guests');
      if (discount) {
        document.getElementById('sum-discount-row').classList.remove('hidden');
        document.getElementById('sum-discount-row').classList.add('flex');
        document.getElementById('sum-discount-label').textContent = LUX.t('book.discount', { title: LUX.data(discount.title) });
        document.getElementById('sum-discount-pct').textContent = '-' + discount.discountPercentage + '%';
      }
      payButton.disabled = days <= 0;
      payButton.textContent = LUX.t('book.confirmPay', { amount: total.toFixed(2) });
    }

    let lastStep = 0;

    function renderStep() {
      const motion = step >= lastStep ? 'lux-step-next' : 'lux-step-prev';
      document.querySelectorAll('[data-step]').forEach(function (panel) {
        const active = Number(panel.dataset.step) === step;
        panel.classList.toggle('hidden', !active);
        panel.classList.remove('lux-step-next', 'lux-step-prev');
        if (active) {
          panel.classList.add('flex');
          void panel.offsetWidth;
          panel.classList.add(motion);
        } else {
          panel.classList.remove('flex');
        }
      });
      lastStep = step;
      document.querySelectorAll('[data-progress]').forEach(function (item) {
        const index = Number(item.dataset.progress);
        const circle = item.querySelector('span');
        const label = item.querySelectorAll('span')[1];
        const active = step >= index;
        circle.className = 'w-6 h-6 flex items-center justify-center rounded-full font-bold border ' +
          (active ? 'bg-primary border-primary text-white' : 'border-gray-200 text-gray-400');
        label.className = 'font-bold ' + (active ? 'text-primary' : 'text-gray-400');
      });
      document.getElementById('wizard-back').disabled = step === 0;
      document.getElementById('wizard-actions').classList.toggle('hidden', step === 5);
      document.getElementById('wizard-next').classList.toggle('hidden', step >= 4);
      if (step === 4) updatePaymentPanel();
    }

    function updatePaymentPanel() {
      const meta = methodMeta[paymentMethod];
      const badge = document.getElementById('pay-method-badge');
      badge.className = 'px-4 py-3 rounded-xl flex items-center justify-center gap-2 font-bold text-sm ' + meta.cls;
      badge.innerHTML = '<svg class="w-6 h-6"><use href="#' + meta.icon + '"/></svg><span>' + LUX.escape(meta.label) + '</span>';
      const unionFields = document.getElementById('unionpay-fields');
      const qrPanel = document.getElementById('qr-panel');
      const isUnion = paymentMethod === 'UnionPay';
      unionFields.classList.toggle('hidden', !isUnion);
      unionFields.classList.toggle('flex', isUnion);
      qrPanel.classList.toggle('hidden', isUnion);
      document.getElementById('card-name').required = isUnion;
      document.getElementById('card-number').required = isUnion;
      document.getElementById('card-expiry').required = isUnion;
      document.getElementById('card-cvv').required = isUnion;
      if (!isUnion) {
        qrPanel.className = 'p-6 rounded-2xl border flex flex-col items-center gap-3 text-center ' + meta.qr;
        document.getElementById('qr-label').textContent = LUX.t('book.scanToPay', { wallet: meta.wallet });
      }
    }

    document.querySelectorAll('[data-method]').forEach(function (button) {
      button.addEventListener('click', function () {
        paymentMethod = button.dataset.method;
        document.querySelectorAll('[data-method]').forEach(function (other) {
          other.classList.remove('ring-2', 'ring-offset-2', 'ring-primary/40', 'opacity-80');
          other.classList.add('opacity-80');
        });
        button.classList.remove('opacity-80');
        button.classList.add('ring-2', 'ring-offset-2', 'ring-primary/40');
      });
    });

    document.getElementById('wizard-next').addEventListener('click', function () {
      if (step === 0 && (!checkIn.value || !checkOut.value || days <= 0)) {
        LUX.toast(LUX.t('book.verifyDatesError'), 'error');
        return;
      }
      step = Math.min(step + 1, 5);
      renderStep();
    });

    document.getElementById('wizard-back').addEventListener('click', function () {
      step = Math.max(step - 1, 0);
      renderStep();
    });

    checkIn.addEventListener('change', function () {
      checkOut.min = checkIn.value || '${today}';
      calculate();
    });
    checkOut.addEventListener('change', calculate);
    guests.addEventListener('change', calculate);

    document.getElementById('promo-form').addEventListener('submit', async function (event) {
      event.preventDefault();
      promoCode = promoInput.value.trim().toUpperCase();
      if (!promoCode) return;
      try {
        discount = await LUX.api('GET', '/promotions/verify/' + encodeURIComponent(promoCode));
        const box = document.getElementById('promo-applied');
        box.classList.remove('hidden');
        box.classList.add('flex');
        document.getElementById('promo-applied-title').textContent = LUX.t('book.promoAppliedTitle', { title: LUX.data(discount.title) });
        document.getElementById('promo-applied-off').textContent = LUX.t('book.off', { pct: discount.discountPercentage });
        LUX.toast(LUX.t('book.promoApplied', { pct: discount.discountPercentage }), 'success');
      } catch (e) {
        discount = null;
        promoCode = '';
        document.getElementById('promo-applied').classList.add('hidden');
        LUX.toast(e.message || LUX.t('book.promoInvalid'), 'error');
      }
      calculate();
    });

    document.getElementById('card-number').addEventListener('input', function (event) {
      let value = event.target.value.replace(/\s+/g, '').replace(/[^0-9]/gi, '');
      if (value.length > 16) value = value.substring(0, 16);
      const formatted = value.match(/.{1,4}/g);
      event.target.value = formatted ? formatted.join(' ') : value;
    });

    document.getElementById('card-expiry').addEventListener('input', function (event) {
      let value = event.target.value.replace(/\D/g, '');
      if (value.length > 4) value = value.substring(0, 4);
      event.target.value = value.length > 2 ? value.substring(0, 2) + '/' + value.substring(2) : value;
    });

    document.getElementById('payment-form').addEventListener('submit', async function (event) {
      event.preventDefault();
      if (processing) return;
      processing = true;
      payButton.disabled = true;
      payButton.textContent = LUX.t('book.processing');
      try {
        const booking = await LUX.api('POST', '/bookings', {
          userId: user.userId,
          roomId: room.roomId,
          checkInDate: checkIn.value,
          checkOutDate: checkOut.value,
          guestCount: Number(guests.value),
          promoCode: discount ? promoCode : null
        });
        const payment = await LUX.api('POST', '/payments', {
          bookingId: booking.bookingId,
          amount: total,
          paymentMethod: paymentMethod,
          cardNumber: paymentMethod === 'UnionPay' ? document.getElementById('card-number').value : 'SIMULATED-QR',
          cvv: paymentMethod === 'UnionPay' ? document.getElementById('card-cvv').value : '000',
          expiryDate: paymentMethod === 'UnionPay' ? document.getElementById('card-expiry').value : ''
        });
        const confirmed = Object.assign({}, booking, payment);
        document.getElementById('invoice-ref').textContent = confirmed.transactionId || '';
        const guestName = confirmed.userFirstName
          ? (LUX.lang === 'zh' ? (confirmed.userLastName || '') + ' ' + confirmed.userFirstName : confirmed.userFirstName + ' ' + (confirmed.userLastName || ''))
          : (confirmed.userName || '');
        document.getElementById('invoice-guest').textContent = guestName;
        document.getElementById('invoice-email').textContent = confirmed.userEmail || (user ? user.email : '');
        document.getElementById('invoice-dates').textContent = checkIn.value + ' to ' + checkOut.value;
        document.getElementById('invoice-nights').textContent = LUX.t('book.nightsStay', { nights: days });
        document.getElementById('invoice-total').textContent = money(total);
        step = 5;
        renderStep();
        LUX.toast(LUX.t('book.paymentSuccess'), 'success');
      } catch (e) {
        LUX.toast(e.message || LUX.t('book.transactionFailed'), 'error');
        processing = false;
        payButton.disabled = days <= 0;
        calculate();
      }
    });

    document.getElementById('invoice-print').addEventListener('click', function () { window.print(); });

    // Language switching reloads the page; expose the wizard state so app.js can
    // snapshot it before navigation and restore the same step/fields afterwards.
    window.LUX_WIZARD_STATE = function () {
      return {
        step: step,
        discount: discount,
        promoCode: promoCode,
        promoInput: promoInput.value,
        paymentMethod: paymentMethod,
        checkIn: checkIn.value,
        checkOut: checkOut.value,
        guests: guests.value,
        notes: document.getElementById('book-notes').value
      };
    };

    window.LUX_WIZARD_RESTORE = function (state) {
      if (!state) return;
      step = Math.max(0, Math.min(5, Number(state.step) || 0));
      discount = state.discount || null;
      promoCode = state.promoCode || '';
      paymentMethod = state.paymentMethod || 'WeChat Pay';
      if (state.checkIn) checkIn.value = state.checkIn;
      if (state.checkOut) checkOut.value = state.checkOut;
      if (state.guests) guests.value = state.guests;
      if (state.notes) document.getElementById('book-notes').value = state.notes;
      if (state.promoInput) promoInput.value = state.promoInput;
      if (discount) {
        const box = document.getElementById('promo-applied');
        box.classList.remove('hidden');
        box.classList.add('flex');
        document.getElementById('promo-applied-title').textContent =
          LUX.t('book.promoAppliedTitle', { title: LUX.data(discount.title) });
        document.getElementById('promo-applied-off').textContent =
          LUX.t('book.off', { pct: discount.discountPercentage });
      }
      document.querySelectorAll('[data-method]').forEach(function (other) {
        const active = other.dataset.method === paymentMethod;
        other.classList.toggle('opacity-80', !active);
        other.classList.toggle('ring-2', active);
        other.classList.toggle('ring-offset-2', active);
        other.classList.toggle('ring-primary/40', active);
      });
      calculate();
      lastStep = step;
      renderStep();
    };

    calculate();
    renderStep();
  })();
</script>

<%@ include file="includes/footer.jspf" %>
</body>
</html>
