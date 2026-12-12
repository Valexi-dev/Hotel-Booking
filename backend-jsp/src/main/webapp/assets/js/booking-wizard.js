/**
 * 预订向导前端逻辑（6 步：核验日期 → 住客信息 → 优惠码 → 支付方式 → 支付 → 完成）。
 *
 * 服务端通过 `#room-data` 的 JSON 提供房间信息，通过 `#booking-wizard` 上的
 * data-* 属性提供当天日期，以及「继续支付已有订单」所需的订单号、锁定金额、
 * 是否过期；本文件负责步骤切换、金额计算、优惠校验、模拟支付和收据回显。
 *
 * 续付场景（URL 带 bookingId）不会重新下单：页面直接复用该订单号，只调用
 * 一次 /payments，支付失败后可以原地重试，不会重复创建订单。
 */
(function () {
  'use strict';

  const root = document.getElementById('booking-wizard');
  const roomNode = document.getElementById('room-data');
  if (!root || !roomNode) {
    return;
  }

  const room = JSON.parse(roomNode.textContent);
  const dataset = root.dataset;
  const today = dataset.today || '';
  const checkIn = document.getElementById('book-check-in');
  const checkOut = document.getElementById('book-check-out');
  const guests = document.getElementById('book-guests');
  // 续付已有订单时服务端不渲染优惠码表单，这里可能为 null
  const promoInput = document.getElementById('promo-code');
  const payButton = document.getElementById('pay-button');
  const user = LUX.user();
  // bookingId 存在表示「我的订单 → 立即支付」跳转过来，复用原订单而不是新建
  const resumeBookingId = dataset.bookingId ? Number(dataset.bookingId) : null;
  const resumeExpired = dataset.bookingExpired === 'true';
  let lockedTotal = dataset.bookingTotal ? Number(dataset.bookingTotal) : null;
  let pendingBooking = resumeBookingId ? { bookingId: resumeBookingId } : null;
  let step = 0;
  let days = 0;
  let total = 0;
  let discount = null;
  let promoCode = '';
  let paymentMethod = 'WeChat Pay';
  let processing = false;

  // 三种支付方式的徽标样式、图标与扫码面板配色
  const methodMeta = {
    'WeChat Pay': { cls: 'bg-[#07C160] text-white', label: LUX.t('book.wechatPay'), icon: 'i-wechat', wallet: LUX.t('book.wechatPay'), qr: 'bg-emerald-50/60 border-emerald-100' },
    'Alipay': { cls: 'bg-[#1677FF] text-white', label: LUX.t('book.alipay'), icon: 'i-alipay', wallet: LUX.t('book.alipay'), qr: 'bg-blue-50/60 border-blue-100' },
    'UnionPay': { cls: 'bg-[#E21836] text-white', label: LUX.t('book.unionPay'), icon: 'i-unionpay-mono', wallet: LUX.t('book.unionPay'), qr: '' }
  };

  function money(value) {
    return '¥' + Number(value || 0).toFixed(2);
  }

  // 晚数按「离店日 - 入住日」计算；续付时总价必须用服务端锁定的金额，不能重算
  function calculate() {
    if (!checkIn.value || !checkOut.value) {
      days = 0;
    } else {
      const diff = new Date(checkOut.value).getTime() - new Date(checkIn.value).getTime();
      days = Math.ceil(diff / 86400000);
      if (days < 0) days = 0;
    }
    const base = Number(room.pricePerNight || 0) * days;
    // 待付款订单保留服务端算好的折后金额，避免优惠信息丢失后金额变小
    total = lockedTotal != null ? Number(lockedTotal) : (discount ? base * (1 - Number(discount.discountPercentage) / 100) : base);
    document.getElementById('sum-days').textContent = days;
    document.getElementById('est-total').textContent = money(total);
    const count = Number(guests.value || 1);
    document.getElementById('sum-guests').textContent = count;
    document.getElementById('sum-guest-unit').textContent = LUX.t(count === 1 ? 'unit.guest' : 'unit.guests');
    const discountRow = document.getElementById('sum-discount-row');
    if (discountRow) {
      if (discount) {
        discountRow.classList.remove('hidden');
        discountRow.classList.add('flex');
        document.getElementById('sum-discount-label').textContent = LUX.t('book.discount', { title: LUX.data(discount.title) });
        document.getElementById('sum-discount-pct').textContent = '-' + discount.discountPercentage + '%';
      } else {
        discountRow.classList.add('hidden');
        discountRow.classList.remove('flex');
      }
    }
    // 订单已过期时禁止支付，只能回订单列表重新下单
    payButton.disabled = days <= 0 || resumeExpired;
    payButton.textContent = LUX.t('book.confirmPay', { amount: total.toFixed(2) });
  }

  // 续付时锁定日期、人数和优惠码，保证提交的订单与库中那笔完全一致
  function lockOrderInputs() {
    checkIn.disabled = true;
    checkOut.disabled = true;
    guests.disabled = true;
    if (promoInput) {
      promoInput.disabled = true;
      const promoButton = promoInput.form ? promoInput.form.querySelector('button[type="submit"]') : null;
      if (promoButton) promoButton.disabled = true;
    }
  }

  if (pendingBooking) {
    lockOrderInputs();
  }

  let lastStep = 0;

  // 切换步骤面板：按前进/后退方向播放对应动画，并同步顶部进度条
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

  // 支付方式面板：微信/支付宝显示扫码区，银联显示银行卡表单并同步 required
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
    // 第一步必须选好有效日期才能继续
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
    checkOut.min = checkIn.value || today;
    calculate();
  });
  checkOut.addEventListener('change', calculate);
  guests.addEventListener('change', calculate);

  // 续付时服务端不渲染优惠码表单，这里必须判断存在再绑定，否则初始化会中断
  const promoForm = document.getElementById('promo-form');
  if (promoForm) {
    promoForm.addEventListener('submit', async function (event) {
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
  }

  // 卡号每 4 位插入空格，最多 16 位
  document.getElementById('card-number').addEventListener('input', function (event) {
    let value = event.target.value.replace(/\s+/g, '').replace(/[^0-9]/gi, '');
    if (value.length > 16) value = value.substring(0, 16);
    const formatted = value.match(/.{1,4}/g);
    event.target.value = formatted ? formatted.join(' ') : value;
  });

  // 有效期自动补成 MM/YY
  document.getElementById('card-expiry').addEventListener('input', function (event) {
    let value = event.target.value.replace(/\D/g, '');
    if (value.length > 4) value = value.substring(0, 4);
    event.target.value = value.length > 2 ? value.substring(0, 2) + '/' + value.substring(2) : value;
  });

  /**
   * 提交支付。
   * 1) 新单：先创建订单并记住 pendingBooking，成功后把 bookingId 写回地址栏；
   * 2) 续付/重试：直接使用 pendingBooking，绝不再次创建订单；
   * 3) 服务端金额与用户确认金额不一致时先提示，要求重新确认后再扣款。
   */
  document.getElementById('payment-form').addEventListener('submit', async function (event) {
    event.preventDefault();
    if (processing) return;
    processing = true;
    payButton.disabled = true;
    payButton.textContent = LUX.t('book.processing');
    try {
      if (!pendingBooking) {
        const confirmedAmount = Number(Number(total).toFixed(2));
        let booking;
        try {
          booking = await LUX.api('POST', '/bookings', {
            userId: user.userId,
            roomId: room.roomId,
            checkInDate: checkIn.value,
            checkOutDate: checkOut.value,
            guestCount: Number(guests.value),
            promoCode: discount ? promoCode : null
          });
        } catch (createError) {
          // 下单失败时不要猜测已有订单：另一笔待付款订单的人数或折后价可能不同，
          // 交由用户到订单页自行选择要支付的那一笔。
          processing = false;
          payButton.disabled = days <= 0 || resumeExpired;
          calculate();
          LUX.toast(LUX.t('book.createFailedUseOrders'), 'error');
          return;
        }
        pendingBooking = booking;
        const serverTotal = booking.totalAmount != null ? Number(booking.totalAmount) : confirmedAmount;
        lockedTotal = serverTotal;
        total = serverTotal;
        lockOrderInputs();
        document.getElementById('est-total').textContent = money(total);
        try {
          const url = new URL(window.location.href);
          url.search = '';
          url.searchParams.set('bookingId', pendingBooking.bookingId);
          window.history.replaceState({}, '', url);
        } catch (e) {
          // 地址栏同步仅用于刷新后继续支付，失败可忽略
        }
        if (Math.abs(serverTotal - confirmedAmount) > 0.005) {
          // 以服务端金额为准；与用户确认的金额不同必须重新确认，不能静默扣款
          processing = false;
          payButton.disabled = days <= 0 || resumeExpired;
          payButton.textContent = LUX.t('book.confirmPay', { amount: total.toFixed(2) });
          LUX.toast(LUX.t('book.amountChangedConfirm'), 'error');
          return;
        }
        payButton.disabled = true;
        payButton.textContent = LUX.t('book.processing');
      }
      const payment = await LUX.api('POST', '/payments', {
        bookingId: pendingBooking.bookingId,
        amount: Number(Number(total).toFixed(2)),
        paymentMethod: paymentMethod,
        cardNumber: paymentMethod === 'UnionPay' ? document.getElementById('card-number').value : 'SIMULATED-QR',
        cvv: paymentMethod === 'UnionPay' ? document.getElementById('card-cvv').value : '000',
        expiryDate: paymentMethod === 'UnionPay' ? document.getElementById('card-expiry').value : ''
      });
      const confirmed = Object.assign({}, pendingBooking, payment);
      document.getElementById('invoice-ref').textContent = confirmed.transactionId || '';
      const guestName = confirmed.userFirstName
        ? (LUX.lang === 'zh' ? (confirmed.userLastName || '') + ' ' + confirmed.userFirstName : confirmed.userFirstName + ' ' + (confirmed.userLastName || ''))
        : (confirmed.userName || (user ? (LUX.lang === 'zh'
          ? (user.lastName || '') + ' ' + (user.firstName || '')
          : (user.firstName || '') + ' ' + (user.lastName || '')) : ''));
      document.getElementById('invoice-guest').textContent = guestName;
      document.getElementById('invoice-email').textContent = confirmed.userEmail || (user ? user.email : '');
      document.getElementById('invoice-dates').textContent = checkIn.value + ' to ' + checkOut.value;
      document.getElementById('invoice-nights').textContent = LUX.t('book.nightsStay', { nights: days });
      document.getElementById('invoice-total').textContent = money(total);
      step = 5;
      renderStep();
      LUX.toast(LUX.t('book.paymentSuccess'), 'success');
    } catch (e) {
      // 支付失败保持 pendingBooking，用户可在原页面再次点击支付重试
      LUX.toast(e.message || LUX.t('book.transactionFailed'), 'error');
      processing = false;
      payButton.disabled = days <= 0;
      calculate();
    }
  });

  document.getElementById('invoice-print').addEventListener('click', function () { window.print(); });

  // 语言切换会整页刷新：先把向导状态交给 app.js 快照，刷新后恢复同一步骤与输入
  window.LUX_WIZARD_STATE = function () {
    return {
      step: step,
      discount: discount,
      promoCode: promoCode,
      promoInput: promoInput ? promoInput.value : '',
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
    // 已锁定的待付款订单保留服务端原值，不能让快照覆盖日期与人数
    if (!pendingBooking) {
      if (state.checkIn) checkIn.value = state.checkIn;
      if (state.checkOut) checkOut.value = state.checkOut;
      if (state.guests) guests.value = state.guests;
    }
    if (state.notes) document.getElementById('book-notes').value = state.notes;
    if (promoInput && state.promoInput) promoInput.value = state.promoInput;
    const promoBox = document.getElementById('promo-applied');
    if (discount && promoBox) {
      promoBox.classList.remove('hidden');
      promoBox.classList.add('flex');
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
