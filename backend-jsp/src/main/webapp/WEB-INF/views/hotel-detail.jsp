<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%-- 【文件导读】hotel-detail.jsp 是酒店详情页的服务端模板：展示一家酒店的大图横幅、基本信息、房型列表、酒店概览、设施亮点、住客评价，并提供查询空房表单、收藏/分享按钮和进入预订的入口。 --%>
<%-- 访问链路：从首页卡片点“探索”或直接访问 GET /hotel/{id}、/hotels/{id} → web.xml 映射到 viewServlet → ViewServlet.doGet 发现 path 是 /hotel 或 /hotels → 若最后一段带扩展名则交回默认 Servlet 当图片，否则调用 hotelDetail()。 --%>
<%-- 数据怎么准备：hotelDetail() 从 pathInfo 解析酒店 id（/hotels/3 得到 3）→ hotelDao.findById 查 hotels 表 → roomDao.findByHotelId 查 rooms JOIN hotels JOIN room_categories 并补齐设施 → reviewService.getReviewsByHotelId 查 reviews JOIN users（按时间倒序）→ 若已登录再调 favoriteService.getFavoriteHotelIds 判断当前酒店是否已收藏 → 全部放进 request 属性后 forward 到本文件。 --%>
<%-- 本页 request 属性：hotel（HotelDTO，id 非法或酒店不存在时为 null）、rooms（List<RoomDTO>，没有房间时是空表 List.of()）、reviews（List<ReviewDTO>）、isFavorite（boolean，未登录恒为 false）、today（服务器今天日期字符串，给日期输入框做 min 下限）、amenityHighlights（8 条写死的设施亮点文案，并非查库）、pageTitle； --%>
<%-- 以及 prepare() 给的公共属性 ctx、lang、msg、viewUser、notifications 等。 --%>
<%-- Session 与登录：本页允许匿名访问； --%>
<%-- Session 里的 viewUser 决定右上角导航显示哪套菜单，也决定服务器是否去查收藏表 favorites。 --%>
<%-- 收藏、查空房这些页面加载后的操作由浏览器脚本带 JWT（head.jspf 写进 body data-*、app.js 存到 localStorage）调 REST 接口完成，而不是表单提交。 --%>
<%-- 页面结构：① 顶部大图横幅（城市、名称、星级、评价数、收藏与分享按钮）； --%>
<%-- ② 左侧四个页签面板 rooms / overview / amenities / reviews（默认显示房型，其余带 hidden）； --%>
<%-- ③ 右侧 sticky 侧栏：入住/退房日期、人数、查询按钮和结果提示； --%>
<%-- ④ 内联 <script> 负责页签切换、收藏、分享、查询空房、跳转预订、自动滚动； --%>
<%-- ⑤ #hotel-data JSON 数据块。 --%>
<%-- 按钮点完去哪：收藏按钮 → POST 或 DELETE /api/favorites/{hotelId}； --%>
<%-- 分享按钮 → 浏览器原生分享或复制链接； --%>
<%-- 查询按钮 → GET /api/bookings/availability?hotelId=&checkIn=&checkOut=&guests=，返回后原地改写每间房的状态标签和预订按钮； --%>
<%-- 房型卡片上的“预订”按钮 → 跳转 GET /book?roomId=&checkIn=&checkOut=&guests=（由 ViewServlet.book 校验登录与日期后转发 book.jsp）。 --%>
<%-- 注意本页只展示评价，不提供写评价表单，提交评价在顾客控制台 /dashboard 完成。 --%>
<%-- 服务端渲染与浏览器脚本的分工（首次出现）：页面第一次打开时看到的所有文字、房型卡片都是 JSP 在服务器上渲染好的 HTML； --%>
<%-- 页签切换、收藏、空房查询是浏览器里运行的 JavaScript 发请求、拿到 JSON 后改 DOM，不需要刷新整页。 --%>
<%-- 请求转发 forward 是服务器内部把同一个请求交给 JSP，地址栏不变； --%>
<%-- 重定向 sendRedirect 是 302 让浏览器再请求新地址，地址栏会变（本页脚本跳 /book 属于浏览器主动导航）。 --%>
<%-- EL 与 JSTL（首次出现）：${hotel.hotelName} 这类 EL 会按属性名调用 JavaBean 的 getter（getHotelName()），${reviews.size()} 直接调用 List 的 size()； --%>
<%-- <c:choose>/<c:when>/<c:otherwise> 是服务端 if/else，<c:forEach> 是服务端循环，<c:if> 控制某段 HTML 是否输出，<c:set> 定义页面变量，<c:out> 输出并默认做 HTML 转义。 --%>
<%-- XSS 防护：来自数据库或用户输入的内容（酒店名、地址、评价昵称、评论正文）都用 <c:out> 输出，属性值里的动态内容用 fn:escapeXml()，避免文本里的脚本标签或引号被浏览器当成 HTML/JS 执行； --%>
<%-- msg.t(...) 来自内置词典，是可信固定文案。 --%>
<%-- 老师可能追问：为什么 id 不存在页面不报 404？——hotelDetail() 里 parseId 失败或 findById 为空时 hotel 保持 null，Servlet 仍然转发本页，由页面第一个 c:choose 显示“未找到酒店”并提供返回首页链接； --%>
<%-- 另外房态 roomStatus 不是直接读 rooms.room_status，而是 RoomDao 查询时按订单实时推导（维修优先，其次在住、已确认覆盖今天、否则可订）。 --%>
<%@ include file="includes/taglibs.jspf" %>
<%-- 静态包含公共头部：输出 <head>、标题 <title><c:out value="${pageTitle}"/></title>（本页 pageTitle 是“酒店名 | 品牌名”，酒店不存在时是“未找到 | 品牌名”）、样式 app.css，注入 LUX_I18N / LUX_DATA，打开 <body> 并写入登录用户与 JWT 的 data-* 属性，再加载 icons.svg 与 app.js（全局对象 window.LUX 就来自 app.js）。 --%>
<%@ include file="includes/head.jspf" %>
<%-- 静态包含顶部导航栏：根据 ${viewUser != null} 切换登录/未登录菜单，并打开 <main>； --%>
<%-- 本页的内联脚本和请求都发生在这个 <main> 里面。 --%>
<%@ include file="includes/navbar.jspf" %>

<%-- 最外层分支：hotel 为 null（例如 /hotels/abc 解析不出数字 id，或 /hotels/999 数据库里没这家酒店）时走 c:when，只显示“未找到酒店”和返回首页链接； --%>
<%-- 否则走 c:otherwise 渲染完整详情。 --%>
<%-- Servlet 在这种情况下不会返回 404，而是正常 200 渲染这个提示，避免用户看到 Tomcat 错误页。 --%>
<c:choose>
  <c:when test="${hotel == null}">
    <div class="max-w-7xl mx-auto px-6 py-20 text-center">
      <h3 class="font-serif text-2xl text-gray-500">${msg.t('detail.notFound')}</h3>
      <%-- 返回首页链接：GET /home → ViewServlet.home() 查全部酒店并转发回 home.jsp。 --%>
      <%-- 它不带任何参数，所以回去后看到的是未过滤的完整列表。 --%>
      <a href="${ctx}/home" class="inline-block mt-4 px-6 py-2.5 bg-primary text-white rounded-full">${msg.t('detail.backHome')}</a>
    </div>
  </c:when>
  <c:otherwise>
    <%-- c:otherwise 分支的主体从这里开始； --%>
    <%-- 下面依次是顶部横幅、左右两栏内容（左侧页签 + 右侧查询框），最后是 JSON 数据块和脚本。 --%>
    <div class="w-full min-h-screen">
      <!-- 顶部横幅：酒店大图与名称/星级/评价数，右上角为收藏、分享按钮 -->
      <div class="relative h-[50vh] w-full">
        <%-- 横幅图片变量：hotel.image 为空时用 Unsplash 占位图，否则用 hotels.image 里的路径； --%>
        <%-- 下一行 <img> 用 msg.img(bannerImage) 换成实际 webp 地址并用 fn:escapeXml 转义，alt 取当前语言的酒店名。 --%>
        <%-- 横幅高度 50vh，图片 object-cover 铺满裁切。 --%>
        <c:set var="bannerImage" value="${empty hotel.image ? 'https://images.unsplash.com/photo-1566073771259-6a8506099945?auto=format&fit=crop&w=1600&q=75' : hotel.image}" />
        <img src="${fn:escapeXml(msg.img(bannerImage))}" alt="${fn:escapeXml(msg.hotelField(hotel, 'hotelName'))}"
             fetchpriority="high" decoding="async" class="w-full h-full object-cover" />
        <div class="absolute inset-0 bg-gradient-to-t from-black/60 via-transparent to-black/25"></div>

        <%-- 横幅底部文字层：城市/国家、酒店名、星级、评价数。 --%>
        <%-- ${msg.fmt('detail.rating', hotel.starRating)} 把词典里带 {0} 占位符的句子替换成实际星级； --%>
        <%-- ${msg.fmt('detail.reviewsCount', reviews.size())} 里的 reviews.size() 是 EL 直接调用 List 的 size() 方法，评价数为 0 时显示 0。 --%>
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

            <%-- 右上角操作区：收藏按钮 + 分享按钮，都是 type=button（不会触发表单提交），点击事件在页面底部内联脚本里绑定。 --%>
            <div class="flex gap-3">
              <%-- 收藏按钮（标签跨多行）。 --%>
              <%-- data-favorite=${isFavorite} 把服务器算好的布尔值输出成 true/false，脚本读 dataset.favorite 决定下次点击该调 POST 还是 DELETE； --%>
              <%-- data-hotel-id 是 hotels.hotel_id，会拼进接口路径。 --%>
              <%-- 初始是否已收藏由 ViewServlet.hotelDetail() 在服务端判断：已登录时用 favoriteService.getFavoriteHotelIds(email).contains(hotelId) 查 favorites 表（user_id + hotel_id 唯一），未登录时 isFavorite 恒为 false。 --%>
              <%-- 下面 SVG 图标根据 isFavorite 决定是否加 text-red-500 fill-current 让爱心变红填充。 --%>
              <button type="button" id="favorite-btn" data-favorite="${isFavorite}" data-hotel-id="${hotel.hotelId}"
                      aria-label="${isFavorite ? msg.t('detail.favoriteRemove') : msg.t('detail.favoriteAdd')}"
                      title="${isFavorite ? msg.t('detail.favoriteRemove') : msg.t('detail.favoriteAdd')}"
                      class="p-3 bg-white/10 hover:bg-white/20 disabled:opacity-50 backdrop-blur-md rounded-full border border-white/10 transition text-white">
                <svg id="favorite-icon" class="icon w-5 h-5 ${isFavorite ? 'text-red-500 fill-current' : ''}"><use href="#i-heart"/></svg>
              </button>
              <%-- 分享按钮：点击后脚本优先调用浏览器原生分享 navigator.share（支持的手机会弹系统分享面板），不支持时退化为复制当前地址到剪贴板并弹提示； --%>
              <%-- 分享内容来自下面 #hotel-data 里的酒店名和简介。 --%>
              <%-- aria-label 和 title 是给读屏器和鼠标悬停用的无障碍/提示文案。 --%>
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
          <%-- 页签栏，id=rooms-section 同时是页面底部自动滚动脚本的目标。 --%>
          <%-- 四个按钮用 data-tab 取 rooms / overview / amenities / reviews，与下方四个 data-panel 一一对应； --%>
          <%-- 默认第一个“房型”页签带高亮样式（border-primary text-primary），其余是灰色，点击切换完全由内联脚本完成，不会请求服务器。 --%>
          <div id="rooms-section" class="flex border-b border-gray-100 gap-6 text-sm font-bold pb-2 overflow-x-auto">
            <button type="button" data-tab="rooms" class="pb-3 transition-all shrink-0 border-b-2 border-primary text-primary">${msg.t('detail.tab.rooms')}</button>
            <button type="button" data-tab="overview" class="pb-3 transition-all shrink-0 text-gray-400 hover:text-gray-800">${msg.t('detail.tab.overview')}</button>
            <button type="button" data-tab="amenities" class="pb-3 transition-all shrink-0 text-gray-400 hover:text-gray-800">${msg.t('detail.tab.amenities')}</button>
            <button type="button" data-tab="reviews" class="pb-3 transition-all shrink-0 text-gray-400 hover:text-gray-800">${msg.t('detail.tab.reviews')}</button>
          </div>

          <!-- 房型面板：rooms 由服务端传入；状态徽章与预订按钮会按可订查询结果实时改写 -->
          <%-- 房型面板，默认可见（没有 hidden）； --%>
          <%-- 其余三个面板都带 hidden 类。 --%>
          <%-- 脚本切换时会给所有面板加 hidden、移除 flex，再给选中的面板去掉 hidden——注意只有 rooms / overview / reviews 会被补上 flex，amenities 面板保持普通块级布局。 --%>
          <div data-panel="rooms" class="flex flex-col gap-6">
            <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('detail.roomsTitle')}</h3>
            <%-- 房型空判断：rooms 来自 roomDao.findByHotelId(hotelId)，查的是 rooms JOIN hotels JOIN room_categories 并补上设施； --%>
            <%-- 如果这家酒店还没录入任何房间，Servlet 放的是空列表 List.of()，这里显示 detail.noRooms 占位文案，不会报错。 --%>
            <c:choose>
              <c:when test="${empty rooms}">
                <%-- 空房型提示块：只有当 ${empty rooms} 为真时才输出，告诉用户暂无房型。 --%>
                <div class="p-10 text-center bg-white rounded-3xl border border-dashed border-gray-100">
                  <p class="text-gray-400 text-xs">${msg.t('detail.noRooms')}</p>
                </div>
              </c:when>
              <c:otherwise>
                <%-- 服务端循环，每间房（RoomDTO）输出一张横向卡片； --%>
                <%-- room.roomId 是 rooms.room_id，卡片底部的 data-* 属性把它交给浏览器脚本定位。 --%>
                <c:forEach var="room" items="${rooms}">
                  <div class="bg-white rounded-3xl overflow-hidden border border-gray-100 hover:shadow-lg transition flex flex-col md:flex-row shadow-sm">
                    <div class="md:w-64 h-48 md:h-auto overflow-hidden relative">
                      <%-- 房型图片回退：room.image（rooms.image）为空时用 Unsplash 占位图，否则用库里的路径； --%>
                      <%-- 下一行 img 再用 msg.img() 换成 webp 地址并 fn:escapeXml 转义，alt 用房号 room.roomNumber。 --%>
                      <c:set var="roomImage" value="${empty room.image ? 'https://images.unsplash.com/photo-1566665797739-1674de7a421a?auto=format&fit=crop&w=600&q=75' : room.image}" />
                      <img src="${fn:escapeXml(msg.img(roomImage))}" alt="${fn:escapeXml(room.roomNumber)}" loading="lazy" decoding="async" class="w-full h-full object-cover" />
                      <%-- 图片左上角的房号徽章：room.roomNumber 来自 rooms.room_number，msg.fmt 把它填进“房间 {0}”这样的文案模板。 --%>
                      <span class="absolute top-4 left-4 bg-primary text-white text-[10px] font-bold px-3 py-1 rounded-full">${msg.fmt('detail.room', room.roomNumber)}</span>
                    </div>

                    <div class="p-6 flex-1 flex flex-col justify-between gap-4">
                      <div>
                        <div class="flex justify-between items-start gap-4">
                          <%-- 房型名称：room.categoryName 来自 room_categories.category_name（如 Deluxe King Room），msg.data() 在中文界面下查 DATA_ZH 词典翻译成中文，英文界面原样返回； --%>
                          <%-- 查不到翻译会退回原值，不会报错。 --%>
                          <h4 class="font-serif text-lg font-bold text-gray-900">${msg.data(room.categoryName)}</h4>
                          <div class="text-right">
                            <%-- 每晚房价：room.pricePerNight 来自 rooms.price_per_night（decimal(10,2)，Java 里是 BigDecimal），EL 直接输出如 1880.00； --%>
                            <%-- 这里没有经过 msg.amount 格式化，所以显示数据库原始两位小数。 --%>
                            <%-- 预订时的金额计算以服务端 BookingService 用 BigDecimal 重算为准，页面上的数字只是展示。 --%>
                            <span class="text-xl font-bold text-primary">¥${room.pricePerNight}</span>
                            <span class="block text-[9px] text-gray-400 font-semibold uppercase">${msg.t('detail.perNight')}</span>
                          </div>
                        </div>

                        <div class="flex gap-4 text-xs text-gray-400 font-semibold mt-2">
                          <%-- 三枚属性小标签：roomSize（rooms.room_size，面积）、floorNumber（rooms.floor_number，楼层）、capacity（rooms.capacity，最多入住人数），分别通过 msg.fmt 填入词典模板里的 {0}； --%>
                          <%-- 图标引用 SVG 雪碧图。 --%>
                          <span class="flex items-center gap-1"><svg class="icon w-3.5 h-3.5"><use href="#i-compass"/></svg> ${msg.fmt('detail.sqft', room.roomSize)}</span>
                          <span class="flex items-center gap-1"><svg class="icon w-3.5 h-3.5"><use href="#i-layers"/></svg> ${msg.fmt('detail.floor', room.floorNumber)}</span>
                          <span class="flex items-center gap-1"><svg class="icon w-3.5 h-3.5"><use href="#i-user"/></svg> ${msg.fmt('detail.maxGuests', room.capacity)}</span>
                        </div>

                        <div class="flex flex-wrap gap-1.5 mt-3">
                          <%-- 房间设施内层循环：room.amenities 是 RoomDTO 里的 Set<String>（LinkedHashSet，保持查询顺序），由 RoomDao 根据 room_amenities 关联表查出 amenities.amenity_name 填进去； --%>
                          <%-- 每个设施名再经 msg.data() 翻译后显示成小圆角标签。 --%>
                          <c:forEach var="a" items="${room.amenities}">
                            <span class="text-[10px] px-2 py-0.5 bg-gray-100 text-gray-500 rounded-full font-medium">${msg.data(a)}</span>
                          </c:forEach>
                        </div>
                      </div>

                      <div class="flex justify-between items-center border-t border-gray-50 pt-4">
                        <%-- 房态标签（标签跨多行）。 --%>
                        <%-- data-room-status-label 和 data-initial-status 是给脚本用的定位锚点与初始值：room.roomStatus 由 RoomDao 的 CASE 表达式实时推导（rooms.room_status 存的是 MAINTENANCE 就是维修中； --%>
                        <%-- 否则有在住订单为 OCCUPIED； --%>
                        <%-- 有覆盖今天的已确认订单为 BOOKED； --%>
                        <%-- 否则 AVAILABLE），不是直接读存储列。 --%>
                        <%-- EL 三元 ${room.roomStatus eq 'AVAILABLE' ? 'text-primary' : 'text-amber-500'} 让可预订显示主题色、其他状态显示琥珀色； --%>
                        <%-- 初始文字是 msg.data(room.roomStatus) 翻译后的状态名。 --%>
                        <%-- 等用户点了右侧查询空房，脚本才会根据所选日期改写这个标签。 --%>
                        <span data-room-status-label="${room.roomId}" data-initial-status="${room.roomStatus}"
                              class="text-[10px] font-bold uppercase tracking-wider ${room.roomStatus eq 'AVAILABLE' ? 'text-primary' : 'text-amber-500'}">${msg.data(room.roomStatus)}</span>
                        <%-- 预订按钮（标签跨多行）。 --%>
                        <%-- data-book-room 存 roomId，data-maintenance 把是否维修中输出成 true/false，维修中的按钮直接输出 disabled 属性不可点（EL 三元条件 ? 'disabled' : ''）。 --%>
                        <%-- data-room-capacity 只是把 capacity 带到 DOM 上，当前页面脚本并没有读取它，人数上限真正生效在 ViewServlet.book() 的夹取和数据库容量校验； --%>
                        <%-- 按钮里的 span[data-room-button-label] 让脚本能只改文字不重建按钮。 --%>
                        <%-- 点击后的跳转逻辑在页面底部脚本里。 --%>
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
          <%-- 酒店概览面板，初始 hidden（只有点了“概览”页签才显示）。 --%>
          <%-- 简介、地址用 <c:out> 输出 msg.hotelField(hotel, 'description' / 'address')（中文取 description_zh / address_zh）； --%>
          <%-- 电话、邮箱用 <c:out> 输出 hotel.contactNumber、hotel.email（hotels.contact_number / email，可能为 NULL，c:out 输出空串）。 --%>
          <%-- 最后一项“服务评分 五星”是写死的词典文案（detail.fiveStar），数据库里并没有酒店服务评分字段，如实说明即可。 --%>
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
          <%-- 设施亮点面板，初始 hidden。 --%>
          <%-- 遍历的是 amenityHighlights，而不是数据库：ViewServlet.hotelDetail() 用 List.of(...) 写死了 8 条英文设施名（High-Speed WiFi、Infinity Pool Access 等），页面用 msg.data() 翻译后展示。 --%>
          <%-- 数据库虽然有 amenities / room_amenities 表（房型卡片里的设施标签来自它们），但详情页这个设施亮点区块没有接那张表。 --%>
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
          <%-- 住客评价面板，初始 hidden。 --%>
          <%-- reviews 来自 reviewService.getReviewsByHotelId(hotelId)，SQL 是 reviews JOIN users 并按 created_date 倒序（最新在前）； --%>
          <%-- 没有评价时显示 detail.noReviews 占位块，否则循环渲染每条 ReviewDTO。 --%>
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
                    <%-- 计算展示昵称：r.userFirstName 为空时回退用 Service 拼好的 r.userName，否则调用 msg.name(firstName, lastName) 按语言拼姓名（中文姓在前，英文名在前）。 --%>
                    <c:set var="reviewerName" value="${empty r.userFirstName ? r.userName : msg.name(r.userFirstName, r.userLastName)}" />
                    <div class="bg-white p-6 rounded-3xl border border-gray-50 shadow-sm flex flex-col gap-3">
                      <div class="flex justify-between items-start gap-4">
                        <div class="flex items-center gap-3">
                          <div class="w-10 h-10 bg-primary/10 text-primary font-bold rounded-full flex items-center justify-center text-sm uppercase">
                            <%-- 头像圆圈里的首字母：fn:substring(reviewerName, 0, 1) 取昵称第 1 个字符，fn:toUpperCase 转大写，再用 <c:out> 转义输出——评价人姓名来自用户注册资料，必须防止其中夹带 HTML。 --%>
                            <c:out value="${fn:toUpperCase(fn:substring(reviewerName, 0, 1))}" />
                          </div>
                          <div>
                            <span class="block font-bold text-gray-800 text-xs"><c:out value="${reviewerName}" /></span>
                            <%-- 评价时间：r.createdDate 来自 reviews.created_date（LocalDateTime），msg.date() 在中文界面格式化成 2026/12/21、英文界面格式化成 12/21/2026； --%>
                            <%-- 为 null 时输出空串。 --%>
                            <span class="text-[10px] text-gray-400">${msg.date(r.createdDate)}</span>
                          </div>
                        </div>
                        <div class="flex gap-0.5 text-accent-gold">
                          <%-- 按评分画星星：c:forEach 既能遍历集合，也能用 begin/end 指定次数循环； --%>
                          <%-- 这里从 1 循环到 ${r.rating}（reviews.rating 整数），每轮输出一颗金色星星，所以 5 分画 5 颗、3 分画 3 颗。 --%>
                          <%-- 数据库和 Service 都没有把 rating 限制在 1~5，这里如实按库里的值循环。 --%>
                          <c:forEach begin="1" end="${r.rating}">
                            <svg class="icon w-3.5 h-3.5 fill-accent-gold"><use href="#i-star"/></svg>
                          </c:forEach>
                        </div>
                      </div>
                      <%-- 评价正文：r.comment 来自 reviews.comment，是住客自己填写的文本，用 <c:out> 做 HTML 转义后输出，防止评论里写脚本标签或带事件属性的标签造成存储型 XSS。 --%>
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
          <%-- 右侧查询框，sticky top-24 让它在页面滚动时吸附在导航栏下方。 --%>
          <%-- 它只负责收集日期和人数，真正的可订判断由浏览器脚本请求接口完成。 --%>
          <div class="sticky top-24 p-6 bg-white rounded-3xl border border-gray-100 shadow-xl flex flex-col gap-6">
            <div>
              <h3 class="font-serif text-xl font-bold text-gray-900">${msg.t('detail.checkAvailability')}</h3>
              <p class="text-xs text-gray-500 mt-1">${msg.t('detail.bestPrice')}</p>
            </div>

            <%-- 查询表单没有写 action 和 method：正常提交会被脚本用 event.preventDefault() 拦下，改成异步请求。 --%>
            <%-- data-hotel-id 把当前酒店 id 交给脚本拼查询串； --%>
            <%-- 里面的 input / select 都没有 name 属性，所以即使脚本失效、表单被原生提交，也只会刷新本页而不会把参数带到别处。 --%>
            <form id="availability-form" data-hotel-id="${hotel.hotelId}" class="flex flex-col gap-4">
              <div class="flex flex-col gap-1.5">
                <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('detail.checkIn')}</label>
                <div class="flex items-center gap-2 px-4 py-3 bg-gray-50 rounded-xl border border-gray-100">
                  <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-calendar"/></svg>
                  <%-- 入住日期输入框：type=date 让浏览器弹出日期选择器； --%>
                  <%-- min=${today} 来自 ViewServlet 放的服务器今天日期（LocalDate.now().toString()），在浏览器层面禁止选过去的日期（这只是前端提示，真正校验在服务端）。 --%>
                  <%-- id=check-in 供脚本读取和监听 change； --%>
                  <%-- 初始没有 value，所以是空的。 --%>
                  <input type="date" id="check-in" required min="${today}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
                </div>
              </div>
              <div class="flex flex-col gap-1.5">
                <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('detail.checkOut')}</label>
                <div class="flex items-center gap-2 px-4 py-3 bg-gray-50 rounded-xl border border-gray-100">
                  <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-calendar"/></svg>
                  <%-- 退房日期输入框：同样带 min=${today}； --%>
                  <%-- 当用户先改了入住日期，脚本会把这里的 min 改成入住日（或今天），避免选出早于入住的退房日； --%>
                  <%-- 服务端 ViewServlet.book() 也会在退房不晚于入住时把退房清空。 --%>
                  <input type="date" id="check-out" required min="${today}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
                </div>
              </div>
              <div class="flex flex-col gap-1.5">
                <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('detail.guests')}</label>
                <div class="flex items-center gap-2 px-4 py-3 bg-gray-50 rounded-xl border border-gray-100">
                  <svg class="icon w-4 h-4 text-primary shrink-0"><use href="#i-user"/></svg>
                  <select id="guests" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none text-gray-800">
                    <%-- 人数下拉框的选项：固定从 1 循环到 4，option 的 value 是数字 n，文字用 EL 三元选择单数 unit.guest 或复数 unit.guests。 --%>
                    <%-- 这里上限写死为 4，没有按房型 capacity 生成； --%>
                    <%-- 如果所选人数超过某间房的容量，接口会返回 reason=CAPACITY 并把这间房标成不可订。 --%>
                    <c:forEach begin="1" end="4" var="n">
                      <option value="${n}">${n} ${msg.t(n == 1 ? 'unit.guest' : 'unit.guests')}</option>
                    </c:forEach>
                  </select>
                </div>
              </div>
              <%-- 查询空房按钮：type=submit 触发 #availability-form 的 submit 事件，由底部脚本拦截后发 GET /api/bookings/availability（公开接口，不登录也能查，LUX.api 会自动在路径前拼 ctx + /api）。 --%>
              <%-- 请求参数 hotelId、checkIn、checkOut、guests 都经 encodeURIComponent 编码； --%>
              <%-- 响应是 HotelAvailabilityDTO，包含每间房的 roomId、available、reason 以及 availableRooms / totalRooms。 --%>
              <button type="submit" id="availability-btn" class="w-full py-3.5 bg-primary hover:bg-primary-dark disabled:bg-gray-200 text-white rounded-xl text-xs font-bold transition flex items-center justify-center gap-2 shadow-md hover:shadow-lg mt-2">
                ${msg.t('detail.checkDates')}
              </button>
            </form>

            <%-- 查询结果提示框：初始 hidden，脚本的 setResult() 会根据结果切换颜色（有房主题色、无房红色、请求失败琥珀色）并填入文案； --%>
            <%-- 文案里的数字来自接口返回的 availableRooms / totalRooms，并经过 LUX.escape 转义。 --%>
            <div id="availability-result" class="hidden p-4 rounded-2xl text-center text-xs font-semibold border"></div>

            <%-- 底部两条静态服务承诺（免费取消、欢迎饮品）：文案来自词典 detail.freeCancel / detail.welcomeDrink，仅作展示，不参与任何业务校验。 --%>
            <div class="border-t border-gray-100 pt-4 text-[10px] text-gray-400 flex flex-col gap-2">
              <span class="flex items-center gap-1.5"><svg class="icon w-3.5 h-3.5 text-primary"><use href="#i-shield"/></svg> ${msg.t('detail.freeCancel')}</span>
              <span class="flex items-center gap-1.5"><svg class="icon w-3.5 h-3.5 text-primary"><use href="#i-sparkles"/></svg> ${msg.t('detail.welcomeDrink')}</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <%-- JSON 数据块：把 hotel 对象（HotelDTO）序列化成 JSON 放在 type=application/json 的 script 里，浏览器不会执行它，脚本用 JSON.parse(document.getElementById('hotel-data').textContent) 读取（分享按钮用到 hotelName、description）。 --%>
    <%-- msg.json() 序列化后会把 <、>、& 替换成 Unicode 转义序列，防止酒店名或简介里出现结束 script 的标签提前闭合脚本块造成 XSS； --%>
    <%-- 替换后仍是合法 JSON，解析结果不变。 --%>
    <script type="application/json" id="hotel-data">${msg.json(hotel)}</script>
    <%-- 页面内联脚本，放在所有元素之后执行（此时 DOM 已就绪），用 (function () { ... })() 立即执行函数包住，避免变量污染全局； --%>
    <%-- 它依赖 head.jspf 里加载的 app.js 提供的全局对象 LUX（LUX.ctx、LUX.api、LUX.t、LUX.data、LUX.toast、LUX.escape、LUX.user）。 --%>
    <script>
      (function () {
        const ctx = LUX.ctx;
        <%-- 页签高亮用到的两组 Tailwind 类名。 --%>
        <%-- 因为一个页签要同时增删多个类，脚本用 classList.remove.apply(元素, 数组) 和 add.apply 把数组展开成多个参数； --%>
        <%-- 不能只 toggle 一个类。 --%>
        const activeClasses = ['border-b-2', 'border-primary', 'text-primary'];
        const inactiveClasses = ['text-gray-400', 'hover:text-gray-800'];
        <%-- 给每个页签按钮绑定 click：先把所有页签恢复成灰色、所有面板加 hidden 并去掉 flex； --%>
        <%-- 再给当前页签加高亮、按 data-tab 找到对应的 [data-panel] 去掉 hidden； --%>
        <%-- rooms / overview / reviews 补上 flex，amenities 不加。 --%>
        <%-- 最后先移除再加 lux-fade-in，中间用 void panel.offsetWidth 强制浏览器重排一次，让动画能重新播放。 --%>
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

        <%-- 收藏按钮点击逻辑。 --%>
        <%-- 先调 LUX.user() 从 localStorage 读当前登录用户（由 app.js 根据 body 的 data-* 写入）：没登录就 toast 提示并 700 毫秒后跳 ctx + /login（这里是脚本直接跳转，没有带 next 回跳参数）。 --%>
        <%-- 已登录时根据 dataset.favorite 判断：已是收藏 → LUX.api('DELETE', '/favorites/' + hotelId)； --%>
        <%-- 未收藏 → LUX.api('POST', '/favorites/' + hotelId)。 --%>
        <%-- LUX.api 会拼成 /api/favorites/{hotelId}，自动附上 Authorization: Bearer 访问令牌，遇到 401 会先用 refreshToken 换一次新令牌再重试。 --%>
        <%-- 成功后同步改 dataset.favorite、切换爱心图标颜色并弹提示； --%>
        <%-- 失败进入 catch，用服务端返回的 message（如 400/404）或默认文案 toast； --%>
        <%-- finally 恢复按钮可点，避免请求期间重复点击。 --%>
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

        <%-- 分享按钮点击逻辑：解析 #hotel-data 的 JSON 拿到 hotelName、description，拼出分享内容； --%>
        <%-- 浏览器支持 navigator.share 就调系统分享，否则用 navigator.clipboard.writeText 复制当前页面地址并提示已复制。 --%>
        <%-- 用户取消系统分享面板会抛 AbortError，这种情况不弹失败提示。 --%>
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

        <%-- 把查询表单、结果框、按钮和三个输入控件取出来缓存成常量，后面的事件处理函数都复用它们； --%>
        <%-- 下面先定义 setResult、reasonLabel、applyRoomState、resetRooms、markRoomsUnknown 几个工具函数。 --%>
        const form = document.getElementById('availability-form');
        const result = document.getElementById('availability-result');
        const button = document.getElementById('availability-btn');
        const checkIn = document.getElementById('check-in');
        const checkOut = document.getElementById('check-out');
        const guestsSelect = document.getElementById('guests');

        <%-- 设置结果提示框：state 为 ok / off / error 时换成对应配色并显示，其它值（hidden）只保留 hidden。 --%>
        <%-- html 用 innerHTML 写入——所有调用处传入的动态文字都先经过 LUX.escape() 转义，避免把接口或词典文本当 HTML 执行。 --%>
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

        <%-- 把接口返回的不可订原因翻译成当前语言：MAINTENANCE 是维修中、CAPACITY 是人数超限，其它（BOOKED 或未知）一律显示已被预订。 --%>
        <%-- 服务端保证 reason 只可能是这三个值之一或 null。 --%>
        function reasonLabel(reason) {
          if (reason === 'MAINTENANCE') return LUX.t('detail.reasonMaintenance');
          if (reason === 'CAPACITY') return LUX.t('detail.reasonCapacity');
          return LUX.t('detail.reasonBooked');
        }

        <%-- 按接口返回的每间房结果更新页面：用 roomId 找 data-room-status-label 和 data-book-room 两个元素，找不到就跳过。 --%>
        <%-- available 为 true 时标签显示可预订并用主题色、按钮启用、文字改回预订； --%>
        <%-- 否则标签显示 reasonLabel(reason) 变红、按钮禁用、文字改不可预订。 --%>
        <%-- 所有文字都用 textContent 而不是 innerHTML，天然不会被注入 HTML。 --%>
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

        <%-- 把房态恢复成服务器刚渲染时的初始样子：标签文字取 data-initial-status 经 LUX.data 翻译，AVAILABLE 用主题色、其他用琥珀色； --%>
        <%-- 按钮是否禁用取 data-maintenance（维修中禁用）。 --%>
        <%-- 用户一改日期或人数就调用它，避免旧查询结果误导用户。 --%>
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
        <%-- 接口请求失败时的兜底：不能把房间显示成可预订，也不能保留旧结果； --%>
        <%-- 维修中的房间仍显示维修状态，其余显示可订状态未知的灰色标签，按钮按 data-maintenance 恢复初始可用状态。 --%>
        <%-- 这样用户知道这次没查成功，可以重试。 --%>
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

        <%-- 并发请求序号：每次发起查询前自增并记住自己的序号，响应回来时如果序号已经不是最新（期间用户改了日期或又点了一次查询），就直接丢弃这次结果。 --%>
        <%-- 用来解决先发的请求后回来、把新结果覆盖掉的竞态问题； --%>
        <%-- invalidateAvailability 里自增序号还能让在途请求的 finally 不再启用按钮或改写文字。 --%>
        let availabilitySeq = 0;

        <%-- 让旧查询作废：序号加 1（在途请求全部失效）、房间恢复初始状态、隐藏结果框、按钮恢复可点、文字恢复查询日期。 --%>
        <%-- 只要入住/退房日期或人数发生变化就会调用它。 --%>
        function invalidateAvailability() {
          // 序号自增让所有在途请求立即失效：连它的 finally 也不能再启用按钮
          // 或用旧结果覆盖更新的状态。
          availabilitySeq++;
          resetRooms();
          setResult('hidden', '');
          button.disabled = false;
          button.textContent = LUX.t('detail.checkDates');
        }

        <%-- 监听入住日期 change：把退房日期输入框的 min 改成入住日（为空时用 today），并作废上一次查询结果； --%>
        <%-- 下面还监听退房日期和人数变化的 change，同样调用 invalidateAvailability。 --%>
        <%-- 所以改完条件后必须重新点查询日期，页面不会拿旧结果糊弄人。 --%>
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
        <%-- 查询表单提交处理：preventDefault 阻止页面刷新； --%>
        <%-- 日期没填全就直接返回； --%>
        <%-- requestSeq = ++availabilitySeq 记下本次请求序号，按钮禁用并改成查询中，清空结果框。 --%>
        <%-- 然后拼查询串并调 LUX.api('GET', query) → GET /api/bookings/availability。 --%>
        <%-- 响应必须包含 rooms 数组，否则主动抛错进入 catch。 --%>
        <%-- 成功后逐间 applyRoomState，并按 availableRooms 是否大于 0 显示汇总或所选日期无房。 --%>
        <%-- catch 里如果这次请求已过期就忽略，否则 markRoomsUnknown 并显示查询失败； --%>
        <%-- finally 只在仍是最新请求时恢复按钮，防止旧请求把新请求的查询中状态提前解除。 --%>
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

        <%-- 预订按钮点击：把 roomId（data-book-room）、当前入住/退房日期、人数拼成 URLSearchParams，然后 window.location.href = ctx + /book? + 参数，浏览器整页跳转到预订向导。 --%>
        <%-- 日期没选时传空串，book.jsp 第 1 步会让用户补选； --%>
        <%-- 未登录时 ViewServlet.book() 会重定向到 /login?next=原地址，登录后跳回来； --%>
        <%-- 服务端还会校验日期格式、退房必须晚于入住、人数夹到房间容量以内。 --%>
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
        <%-- 页面加载约 300 毫秒后平滑滚动到 #rooms-section（与 React 对照版行为一致）。 --%>
        <%-- 如果 app.js 在语言切换后的现场还原中设置了 window.LUX_SUPPRESS_AUTO_SCROLL，就跳过自动滚动，避免把用户还原的滚动位置又拉走。 --%>
        setTimeout(function () {
          if (window.LUX_SUPPRESS_AUTO_SCROLL) return;
          const section = document.getElementById('rooms-section');
          if (section) section.scrollIntoView({ behavior: 'smooth', block: 'start' });
        }, 300);
      })();
    </script>
  </c:otherwise>
</c:choose>

<%-- 静态包含页脚：footer.jspf 先输出 </main> 闭合 navbar.jspf 打开的标签，再渲染页脚内容并关闭 body / html； --%>
<%-- 页脚里的订阅表单由 app.js 处理成纯前端提示。 --%>
<%@ include file="includes/footer.jspf" %>
</body>
</html>
