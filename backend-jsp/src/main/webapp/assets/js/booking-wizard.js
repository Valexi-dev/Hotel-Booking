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
// 【文件导读】booking-wizard.js 是预订页（页面地址 GET /book，由 ViewServlet.book() 转发到 book.jsp）专用的浏览器端脚本，在 book.jsp 末尾用 script 标签引入；页面打开时 DOM 已经渲染完，脚本立刻执行。
// 这个页面有两种进入方式：① 从酒店详情页选房点「预订」，地址带 roomId、checkIn、checkOut、guests，属于新预订；② 从顾客控制台「我的订单」点「立即支付」，地址带 bookingId，属于续付已有待支付订单。服务端 book.jsp 会把房间对象放进 type 为 application/json 的 #room-data 数据块，把今天日期、订单号、锁定金额、是否过期放进 #booking-wizard 的 data-* 属性。
// 本文件的职责：六步向导（0 核验日期 → 1 住客信息 → 2 优惠码 → 3 支付方式 → 4 支付 → 5 完成收据）的显示切换与进度条高亮、晚数与预估总价计算、优惠码校验、银联卡输入格式化、下单与模拟支付、失败后原地重试、以及收据回填。
// 浏览器端与服务端的分工：页面路由、登录守卫、房间与订单查询、首屏 HTML 都是服务端（ViewServlet + JSP）做的；本脚本只做不刷新页面的交互，并通过全局对象 LUX.api 用 fetch 调 REST 接口：
// · 校验优惠码 → GET {ctx}/api/promotions/verify/{code}（PromotionServlet.doGet → PromotionService.verifyPromoCode）
// · 新建订单 → POST {ctx}/api/bookings（BookingServlet.doPost → BookingService.createBooking，写入 bookings 表，状态 PENDING）
// · 提交支付 → POST {ctx}/api/payments（PaymentServlet.doPost → PaymentService.processPayment，订单改 CONFIRMED、写 payments 表）
// 这些请求都是 JSON 往返：请求体由 LUX.api 用 JSON.stringify 序列化、响应由 JSON.parse 还原；身份用 localStorage 里保存的 JWT（Authorization: Bearer 令牌），不是页面路由用的 Session。HTTP 状态非 2xx 时 LUX.api 会 throw Error，脚本用 try/catch 接住并弹 toast。
// 本文件所有监听都是「直接绑定」（按钮节点固定、不会被重绘替换），没有使用事件委托；也没有用反引号模板字符串，文本一律用 textContent 写入，只有支付方式徽标一处用 innerHTML 且拼接的文案经过 LUX.escape 转义。
// 阅读顺序：顶部变量 → calculate()/renderStep()/updatePaymentPanel() → 各按钮监听 → payment-form 的 submit（核心流程）→ LUX_WIZARD_STATE / LUX_WIZARD_RESTORE（语言切换保存恢复）。
// 老师可能追问：为什么下单和支付要分两个接口？——先建一笔 PENDING 订单拿到 bookingId 和数据库算好的 totalAmount，再用这个订单号去支付；如果支付失败，订单仍保留为待支付，用户可以稍后在「我的订单」继续支付，而不是钱没付成订单也没了。
(function () {
  // 'use strict' 打开严格模式：没声明就赋值的变量会直接报错，帮助尽早发现拼写错误；整个文件包在外层立即执行函数 (function () { ... })() 里，内部变量不会泄漏到 window 全局，只有显式挂到 window 的 LUX_WIZARD_STATE / LUX_WIZARD_RESTORE 才能被 app.js 调用。
  'use strict';

  // 入口 DOM 查找：root 是向导根容器 #booking-wizard（带 data-today、data-booking-id、data-booking-total、data-booking-expired 四个属性）；roomNode 是页面末尾 id 为 room-data 的 JSON 数据块，里面是服务端序列化好的房间对象（roomId、pricePerNight、capacity、hotelName、roomNumber 等字段）。
  const root = document.getElementById('booking-wizard');
  const roomNode = document.getElementById('room-data');
  // 防御式判断：本脚本只属于 /book 页面，如果以后被别的页面误引入、页面上找不到这两个节点，就直接 return 不执行后续逻辑，避免在 null 上取属性导致整段脚本报错。
  if (!root || !roomNode) {
    return;
  }

  // 把数据块里的 JSON 文本解析成 JS 对象 room。这里用 JSON.parse 而不是 eval，只会还原数据不会执行代码；数据块本身由 JSP 的 msg.json() 输出，已把 <、>、& 转成 Unicode 转义，防止酒店名里出现结束 script 的标签提前闭合造成 XSS。
  const room = JSON.parse(roomNode.textContent);
  // root.dataset 是浏览器对元素 data-* 属性的映射：data-booking-id 对应 dataset.bookingId（连字符后字母大写）。服务端把初始状态通过这几个属性交给脚本，脚本里不需要写死任何业务数据。
  const dataset = root.dataset;
  const today = dataset.today || '';
  // 缓存后面会反复用到的表单控件：入住日期、退房日期、住客人数下拉框；它们都在第 1、2 步面板里，续付模式下服务端已经给它们加上 disabled 属性锁定。
  const checkIn = document.getElementById('book-check-in');
  const checkOut = document.getElementById('book-check-out');
  const guests = document.getElementById('book-guests');
  // 续付已有订单时服务端不渲染优惠码表单，这里可能为 null
  // 优惠码输入框：book.jsp 用 c:choose 区分模式，续付已有订单（bookingId 非空）时整张优惠码表单都不渲染，所以这里必须允许它是 null；后面所有用到它的地方都先判断是否存在，否则脚本会在初始化阶段抛错、后面的监听全都绑不上。
  const promoInput = document.getElementById('promo-code');
  // 支付提交按钮 #pay-button：初始在 JSP 里是 disabled，初始化时 calculate() 会根据「晚数大于 0 且订单未过期」决定是否启用，并把文字改成「确认并支付 ¥金额」。
  const payButton = document.getElementById('pay-button');
  // LUX 是 app.js 挂在 window 上的全站工具对象：这里用到 LUX.api（带 JWT 的 fetch 封装）、LUX.t（界面文案翻译）、LUX.data（数据词典翻译）、LUX.toast（右上角提示条）、LUX.user（读 localStorage 里的登录用户）、LUX.lang（当前语言 zh/en）。LUX.user() 返回含 userId、email、firstName、lastName 的对象，下单时把它的 userId 放进请求体。
  const user = LUX.user();
  // bookingId 存在表示「我的订单 → 立即支付」跳转过来，复用原订单而不是新建
  // 续付标记：data-booking-id 有值说明是从「我的订单 → 立即支付」进来的，这个数字就是那笔 PENDING 订单的订单号；新预订时属性为空串，三目运算得到 null。后续判断新单还是续付全靠它。
  const resumeBookingId = dataset.bookingId ? Number(dataset.bookingId) : null;
  // 是否过期：服务端在 ViewServlet.book() 里用订单入住日期是否早于今天算出 bookingExpired，book.jsp 把它输出成字符串 true 或 false，这里按字符串比较得到布尔值。过期订单不能支付，因为服务端 PaymentService.processPayment 会拒绝入住日早于今天的订单。
  const resumeExpired = dataset.bookingExpired === 'true';
  // 锁定金额 lockedTotal：续付时是服务端从数据库订单读出的 totalAmount（bookings.total_amount，已按当时房价和优惠算好），新预订一开始是 null；新订单一旦创建成功，这里也会被服务端返回的 totalAmount 覆盖，之后前端只显示它、不再自己重算。
  let lockedTotal = dataset.bookingTotal ? Number(dataset.bookingTotal) : null;
  // pendingBooking 是本文件最关键的防重复下单状态：null 表示还没创建订单；续付进来时预置成只含 bookingId 的对象；新订单创建成功后保存服务端返回的完整 BookingDTO。submit 时只要它非空就直接去支付，绝不再次 POST /bookings，所以失败重试和连点都不会生成第二笔订单。
  let pendingBooking = resumeBookingId ? { bookingId: resumeBookingId } : null;
  // 运行时状态：step 当前步骤 0~5；days 住宿晚数；total 当前应付金额；discount 校验通过后的优惠活动对象（含 title、discountPercentage）或 null；promoCode 已提交的优惠码原文（大写）；paymentMethod 当前支付方式，默认 WeChat Pay；processing 防重复提交标志。初始 step 为 0，所以刷新后总从第一步开始，语言切换的恢复由 LUX_WIZARD_RESTORE 负责。
  let step = 0;
  let days = 0;
  let total = 0;
  let discount = null;
  let promoCode = '';
  let paymentMethod = 'WeChat Pay';
  // processing 是提交支付时的闸门：submit 一开始就检查它，为 true 直接 return，并在整个异步请求期间保持 true，结束后（成功切到第 6 步，或失败恢复按钮）再改回 false，防止用户连点两次按钮发出两次 POST /payments。
  let processing = false;

  // 三种支付方式的徽标样式、图标与扫码面板配色
  // 三种支付方式的界面配置：键是提交给后端的 paymentMethod 值（WeChat Pay / Alipay / UnionPay，与 payments.payment_method 里存的值对应）；cls 是第 5 步徽标的背景色类，icon 是 icons.svg 里的图标 id，label/wallet 是 LUX.t 取到的当前语言文案，qr 是扫码面板的配色类。银联没有扫码面板，所以 qr 是空串。
  const methodMeta = {
    'WeChat Pay': { cls: 'bg-[#07C160] text-white', label: LUX.t('book.wechatPay'), icon: 'i-wechat', wallet: LUX.t('book.wechatPay'), qr: 'bg-emerald-50/60 border-emerald-100' },
    'Alipay': { cls: 'bg-[#1677FF] text-white', label: LUX.t('book.alipay'), icon: 'i-alipay', wallet: LUX.t('book.alipay'), qr: 'bg-blue-50/60 border-blue-100' },
    'UnionPay': { cls: 'bg-[#E21836] text-white', label: LUX.t('book.unionPay'), icon: 'i-unionpay-mono', wallet: LUX.t('book.unionPay'), qr: '' }
  };

  // money(value)：把数字格式化成两位小数的 ¥ 字符串，例如 3091.2 → ¥3091.20；Number(value || 0) 先兜底空值再转数字，toFixed(2) 固定两位小数。它不带千分位（app.js 的 LUX.money 才带千分位），这里用于费用速览和收据。
  function money(value) {
    return '¥' + Number(value || 0).toFixed(2);
  }

  // 晚数按「离店日 - 入住日」计算；续付时总价必须用服务端锁定的金额，不能重算
  // calculate()：费用速览和支付按钮的总计算，触发时机是初始化、日期/人数变化、优惠码校验结束、支付失败恢复。步骤：① 用退房日减入住日算晚数；② 每晚价 × 晚数得原价；③ 有锁定金额就用锁定金额，否则有优惠就按折扣百分比打折；④ 把晚数、人数、折扣行、预估总价写到右侧摘要；⑤ 决定支付按钮是否可用和按钮文字。
  // 例子：房价 ¥1288/晚，12-06 入住、12-09 离店 → 相差 3 天 → days=3，原价 3864.00；优惠码 WELCOME10（10%）→ 3864 × (1 - 10/100) = 3477.60。这个数字只是页面预估，最终以服务端 BigDecimal 算出的 bookings.total_amount 为准；若与服务端金额差超过 0.005，提交支付时会要求用户重新确认。
  // 这里用 JS 的 Number 做浮点运算只用于展示；金额真正的计算在 BookingService.createBooking 里用 BigDecimal 完成，避免二进制浮点误差。
  function calculate() {
    if (!checkIn.value || !checkOut.value) {
      days = 0;
    } else {
      // 日期输入框的 value 是 yyyy-MM-dd 字符串；new Date(...) 解析成时间戳（毫秒），相减得到时间差。浏览器按本地时区零点解析日期，跨夏令时地区可能差 1 小时，所以下面用 Math.ceil 向上取整，保证 5 月 1 日到 5 月 3 日始终算 2 晚。
      const diff = new Date(checkOut.value).getTime() - new Date(checkIn.value).getTime();
      // 86400000 是一天的毫秒数（24×60×60×1000）；Math.ceil 向上取整得到晚数。同一天入住离店 diff 为 0 → days 为 0，支付按钮保持禁用；日期填反 diff 为负 → 下面把 days 归 0，避免出现负金额。
      days = Math.ceil(diff / 86400000);
      if (days < 0) days = 0;
    }
    // 原价 = 每晚房价 × 晚数。room 来自 #room-data，pricePerNight 是服务端序列化的 BigDecimal 数值（JSON 里是数字）；用 Number(... || 0) 兜底，防止字段缺失时算出 NaN。
    const base = Number(room.pricePerNight || 0) * days;
    // 待付款订单保留服务端算好的折后金额，避免优惠信息丢失后金额变小
    // 金额优先级：lockedTotal 非空（续付订单或刚创建成功的订单）→ 直接用服务端锁定金额，保证提交给 /payments 的金额与数据库 total_amount 一致，不会被页面重算改小；否则有优惠 → base × (1 - discountPercentage / 100)；都没有 → 原价。
    total = lockedTotal != null ? Number(lockedTotal) : (discount ? base * (1 - Number(discount.discountPercentage) / 100) : base);
    // 把计算结果写回右侧费用速览的 DOM：晚数 #sum-days、预估总价 #est-total、人数 #sum-guests 与单位 #sum-guest-unit（1 人用单数文案，其他用复数，靠 LUX.t 取词典）。这里用 textContent 而不是 innerHTML，纯文本写入不会把内容当 HTML 解析。
    document.getElementById('sum-days').textContent = days;
    document.getElementById('est-total').textContent = money(total);
    const count = Number(guests.value || 1);
    document.getElementById('sum-guests').textContent = count;
    document.getElementById('sum-guest-unit').textContent = LUX.t(count === 1 ? 'unit.guest' : 'unit.guests');
    // 折扣行 #sum-discount-row：有优惠时去掉 hidden 加 flex 显示，标题用 LUX.t('book.discount', { title: LUX.data(discount.title) }) 把活动标题（同时也是优惠码）翻成当前语言后填入占位符，右侧显示「-10%」；没有优惠时恢复隐藏。先判断元素是否存在，防止页面结构变化时出错。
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
    // 支付按钮状态：晚数不大于 0（日期没填或填反）或续付订单已过期时禁用；按钮文字用 LUX.t('book.confirmPay', { amount: total.toFixed(2) }) 显示「确认并支付 ¥金额」。也就是说按钮在初始化时就能正确反映是否可付，而不是等用户点进来才报错。
    payButton.disabled = days <= 0 || resumeExpired;
    payButton.textContent = LUX.t('book.confirmPay', { amount: total.toFixed(2) });
  }

  // 续付时锁定日期、人数和优惠码，保证提交的订单与库中那笔完全一致
  // lockOrderInputs()：锁死会影响订单金额的输入——入住日期、退房日期、人数下拉框，以及（新单有表单时）优惠码输入框和它的提交按钮。为什么：服务端一旦按某组日期/人数/优惠码生成了订单，total_amount 就固定了，再改输入会让页面显示的金额与订单不一致；所以续付一开始就锁，新单在 POST /bookings 成功后也立即锁。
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

  // 初始化时如果是续付（pendingBooking 非空），马上调用 lockOrderInputs()；book.jsp 已经给日期和人数加了 disabled，这里再锁一次并补上优惠码按钮，双保险。
  if (pendingBooking) {
    lockOrderInputs();
  }

  // lastStep 记录上一次渲染的步骤号，只用于判断方向：step 变大播放入场动画 lux-step-next，变小播放 lux-step-prev。
  let lastStep = 0;

  // 切换步骤面板：按前进/后退方向播放对应动画，并同步顶部进度条
  // renderStep()：根据当前 step 切换 6 个面板（data-step=0..5）的显示，并同步顶部进度条、底部按钮。JSP 里只有第 0 步可见，其余带 hidden；脚本通过 classList.toggle 增删 hidden 和 flex（Tailwind 的 display 类）来控制显隐。
  // 为什么加 void panel.offsetWidth：改了 class 之后立刻读一次布局属性，强制浏览器重排（reflow），这样紧接着添加的 lux-step-next 动画类才会从初始状态播放，而不是和类变更合并成同一帧导致动画不生效。
  // 底部按钮：第 0 步禁用「上一步」；第 5 步（收据页）隐藏整个操作栏；第 4 步起隐藏「继续」（支付由表单提交完成）；切到第 4 步时调用 updatePaymentPanel() 刷新支付面板。
  function renderStep() {
    // 判断方向：step 不小于 lastStep 视为前进，用 lux-step-next 动画，否则用 lux-step-prev 后退动画。
    const motion = step >= lastStep ? 'lux-step-next' : 'lux-step-prev';
    // 遍历 6 个步骤面板：data-step 的值等于当前 step 的面板显示，其余隐藏；每次先移除两个动画类，再给激活面板加对应动画类。
    document.querySelectorAll('[data-step]').forEach(function (panel) {
      const active = Number(panel.dataset.step) === step;
      panel.classList.toggle('hidden', !active);
      panel.classList.remove('lux-step-next', 'lux-step-prev');
      if (active) {
        panel.classList.add('flex');
        // 强制重排：读取 offsetWidth 会让浏览器立即计算布局，使下一步加上的动画类能被识别为新状态、触发 CSS 过渡。
        void panel.offsetWidth;
        panel.classList.add(motion);
      } else {
        panel.classList.remove('flex');
      }
    });
    lastStep = step;
    // 同步顶部进度条：每个 [data-progress] 里有编号圆点和标题两个 span；step 大于等于该序号就算「已到达」，圆点用主题色底白字、文字用主题色，否则灰色。例如 step=2 时 0、1、2 号圆点高亮。
    document.querySelectorAll('[data-progress]').forEach(function (item) {
      const index = Number(item.dataset.progress);
      const circle = item.querySelector('span');
      const label = item.querySelectorAll('span')[1];
      const active = step >= index;
      circle.className = 'w-6 h-6 flex items-center justify-center rounded-full font-bold border ' +
        (active ? 'bg-primary border-primary text-white' : 'border-gray-200 text-gray-400');
      label.className = 'font-bold ' + (active ? 'text-primary' : 'text-gray-400');
    });
    // 操作栏按钮状态：第 0 步没有上一步可退，禁用 #wizard-back；第 5 步是完成页，隐藏整个 #wizard-actions；step 大于等于 4（支付步骤和完成步骤）时隐藏「继续」按钮。
    document.getElementById('wizard-back').disabled = step === 0;
    document.getElementById('wizard-actions').classList.toggle('hidden', step === 5);
    document.getElementById('wizard-next').classList.toggle('hidden', step >= 4);
    // 切到第 5 步面板（data-step=4，支付表单）时刷新支付方式徽标、扫码区和银联字段，保证这里显示的是用户在第 4 步选中的方式。
    if (step === 4) updatePaymentPanel();
  }

  // 支付方式面板：微信/支付宝显示扫码区，银联显示银行卡表单并同步 required
  // updatePaymentPanel()：按当前 paymentMethod 渲染支付面板：① 徽标 #pay-method-badge 的配色、图标、文字；② 银联卡字段区 #unionpay-fields 与扫码区 #qr-panel 的显隐；③ 银联时给四个卡字段加 required、非银联时去掉，这样浏览器只校验当前可见的方式；④ 非银联时更新扫码区配色和「请使用微信支付/支付宝扫码支付」文案。
  // 注意：扫码区只是界面示意，并没有生成真实二维码；提交支付时非银联方式传占位卡号 SIMULATED-QR 和 CVV 000。
  function updatePaymentPanel() {
    const meta = methodMeta[paymentMethod];
    const badge = document.getElementById('pay-method-badge');
    badge.className = 'px-4 py-3 rounded-xl flex items-center justify-center gap-2 font-bold text-sm ' + meta.cls;
    // 用 innerHTML 重写徽标：拼的是固定图标 id（meta.icon 来自本文件常量）和经过 LUX.escape 转义的文案（LUX.escape 把 & < > 双引号 单引号 五个字符转成 HTML 实体，即使词典文案里有特殊字符也只会显示成文字，不会被当成标签执行）。这里用的是加号字符串拼接，不是反引号模板字符串。
    badge.innerHTML = '<svg class="w-6 h-6"><use href="#' + meta.icon + '"/></svg><span>' + LUX.escape(meta.label) + '</span>';
    // 取出银联卡字段区和扫码区两个容器；isUnion 表示当前是否银联。classList.toggle(类名, 条件) 一次完成「条件为真就加、为假就删」，比手写 if/else 简洁。
    const unionFields = document.getElementById('unionpay-fields');
    const qrPanel = document.getElementById('qr-panel');
    const isUnion = paymentMethod === 'UnionPay';
    unionFields.classList.toggle('hidden', !isUnion);
    unionFields.classList.toggle('flex', isUnion);
    qrPanel.classList.toggle('hidden', isUnion);
    // 四个银联卡输入框的 required 属性跟随 isUnion 开关：隐藏字段如果保留 required，浏览器的表单校验会阻止提交并提示填写，但用户根本看不到那个输入框，所以必须同步关掉。
    document.getElementById('card-name').required = isUnion;
    document.getElementById('card-number').required = isUnion;
    document.getElementById('card-expiry').required = isUnion;
    document.getElementById('card-cvv').required = isUnion;
    if (!isUnion) {
      qrPanel.className = 'p-6 rounded-2xl border flex flex-col items-center gap-3 text-center ' + meta.qr;
      document.getElementById('qr-label').textContent = LUX.t('book.scanToPay', { wallet: meta.wallet });
    }
  }

  // 给第 4 步的三个支付方式按钮（data-method=WeChat Pay / Alipay / UnionPay）绑定 click：这是直接绑定，因为三个按钮在 JSP 里是固定节点、不会被脚本重建。点击时更新 paymentMethod，并把高亮样式 ring-2 等只留在当前按钮上，其余按钮半透明。
  document.querySelectorAll('[data-method]').forEach(function (button) {
    button.addEventListener('click', function () {
      // 把选中的方式记到 paymentMethod，它就是后面 POST /payments 的 paymentMethod 字段值。
      paymentMethod = button.dataset.method;
      document.querySelectorAll('[data-method]').forEach(function (other) {
        other.classList.remove('ring-2', 'ring-offset-2', 'ring-primary/40', 'opacity-80');
        other.classList.add('opacity-80');
      });
      button.classList.remove('opacity-80');
      button.classList.add('ring-2', 'ring-offset-2', 'ring-primary/40');
    });
  });

  // 「继续」按钮：先在第 0 步做前端校验（入住、退房没填或晚数不大于 0 时 toast 报错停住，文案 book.verifyDatesError），通过后 step 加 1 并重绘。日期合法性最终还会在服务端 BookingServlet 与 BookingService 再校验一次。
  document.getElementById('wizard-next').addEventListener('click', function () {
    // 第一步必须选好有效日期才能继续
    // 第 0 步守卫：日期为空或 days 为 0（没填、同一天、填反）都不让继续；days 是 calculate() 在 change 事件里算好的，所以这里直接读它。
    if (step === 0 && (!checkIn.value || !checkOut.value || days <= 0)) {
      LUX.toast(LUX.t('book.verifyDatesError'), 'error');
      return;
    }
    // Math.min(step + 1, 5) 保证 step 最大到 5（收据页）不会越界；随后 renderStep() 显示新面板。
    step = Math.min(step + 1, 5);
    renderStep();
  });

  // 「上一步」按钮：step 减 1 但不小于 0，再重绘；如果之前已经创建了订单（pendingBooking 非空），输入已锁定，后退也改不了日期和优惠。
  document.getElementById('wizard-back').addEventListener('click', function () {
    step = Math.max(step - 1, 0);
    renderStep();
  });

  // 入住日期变化：把退房日期输入框的 min 设成入住日期（入住为空时用服务端给的 today），这样浏览器日期选择器里早于入住日的日期点不了；然后重算晚数和总价。
  checkIn.addEventListener('change', function () {
    checkOut.min = checkIn.value || today;
    calculate();
  });
  // 退房日期变化和人数变化都直接触发 calculate()：只更新右侧费用速览与支付按钮可用性，不切步骤。直接传函数名是 addEventListener 允许的写法，事件对象会作为参数传入，但 calculate() 不接收参数，所以无影响。
  checkOut.addEventListener('change', calculate);
  guests.addEventListener('change', calculate);

  // 续付时服务端不渲染优惠码表单，这里必须判断存在再绑定，否则初始化会中断
  // 优惠码表单 #promo-form 只在第 3 步面板的新预订模式下由 JSP 渲染（续付模式是 c:when 分支的锁定提示），所以必须判空后再绑 submit，否则续付页面会在这里报 null 错误、导致后面支付表单等监听全部不执行。
  const promoForm = document.getElementById('promo-form');
  if (promoForm) {
    // 优惠码提交：① preventDefault 阻止表单默认的整页提交；② 把输入 trim 去空格并转大写（服务端按 LOWER(title) 忽略大小写匹配，转大写只是统一显示和传参）；③ 空串直接返回；④ 调 GET /api/promotions/verify/{code}，成功把 discount 对象存下来、显示 #promo-applied 结果条并 toast；失败清空 discount 和 promoCode、隐藏结果条、toast 服务端 message；⑤ 无论成败都 calculate() 重算总价。
    // 例子：输入 welcome10 → 变成 WELCOME10 → GET /api/promotions/verify/WELCOME10 → PromotionService 查 promotions 表 title 匹配且 status=ACTIVE，并检查今天在 start_date~end_date 之间 → 返回 { title: WELCOME10, discountPercentage: 10.00 } → 页面显示「优惠码已使用！享 10% 折扣」、折扣行显示「-10%」、总价按九折重算。
    // 如实说明：下单 POST /bookings 时 BookingService.findActivePromotion 只按标题忽略大小写且 status=ACTIVE 查折扣，不再比较日期；日期校验只在这个 verify 接口里做。
    // 老师可能追问：优惠码就是活动标题吗？——是的，promotions 表没有单独的 code 列，verify 和下单都拿 title 当优惠码匹配。
    promoForm.addEventListener('submit', async function (event) {
      event.preventDefault();
      promoCode = promoInput.value.trim().toUpperCase();
      if (!promoCode) return;
      try {
        // await 等待 LUX.api 返回的 Promise 结果；encodeURIComponent 把优惠码里的空格、斜杠、中文等编码成 URL 安全字符，避免破坏路径。成功时 LUX.api 返回服务端 200 的 PromotionDTO；非 2xx（404 不存在或非 ACTIVE、400 未开始或已过期）会抛 Error，进入下面的 catch。
        discount = await LUX.api('GET', '/promotions/verify/' + encodeURIComponent(promoCode));
        const box = document.getElementById('promo-applied');
        box.classList.remove('hidden');
        box.classList.add('flex');
        document.getElementById('promo-applied-title').textContent = LUX.t('book.promoAppliedTitle', { title: LUX.data(discount.title) });
        document.getElementById('promo-applied-off').textContent = LUX.t('book.off', { pct: discount.discountPercentage });
        LUX.toast(LUX.t('book.promoApplied', { pct: discount.discountPercentage }), 'success');
      // 失败处理：清空已选优惠并把优惠码置空，隐藏「已应用」结果条，toast 优先显示服务端返回的 message（如 This promotion code has expired.），没有就显示词典里的通用文案 book.promoInvalid；随后 calculate() 会把总价恢复成原价。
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
  // 银联卡号输入格式化：监听 input（每次输入都触发）。先去掉所有空白，再只保留数字，截断到 16 位，然后每 4 位分组用空格拼接（例如 6222000011112222 → 6222 0000 1111 2222）。这是纯前端显示格式，提交时原样传给服务端，PaymentService 会去掉空白后再判断长度至少 13 位。
  document.getElementById('card-number').addEventListener('input', function (event) {
    // 正则说明：第一个 replace 用 \s+ 匹配所有空白并换成空串；第二个 replace 用 [^0-9] 匹配非数字字符并换成空串（加 i 忽略大小写不影响数字范围），所以粘贴带横线或空格的卡号也能被清洗干净。
    let value = event.target.value.replace(/\s+/g, '').replace(/[^0-9]/gi, '');
    if (value.length > 16) value = value.substring(0, 16);
    const formatted = value.match(/.{1,4}/g);
    event.target.value = formatted ? formatted.join(' ') : value;
  });

  // 有效期自动补成 MM/YY
  // 有效期输入格式化：只留数字、最多 4 位；超过 2 位时在第 2 位后补斜杠，例如输入 1226 → 12/26。服务端 PaymentService 并不校验有效期（模拟支付），这里只为界面体验和 required 非空校验。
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
  // #payment-form 的 submit 是整条下单-支付链路的核心，触发时机是用户在第 5 步点击「确认并支付」。流程：① preventDefault + processing 闸门防重复；② 如果 pendingBooking 为空（新单）先 POST /api/bookings 创建 PENDING 订单并记住它，把 bookingId 写回地址栏，并把金额切到服务端 totalAmount；③ 若服务端金额与用户刚才看到的确认金额不同，停下来 toast 提示重新确认，不静默扣款；④ 用 pendingBooking.bookingId 调 POST /api/payments；⑤ 成功把交易号、客人、邮箱、日期、晚数、总价填进第 6 步收据并切到 step=5；⑥ 任何一步失败都 toast 错误并保留 pendingBooking，用户可在原页面再点一次按钮重试，不会重复建单。
  // 例子（支付失败重试）：假设 POST /payments 返回 400（比如房间在支付前被标成维修中）→ catch 里 toast 显示服务端 message、processing 复位、按钮重新可用 → 用户点第二次时 pendingBooking 仍然存在，直接跳过创建订单、只再发一次 POST /payments，所以数据库里始终只有一笔订单。
  // 老师可能追问：连点两次按钮会不会扣两次钱？——前端有 processing 闸门和按钮 disabled，服务端 PaymentService.processPayment 还会在事务里用 FOR UPDATE 锁住订单行并校验状态必须是 PENDING，第二次请求会得到 400 Payment can only be processed for PENDING bookings.，前后端双重防重。
  document.getElementById('payment-form').addEventListener('submit', async function (event) {
    // event.preventDefault() 阻止表单默认提交（否则浏览器会按默认方式整页刷新并丢掉脚本状态）；processing 为 true 说明上一次请求还在路上，直接 return 忽略这次点击。
    event.preventDefault();
    if (processing) return;
    processing = true;
    // 进入处理中状态：先把 processing 置 true，再禁用按钮并把文字换成「正在处理结算...」，用户能直观看到请求正在进行，也无法再点。
    payButton.disabled = true;
    payButton.textContent = LUX.t('book.processing');
    // 新订单分支：只有 pendingBooking 为空（新预订且还没成功建单）才走这里；续付进来或建单后重试都会跳过整段，直接去支付。
    try {
      if (!pendingBooking) {
        const confirmedAmount = Number(Number(total).toFixed(2));
        let booking;
        try {
          // POST /api/bookings 请求体（JSON）：userId 来自 LUX.user()，roomId 来自 #room-data，checkInDate / checkOutDate 是 yyyy-MM-dd 字符串，guestCount 是数字，promoCode 只有校验通过时才传（否则传 null，服务端不会打折）。服务端 BookingServlet 校验字段和归属后交给 BookingService.createBooking：在事务里锁房间行、检查维修状态/容量/日期冲突/优惠码、用 BigDecimal 算 totalAmount、插入 bookings（状态 PENDING）、写通知，返回 201 和完整 BookingDTO（含 bookingId、totalAmount、userEmail、userFirstName 等）。
          booking = await LUX.api('POST', '/bookings', {
            userId: user.userId,
            roomId: room.roomId,
            checkInDate: checkIn.value,
            checkOutDate: checkOut.value,
            guestCount: Number(guests.value),
            promoCode: discount ? promoCode : null
          });
        // 下单失败（例如日期已被别人订走 400、优惠码下单时失效 404、房间维修中 400）：这里不猜测是否已有待付款订单，而是恢复按钮、重算状态，并 toast book.createFailedUseOrders 让用户去「我的订单」明确选择原订单或更换日期。为什么不自动复用旧单：另一笔待付款订单的人数或折后价可能和当前页面不同，自动拿去付可能付错金额。
        } catch (createError) {
          // 下单失败时不要猜测已有订单：另一笔待付款订单的人数或折后价可能不同，
          // 交由用户到订单页自行选择要支付的那一笔。
          processing = false;
          payButton.disabled = days <= 0 || resumeExpired;
          calculate();
          LUX.toast(LUX.t('book.createFailedUseOrders'), 'error');
          return;
        }
        // 下单成功：把服务端返回的 BookingDTO 存进 pendingBooking。从这一刻起即使后面的支付失败，重试也只会支付这一笔，不会再次 POST /bookings。
        pendingBooking = booking;
        // 以服务端金额为准：booking.totalAmount 是数据库 bookings.total_amount 的值（BigDecimal 序列化成 JSON 数字）；万一字段缺失就退回前端算的 confirmedAmount。随后把 lockedTotal 和 total 都改成服务端金额，后续显示和支付都用它。
        const serverTotal = booking.totalAmount != null ? Number(booking.totalAmount) : confirmedAmount;
        lockedTotal = serverTotal;
        total = serverTotal;
        lockOrderInputs();
        // 把右侧费用速览的预估总价刷新成服务端金额，用户看到的数字和即将支付的数字保持一致。
        document.getElementById('est-total').textContent = money(total);
        try {
          // 用 URL 对象改地址栏查询串：先清空原有参数，再设置 bookingId，然后用 history.replaceState 原地替换地址（不刷新页面、不产生新的历史记录）。目的：用户此时刷新页面，服务端 ViewServlet.book() 看到 bookingId 就进入续付模式复用这笔订单；这段包在 try/catch 里，个别旧浏览器不支持时忽略即可，不影响支付。
          const url = new URL(window.location.href);
          url.search = '';
          url.searchParams.set('bookingId', pendingBooking.bookingId);
          window.history.replaceState({}, '', url);
        } catch (e) {
          // 地址栏同步仅用于刷新后继续支付，失败可忽略
        }
        // 金额一致性检查：confirmedAmount 是用户点按钮前页面显示的金额（四舍五入到两位小数），serverTotal 是服务端算出的金额；差值绝对值大于 0.005（半分钱）就认为不一致。为什么这样做：比如优惠活动状态变化或价格被改，用户以为付 3000 实际要付 3200，不能静默按新金额扣款；这里停在原地、把按钮文字更新成新的金额并 toast 提示用户核对后再次点击确认。第二次点击时 pendingBooking 已存在，会直接用服务端金额支付。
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
      // POST /api/payments 请求体：bookingId 是刚才的订单号，amount 是当前 total 四舍五入到两位小数，paymentMethod 是选中的方式；银联时带用户填的卡号、CVV、有效期，微信/支付宝时传占位值 SIMULATED-QR、000 和空有效期（服务端只对银联校验卡号至少 13 位、CVV 至少 3 位）。服务端 PaymentService.processPayment 会校验订单归属、状态 PENDING、入住日未过、金额与数据库一致、房间非维修、日期无冲突，然后在同一事务里把订单改 CONFIRMED、写 payments 并生成 TXN- 开头交易号、刷新房态、写通知，返回 201 和 PaymentDTO。
      const payment = await LUX.api('POST', '/payments', {
        bookingId: pendingBooking.bookingId,
        amount: Number(Number(total).toFixed(2)),
        paymentMethod: paymentMethod,
        cardNumber: paymentMethod === 'UnionPay' ? document.getElementById('card-number').value : 'SIMULATED-QR',
        cvv: paymentMethod === 'UnionPay' ? document.getElementById('card-cvv').value : '000',
        expiryDate: paymentMethod === 'UnionPay' ? document.getElementById('card-expiry').value : ''
      });
      // Object.assign 把 pendingBooking（订单信息，如 userFirstName、userEmail）和 payment（支付信息，如 transactionId）合并成一个新对象 confirmed 用于回填收据；用空对象做目标，不会修改原来的 pendingBooking。
      const confirmed = Object.assign({}, pendingBooking, payment);
      document.getElementById('invoice-ref').textContent = confirmed.transactionId || '';
      // 拼接收据上的客人姓名：优先用订单里带的下单用户姓名（userFirstName / userLastName），中文界面按「姓 名」顺序、英文界面按「名 姓」；订单没带姓名时退回 userName，再退回 LUX.user() 里的姓名，都没有就是空串。
      const guestName = confirmed.userFirstName
        ? (LUX.lang === 'zh' ? (confirmed.userLastName || '') + ' ' + confirmed.userFirstName : confirmed.userFirstName + ' ' + (confirmed.userLastName || ''))
        : (confirmed.userName || (user ? (LUX.lang === 'zh'
          ? (user.lastName || '') + ' ' + (user.firstName || '')
          : (user.firstName || '') + ' ' + (user.lastName || '')) : ''));
      document.getElementById('invoice-guest').textContent = guestName;
      document.getElementById('invoice-email').textContent = confirmed.userEmail || (user ? user.email : '');
      // 回填第 6 步收据的各项文本（都用 textContent，纯文本写入）：交易号 #invoice-ref 取 payment.transactionId，客人 #invoice-guest、邮箱 #invoice-email、日期区间 #invoice-dates、晚数 #invoice-nights（用词典 book.nightsStay 生成「（共 N 晚）」）、总价 #invoice-total。
      document.getElementById('invoice-dates').textContent = checkIn.value + ' to ' + checkOut.value;
      document.getElementById('invoice-nights').textContent = LUX.t('book.nightsStay', { nights: days });
      document.getElementById('invoice-total').textContent = money(total);
      // 支付成功：把 step 设为 5（收据面板），renderStep() 会隐藏支付表单、显示完成页并隐藏底部操作栏，同时 toast 支付成功文案。
      step = 5;
      renderStep();
      LUX.toast(LUX.t('book.paymentSuccess'), 'success');
    // 支付失败（网络错误、服务端 400/403/404/500 等）：toast 优先显示服务端 message，没有就显示通用文案 book.transactionFailed；processing 复位让按钮可以再点；关键是没有清空 pendingBooking，所以用户再点支付时走的是「已建单直接支付」分支，不会重复下单。
    } catch (e) {
      // 支付失败保持 pendingBooking，用户可在原页面再次点击支付重试
      LUX.toast(e.message || LUX.t('book.transactionFailed'), 'error');
      processing = false;
      // 这里先按晚数恢复按钮可用性（注意没写 resumeExpired，是原实现的简写）；紧接着下面的 calculate() 会重新按「晚数不大于 0 或订单已过期」设置 disabled 并刷新按钮文字，所以最终状态以 calculate() 为准；若订单已过期，即使按钮被点，服务端也会拒绝。
      payButton.disabled = days <= 0;
      calculate();
    }
  });

  // 打印收据按钮：直接调浏览器内置的 window.print() 打开打印对话框，打印当前页面；它不请求后端，也不改数据。
  document.getElementById('invoice-print').addEventListener('click', function () { window.print(); });

  // 语言切换会整页刷新：先把向导状态交给 app.js 快照，刷新后恢复同一步骤与输入
  // 语言切换的现场保存：app.js 在用户点击语言按钮、整页跳转前会调 window.LUX_WIZARD_STATE()（如果存在），把返回的对象存进 sessionStorage 的快照；整页刷新后新页面的 app.js 再调用 window.LUX_WIZARD_RESTORE(snapshot.wizard) 还原。因为切换语言是服务端重新渲染整个 JSP，不保存的话用户会被打回第 1 步、输入全丢。
  // 返回的快照字段：当前步骤 step、已校验的 discount 对象、promoCode、优惠码输入框原始文字、支付方式、入住/退房日期、人数、备注。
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
      // 特殊需求备注 #book-notes：bookings 表没有备注列，提交 POST /bookings 时也没有带上它，所以备注不会存进数据库；这里放进快照只是为了切换语言刷新后不丢用户已经敲进去的文字。答辩时如实说明即可。
      notes: document.getElementById('book-notes').value
    };
  };

  // 现场恢复：由 app.js 的 restoreLanguageSnapshot 在页面加载后调用（仅当路径相同且快照在 30 秒内）。步骤：① step 夹到 0~5；② 恢复优惠、优惠码、支付方式；③ 若还没有 pendingBooking（不是续付锁定状态）才恢复日期与人数，避免把服务端锁定的订单日期覆盖掉；④ 恢复备注与优惠码输入框文字；⑤ 有优惠时把「已应用」结果条重新显示出来；⑥ 重新给支付方式按钮加高亮；⑦ calculate() 重算并把 lastStep 设为当前步骤后 renderStep()，这样不会播放入场动画。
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
    // 恢复支付方式按钮的选中样式：与点击时同样的类切换逻辑，只是改成根据 paymentMethod 一次性同步全部按钮（选中的加 ring-2 等，其余加 opacity-80）。
    document.querySelectorAll('[data-method]').forEach(function (other) {
      const active = other.dataset.method === paymentMethod;
      other.classList.toggle('opacity-80', !active);
      other.classList.toggle('ring-2', active);
      other.classList.toggle('ring-offset-2', active);
      other.classList.toggle('ring-primary/40', active);
    });
    // 先重算再渲染：calculate() 刷新晚数/金额/按钮，lastStep 先对齐到 step，使 renderStep() 判断方向时 motion 为 lux-step-next 但面板是隐藏状态切换，不影响视觉。
    calculate();
    lastStep = step;
    renderStep();
  };

  // 初始化收尾：脚本加载后立刻调用一次 calculate() 和 renderStep()。calculate() 会用服务端预填的日期算出晚数与金额、设置支付按钮是否可用；renderStep() 把 step=0 的第 1 步面板设为可见、进度条第 0 个圆点高亮、上一步按钮禁用。之后如果是从语言切换恢复，app.js 会在 DOMContentLoaded 时再调用 LUX_WIZARD_RESTORE 覆盖到原来的步骤。
  calculate();
  renderStep();
})();
