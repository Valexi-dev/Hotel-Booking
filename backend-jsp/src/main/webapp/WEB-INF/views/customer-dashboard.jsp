<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%-- 第 1 行 page 指令告诉 Tomcat：这个 JSP 输出 HTML，字符编码 UTF-8，用 Java 语言写服务端代码；它只在服务器上执行，不会原样发给浏览器。 --%>
<%-- 下面三行 include 指令是「静态包含」：Tomcat 在翻译 JSP 时把被包含文件的内容原样拼进来，合成一个页面再输出。taglibs.jspf 声明了 c（JSTL 核心标签）和 fn（JSTL 函数）两个前缀；head.jspf 输出 DOCTYPE、head、引入 app.css/app.js、把 viewUser 的令牌写到 body 的 data-* 属性；navbar.jspf 输出顶部导航并打开 main 容器。 --%>
<%-- 所以本文件里可以直接写 c:if、c:forEach、fn:escapeXml 等标签；JSP 注释用尖括号百分号包裹的专用注释标记书写，只在服务器端存在，浏览器查看源码时看不到。 --%>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<%-- 【文件导读】这是顾客控制台的 JSP 视图，页面地址是 GET /dashboard。 --%>
<%-- 访问流程：浏览器请求 /dashboard → web.xml 把它交给 viewServlet（ViewServlet）→ doGet 的 switch 进入 customerDashboard()：先查 Session 里的登录用户，未登录就重定向到 /login?next=...；已登录但不是 CUSTOMER（比如管理员、员工）重定向回 /home；通过后用 bookingService.getBookingsByUserId(user.getUserId()) 查本人订单，把数据放进 request 属性，再「请求转发」到 /WEB-INF/views/customer-dashboard.jsp。转发是服务器内部把请求交给 JSP，浏览器地址栏仍是 /dashboard；放在 WEB-INF 下是为了防止绕过守卫直接打开 JSP。 --%>
<%-- 需要的 request 属性：prepare() 准备的公共属性 ctx、lang、msg、viewUser、notifications、unreadCount、pageTitle；customerDashboard() 额外放的 bookings（BookingDTO 列表，按 booking_date 倒序）、expiredPendingIds（待支付且入住日早于今天的订单号集合）、avatarSeeds（6 个写死的头像种子名字）。Session 里存着 viewUser（登录用户快照，每次渲染前 prepare() 会按邮箱重新查库刷新）和 viewLang（界面语言）。通知不在本页正文里，而在导航栏 navbar.jspf 的铃铛下拉框中，由 notifications/unreadCount 渲染，app.js 每 10 秒调 /api/notifications 刷新。 --%>
<%-- 页面区块与按钮：① 页头显示头像/欢迎语和两个标签按钮（我的预订 data-dash-tab=bookings、编辑资料 data-dash-tab=profile）；② 预订面板列出订单卡片，含状态徽章、已完成订单的「评价」按钮、待支付订单的「立即支付」链接或过期红标、待支付/已确认订单的「取消预订」按钮、下载账单图标按钮；③ 资料面板可改姓名、电话、选择或上传头像并保存；④ 评价弹窗（星级 + 评论）。 --%>
<%-- 操作调用：页面底部内联脚本通过全站工具 LUX.api（app.js 提供）发 JSON 请求，路径前缀是 ctx + /api：取消 PUT /bookings/{id}/cancel；保存资料 PUT /users/profile；上传头像 POST /users/profile-image（multipart 表单）；提交评价 POST /reviews。请求头带 Authorization: Bearer 访问令牌，令牌来自 head.jspf 写到 body 的 data-access-token，由 app.js 存入 localStorage。 --%>
<%-- 数据如何刷新：取消订单、保存资料成功后脚本等待约 600/500 毫秒再 window.location.reload()，让浏览器重新请求 /dashboard，ViewServlet 重新查库、JSP 重新做服务端渲染，页面显示数据库里的真实新值；评价提交成功只关闭弹窗并弹提示，不刷新页面。 --%>
<%-- 概念：EL（Expression Language）就是 ${...} 写法，例如 ${bookings}、${viewUser.firstName}，在服务器端读取 request/Session 属性或 JavaBean 的 getter 方法，把结果变成文本；JSTL 是标准标签库，c:if/c:choose/c:forEach 做条件与循环、c:out 做 HTML 转义、c:set 定义变量；fn:escapeXml 等是函数库。所有 EL 和 JSTL 都在服务器上执行完，浏览器最终只收到 HTML 和 JavaScript。 --%>
<%-- 老师可能追问：为什么首屏用 JSP 服务端渲染、按钮操作却用 REST 接口？——首屏由 Servlet 一次查库组装、保证刷新即最新且权限守卫在服务端；按钮交互为了不整页跳转，用 fetch 调原有 /api 接口，接口层用 JWT 鉴权，改完再刷新页面重新走服务端渲染。 --%>
<c:set var="displayName" value="${msg.name(viewUser.firstName, viewUser.lastName)}" />
<%-- 上面这行 c:set 用 JSTL 定义变量 displayName，值是 EL 调用 Messages.name(firstName, lastName)：中文界面拼成「姓 名」，英文界面拼成「名 姓」。viewUser 来自 request 属性（prepare() 放入），EL 的 viewUser.firstName 会自动调用 ViewUser 的 getFirstName()。 --%>
<%-- 这个 div 是页面主容器，限制最大宽度并留出上下内边距。 --%>
<div class="max-w-7xl mx-auto px-6 py-12 min-h-screen">
  <!-- 页头：头像/欢迎语，右侧两个标签页按钮（我的预订、编辑资料）的点击由本页内联脚本处理 -->
  <div class="flex flex-col md:flex-row items-center justify-between gap-6 mb-12 bg-white p-8 rounded-3xl border border-gray-100 shadow-sm">
    <div class="flex items-center gap-4">
      <div id="header-avatar-box" class="w-16 h-16 bg-primary/10 rounded-full flex items-center justify-center overflow-hidden border border-primary/10">
        <%-- 头像区用 JSTL 的 c:choose/c:when/c:otherwise 做二选一：profileImage 非空（not empty）就显示上传过的图片，否则显示姓名首字母。 --%>
        <%-- c:when 里的 src 和 alt 用 fn:escapeXml 转义：属性值里如果出现引号、尖括号会被换成实体，防止数据库里的恶意内容跳出属性造成 XSS。 --%>
        <%-- c:otherwise 里 fn:substring(displayName, 0, 1) 取第一个字符、fn:toUpperCase 转大写，再用 c:out 输出——c:out 会自动做 HTML 转义，比直接写 ${...} 安全。 --%>
        <c:choose>
          <c:when test="${not empty viewUser.profileImage}">
            <img id="header-avatar" src="${fn:escapeXml(viewUser.profileImage)}" alt="${fn:escapeXml(displayName)}" class="w-full h-full object-cover" />
          </c:when>
          <c:otherwise>
            <span id="header-initial" class="font-serif text-2xl font-bold text-primary uppercase"><c:out value="${fn:toUpperCase(fn:substring(displayName, 0, 1))}" /></span>
          </c:otherwise>
        </c:choose>
      </div>
      <div>
        <%-- 欢迎语用 ${msg.fmt('customer.welcome', displayName)}：msg 是 Messages 对象，fmt 先按 key 取当前语言的句子，再把句子里第一个占位符替换成 displayName。界面文案的中英文切换由 Servlet 的 resolveLang() 决定（URL 的 ?lang=、Session、Cookie），JSP 不需要自己判断语言。 --%>
        <h1 id="header-welcome" class="font-serif text-2xl sm:text-3xl font-bold text-gray-900">${msg.fmt('customer.welcome', displayName)}</h1>
        <span class="text-xs text-gray-400">${msg.t('customer.member')}</span>
      </div>
    </div>

    <div class="flex gap-4">
      <%-- 两个标签按钮靠 data-dash-tab 属性区分（bookings / profile），默认「我的预订」是深绿激活样式；点击事件由页面底部内联脚本绑定，只切换下方两个面板的显示，不发请求也不改 URL。 --%>
      <button type="button" data-dash-tab="bookings" class="px-5 py-2.5 rounded-xl text-xs font-bold transition bg-primary text-white">${msg.t('customer.myBookings')}</button>
      <button type="button" data-dash-tab="profile" class="px-5 py-2.5 rounded-xl text-xs font-bold transition bg-gray-50 text-gray-600 hover:bg-gray-100">${msg.t('customer.editProfile')}</button>
    </div>
  </div>

  <!-- 预订面板：bookings 由服务端传入；状态徽章用 bookingStatus（PENDING/CONFIRMED/COMPLETED 等） -->
  <%-- 预订面板用 data-dash-panel=bookings 与上面的标签对应；bookings 是 ViewServlet 放进 request 的 List<BookingDTO>，${bookings.size()} 在 EL 里调用 List 的 size() 方法得到订单条数。 --%>
  <div data-dash-panel="bookings" class="flex flex-col gap-6">
    <div class="flex justify-between items-center">
      <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('customer.yourReservations')}</h3>
      <span class="text-xs text-gray-400 font-semibold">${msg.fmt('customer.totalStays', bookings.size())}</span>
    </div>

    <%-- c:choose 判断列表是否为空：empty bookings 表示列表为 null 或没有元素。空列表时显示虚线框提示、时钟图标和「去找度假酒店」按钮，按钮链接用 ${ctx}/home，ctx 是应用上下文路径（部署为根应用时为空串）。 --%>
    <%-- 非空时进入 c:otherwise，用 c:forEach 逐条渲染订单卡片。 --%>
    <c:choose>
      <c:when test="${empty bookings}">
        <div class="text-center py-20 bg-white rounded-3xl border border-dashed border-gray-100 flex flex-col items-center gap-3">
          <svg class="icon w-10 h-10 text-gray-300"><use href="#i-clock"/></svg>
          <h4 class="font-serif text-lg text-gray-500">${msg.t('customer.noBookings')}</h4>
          <p class="text-xs text-gray-400">${msg.t('customer.noBookingsDesc')}</p>
          <a href="${ctx}/home" class="mt-2 px-5 py-2 bg-primary text-white rounded-full text-xs font-bold">${msg.t('customer.findResorts')}</a>
        </div>
      </c:when>
      <c:otherwise>
        <div class="flex flex-col gap-6">
          <%-- c:forEach 是服务端循环：对 bookings 里的每个 BookingDTO 生成一张卡片，循环变量叫 booking，EL 里可直接用 booking.xxx 读它的 getter。 --%>
          <%-- c:set var=expiredPending 调用 expiredPendingIds.contains(booking.bookingId) 判断这单是否「待支付且已过入住日」。过期集合是 ViewServlet 在服务器上算好的：状态 PENDING 且 check_in_date 早于今天。举例：假设今天 5 月 2 日，某订单仍是 PENDING、入住日期 5 月 1 日，就属于过期，页面不再给支付链接。 --%>
          <c:forEach var="booking" items="${bookings}">
            <c:set var="expiredPending" value="${expiredPendingIds.contains(booking.bookingId)}" />
            <div class="bg-white rounded-3xl border border-gray-100 hover:shadow-lg transition p-6 flex flex-col md:flex-row justify-between gap-6 shadow-sm">
              <div class="flex items-start gap-4">
                <div class="w-12 h-12 bg-primary/10 rounded-2xl flex items-center justify-center text-primary shrink-0"><svg class="icon w-6 h-6"><use href="#i-calendar"/></svg></div>
                <div>
                  <%-- 酒店名用 c:out 包住 msg.hotelField(booking, 'hotelName')：hotelField 在中文界面优先取 hotelNameZh（BookingDTO 由 bookings 与 hotels 表 JOIN 得到），为空再退回英文名并经 data() 翻译；c:out 对结果做 HTML 转义，防止酒店名里混入标签。 --%>
                  <%-- 下一行 msg.fmt('customer.suite', booking.roomNumber, booking.guestCount, ...) 把房号、人数和「位客人/位客人们」拼成一句；其中 guestCount == 1 是三目运算，动态选择单复数文案 key。入住、退房日期直接输出 LocalDate，toString() 默认是 yyyy-MM-dd。 --%>
                  <h4 class="font-serif text-lg font-bold text-gray-900"><c:out value="${msg.hotelField(booking, 'hotelName')}" /></h4>
                  <span class="text-xs text-gray-400">${msg.fmt('customer.suite', booking.roomNumber, booking.guestCount, msg.t(booking.guestCount == 1 ? 'unit.guest' : 'unit.guests'))}</span>
                  <div class="flex gap-4 text-[11px] font-semibold text-gray-500 mt-2">
                    <span>${msg.t('customer.checkIn')} <span class="text-gray-800">${booking.checkInDate}</span></span>
                    <span>${msg.t('customer.checkOut')} <span class="text-gray-800">${booking.checkOutDate}</span></span>
                  </div>
                </div>
              </div>

              <div class="flex flex-col justify-between items-end gap-4 min-w-[150px] text-right self-stretch">
                <div>
                  <%-- 金额 totalAmount 是 BigDecimal（数据库 decimal 类型），EL 可以直接链式调用它的方法：stripTrailingZeros() 去掉小数末尾多余的 0，toPlainString() 不用科学计数法，例如 1200.00 显示成 1200。 --%>
                  <%-- 下面状态徽章按 bookingStatus 选颜色：CONFIRMED 深绿、COMPLETED 蓝色、其他（PENDING 等）琥珀色；文字用 msg.data(bookingStatus) 把英文枚举翻成中文（如 PENDING→待支付、CONFIRMED→已确认、COMPLETED→已完成、CHECKED_IN→已入住、CANCELLED→已取消）。 --%>
                  <span class="text-lg font-bold text-primary">¥${booking.totalAmount.stripTrailingZeros().toPlainString()}</span>
                  <span class="block text-[10px] font-bold uppercase tracking-wider ${booking.bookingStatus eq 'CONFIRMED' ? 'text-primary' : booking.bookingStatus eq 'COMPLETED' ? 'text-blue-500' : 'text-amber-500'}">${msg.data(booking.bookingStatus)}</span>
                </div>

                <div class="flex gap-2 flex-wrap justify-end">
                  <%-- 只有已完成（COMPLETED）的订单才显示「评价」按钮。按钮上的 data-review-booking 是订单号、data-review-hotel 是酒店号、data-review-name 是转义后的酒店名；底部脚本点击时读取 hotel 和 name 打开弹窗（评价按酒店维度提交，脚本实际没把 bookingId 发给后端，真正校验在后端 ReviewService：该用户在该酒店必须有 COMPLETED 订单）。 --%>
                  <c:if test="${booking.bookingStatus eq 'COMPLETED'}">
                    <button type="button" data-review-booking="${booking.bookingId}" data-review-hotel="${booking.hotelId}" data-review-name="${fn:escapeXml(msg.hotelField(booking, 'hotelName'))}"
                            class="px-4 py-2 border border-primary text-primary hover:bg-primary/5 rounded-full text-xs font-bold transition flex items-center gap-1.5">
                      <svg class="icon w-3.5 h-3.5"><use href="#i-pen-tool"/></svg>
                      <span>${msg.t('customer.reviewStay')}</span>
                    </button>
                  </c:if>

                  <%-- 待支付（PENDING）订单再分两种情况：若 expiredPending 为真，只显示红色「已过期」标记，不给支付入口；否则显示「立即支付」链接，指向 ${ctx}/book?bookingId=订单号。 --%>
                  <%-- 点击后进入 ViewServlet.book() 续付模式：它会核对订单存在、属于当前登录邮箱、状态仍为 PENDING，不满足就重定向回 /dashboard；即使进了预订页，book.jsp 也会用 bookingExpired 标记过期订单并禁止支付。 --%>
                  <c:if test="${booking.bookingStatus eq 'PENDING'}">
                    <c:choose>
                      <c:when test="${expiredPending}">
                        <span class="px-4 py-2 bg-red-50 text-red-500 rounded-full text-xs font-bold">${msg.t('customer.expired')}</span>
                      </c:when>
                      <c:otherwise>
                        <a href="${ctx}/book?bookingId=${booking.bookingId}"
                           class="px-4 py-2 bg-secondary hover:bg-secondary-dark text-white rounded-full text-xs font-bold transition">${msg.t('customer.payNow')}</a>
                      </c:otherwise>
                    </c:choose>
                  </c:if>

                  <%-- 只有待支付和已确认的订单显示「取消预订」按钮，data-cancel-booking 存订单号供脚本拼接接口地址。已完成、已取消不显示；已入住（CHECKED_IN）也不显示，因为状态机只允许 PENDING/CONFIRMED 转到 CANCELLED，CHECKED_IN 只能转 COMPLETED。 --%>
                  <c:if test="${booking.bookingStatus eq 'PENDING' or booking.bookingStatus eq 'CONFIRMED'}">
                    <button type="button" data-cancel-booking="${booking.bookingId}" class="px-4 py-2 border border-red-200 text-red-500 hover:bg-red-50 rounded-full text-xs font-bold transition">${msg.t('customer.cancelBooking')}</button>
                  </c:if>

                  <%-- 下载账单按钮带 data-download-invoice，点击后脚本只弹一条蓝色信息提示，系统并没有生成 PDF 账单的接口；答辩时如实说明这是占位交互即可。 --%>
                  <button type="button" data-download-invoice class="p-2 border border-gray-200 hover:bg-gray-50 text-gray-500 rounded-full transition" title="${msg.t('customer.downloadInvoice')}">
                    <svg class="icon w-4 h-4"><use href="#i-download"/></svg>
                  </button>
                </div>
              </div>
            </div>
          </c:forEach>
        </div>
      </c:otherwise>
    </c:choose>
  </div>

  <!-- 资料面板：表单初值来自 viewUser，头像候选由服务端生成的 avatarSeeds 渲染 -->
  <%-- 资料面板带 hidden 类，初始隐藏，点页头「编辑资料」标签后才显示。表单初值全部来自 request 属性 viewUser（每次渲染前 prepare() 从数据库刷新过），所以刚改完资料刷新页面能看到新值。 --%>
  <div data-dash-panel="profile" class="hidden max-w-2xl bg-white p-8 rounded-3xl border border-gray-100 shadow-xl">
    <div class="mb-6">
      <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('customer.editProfileTitle')}</h3>
      <p class="text-xs text-gray-400 mt-1">${msg.t('customer.editProfileDesc')}</p>
    </div>

    <%-- 这个 form 没有写 action 和 method：提交动作完全由底部脚本接管，脚本先 preventDefault() 阻止浏览器传统提交，再用 LUX.api 发 PUT /api/users/profile。输入框的 id 是脚本读取值的依据；value 用 fn:escapeXml 转义，避免姓名或电话里的特殊字符破坏 HTML 属性。 --%>
    <%-- 后端 UsersServlet 只接受 firstName、lastName、phone、profileImage 四个字段，身份取自 JWT 里的邮箱，请求体里伪造 id 或 role 会被忽略，因此普通用户改不了别人的资料或把自己提权。 --%>
    <form id="profile-form" class="flex flex-col gap-5">
      <div class="grid grid-cols-2 gap-4">
        <div class="flex flex-col gap-1.5">
          <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.firstName')}</label>
          <div class="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition">
            <svg class="icon w-4 h-4 text-gray-400 shrink-0"><use href="#i-user"/></svg>
            <input type="text" id="profile-first-name" required value="${fn:escapeXml(viewUser.firstName)}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
          </div>
        </div>
        <div class="flex flex-col gap-1.5">
          <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.lastName')}</label>
          <div class="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition">
            <svg class="icon w-4 h-4 text-gray-400 shrink-0"><use href="#i-user"/></svg>
            <input type="text" id="profile-last-name" required value="${fn:escapeXml(viewUser.lastName)}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
          </div>
        </div>
      </div>

      <div class="flex flex-col gap-1.5">
        <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.phone')}</label>
        <div class="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition">
          <svg class="icon w-4 h-4 text-gray-400 shrink-0"><use href="#i-phone"/></svg>
          <input type="tel" id="profile-phone" value="${fn:escapeXml(viewUser.phone)}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
        </div>
      </div>

      <div class="flex flex-col gap-3">
        <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('customer.avatar')}</label>
        <div class="flex flex-wrap gap-4 items-center">
          <%-- 头像候选来自 avatarSeeds（ViewServlet 写死的 6 个名字，不查库）。循环里用 c:set 拼出 dicebear 卡通头像服务地址，写到按钮的 data-avatar 属性；如果当前用户的 profileImage 正好等于这个地址，按钮就加主色边框和放大样式表示已选中。 --%>
          <%-- 注意这些是第三方头像 URL；点选只改隐藏域里的值，真正保存要再点「保存修改」。 --%>
          <c:forEach var="avatarSeed" items="${avatarSeeds}">
            <c:set var="avatarUrl" value="https://api.dicebear.com/7.x/fun-emoji/svg?seed=${avatarSeed}" />
            <button type="button" data-avatar="${avatarUrl}"
                    class="w-12 h-12 rounded-full overflow-hidden border-2 transition-all duration-200 hover:scale-105 ${viewUser.profileImage eq avatarUrl ? 'border-primary scale-110 shadow-md ring-2 ring-primary/20' : 'border-gray-200'}">
              <img src="${avatarUrl}" alt="Avatar option" class="w-full h-full object-cover" />
            </button>
          </c:forEach>

          <label class="relative w-12 h-12 rounded-full border-2 border-dashed border-gray-300 flex flex-col items-center justify-center cursor-pointer hover:border-primary hover:bg-gray-50 transition-all duration-200 text-gray-400 hover:text-primary" title="${msg.t('customer.uploadPhoto')}">
            <svg class="icon w-4 h-4"><use href="#i-upload"/></svg>
            <%-- 文件选择框被 hidden 类隐藏，包在圆形虚线上传 label 里，点图标等于点输入框；accept=image/* 只影响浏览器文件选择器的默认过滤。选中文件后触发 change 事件，由脚本上传，旁边的 uploading-label 用于显示上传中文字。 --%>
            <input type="file" id="avatar-upload" accept="image/*" class="hidden" />
          </label>

          <span id="uploading-label" class="hidden text-[10px] text-gray-400 font-semibold lux-pulse">${msg.t('customer.uploading')}</span>
        </div>
      </div>

      <%-- 隐藏域 profile-image 保存当前要提交的头像地址：点候选头像时写入 data-avatar 的值，上传图片成功后写入服务器返回的 url；保存资料时脚本读取它一起提交。value 同样经过 fn:escapeXml 转义。 --%>
      <input type="hidden" id="profile-image" value="${fn:escapeXml(viewUser.profileImage)}" />

      <%-- 保存按钮 id=profile-save，脚本在请求期间会把它 disabled 并改文案为「保存中…」，防止重复提交，结束后在 finally 里恢复。 --%>
      <button type="submit" id="profile-save" class="px-6 py-3.5 bg-primary hover:bg-primary-dark text-white text-xs font-bold rounded-xl transition shadow-md hover:shadow-lg mt-2 self-start">
        ${msg.t('customer.save')}
      </button>
    </form>
  </div>
</div>

<!-- 评价弹窗：从已完成订单的「评价」按钮打开，提交到评价接口后关闭 -->
<%-- 评价弹窗是一个固定定位的半透明遮罩层，初始 hidden 隐藏；点「评价」按钮时脚本移除 hidden、加上 flex 让它居中显示。弹窗标题和描述由脚本填入，desc 里用 LUX.t 的 {hotel} 占位符替换成酒店名。 --%>
<div id="review-modal" class="hidden fixed inset-0 z-50 items-center justify-center p-6 bg-black/50 backdrop-blur-sm">
  <div class="w-full max-w-md bg-white p-8 rounded-3xl shadow-2xl relative lux-modal">
    <button type="button" id="review-close" class="absolute top-6 right-6 text-gray-400 hover:text-gray-600 transition">
      <svg class="icon w-5 h-5"><use href="#i-x"/></svg>
    </button>
    <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('customer.reviewTitle')}</h3>
    <p id="review-desc" class="text-xs text-gray-400 mt-1"></p>

    <form id="review-form" class="flex flex-col gap-5 mt-6">
      <div class="flex flex-col gap-2 items-center">
        <span class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('customer.rating')}</span>
        <div class="flex gap-2" id="review-stars">
          <%-- c:forEach 不一定要有 items：begin=1、end=5 表示按数字从 1 循环到 5，生成 5 颗星按钮，每个按钮 data-star 是 1~5。默认评分在脚本里设为 5，点第几颗就取它的 data-star 作为评分。 --%>
          <c:forEach begin="1" end="5" var="star">
            <button type="button" data-star="${star}" class="p-1 hover:scale-110 transition">
              <svg class="icon w-8 h-8 fill-accent-gold text-accent-gold"><use href="#i-star"/></svg>
            </button>
          </c:forEach>
        </div>
      </div>
      <div class="flex flex-col gap-1.5">
        <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('customer.reviewComment')}</label>
        <%-- 评论框 required 表示浏览器层面必填；每次打开弹窗时脚本会把它清空，提交时读取它的 value 放进请求体。 --%>
        <textarea id="review-comment" rows="4" required placeholder="${msg.t('customer.reviewPlaceholder')}" class="w-full p-4 bg-gray-50 border border-gray-100 rounded-2xl text-xs focus:outline-none focus:border-primary resize-none"></textarea>
      </div>
      <button type="submit" id="review-submit" class="w-full py-3.5 bg-primary hover:bg-primary-dark text-white text-xs font-bold rounded-xl transition">${msg.t('customer.submitReview')}</button>
    </form>
  </div>
</div>

<%-- 下面是本页的内联脚本，放在所有 HTML 元素之后，保证执行时 getElementById/querySelectorAll 能拿到节点。整段包在 (function () { ... })() 立即执行函数里，变量不会泄漏到全局；它运行在浏览器里，和服务器端 JSP/EL 是两套不同阶段：JSP 先输出 HTML，浏览器收到后再执行这段脚本。 --%>
<script>
  (function () {
    <%-- 标签切换：tabs 是所有带 data-dash-tab 的按钮，panels 是所有带 data-dash-panel 的面板。点击时先把所有按钮样式重置成灰色，再把当前按钮设成主色激活；然后遍历面板，用 dataset.dashPanel 与 dataset.dashTab 比较，不相等的加 hidden 隐藏。 --%>
    <%-- 对激活的面板先移除再添加 lux-fade-in 类，中间用 void panel.offsetWidth 强制浏览器重排一次，这样同样的 CSS 动画能重新播放。刷新页面后默认回到「我的预订」；只有脚本保存资料后写入 sessionStorage 的 lux:active-tab=profile 会让 app.js 的 restoreActiveTab 在加载完成时自动点回资料标签。 --%>
    const tabs = document.querySelectorAll('[data-dash-tab]');
    const panels = document.querySelectorAll('[data-dash-panel]');
    tabs.forEach(function (tab) {
      tab.addEventListener('click', function () {
        tabs.forEach(function (other) {
          other.className = 'px-5 py-2.5 rounded-xl text-xs font-bold transition bg-gray-50 text-gray-600 hover:bg-gray-100';
        });
        tab.className = 'px-5 py-2.5 rounded-xl text-xs font-bold transition bg-primary text-white';
        panels.forEach(function (panel) {
          const active = panel.dataset.dashPanel === tab.dataset.dashTab;
          panel.classList.toggle('hidden', !active);
          if (active) {
            panel.classList.remove('lux-fade-in');
            void panel.offsetWidth;
            panel.classList.add('lux-fade-in');
          }
        });
      });
    });

    <%-- 给每个下载账单按钮绑定点击事件：只调用 LUX.toast 弹一条 info 类型的蓝色提示，没有发任何网络请求，也不存在账单文件生成逻辑。 --%>
    document.querySelectorAll('[data-download-invoice]').forEach(function (button) {
      button.addEventListener('click', function () { LUX.toast(LUX.t('customer.downloadToast'), 'info'); });
    });

    <%-- 取消预订流程：先 window.confirm 让用户确认，点取消就 return；确认后先禁用按钮防止连点，再 await LUX.api('PUT', '/bookings/' + 订单号 + '/cancel')。 --%>
    <%-- LUX.api 会拼成 fetch(ctx + '/api/bookings/{id}/cancel')，从 localStorage 的 user 里取 accessToken 放进 Authorization: Bearer 请求头；若返回 401 会先用 refreshToken 调 /api/auth/refresh 换新令牌再重试一次；非 2xx 时把后端 JSON 的 message 抛成 Error。 --%>
    <%-- 服务端这条 PUT 进入 BookingServlet.doPut → BookingService.cancelBooking：按登录邮箱核对订单归属（不是本人 403）、拒绝已完成/已取消（400）、交给状态机把 PENDING 或 CONFIRMED 改成 CANCELLED，同一事务里刷新房间房态并处理支付（已支付改 REFUNDED、待支付改 FAILED）。成功后弹绿色提示，600 毫秒后整页刷新，让服务端重新渲染订单状态；失败则恢复按钮并弹出错误信息。 --%>
    document.querySelectorAll('[data-cancel-booking]').forEach(function (button) {
      button.addEventListener('click', async function () {
        if (!window.confirm(LUX.t('customer.cancelConfirm'))) return;
        button.disabled = true;
        try {
          await LUX.api('PUT', '/bookings/' + button.dataset.cancelBooking + '/cancel');
          LUX.toast(LUX.t('customer.cancelSuccess'), 'success');
          setTimeout(function () { window.location.reload(); }, 600);
        } catch (e) {
          button.disabled = false;
          LUX.toast(e.message || LUX.t('customer.cancelFailed'), 'error');
        }
      });
    });

    // 资料：头像选择、图片上传与资料保存
    <%-- 头像候选按钮 data-avatar 的点击逻辑：把按钮上的头像地址写进隐藏域 imageInput.value，把所有候选按钮样式重置为灰边，再给当前按钮加上主色边框和放大高亮。这一步只改表单里的值，不会请求服务器，点「保存修改」才写入数据库。 --%>
    const imageInput = document.getElementById('profile-image');
    document.querySelectorAll('[data-avatar]').forEach(function (button) {
      button.addEventListener('click', function () {
        imageInput.value = button.dataset.avatar;
        document.querySelectorAll('[data-avatar]').forEach(function (other) {
          other.className = 'w-12 h-12 rounded-full overflow-hidden border-2 transition-all duration-200 hover:scale-105 border-gray-200';
        });
        button.className = 'w-12 h-12 rounded-full overflow-hidden border-2 transition-all duration-200 hover:scale-105 border-primary scale-110 shadow-md ring-2 ring-primary/20';
      });
    });

    <%-- 上传头像：change 事件拿到选中的文件，new FormData() 后以 file 为字段名追加，显示 uploading-label 上传中文案，再调 LUX.api('POST', '/users/profile-image', formData)。 --%>
    <%-- LUX.api 发现 payload 是 FormData 时不会设置 Content-Type，而是让浏览器自动生成带 boundary 的 multipart/form-data 请求头；服务端 ProfileImageServlet 用 UUID 重命名保存到上传目录，返回 JSON {"url": "..."}。成功把 result.url 写进隐藏域并提示上传成功，之后还需点保存资料才会把 URL 存进 users.profile_image；失败弹错误提示；finally 无论成败都隐藏上传中文案。 --%>
    document.getElementById('avatar-upload').addEventListener('change', async function (event) {
      const file = event.target.files[0];
      if (!file) return;
      const formData = new FormData();
      formData.append('file', file);
      const label = document.getElementById('uploading-label');
      label.classList.remove('hidden');
      try {
        const result = await LUX.api('POST', '/users/profile-image', formData);
        imageInput.value = result.url;
        LUX.toast(LUX.t('customer.imageUploaded'), 'success');
      } catch (e) {
        LUX.toast(e.message || LUX.t('customer.imageUploadFailed'), 'error');
      } finally {
        label.classList.add('hidden');
      }
    });

    <%-- 保存资料：先 preventDefault 阻止表单默认的整页提交；从四个输入框/隐藏域拼出 payload（firstName、lastName、phone、profileImage）；禁用保存按钮并把文字改成「保存中…」。 --%>
    <%-- 接着 PUT /api/users/profile，服务端按 JWT 邮箱找到当前用户，只更新这四个字段并返回最新 UserDTO。成功后脚本同步更新 localStorage 里的 user 对象（LUX.user() 读出、改字段、LUX.saveUser 写回），这样后续页面或脚本读到的身份信息也是新的；然后弹成功提示，把 sessionStorage 的 lux:active-tab 设为 profile，500 毫秒后刷新页面——刷新后 app.js 会点开「编辑资料」标签，且 prepare() 会从数据库重新读出 viewUser，页面显示保存后的真实值。 --%>
    <%-- 失败分支弹 e.message；注意当前兜底文案误写成了 customer.profileUpdated（成功提示 key），属于已知小瑕疵，答辩可如实说明。finally 里恢复按钮可用和原文案。 --%>
    document.getElementById('profile-form').addEventListener('submit', async function (event) {
      event.preventDefault();
      const save = document.getElementById('profile-save');
      const payload = {
        firstName: document.getElementById('profile-first-name').value,
        lastName: document.getElementById('profile-last-name').value,
        phone: document.getElementById('profile-phone').value,
        profileImage: imageInput.value
      };
      save.disabled = true;
      save.textContent = LUX.t('customer.saving');
      try {
        await LUX.api('PUT', '/users/profile', payload);
        const user = LUX.user();
        if (user) {
          user.firstName = payload.firstName;
          user.lastName = payload.lastName;
          user.phone = payload.phone;
          user.profileImage = payload.profileImage;
          LUX.saveUser(user);
        }
        LUX.toast(LUX.t('customer.profileUpdated'), 'success');
        // 重新从数据库渲染，让页面显示保存后的真实值，并回到「编辑资料」标签页。
        try {
          sessionStorage.setItem('lux:active-tab', 'profile');
        } catch (e) {
          // 忽略异常：页签还原失败不影响已完成的保存。
        }
        setTimeout(function () { window.location.reload(); }, 500);
        return;
      } catch (e) {
        LUX.toast(e.message || LUX.t('customer.profileUpdated'), 'error');
      } finally {
        save.disabled = false;
        save.textContent = LUX.t('customer.save');
      }
    });

    // 评价弹窗：星级点选、提交与关闭
    <%-- 评价弹窗状态：stars 是 5 颗星按钮，rating 默认 5，reviewHotelId 记住当前要评价哪家酒店。paintStars() 按当前评分给星星切换颜色类：序号小于等于 rating 的星星加金色填充，其余变灰。 --%>
    const modal = document.getElementById('review-modal');
    const stars = document.querySelectorAll('[data-star]');
    let rating = 5;
    let reviewHotelId = null;

    function paintStars() {
      stars.forEach(function (star) {
        const icon = star.querySelector('svg');
        if (Number(star.dataset.star) <= rating) {
          icon.classList.add('fill-accent-gold', 'text-accent-gold');
          icon.classList.remove('text-gray-200');
        } else {
          icon.classList.remove('fill-accent-gold', 'text-accent-gold');
          icon.classList.add('text-gray-200');
        }
      });
    }

    <%-- 每颗星点击时把 rating 设为它的 data-star 数字并重绘星星。后面的 data-review-booking 按钮点击时读取 data-review-hotel 和 data-review-name，重置为 5 星、清空评论、更新弹窗描述文字，然后移除 hidden 加 flex 显示弹窗；点右上角关闭按钮只隐藏弹窗。 --%>
    stars.forEach(function (star) {
      star.addEventListener('click', function () {
        rating = Number(star.dataset.star);
        paintStars();
      });
    });

    document.querySelectorAll('[data-review-booking]').forEach(function (button) {
      button.addEventListener('click', function () {
        reviewHotelId = button.dataset.reviewHotel;
        rating = 5;
        paintStars();
        document.getElementById('review-comment').value = '';
        document.getElementById('review-desc').textContent = LUX.t('customer.reviewDesc', { hotel: button.dataset.reviewName });
        modal.classList.remove('hidden');
        modal.classList.add('flex');
      });
    });

    function closeReview() {
      modal.classList.add('hidden');
      modal.classList.remove('flex');
    }
    document.getElementById('review-close').addEventListener('click', closeReview);

    <%-- 提交评价：阻止默认提交，禁用按钮并改文字；POST /api/reviews，请求体 {userId: LUX.user().userId, hotelId: Number(reviewHotelId), rating, comment}。userId 取自 localStorage 中由服务端登录信息写入的用户对象。 --%>
    <%-- 服务端 ReviewServlet.doPost → ReviewService.submitReview 会校验该用户在该酒店存在 COMPLETED 订单，再插入 reviews 表并重算酒店平均星级；成功返回 201。成功弹绿色提示并关闭弹窗（不刷新页面）；失败把后端 message 弹成红色提示；finally 恢复按钮。注意后端当前没有校验 rating 范围，1~5 是由界面 5 颗星保证的；请求体里的 userId 也没有和 JWT 身份二次比对，这是沿用原接口的现状。 --%>
    document.getElementById('review-form').addEventListener('submit', async function (event) {
      event.preventDefault();
      const button = document.getElementById('review-submit');
      button.disabled = true;
      button.textContent = LUX.t('customer.submitting');
      try {
        await LUX.api('POST', '/reviews', {
          userId: LUX.user().userId,
          hotelId: Number(reviewHotelId),
          rating: rating,
          comment: document.getElementById('review-comment').value
        });
        LUX.toast(LUX.t('customer.reviewSubmitted'), 'success');
        closeReview();
      } catch (e) {
        LUX.toast(e.message || LUX.t('customer.reviewFailed'), 'error');
      } finally {
        button.disabled = false;
        button.textContent = LUX.t('customer.submitReview');
      }
    });
  })();
</script>

<%-- footer.jspf 里先是 </main> 关闭导航栏打开的 main，再输出页脚、订阅表单和版权信息；最后两行 </body></html> 结束整页。到这一步所有 EL/JSTL 都已在服务器端求值完成，浏览器收到的是纯 HTML 加脚本。 --%>
<%@ include file="includes/footer.jspf" %>
</body>
</html>
