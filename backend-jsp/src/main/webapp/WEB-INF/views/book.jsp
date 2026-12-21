<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%-- 【文件导读】book.jsp 是预订向导页面的骨架：6 步表单（核验日期 → 住客信息 → 优惠码 → 支付方式 → 支付 → 完成）的 HTML 结构和首屏数据都在这里由服务器渲染，真正的步骤切换、金额计算、下单与支付由页面末尾引入的 booking-wizard.js 接管。 --%>
<%-- 访问链路：GET /book?roomId=&checkIn=&checkOut=&guests=（酒店详情页点预订跳来）或 GET /book?bookingId=123（顾客控制台点继续支付跳来）→ web.xml 把 /book 映射给 viewServlet → ViewServlet.doGet 的 case /book → book()。 --%>
<%-- 进入前的守卫（ViewServlet.book）：① 从 Session 取 viewUser，没有就 redirectLogin() 重定向到 /login?next=原地址（重定向会让浏览器换地址重新请求，地址栏显示 /login）； --%>
<%-- ② 已登录但不是 CUSTOMER 或 ADMIN（例如 STAFF）重定向回 /home； --%>
<%-- ③ 带 bookingId 时查订单，订单不存在、不属于当前用户、状态不是 PENDING 任一成立就重定向回 /dashboard； --%>
<%-- ④ 房间查不到就重定向回 /home。 --%>
<%-- 两种模式：新预订用 URL 的 roomId 查 rooms 表，用 validDate 校验 checkIn / checkOut（退房不晚于入住就把退房清空），人数至少 1 且不超过 room.capacity； --%>
<%-- 续付已有订单则锁定订单里的房间、日期、人数，并把 bookingId、bookingTotal（订单应付总额）、bookingExpired（入住日早于今天）一起放进 request。 --%>
<%-- 本页 request 属性：room（RoomDTO，含 roomId、hotelName、roomNumber、categoryName、pricePerNight、capacity、image 等）、hotel（HotelDTO，可能为 null）、checkIn、checkOut、guests、today（日期输入框 min）、wizardSteps（6 个文案 key 的列表）、pageTitle； --%>
<%-- 续付时另有 bookingId、bookingTotal、bookingExpired； --%>
<%-- 公共属性还有 ctx、lang、msg、viewUser、notifications 等（prepare() 设置）。 --%>
<%-- Session 与 JWT：页面路由用 Session 里的 viewUser 判断登录； --%>
<%-- 但后续下单、校验优惠码、支付都走 /api/* REST 接口，由 JWT 鉴权——head.jspf 把 viewUser 的 accessToken / refreshToken 写进 body 的 data-* 属性，app.js 启动时存进 localStorage，LUX.api 每次请求自动带 Authorization: Bearer 令牌，401 时用 refreshToken 续期一次。 --%>
<%-- 页面结构：外层 #booking-wizard 带 data-today、data-booking-id、data-booking-total、data-booking-expired 四个 data-* 属性； --%>
<%-- 顶部步骤进度条（遍历 wizardSteps）； --%>
<%-- 中间 6 个 data-step=0..5 面板（默认只显示第 0 步，其余 hidden）； --%>
<%-- 底部上一步/继续按钮栏； --%>
<%-- 右侧费用速览卡片； --%>
<%-- 最后是 #room-data JSON 数据块和 booking-wizard.js。 --%>
<%-- 按钮点完调用什么：上一步/继续由 booking-wizard.js 切步骤（第 0 步没选好有效日期会 toast 报错）； --%>
<%-- 优惠码应用 → GET /api/promotions/verify/{code}； --%>
<%-- 确认支付 → 先 POST /api/bookings 建 PENDING 订单，再 POST /api/payments 支付，成功后把交易号、客人、日期、总价填进第 6 步收据； --%>
<%-- 打印按钮调 window.print()； --%>
<%-- 前往控制台链接跳 /dashboard。 --%>
<%-- 服务端渲染与浏览器：第一次打开时进度条、步骤标题、房型摘要、续付提示都是 JSP 用 EL 渲染好的； --%>
<%-- 进入页面后 booking-wizard.js 读 #room-data 的 JSON 和 data-* 属性，把总价、晚数、步骤显隐、优惠结果、支付结果实时改到 DOM 上，不刷新整页。 --%>
<%-- 请求转发 forward（服务器内部把请求交给 JSP，地址栏不变）用于渲染本页； --%>
<%-- 重定向 sendRedirect 用于登录、角色或订单校验失败时换地址。 --%>
<%-- EL 与 JSTL（首次出现）：${room.pricePerNight} 是 EL，按属性名调用 getPricePerNight()； --%>
<%-- <c:if test=...> 是服务端条件输出，<c:choose>/<c:when>/<c:otherwise> 是服务端 if/else，<c:forEach> 是循环（这里用 begin/end 生成数字选项）； --%>
<%-- <c:out> 默认做 HTML 转义。 --%>
<%-- 老师可能追问：为什么续付时日期、人数、优惠码输入框都要 disabled？——续付是复用数据库里那笔待支付订单（金额已按当时的价格和优惠算好并存在 bookings.total_amount），如果允许改动就会和订单金额不一致，所以服务端传 bookingId 后页面锁死输入，脚本也锁定并直接用 data-booking-total 作为应付金额。 --%>
<%@ include file="includes/taglibs.jspf" %>
<%-- 静态包含公共头部：输出 <head>（标题 pageTitle 是“预订摘要 | 品牌名”）、样式 app.css，注入 LUX_I18N / LUX_DATA，打开 <body> 并把 viewUser 的 id、角色、姓名、邮箱、accessToken、refreshToken 写成 data-* 属性； --%>
<%-- app.js 会读取这些属性写入 localStorage，供 LUX.api 调用 REST 接口时带 JWT。 --%>
<%@ include file="includes/head.jspf" %>
<%-- 静态包含顶部导航栏（按 ${viewUser != null} 显示登录后的通知、控制台、退出菜单）并打开 <main>，本页内容都在 <main> 内。 --%>
<%@ include file="includes/navbar.jspf" %>

<%-- 向导根容器（标签跨多行），id=booking-wizard 是 booking-wizard.js 初始化时的入口； --%>
<%-- 四个 data-* 属性是服务器写给脚本的初始数据，脚本通过 root.dataset 读取： --%>
<%-- data-today=${today} 是服务器今天日期； --%>
<%-- data-booking-id=${empty bookingId ? '' : bookingId} 在新预订时 bookingId 属性不存在（null），empty 判断为真输出空串，脚本据此判断是新单还是续付； --%>
<%-- data-booking-total 是续付订单的应付总额； --%>
<%-- data-booking-expired=${bookingExpired ? 'true' : 'false'} 在新预订时 bookingExpired 为 null，EL 三元按 false 处理输出字符串 false。 --%>
<div id="booking-wizard" class="max-w-7xl mx-auto px-6 py-12 grid grid-cols-1 lg:grid-cols-3 gap-12 min-h-[80vh]"
     data-today="${today}"
     data-booking-id="${empty bookingId ? '' : bookingId}"
     data-booking-total="${empty bookingTotal ? '' : bookingTotal}"
     data-booking-expired="${bookingExpired ? 'true' : 'false'}">
  <div class="lg:col-span-2 flex flex-col gap-8">
    <!-- 步骤进度条：wizardSteps 是服务端传入的 6 个 i18n key，按顺序渲染 -->
    <%-- 顶部步骤进度条：遍历 ViewServlet 放进 request 的 wizardSteps（6 个词典 key：book.steps.verify / guest / promo / payment / scan / confirm），每个步骤输出一个带 data-progress=${s.index} 的圆点和标题； --%>
    <%-- s.index 从 0 开始，0 号步骤默认高亮（主题色圆点和文字），其余灰色。 --%>
    <%-- 页面加载后脚本的 renderStep() 会根据当前步骤重新设置 [data-progress] 的高亮状态。 --%>
    <div id="wizard-progress" class="flex justify-between items-center bg-white p-6 rounded-2xl border border-gray-100 shadow-sm overflow-x-auto gap-4">
      <%-- 服务端循环渲染进度条； --%>
      <%-- varStatus=s 提供 index（0~5），内部用 ${s.index + 1} 显示步骤序号 1~6，用 EL 三元 ${s.index == 0 ? ... : ...} 决定初始样式； --%>
      <%-- ${msg.t(stepLabel)} 把循环变量当作词典 key 动态取文案。 --%>
      <c:forEach var="stepLabel" items="${wizardSteps}" varStatus="s">
        <div class="flex items-center gap-2 text-xs shrink-0" data-progress="${s.index}">
          <span class="w-6 h-6 flex items-center justify-center rounded-full font-bold border ${s.index == 0 ? 'bg-primary border-primary text-white' : 'border-gray-200 text-gray-400'}">${s.index + 1}</span>
          <span class="font-bold ${s.index == 0 ? 'text-primary' : 'text-gray-400'}">${msg.t(stepLabel)}</span>
        </div>
      </c:forEach>
    </div>

    <%-- 向导主卡片：里面包着 6 个步骤面板（data-step 0~5）和底部操作栏。 --%>
    <%-- 服务器渲染时只有 data-step=0 没有 hidden，其余都带 hidden，所以首屏只看到第 1 步； --%>
    <%-- 之后的显示/隐藏全部由 booking-wizard.js 的 renderStep() 通过增删 hidden / flex 控制。 --%>
    <div class="bg-white p-8 rounded-3xl border border-gray-100 shadow-xl flex-1 flex flex-col justify-between min-h-[400px]">
      <div>
        <!-- 第 1 步（data-step=0）核验入住/离店日期；续付已有订单时日期由服务端锁定并禁用 -->
        <%-- 第 1 步面板（data-step=0，默认可见）：核验入住/离店日期。 --%>
        <%-- 下面两个 c:if 横幅是服务器根据续付状态输出的：bookingId 非空显示正在继续支付订单 #x（book.resumeBanner），bookingExpired 为真显示红色过期提示（book.expiredNotice，入住日早于今天，脚本也会禁止支付）。 --%>
        <%-- 新预订时这两个属性不存在，c:if 不输出任何内容。 --%>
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
                <%-- 入住日期输入框：id 供 booking-wizard.js 读取； --%>
                <%-- value=${checkIn} 来自 ViewServlet（新预订是校验过的 URL 参数，续付是订单里的入住日），min=${today} 限制不能选今天之前； --%>
                <%-- required 是浏览器校验； --%>
                <%-- 续付时输出 disabled 属性锁定日期（EL 三元 ${not empty bookingId ? 'disabled' : ''}）。 --%>
                <%-- 日期变化会触发脚本 calculate() 重算晚数和总价。 --%>
                <input type="date" id="book-check-in" required min="${today}" value="${checkIn}" ${not empty bookingId ? 'disabled' : ''} class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none disabled:text-gray-500" />
              </div>
            </div>
            <div class="flex flex-col gap-1.5">
              <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('book.checkOut')}</label>
              <div class="flex items-center gap-2.5 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl">
                <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-calendar"/></svg>
                <%-- 退房日期输入框：min 取“入住日期为空时用 today，否则用入住日期”，保证退房不早于入住（浏览器提示）； --%>
                <%-- value 是 ${checkOut}，续付时同样 disabled。 --%>
                <%-- 服务端 ViewServlet.book() 在新预订模式下已把不晚于入住的退房清空，并只接受 yyyy-MM-dd 格式； --%>
                <%-- 脚本按退房日减入住日算出晚数，小于等于 0 时支付按钮保持禁用。 --%>
                <input type="date" id="book-check-out" required min="${empty checkIn ? today : checkIn}" value="${checkOut}" ${not empty bookingId ? 'disabled' : ''} class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none disabled:text-gray-500" />
              </div>
            </div>
          </div>
        </div>

        <!-- 第 2 步（data-step=1）住客人数与特殊需求备注；人数上限取房型的 capacity -->
        <%-- 第 2 步面板（data-step=1，初始 hidden）：住客人数与特殊需求备注。 --%>
        <%-- 脚本切到这一步时显示，未做任何服务端校验。 --%>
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
                <%-- 住客人数下拉框：选项用 c:forEach begin=1 end=${room.capacity} 按房型容量生成（room.capacity 来自 rooms.capacity），所以最多只能选到房间能住的人数； --%>
                <%-- n == guests 的选项加 selected 回显服务端算好的人数（新预订时 ViewServlet 已把 URL 里的 guests 夹到 1~capacity，续付时取订单的 guest_count）。 --%>
                <%-- 续付时整个下拉框 disabled。 --%>
                <%-- 改人数会触发脚本重算右侧摘要。 --%>
                <select id="book-guests" ${not empty bookingId ? 'disabled' : ''} class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none text-gray-800 disabled:text-gray-500">
                  <c:forEach begin="1" end="${room.capacity}" var="n">
                    <option value="${n}" ${n == guests ? 'selected' : ''}>${n} ${msg.t(n == 1 ? 'unit.guest' : 'unit.guests')}</option>
                  </c:forEach>
                </select>
              </div>
            </div>
            <div class="flex flex-col gap-1.5">
              <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('book.notes')}</label>
              <%-- 特殊需求备注框：注意它没有 name 属性，booking-wizard.js 提交 POST /api/bookings 时也没有带上它（bookings 表没有备注列），所以备注不会保存到数据库； --%>
              <%-- 它只被脚本的 LUX_WIZARD_STATE 快照记录，用于切换语言整页刷新后恢复用户填的内容。 --%>
              <%-- 如实说明即可。 --%>
              <textarea id="book-notes" rows="4" placeholder="${msg.t('book.notesPlaceholder')}" class="w-full p-4 bg-gray-50 border border-gray-100 rounded-xl text-xs focus:outline-none focus:border-primary focus:bg-white resize-none"></textarea>
            </div>
          </div>
        </div>

        <!-- 第 3 步（data-step=2）优惠码；续付已有订单时不提供输入框，直接展示锁定提示 -->
        <%-- 第 3 步面板（data-step=2，初始 hidden）：优惠码。 --%>
        <%-- 用 c:choose 分两种模式：续付已有订单（bookingId 非空）时订单金额已含当时的优惠，只显示优惠码已锁定提示，不渲染输入框； --%>
        <%-- 新预订时渲染 #promo-form 表单和隐藏的 #promo-applied 结果条。 --%>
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
              <%-- 优惠码表单：没有 action / method，提交由 booking-wizard.js 拦截（preventDefault）。 --%>
              <%-- 脚本把输入 trim 并转大写后调 LUX.api('GET', '/promotions/verify/' + encodeURIComponent(code)) → GET /api/promotions/verify/{code}，需要登录（CUSTOMER / ADMIN）并带 JWT。 --%>
              <%-- 服务端 PromotionService.verifyPromoCode 按活动标题忽略大小写且 status=ACTIVE 查找（系统没有单独优惠码列，优惠码就是活动标题），再检查今天是否在 start_date 到 end_date 之间：不存在或非 ACTIVE 返回 404，未开始或已过期返回 400。 --%>
              <%-- 成功后脚本显示 #promo-applied 的标题和折扣百分比并重算总价； --%>
              <%-- 失败则清空已选优惠、隐藏结果条并 toast 显示服务端错误信息。 --%>
              <%-- 如实说明：下单 POST /api/bookings 时 BookingService.findActivePromotion 只查 status=ACTIVE 不看日期，日期校验只在向导的 verify 接口里做。 --%>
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
        <%-- 第 4 步面板（data-step=3，初始 hidden）：选择支付方式。 --%>
        <%-- 三个按钮都是 type=button，不会提交表单； --%>
        <%-- data-method 是提交给后端 /api/payments 的 paymentMethod 值（WeChat Pay / Alipay / UnionPay），data-class、data-label、data-icon 供脚本更新第 5 步的徽标和扫码区配色。 --%>
        <div data-step="3" class="hidden flex-col gap-6">
          <div>
            <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('book.step3Title')}</h3>
            <p class="text-xs text-gray-500 mt-1">${msg.t('book.step3Desc')}</p>
          </div>
          <div class="flex flex-col gap-3">
            <%-- 微信支付按钮（标签跨多行）：默认选中，带 ring-2 高亮边框。 --%>
            <%-- 脚本给所有 [data-method] 绑定 click：点击后把 paymentMethod 改成该按钮的 data-method，清掉其它按钮的高亮或半透明样式，再给当前按钮加高亮。 --%>
            <%-- 另外两个按钮：支付宝（data-method=Alipay）、银联（data-method=UnionPay，图标带 viewBox 适配长条形标志）。 --%>
            <%-- 第 5 步的支付面板由 updatePaymentPanel() 按当前 paymentMethod 切换显示。 --%>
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
        <%-- 第 5 步面板（data-step=4，初始 hidden）：支付表单 #payment-form。 --%>
        <%-- 包含支付方式徽标 #pay-method-badge（默认微信）、银联卡字段 #unionpay-fields（初始 hidden）、扫码面板 #qr-panel（默认可见）和提交按钮 #pay-button（初始 disabled，文字为处理中）。 --%>
        <%-- 进入这一步时脚本调 updatePaymentPanel()：微信/支付宝显示扫码区，银联显示卡字段并给四个输入框加 required。 --%>
        <div data-step="4" class="hidden flex-col gap-6">
          <form id="payment-form" class="flex flex-col gap-6">
            <div>
              <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('book.stepPayTitle')}</h3>
              <p class="text-xs text-gray-500 mt-1">${msg.t('book.stepPayDesc')}</p>
            </div>

            <%-- 支付方式徽标：脚本 updatePaymentPanel() 会按当前 paymentMethod 重写它的类名、图标和文字（用 LUX.escape 转义词典文案）； --%>
            <%-- 这里的静态内容是默认值（微信支付）。 --%>
            <div id="pay-method-badge" class="px-4 py-3 rounded-xl flex items-center justify-center gap-2 font-bold text-sm bg-[#07C160] text-white">
              <svg class="w-6 h-6"><use href="#i-wechat"/></svg><span>${msg.t('book.wechatPay')}</span>
            </div>

            <%-- 银联卡字段区：默认 hidden，只有选择 UnionPay 才显示。 --%>
            <%-- 持卡人姓名默认用 fn:escapeXml(msg.name(viewUser.firstName, viewUser.lastName)) 回填（/book 有登录守卫，所以 viewUser 一定不为 null； --%>
            <%-- escapeXml 防止姓名里有引号破坏属性）。 --%>
            <%-- 卡号、有效期、CVV 由脚本格式化（卡号每 4 位加空格最多 16 位、有效期自动补成 MM/YY、CVV 用 password 框最多 3 位）。 --%>
            <%-- 如实说明：这是模拟支付，后端 PaymentService 对银联只校验卡号非空且长度足够、CVV 至少 3 位，不连真实银行也不校验有效期。 --%>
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

            <%-- 扫码面板：微信/支付宝时显示，里面是固定的 SVG 二维码图标和一行请用 XX 扫码支付文案（msg.fmt('book.scanToPay', msg.t('book.wechatPay'))）； --%>
            <%-- 脚本切到支付宝时会改背景色和文案。 --%>
            <%-- 它只是界面示意，并没有生成真实二维码，提交支付时非银联方式传占位卡号 SIMULATED-QR 和 CVV 000。 --%>
            <div id="qr-panel" class="p-6 rounded-2xl border flex flex-col items-center gap-3 text-center bg-emerald-50/60 border-emerald-100">
              <svg class="icon w-28 h-28 text-gray-800"><use href="#i-qr-code"/></svg>
              <span id="qr-label" class="text-xs font-bold text-gray-800">${msg.fmt('book.scanToPay', msg.t('book.wechatPay'))}</span>
            </div>

            <%-- 提交支付按钮：初始 disabled，页面末尾脚本初始化时 calculate() 会根据“晚数是否大于 0 且订单是否过期”设置可用性，并把文字改成确认支付 ¥金额。 --%>
            <%-- 点击后触发 #payment-form 的 submit，脚本拦截并执行：processing 防重复提交 → 若是新订单先 POST /api/bookings（请求体 userId 取 LUX.user()、roomId 取 #room-data、checkInDate / checkOutDate / guestCount、promoCode 有优惠才传），成功把 bookingId 写回地址栏并对比服务端金额（不一致会要求重新确认，不静默扣款）→ 再 POST /api/payments（bookingId、amount、paymentMethod、银联卡字段或占位值）→ 成功后订单由 PENDING 变 CONFIRMED，脚本填收据并跳到第 6 步； --%>
            <%-- 失败则 toast 提示、保留 pendingBooking 可原地重试，不会重复建单。 --%>
            <button type="submit" id="pay-button" disabled class="w-full py-3.5 bg-secondary hover:bg-secondary-dark text-white text-xs font-bold rounded-xl transition shadow-md hover:shadow-lg mt-2 flex items-center justify-center gap-2">
              ${msg.t('book.processing')}
            </button>
          </form>
        </div>

        <!-- 第 6 步（data-step=5）预订完成与发票：单号、总价等由 booking-wizard.js 支付成功后回填 -->
        <%-- 第 6 步面板（data-step=5，初始 hidden）：预订完成与收据。 --%>
        <%-- 酒店名用 <c:out> 输出 msg.hotelField(room, 'hotelName')（room 是 rooms JOIN hotels 的结果，自带酒店名），房号与房型用 msg.fmt('book.roomNumber', ...) 渲染； --%>
        <%-- 收据里带 id 的字段（invoice-ref 交易号、invoice-guest 客人、invoice-email 邮箱、invoice-dates 日期、invoice-nights 晚数、invoice-total 总价）初始为空，由 booking-wizard.js 支付成功后填入，并切到本步。 --%>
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
            <%-- 打印收据按钮：点击调 window.print() 打开浏览器打印对话框（脚本里绑定）。 --%>
            <%-- 旁边的链接 ${ctx}/dashboard 跳转顾客控制台（ViewServlet.customerDashboard 查我的预订列表并转发 customer-dashboard.jsp）。 --%>
            <button type="button" id="invoice-print" class="flex-1 py-3 border border-gray-200 hover:bg-gray-50 text-gray-700 text-xs font-bold rounded-xl transition">${msg.t('book.print')}</button>
            <a href="${ctx}/dashboard" class="flex-1 py-3 bg-primary hover:bg-primary-dark text-white text-xs font-bold rounded-xl transition text-center">${msg.t('book.goDashboard')}</a>
          </div>
        </div>
      </div>

      <%-- 底部操作栏：上一步 #wizard-back（初始 disabled）和继续 #wizard-next。 --%>
      <%-- 脚本绑定：#wizard-next 点击时若在第 1 步且日期没填全或晚数不大于 0，就 toast 提示请先选择有效日期并停住； --%>
      <%-- 否则 step 加 1 并 renderStep()。 --%>
      <%-- #wizard-back 点击 step 减 1。 --%>
      <%-- renderStep() 在第 1 步禁用上一步、第 6 步隐藏整个操作栏、第 5 步起隐藏继续按钮。 --%>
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
  <%-- 右侧费用速览栏，sticky top-24 吸顶。 --%>
  <%-- 初始值由服务器渲染，之后随向导输入实时更新。 --%>
  <div class="lg:col-span-1">
    <div class="sticky top-24 bg-white border border-gray-100 rounded-3xl p-6 shadow-xl flex flex-col gap-6">
      <h4 class="font-serif text-lg font-bold text-gray-900 border-b border-gray-100 pb-3">${msg.t('book.summary')}</h4>

      <div class="flex gap-3 items-center">
        <%-- 摘要里的房间缩略图：room.image 为空用占位图，否则用 rooms.image； --%>
        <%-- 下一行 img 用 msg.img() 转换并用 fn:escapeXml 转义，alt 是房号。 --%>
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
          <%-- 每晚房价：来自 rooms.price_per_night（BigDecimal），原始输出两位小数； --%>
          <%-- 它是脚本计算预估总价的单价基数（room.pricePerNight 从 #room-data 的 JSON 里读）。 --%>
          <span class="font-bold text-gray-800">¥${room.pricePerNight}</span>
        </div>
        <div class="flex justify-between">
          <span>${msg.t('book.stayDuration')}</span>
          <%-- 入住晚数：#sum-days 初始是 0，booking-wizard.js 的 calculate() 每次日期变化都会把退房日减入住日的天数写进来； --%>
          <%-- 晚数小于等于 0 时支付按钮禁用。 --%>
          <span class="font-bold text-gray-800"><span id="sum-days">0</span> ${msg.t('unit.nights')}</span>
        </div>
        <div class="flex justify-between">
          <span>${msg.t('book.guestCountLabel')}</span>
          <%-- 人数摘要：初始显示服务器传入的 ${guests}，单位用 EL 三元选择单数或复数； --%>
          <%-- 脚本 calculate() 会在下拉框变化时同步更新数字和单位。 --%>
          <span class="font-bold text-gray-800"><span id="sum-guests">${guests}</span> <span id="sum-guest-unit">${msg.t(guests == 1 ? 'unit.guest' : 'unit.guests')}</span></span>
        </div>
        <%-- 折扣行：初始 hidden； --%>
        <%-- 当优惠码校验成功、脚本算出折扣后去掉 hidden 加 flex，并把活动标题（经 LUX.data 翻译）和 -XX% 写进两个 span。 --%>
        <div id="sum-discount-row" class="hidden justify-between text-primary font-bold">
          <span id="sum-discount-label"></span>
          <span id="sum-discount-pct"></span>
        </div>
      </div>

      <%-- 预估总价行：#est-total 初始 ¥0.00，由脚本 calculate() 更新：新预订 = 每晚价 × 晚数 ×（1 - 折扣百分比 / 100），续付或已建单后改用服务端锁定的总价（data-booking-total 或 POST /api/bookings 返回的 totalAmount）。 --%>
      <%-- 注意页面算的只是预估，最终金额以服务端 BigDecimal 计算并写进 bookings.total_amount 的为准； --%>
      <%-- 若与服务端返回不一致，脚本会提示重新确认。 --%>
      <div class="flex justify-between items-center text-sm font-bold text-primary">
        <span>${msg.t('book.estimated')}</span>
        <span id="est-total" class="text-lg">¥0.00</span>
      </div>

      <%-- 底部安全提示条：文案来自词典 book.security，纯静态展示。 --%>
      <div class="p-3 bg-gray-50 rounded-2xl text-[9px] text-gray-400 flex items-center gap-2 border border-gray-100">
        <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-shield"/></svg>
        <span>${msg.t('book.security')}</span>
      </div>
    </div>
  </div>
</div>

<%-- 房间数据块：把 room 对象序列化成 JSON（字段含 roomId、hotelName、roomNumber、categoryName、pricePerNight、capacity、image、roomStatus、amenities 等），booking-wizard.js 初始化时用 JSON.parse(roomNode.textContent) 读出来。 --%>
<%-- msg.json() 会把 <、>、& 转成 Unicode 转义序列，防止酒店名或房型名里出现结束 script 的标签提前闭合脚本块（XSS）。 --%>
<script type="application/json" id="room-data">${msg.json(room)}</script>
<%-- 引入预订向导脚本（放在 DOM 和 #room-data 之后，保证脚本执行时能取到元素）。 --%>
<%-- 它读取 #booking-wizard 的 data-* 和 #room-data，完成步骤切换、金额计算、优惠校验、支付请求和收据回显； --%>
<%-- 还向 window 暴露 LUX_WIZARD_STATE / LUX_WIZARD_RESTORE，供 app.js 在切换语言整页刷新时保存和恢复当前步骤、日期、人数、优惠码与支付方式。 --%>
<script src="${ctx}/assets/js/booking-wizard.js"></script>

<%-- 静态包含页脚：footer.jspf 输出 </main> 闭合 navbar.jspf 打开的标签，渲染页脚并关闭 body / html。 --%>
<%@ include file="includes/footer.jspf" %>
</body>
</html>
