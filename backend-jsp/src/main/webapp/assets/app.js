// 【文件导读】app.js 是主站（backend-jsp 这套 JSP 页面）所有页面共用的浏览器端脚本，由 includes/head.jspf 里的 <script src='${ctx}/assets/app.js'></script> 引入，
// 所以 home、hotel-detail、book、login、register、customer-dashboard、staff-dashboard、admin-dashboard、about、contact 这些页面都会加载它（head.jspf 在每页 <head> 末尾统一引入）。
// 它负责的事情：① 把服务端 Session 里的登录用户（head.jspf 用 data-* 属性渲染在 <body> 上）同步成 localStorage 里的 user 对象（含 JWT），供各页面脚本调用 REST 接口；
// ② 提供全局对象 window.LUX（界面文案翻译 t、数据字典翻译 data、HTML 转义 escape、金额/时间格式化、读写本地用户、带自动刷新令牌的 fetch 封装 api、提示条 toast、按钮忙碌态 busy）；
// ③ 导航栏交互（移动端菜单、通知铃铛下拉、语言切换、退出登录清身份、登录/注册密码显示切换、页脚订阅表单）；④ 站内通知的定时拉取、未读渲染、标记已读/全部已读；
// ⑤ 切换语言时保存并还原滚动位置、表单输入、激活页签、预订向导状态；⑥ 卡片滚动入场动效。
// 依赖的全局变量与 DOM：body 上的 data-context（应用上下文路径 ctx，如空串或 /hotel）、data-lang（zh/en）、data-user-id/data-role/data-email/data-first-name/data-last-name/data-phone/data-profile-image/data-access-token/data-refresh-token（全部由 head.jspf 从服务端 viewUser 输出）；
// window.LUX_I18N（整张界面文案表 JSON，head.jspf 用 ${msg.jsonAll()} 注入）与 window.LUX_DATA（中文数据词典，${msg.jsonData()} 注入）；
// DOM id 有 mobile-menu、notif-dropdown、lux-toast-stack（由脚本动态创建），以及 data-tab/data-dash-tab/data-admin-tab、data-notif-*、data-password-toggle、data-newsletter、.lux-reveal 等标记。
// 初始化方式：脚本一加载就先执行顶部同步逻辑（挂 lux-motion 类、把 Session 用户同步到 localStorage、定义 window.LUX），真正的 DOM 绑定全部放进文件末尾的 DOMContentLoaded 回调，
// 按 initToggles → initNotifications → restoreActiveTab → restoreLanguageSnapshot → initReveals 的顺序执行，最后根据 URL 上的 login=1 / register=1 弹出成功提示。
// 浏览器端与服务端的分工：页面跳转、JSP 首屏渲染、Session 登录态由服务端 ViewServlet + JSP 完成；本脚本只负责“不刷新页面的局部交互”和通过 fetch 调用 /api/** 的 JSON 接口（如通知、收藏、评价、下单、支付、个人资料）。
// 所有接口路径都会拼成 ctx + '/api' + path，例如 LUX.api('GET', '/notifications/user/7') 实际请求 GET {ctx}/api/notifications/user/7。
// 统一请求封装 LUX.api 的错误约定：带上 localStorage 里 user.accessToken 作为 Authorization: Bearer 头；收到 401 且本地有 refreshToken 时先调 POST /api/auth/refresh 换新访问令牌并只重试一次（options.retried 防死循环）；
// HTTP 状态非 2xx 时优先取响应 JSON 的 message/error 字段，没有就取原始文本，再没有就拼 'HTTP ' + 状态码，统一 throw new Error(...)；调用方用 try/catch 捕获后通常执行 LUX.toast(e.message, 'error') 提示用户。
// 阅读建议：每个函数上方的注释都写明了触发时机、请求路径/参数、成功如何改页面、失败如何提示以及为什么这样判断；
// 答辩时可以从“页面按钮 → 事件监听 → LUX.api → API Servlet → JSON → 更新 DOM/提示条”这条链路来讲。
(function () {
  // 整个文件包在一个立即执行函数（IIFE）里：定义完立刻调用，函数内部声明的变量不会泄漏到 window 全局；
  // 只有最后显式挂到 window.LUX、window.luxIcon 的东西才能被别的脚本使用。
  // 'use strict' 打开严格模式：未声明的变量赋值会直接报错，帮助尽早发现拼写错误。
  'use strict';

  // 从 <body> 的 data-* 属性读取服务端渲染的页面上下文。
  // 浏览器把 data-user-id 这种连字符属性映射为 dataset.userId（驼峰命名）；这些值来自 head.jspf：
  // data-context=${ctx} 是应用上下文路径，data-lang=${lang} 是当前语言，其余 data-* 来自 Session 里的 viewUser。
  // 用 || '' / || 'zh' 兜底，避免属性为空时得到 undefined。
  const body = document.body;
  const ctx = body.dataset.context || '';
  const lang = body.dataset.lang || 'zh';
  const ui = window.LUX_I18N || {};
  const dataI18n = window.LUX_DATA || {};

  // 动效改为按需启用：只有脚本执行后才挂上这个类，保证禁用 JS 时内容依然可见。
  document.documentElement.classList.add('lux-motion');
  // 检测操作系统/浏览器是否开启了“减少动态效果”偏好：有的用户会因晕动症关闭动画，此时后续的滚动入场动画直接显示最终状态。
  // 先判断 window.matchMedia 是否存在，兼容不支持该 API 的老浏览器。
  const reducedMotion = window.matchMedia
    && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  // 两个 sessionStorage 键：RESTORE_KEY 存语言切换前的页面现场快照（仅当前标签页有效，关掉标签页自动清除）；
  // ACTIVE_TAB_KEY 存“刷新后要重新点开的页签”，例如用户中心保存资料后写入 profile，刷新回来仍停在“编辑资料”。
  const RESTORE_KEY = 'lux:lang-restore';
  const ACTIVE_TAB_KEY = 'lux:active-tab';

  // 读取语言切换前的现场快照。sessionStorage 里只有字符串，所以要用 JSON.parse 还原成对象（JSON 是前后端常用的键值对文本格式）；
  // 没存过时 getItem 返回 null，用 'null' 兜底后 parse 得到 null；JSON 损坏时 parse 会抛异常，catch 后同样返回 null，调用方按“没有快照”处理。
  function readRestore() {
    try {
      return JSON.parse(sessionStorage.getItem(RESTORE_KEY) || 'null');
    } catch (e) {
      return null;
    }
  }

  // 找出当前处于激活状态的标签页按钮（普通页签、用户中心、管理后台三种标记），
  // 供语言切换刷新后重新点回同一个页签。
  // 语言切换会整页跳转，刷新后需要知道用户原本停在哪个页签。这里在跳转前扫描页面上的页签按钮：
  // 普通详情页用 data-tab（如 rooms/overview），用户中心用 data-dash-tab（如 bookings/profile），管理后台用 data-admin-tab。
  // 判断“激活”的依据是按钮 class 里带 bg-primary 或 border-primary（各页面把选中态写成这两个 Tailwind 类）；
  // 正则 (^|\s)(bg-primary|border-primary)(\s|$) 用空白边界匹配，避免把 bg-primary-dark 误判成 bg-primary。
  // getClientRects().length 为 0 说明元素被隐藏（如移动端菜单里的按钮），跳过它；找到后返回 { attr: 属性名, value: 属性值 }，找不到返回 null。
  function captureActiveTab() {
    const candidates = document.querySelectorAll('[data-tab],[data-dash-tab],[data-admin-tab]');
    for (let i = 0; i < candidates.length; i++) {
      const el = candidates[i];
      if (!el.getClientRects().length) continue;
      if (/(^|\s)(bg-primary|border-primary)(\s|$)/.test(el.className)) {
        const attr = el.hasAttribute('data-tab') ? 'data-tab'
          : el.hasAttribute('data-dash-tab') ? 'data-dash-tab' : 'data-admin-tab';
        return { attr: attr, value: el.getAttribute(attr) };
      }
    }
    return null;
  }

  // 语言切换前保存现场：当前路径、滚动位置、已填写的表单字段、激活页签，
  // 以及预订向导暴露出来的向导状态。
  // 触发时机：点击导航栏 [data-lang-toggle] 按钮、页面即将整页跳转前调用。
  // 保存内容：时间戳 ts（还原时判断快照是否过期）、当前路径 pathname、滚动位置 scrollY、所有带 id 的表单字段值 fields、当前激活页签 tab。
  // 遍历 input[id],select[id],textarea[id] 时跳过 file（文件无法用字符串还原）、password（出于安全不把密码写进 sessionStorage）、hidden（隐藏字段由服务端重新渲染，不该被旧值覆盖）。
  // 复选框/单选框只记 '1' 或 '0'（是否选中），其余记 el.value。
  // 如果当前页是预订页，booking-wizard.js 会把 window.LUX_WIZARD_STATE 暴露成函数，这里额外调用它把向导步骤、优惠码、支付方式、日期人数等一起存下；
  // 调用包 try/catch，避免向导脚本异常导致语言切换失败。最后 JSON.stringify 写入 sessionStorage；隐私模式等导致 sessionStorage 不可用时 catch 忽略，语言切换的跳转本身照常进行。
  function saveLanguageSnapshot() {
    const fields = {};
    document.querySelectorAll('input[id],select[id],textarea[id]').forEach(function (el) {
      if (el.type === 'file' || el.type === 'password' || el.type === 'hidden') return;
      fields[el.id] = (el.type === 'checkbox' || el.type === 'radio') ? (el.checked ? '1' : '0') : el.value;
    });
    const snapshot = {
      ts: Date.now(),
      path: window.location.pathname,
      scrollY: window.scrollY,
      fields: fields,
      tab: captureActiveTab()
    };
    if (typeof window.LUX_WIZARD_STATE === 'function') {
      try {
        snapshot.wizard = window.LUX_WIZARD_STATE();
      } catch (e) {
        snapshot.wizard = null;
      }
    }
    try {
      sessionStorage.setItem(RESTORE_KEY, JSON.stringify(snapshot));
    } catch (e) {
      // sessionStorage 可能不可用；此时跳过快照，语言切换本身的跳转仍照常进行。
    }
  }

  // 刷新后还原现场：仅当仍停留在同一路径、且快照生成时间在 30 秒内才生效，
  // 避免用户后续的正常访问被旧快照干扰。
  // 触发时机：页面 DOMContentLoaded 之后调用，用于还原“刚刚因切换语言而刷新”的页面现场。
  // 先读快照，无论是否有效都立刻 removeItem，保证快照只用一次，不会影响用户之后的正常访问。
  // 生效条件有两个：路径必须和快照时相同（防止用户手动跳到别的页面还被旧快照改表单），且距保存不超过 30 秒（30000 毫秒）。
  // 还原步骤：
  // ① 设置 window.LUX_SUPPRESS_AUTO_SCROLL = true，hotel-detail.jsp 约 300 毫秒后的“自动滚动到房型列表”会检查这个标志并跳过，避免覆盖我们恢复的滚动位置；
  // ② 按 id 找回元素，把之前保存的值填回去（checkbox/radio 用 checked，其余用 value）；
  // ③ 如果之前有激活页签，在页面上找到属性值相同的按钮并调用 click()，相当于替用户重新点一下，页面自己的页签脚本会展开对应面板；
  // ④ 如果快照里有向导状态且页面注册了 window.LUX_WIZARD_RESTORE，就交给 booking-wizard.js 还原步骤和输入；
  // ⑤ 滚动位置用 requestAnimationFrame 后再滚一次、60 毫秒后再补一次，因为图片/字体/页签内容刚恢复时页面高度可能还在变化，补一次更稳；
  // ⑥ 1600 毫秒后把 LUX_SUPPRESS_AUTO_SCROLL 复位，避免影响之后的交互。
  function restoreLanguageSnapshot() {
    const snapshot = readRestore();
    if (!snapshot) return;
    try {
      sessionStorage.removeItem(RESTORE_KEY);
    } catch (e) {
      // 忽略异常：清理失败不影响后续流程。
    }
    if (snapshot.path !== window.location.pathname || Date.now() - (snapshot.ts || 0) > 30000) {
      return;
    }
    // 暂时抑制页面的自动滚动，避免刚恢复的滚动位置被其它脚本覆盖。
    window.LUX_SUPPRESS_AUTO_SCROLL = true;
    Object.keys(snapshot.fields || {}).forEach(function (id) {
      const el = document.getElementById(id);
      if (!el) return;
      if (el.type === 'checkbox' || el.type === 'radio') {
        el.checked = snapshot.fields[id] === '1';
      } else {
        el.value = snapshot.fields[id];
      }
    });
    if (snapshot.tab) {
      const selector = '[' + snapshot.tab.attr + ']';
      const target = Array.prototype.slice.call(document.querySelectorAll(selector))
        .find(function (el) { return el.getAttribute(snapshot.tab.attr) === snapshot.tab.value; });
      if (target) target.click();
    }
    if (typeof window.LUX_WIZARD_RESTORE === 'function' && snapshot.wizard) {
      try {
        window.LUX_WIZARD_RESTORE(snapshot.wizard);
      } catch (e) {
        // 忽略异常：向导状态还原失败时保持默认步骤与空表单。
      }
    }
    const top = Number(snapshot.scrollY) || 0;
    requestAnimationFrame(function () {
      window.scrollTo(0, top);
      setTimeout(function () { window.scrollTo(0, top); }, 60);
    });
    setTimeout(function () { window.LUX_SUPPRESS_AUTO_SCROLL = false; }, 1600);
  }

  // 触发时机：DOMContentLoaded 时调用。customer-dashboard.jsp 保存资料成功后先写 sessionStorage 的 lux:active-tab = 'profile' 再刷新页面，
  // 这里读出该值并立即删除（一次性），然后在三种页签按钮里找属性值相同的那个并 click()，让页面刷新后仍停在“编辑资料”页签。
  // 读取 sessionStorage 失败（被禁用）时直接 return，页签保持默认的“我的预订”，不影响页面使用。
  function restoreActiveTab() {
    let value = null;
    try {
      value = sessionStorage.getItem(ACTIVE_TAB_KEY);
      if (value) sessionStorage.removeItem(ACTIVE_TAB_KEY);
    } catch (e) {
      return;
    }
    if (!value) return;
    const candidates = document.querySelectorAll('[data-tab],[data-dash-tab],[data-admin-tab]');
    for (let i = 0; i < candidates.length; i++) {
      const el = candidates[i];
      const key = el.getAttribute('data-tab') || el.getAttribute('data-dash-tab') || el.getAttribute('data-admin-tab');
      if (key === value) {
        el.click();
        return;
      }
    }
  }

  // 【全局工具对象 LUX】挂在 window 上，页面内联脚本、booking-wizard.js、admin-dashboard.js 都通过它复用同一套能力，
  // 避免每个页面重复写 fetch、提示条和翻译逻辑。下面逐个方法说明：ctx/lang 是当前上下文路径和语言，其余是函数。
  // 约定：所有方法都以 LUX.xxx(...) 形式调用，例如 LUX.api('PUT', '/bookings/5/cancel')、LUX.toast('保存成功', 'success')。
  // LUX：全站共用的小工具对象，提供国际化文案、数据字典翻译、JSON 接口调用、
  // 提示条、按钮忙碌态等能力。文案与数据字典由 head.jspf 内联注入。
  const LUX = window.LUX = {
    ctx,
    lang,
    // t(key, vars)：界面文案翻译。ui 是 head.jspf 注入的 window.LUX_I18N（服务端 Messages.jsonAll() 输出的整张 key→文案 表）。
    // 先用 ui[key] 取当前语言文案，取不到就把 key 本身显示出来（方便开发时发现缺失的文案键，而不是空白）。
    // vars 用于模板占位符：例如文案是 '共 {count} 条新消息'，传 { count: 3 } 就会把 {count} 替换成 3；
    // 用 split/join 而不是正则替换，可以避免值里的 $ 等字符被正则当成特殊符号；值为 null/undefined 时替换成空串。
    t(key, vars) {
      let text = ui[key] || key;
      if (vars) {
        Object.keys(vars).forEach((name) => {
          text = text.split('{' + name + '}').join(vars[name] == null ? '' : vars[name]);
        });
      }
      return text;
    },
    // data(value)：数据字典翻译，把后端返回的英文枚举/固定名称翻成中文，例如房态 AVAILABLE、角色 ADMIN、通知标题。
    // 只有中文界面（lang === 'zh'）才查 dataI18n（window.LUX_DATA）；英文界面原样返回英文。
    // value 为 null/undefined 时返回空串，避免页面出现 'null' 字样；词典里没有的值原样返回，属于正常降级。
    data(value) {
      if (lang !== 'zh' || value == null) return value == null ? '' : value;
      return dataI18n[value] || value;
    },
    // escape(value)：HTML 转义，防 XSS（跨站脚本攻击）。本文件很多地方用字符串加号拼接 HTML 再赋给 innerHTML（没有用反引号模板字符串），
    // 如果直接把用户输入或数据库里的内容拼进去，恶意内容里的 <script>、onerror= 等会被浏览器当代码执行；
    // 先转义 & < > " ' 五个字符（& 必须最先转，否则会把后面生成的 &lt; 再转成 &amp;lt;），浏览器只会把它们当普通文字显示。
    // 例子：escape('<img src=x onerror=alert(1)>') 得到 &lt;img src=x onerror=alert(1)&gt;，显示为文本而不是图片。
    escape(value) {
      return String(value == null ? '' : value)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
    },
    // money(value)：把金额数字格式化成带人民币符号的字符串，例如 1280 → ¥1,280.00。
    // Number(value || 0) 先转成数字，传空值时按 0 处理；toLocaleString 按语言选地区格式（中文 zh-CN / 英文 en-US），
    // minimumFractionDigits 与 maximumFractionDigits 都设为 2，保证始终保留两位小数。admin-dashboard.js 的图表提示框用它显示营收。
    money(value) {
      const number = Number(value || 0);
      return '¥' + number.toLocaleString(lang === 'zh' ? 'zh-CN' : 'en-US', {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2
      });
    },
    // dateTime(value)：把后端返回的 ISO 时间字符串（如 2026-12-21T14:30:00）转成当前语言环境下的本地可读时间。
    // new Date(value) 解析失败时 getTime() 为 NaN，此时原样返回字符串而不是显示 Invalid Date；空值直接返回空串，避免页面上出现多余文字。
    dateTime(value) {
      if (!value) return '';
      const date = new Date(value);
      return isNaN(date.getTime()) ? String(value) : date.toLocaleString(lang === 'zh' ? 'zh-CN' : 'en-US');
    },
    // user()：从 localStorage 读取当前登录用户对象（含 userId、email、role、accessToken、refreshToken 等）。
    // localStorage 按浏览器域名长期保存字符串，所以存进去时要 JSON.stringify，读出来要 JSON.parse；没登录或数据损坏时返回 null。
    // 各页面脚本用 if (!LUX.user()) 判断“浏览器认为是否已登录”，例如 hotel-detail.jsp 点收藏前提示先登录。
    user() {
      try {
        return JSON.parse(localStorage.getItem('user') || 'null');
      } catch (e) {
        return null;
      }
    },
    // saveUser(user)：把用户对象写入 localStorage 的 'user' 键；传 null 表示清除登录身份（退出登录或刷新令牌失败时调用）。
    // 注意 localStorage 里的令牌只是浏览器端缓存，真正校验身份的仍是服务端：每次请求 JWT 会经 JwtAuthFilter 验签并查库。
    saveUser(user) {
      if (user) localStorage.setItem('user', JSON.stringify(user));
      else localStorage.removeItem('user');
    },
    // api(method, path, payload, options)：全站统一的 REST 请求封装。async 表示函数返回 Promise，await 用来等待异步结果，调用方写 const data = await LUX.api(...)。
    // fetch 是浏览器内置的网络请求 API，返回 Promise；JSON 是前后端交换数据用的文本格式。
    // 参数：method 是 HTTP 方法（GET/POST/PUT/PATCH/DELETE）；path 是去掉 /api 前缀的接口路径，如 '/notifications/user/7'；
    // payload 可选：普通对象会被 JSON.stringify 并设置 Content-Type: application/json，FormData（如头像上传）则原样发送，让浏览器自动生成 multipart 边界；
    // options.retried 是内部标记，表示这次请求已经是刷新令牌后的重试，防止无限重试。
    // 拼 URL：ctx + '/api' + path，ctx 是 body 的 data-context，部署为根应用时是空串，部署在 /hotel 下时是 '/hotel'。
    // 例子：LUX.api('PUT', '/bookings/5/cancel') 实际发出 PUT {ctx}/api/bookings/5/cancel，空 payload 不发送请求体。
    // 返回：解析后的 JSON 数据（DELETE 等无响应体时返回 null）。
    async api(method, path, payload, options) {
      const opts = options || {};
      const headers = {};
      const user = LUX.user();
      // 从 localStorage 取当前用户，如果有访问令牌就放进 Authorization 头，格式为 'Bearer 令牌'。
      // 服务端 JwtAuthFilter 读取这个头，验签并解析出邮箱，再查库确认用户仍存在且状态正常，才能通过接口鉴权。
      if (user && user.accessToken) headers.Authorization = 'Bearer ' + user.accessToken;
      let requestBody;
      // 请求体分两种：FormData 用于文件上传（如 customer-dashboard.jsp 的 LUX.api('POST', '/users/profile-image', formData)），
      // 不能手动设置 Content-Type，否则浏览器不会补上 boundary，服务端就解析不了文件；
      // 其它非 undefined 的 payload 一律当 JSON 发送。
      if (payload instanceof FormData) {
        requestBody = payload;
      } else if (payload !== undefined) {
        headers['Content-Type'] = 'application/json';
        requestBody = JSON.stringify(payload);
      }
      const response = await fetch(ctx + '/api' + path, {
        method,
        headers,
        body: requestBody,
        credentials: 'same-origin'
      });
      // 401 表示“没登录或访问令牌过期”。如果本地还存着 refreshToken 且这次不是重试，就先尝试用刷新令牌换新的访问令牌，
      // 换成功后把同一个请求重发一次并标记 retried: true；如果刷新也失败（refresh 返回 false），继续往下走把原 401 的错误抛给调用方。
      // 为什么只重试一次：避免服务端一直返回 401 时陷入死循环。
      // 注意 403（已登录但角色不够）不会触发刷新，直接抛错让页面提示无权限。
      if (response.status === 401 && user && user.refreshToken && !opts.retried) {
        const refreshed = await LUX.refresh(user);
        if (refreshed) return LUX.api(method, path, payload, { retried: true });
      }
      const text = await response.text();
      let data = null;
      if (text) {
        try {
          data = JSON.parse(text);
        } catch (e) {
          data = text;
        }
      }
      // fetch 只有在网络层失败时才 reject，HTTP 4xx/5xx 仍会正常返回，所以这里主动判断 response.ok（状态码 200~299）。
      // 失败时优先取后端 JSON 里的 message 或 error 字段（BaseApiServlet.writeError 统一写成 {message: ...}），
      // 其次用原始响应文本，最后兜底 'HTTP ' + 状态码；抛出 Error 后，调用方的 catch 就能用 e.message 显示具体原因。
      // 例如重复评价返回 400 {message: 'You have already reviewed this hotel'}，页面 toast 就会显示这句英文提示。
      if (!response.ok) {
        const message = data && (data.message || data.error) ? (data.message || data.error) : text;
        throw new Error(message || ('HTTP ' + response.status));
      }
      return data;
    },
    // refresh(user)：用刷新令牌换新的访问令牌，由 LUX.api 在收到 401 时自动调用，一般不需要页面脚本直接调用。
    // 请求：POST {ctx}/api/auth/refresh，JSON 体 { refreshToken: user.refreshToken }，对应服务端 AuthServlet.refresh()。
    // 成功：服务端返回新的 accessToken（以及原 refreshToken 和最新用户资料），这里用 Object.assign 合并回原来的 user 对象并写回 localStorage，返回 true。
    // 失败：HTTP 非 2xx（刷新令牌过期/用户被删）时清空本地用户并返回 false，用户下次操作会被要求重新登录；网络异常 catch 后也返回 false。
    async refresh(user) {
      try {
        const response = await fetch(ctx + '/api/auth/refresh', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ refreshToken: user.refreshToken })
        });
        if (!response.ok) {
          LUX.saveUser(null);
          return false;
        }
        const data = await response.json();
        LUX.saveUser(Object.assign({}, user, {
          accessToken: data.accessToken,
          refreshToken: data.refreshToken || user.refreshToken
        }));
        return true;
      } catch (e) {
        return false;
      }
    },
    // toast(message, type)：右上角轻提示条。type 支持 'error'（红色，图标 i-alert-circle）、'info'（蓝色）和默认的成功（绿色，图标 i-check-circle）。
    // 第一次调用时动态创建容器 #lux-toast-stack 并挂到 body（fixed top-24 right-6 纵向排列），之后复用同一个容器。
    // 内容用 LUX.escape(message) 转义后再拼进 innerHTML，防止错误信息里混入 HTML；
    // 4200 毫秒后加 opacity-0 淡出，再等 300 毫秒把节点从 DOM 移除，避免提示条越堆越多。
    // 例子：登录成功提示 LUX.toast(LUX.t('login.success'), 'success') 显示在页面右上角，4 秒多后自动消失。
    toast(message, type) {
      const tone = type === 'error'
        ? 'bg-red-500'
        : type === 'info'
          ? 'bg-blue-500'
          : 'bg-emerald-500';
      const icon = type === 'error' ? 'i-alert-circle' : 'i-check-circle';
      let stack = document.getElementById('lux-toast-stack');
      if (!stack) {
        stack = document.createElement('div');
        stack.id = 'lux-toast-stack';
        stack.className = 'fixed top-24 right-6 z-[100] flex flex-col gap-3';
        document.body.appendChild(stack);
      }
      const node = document.createElement('div');
      node.className = 'lux-toast ' + tone + ' text-white rounded-xl shadow-lg px-6 py-4 flex items-center gap-3 min-w-[260px] max-w-sm';
      node.innerHTML = '<svg class="icon w-5 h-5"><use href="#' + icon + '"/></svg>' +
        '<span class="text-sm font-medium">' + LUX.escape(message) + '</span>';
      stack.appendChild(node);
      setTimeout(function () {
        node.classList.add('opacity-0');
        setTimeout(function () { node.remove(); }, 300);
      }, 4200);
    },
    // busy(button, busy, label)：按钮忙碌态工具，防止用户连续点击造成重复提交。
    // busy 为 true 时：把按钮原始 innerHTML 存进 dataset.original、禁用按钮（disabled = true，浏览器会阻止再次点击和表单提交）、
    // 加 opacity-60 与 cursor-not-allowed 变灰，如果传了 label 就把按钮文字换成“处理中…”之类的提示；
    // busy 为 false 时：恢复可点击、移除变灰样式，并用 dataset.original 还原原来的图标和文字。
    // 目前各页面多是自己手写 disabled，这个方法是留给页面脚本统一使用的备用工具；button 为空时直接返回，避免空指针报错。
    busy(button, busy, label) {
      if (!button) return;
      if (busy) {
        button.dataset.original = button.innerHTML;
        button.disabled = true;
        button.classList.add('opacity-60', 'cursor-not-allowed');
        if (label) button.textContent = label;
      } else {
        button.disabled = false;
        button.classList.remove('opacity-60', 'cursor-not-allowed');
        if (button.dataset.original) button.innerHTML = button.dataset.original;
      }
    }
  };

  // 把服务端登录后下发的 JWT 写回 localStorage，这样各页面脚本仍可继续调用
  // 原有的 REST 接口，无需改动请求逻辑。
  // 为什么要把服务端 Session 里的用户再写一份到 localStorage：主站页面跳转走 Session（JSESSIONID Cookie），
  // 而各页面的收藏、评价、下单、通知等操作走 /api/** REST 接口，接口用 Authorization: Bearer JWT 鉴权，
  // 所以 head.jspf 把 viewUser 的字段（含两个令牌）输出到 body 的 data-* 上，这里组装成与 /api/auth/login 响应结构一致的 user 对象存进 localStorage。
  // 例子：用户在 login.jsp 提交表单 → ViewServlet 校验通过后把 ViewUser 存进 Session 并重定向 /home?login=1 →
  // home 页面 head.jspf 渲染 data-user-id 和 data-access-token → app.js 执行到这里，把令牌写进 localStorage，之后 hotel-detail.jsp 点收藏时 LUX.api 就能带上令牌。
  // 反向兜底：如果 body 上 data-user-id 为空（服务端认为未登录），说明 Session 里没有用户（例如刚退出登录或会话过期），
  // 就清掉 localStorage 里可能残留的上一次登录信息，保证“页面看到的登录态”和“浏览器脚本认为的登录态”一致，不会出现页头显示未登录、脚本却还拿着旧令牌的情况。
  // 老师可能追问：为什么不用 Cookie 存 JWT？答：页面导航依赖 Session 是 JSP 主站的简单做法；REST 接口设计成无状态 JWT，方便对照版 React 等其它客户端调用，localStorage 只是浏览器端的令牌缓存。
  if (body.dataset.accessToken && body.dataset.userId) {
    LUX.saveUser({
      userId: Number(body.dataset.userId),
      email: body.dataset.email || '',
      role: body.dataset.role || 'CUSTOMER',
      firstName: body.dataset.firstName || '',
      lastName: body.dataset.lastName || '',
      phone: body.dataset.phone || '',
      profileImage: body.dataset.profileImage || '',
      accessToken: body.dataset.accessToken,
      refreshToken: body.dataset.refreshToken || ''
    });
  } else if (!body.dataset.userId) {
    // 以服务端会话为准：渲染为未登录状态时，清掉上一次登录/登出残留在
    // localStorage 中的身份信息和 JWT。
    LUX.saveUser(null);
  }

  // icon(name, classes)：生成一个引用 SVG 雪碧图的图标 HTML，例如 icon('i-check', 'w-4 h-4') 输出 <svg class='icon w-4 h-4'><use href='#i-check'/></svg>。
  // 图标定义都在 head.jspf 引入的 /assets/icons.svg 里（通过 <use href='#id'> 引用），所以这里只要拼出 id 和尺寸类即可。
  // 只用于拼接已知的固定图标名（如通知对勾），不接收用户输入，因此不存在注入风险；末尾会把它挂到 window.luxIcon 供其它脚本使用。
  function icon(name, classes) {
    return '<svg class="icon ' + (classes || 'w-5 h-5') + '"><use href="#' + name + '"/></svg>';
  }

  // 通知正文的“英文句型 → 中文”正则翻译表，每项是 [匹配整句的正则, 生成中文的函数]。
  // 为什么需要它：notifications 表里的 title 和 message 是下单、支付、取消、退款时写入的英文固定句型（如 'Your reservation at ..., Room ... is pending payment.'），
  // 服务端 Messages.notificationMessage 负责 JSP 首屏渲染时的翻译；而通知铃铛每 10 秒通过 REST 重新拉取后由本脚本重绘，所以这里用同样思路在前端再翻一次。
  // 正则里的括号是捕获组，匹配成功后 m[1]、m[2] 就是酒店名、房号、金额等动态部分；m[2] 里的状态枚举还会再经过 LUX.data 翻成中文。
  // 如实说明限制：只覆盖当前系统实际写入的这 7 种句型，新增通知类型如果没补规则，就会原样显示英文，不会报错。
  const NOTIFICATION_PATTERNS = [
    [/^Your reservation at (.+), Room (.+) is pending payment\.$/, function (m) { return '您在' + m[1] + m[2] + '号房的预订正在等待付款。'; }],
    [/^Customer (.+) created booking ID #(\d+) for (.+)\.$/, function (m) { return '客户' + m[1] + '创建了预订 #' + m[2] + '（' + m[3] + '）。'; }],
    [/^Your payment of ¥(.+) for Room (.+) at (.+) is successful\.$/, function (m) { return '您支付 ¥' + m[1] + '（' + m[3] + ' ' + m[2] + '号房）已成功。'; }],
    [/^Your payment of ¥(.+) for Room (.+) has been successfully refunded to your original payment method\.$/, function (m) { return '您为' + m[2] + '号房支付的 ¥' + m[1] + ' 已成功退回原支付方式。'; }],
    [/^Your refund of \$(.+) for Booking ID: (\d+) has been processed\.$/, function (m) { return '您的退款 $' + m[1] + '（预订号 ' + m[2] + '）已处理。'; }],
    [/^Your booking reservation status for Room (.+) has been updated to (.+)\.$/, function (m) { return '您' + m[1] + '号房的预订状态已更新为' + LUX.data(m[2]) + '。'; }],
    [/^Booking ID #(\d+) status updated to (.+)\.$/, function (m) { return '预订 #' + m[1] + ' 的状态已更新为' + LUX.data(m[2]) + '。'; }]
  ];

  // translateNotification(notification)：翻译一条通知的标题和正文，返回 { title, message }。
  // 英文界面（lang !== 'zh'）直接原样返回；中文界面下标题用 LUX.data 查词典（标题是固定短语，如 New Booking Reservation），
  // 正文依次用上面的正则去 exec（exec 找到匹配返回数组，否则返回 null），第一条匹配成功就调用对应的生成函数并 break；
  // 全都不匹配时 message 保持英文原文（降级显示，不丢信息）。
  function translateNotification(notification) {
    if (lang !== 'zh') return { title: notification.title, message: notification.message };
    const result = { title: LUX.data(notification.title), message: notification.message };
    for (let i = 0; i < NOTIFICATION_PATTERNS.length; i++) {
      const match = NOTIFICATION_PATTERNS[i][0].exec(notification.message || '');
      if (match) {
        result.message = NOTIFICATION_PATTERNS[i][1](match);
        break;
      }
    }
    return result;
  }

  // notificationItem(notification)：把一条未读通知拼成下拉列表里的一行 HTML。
  // 结构：左侧两行分别是标题和正文（都经过 LUX.escape 转义，防止通知内容里的特殊字符破坏 HTML 结构），
  // 右侧是带 data-notif-id='通知主键' 的对勾按钮，点击后由 initNotifications 里的事件委托统一处理“标为已读”。
  // 注意 title 属性也做了转义，因为属性值同样可能被注入。
  function notificationItem(notification) {
    const text = translateNotification(notification);
    return '<div class="p-4 border-b border-gray-50 text-xs flex justify-between items-center gap-3 hover:bg-luxury-bg transition bg-primary/5 font-semibold">' +
      '<div class="flex-1">' +
      '<div class="text-gray-800 font-bold mb-0.5">' + LUX.escape(text.title) + '</div>' +
      '<div class="text-gray-500 font-normal">' + LUX.escape(text.message) + '</div>' +
      '</div>' +
      '<button type="button" data-notif-id="' + notification.notificationId + '" class="p-1.5 hover:bg-primary/10 text-primary hover:text-primary-dark rounded-full transition shrink-0" title="' + LUX.escape(LUX.t('nav.markAsRead')) + '">' +
      icon('i-check', 'w-4 h-4') + '</button></div>';
  }

  // renderNotifications(list)：根据接口返回的通知数组重绘导航栏铃铛相关区域。
  // 只关心未读通知：fresh = list.filter(n => !n.readStatus)，已读的不再显示（页面设计是“只显示未读”，点对勾或全部已读后它们会消失）。
  // 同步更新页面上所有匹配元素（可能有多个，例如桌面端和移动端）：
  // [data-notif-badge] 红点数字，未读为 0 时加 hidden 隐藏；[data-notif-count-label] 显示“N 条新消息 / 暂无新消息”，用 LUX.t 的 {count} 占位符；
  // [data-notif-clear] “全部已读”按钮，没有未读时隐藏；[data-notif-zero] “暂无新消息”文字，有未读时隐藏；
  // [data-notif-list] 列表容器：没有未读就放一行居中的空状态文案，否则把每条通知用 notificationItem 拼起来用 join('') 一次性写入 innerHTML。
  // 页面初始的列表是 navbar.jspf 用 JSTL 渲染的；脚本重绘后 DOM 会变，所以点击事件必须用事件委托（见 initNotifications）。
  function renderNotifications(list) {
    const fresh = list.filter(function (n) { return !n.readStatus; });
    document.querySelectorAll('[data-notif-badge]').forEach(function (badge) {
      badge.textContent = fresh.length;
      badge.classList.toggle('hidden', fresh.length === 0);
    });
    document.querySelectorAll('[data-notif-count-label]').forEach(function (label) {
      label.textContent = fresh.length ? LUX.t('nav.newCount', { count: fresh.length }) : LUX.t('nav.noNewCount');
    });
    document.querySelectorAll('[data-notif-clear]').forEach(function (clear) {
      clear.classList.toggle('hidden', fresh.length === 0);
    });
    document.querySelectorAll('[data-notif-zero]').forEach(function (zero) {
      zero.classList.toggle('hidden', fresh.length > 0);
    });
    document.querySelectorAll('[data-notif-list]').forEach(function (container) {
      if (!fresh.length) {
        container.innerHTML = '<div class="p-6 text-center text-xs text-gray-400">' +
          LUX.escape(LUX.t('nav.noNewMessages')) + '</div>';
      } else {
        container.innerHTML = fresh.map(notificationItem).join('');
      }
    });
  }

  // loadNotifications()：从服务端拉取当前用户的通知并重绘。只在浏览器端认为已登录（localStorage 有 user）时请求。
  // 请求：GET {ctx}/api/notifications/user/{userId}，userId 取自 LUX.user().userId，对应 NotificationServlet.doGet，
  // 返回按创建时间倒序的 NotificationDTO 数组（字段 notificationId、userId、title、message、readStatus、createdAt）。
  // 成功：确认返回是数组后交给 renderNotifications；不是数组（异常响应）按空数组处理，避免 filter 报错。
  // 失败：catch 里故意“静默失败”不弹 toast——这个函数每 10 秒轮询一次，网络抖动或会话过期时若每次都弹错误会打扰用户；
  // 服务端首屏渲染的通知列表仍然保留显示，用户下一次操作时自然会感知到登录态问题。
  async function loadNotifications() {
    const user = LUX.user();
    if (!user) return;
    try {
      const list = await LUX.api('GET', '/notifications/user/' + user.userId);
      renderNotifications(Array.isArray(list) ? list : []);
    } catch (e) {
      // 静默失败：服务端已渲染的通知列表继续显示，不弹错误提示。
    }
  }

  // initNotifications()：绑定通知相关交互并启动轮询，DOMContentLoaded 时调用一次。
  // 事件委托：把 click 监听器挂在 document 上，而不是给每个对勾按钮单独绑定。原因是 renderNotifications 每次轮询都会用 innerHTML 重绘列表，
  // 旧按钮被销毁，直接绑在按钮上的监听器也会丢失；委托给 document 后，只要点击目标能通过 closest 找到带标记的祖先按钮就能处理，新渲染的按钮同样生效。
  // 分支一：点击某条通知的对勾（closest('[data-notif-id]')）→ PATCH {ctx}/api/notifications/{id}/read 标记单条已读 → 再调 loadNotifications 重新拉取重绘；
  // 分支二：点击“全部已读”（closest('[data-notif-mark-all]')）→ 需要已登录 → POST {ctx}/api/notifications/user/{userId}/read-all → 重绘并提示 LUX.t('nav.clearAll')。
  // 两个分支失败都用 LUX.toast(e.message, 'error') 提示；成功后 loadNotifications 会把对应条目从列表移除并更新红点。
  // 轮询：如果初始化时已登录，用 setInterval 每 10000 毫秒（10 秒）调一次 loadNotifications，让新通知（如下单、支付成功）能自动出现在铃铛里，无需手动刷新页面。
  function initNotifications() {
    document.addEventListener('click', async function (event) {
      const item = event.target.closest('[data-notif-id]');
      if (item) {
        const id = item.dataset.notifId;
        try {
          await LUX.api('PATCH', '/notifications/' + id + '/read');
          await loadNotifications();
        } catch (e) {
          LUX.toast(e.message, 'error');
        }
        return;
      }
      const markAll = event.target.closest('[data-notif-mark-all]');
      if (markAll) {
        const user = LUX.user();
        if (!user) return;
        try {
          await LUX.api('POST', '/notifications/user/' + user.userId + '/read-all');
          await loadNotifications();
          LUX.toast(LUX.t('nav.clearAll'));
        } catch (e) {
          LUX.toast(e.message, 'error');
        }
      }
    });

    const user = LUX.user();
    if (user) {
      setInterval(loadNotifications, 10000);
    }
  }

  // initToggles()：集中绑定页面上所有“开关/切换”类交互（导航栏和页脚在 head.jspf/navbar.jspf/footer.jspf 里，各页面都会出现）。
  // 下面按功能分块，每块先用 querySelectorAll 找到带特定 data-* 标记的元素，再绑定监听器；用 forEach 是因为同一个标记可能出现在多处（如桌面/移动端）。
  function initToggles() {
    // 移动端汉堡菜单（navbar.jspf 的 [data-mobile-toggle] 按钮控制 #mobile-menu 面板）。
    // 打开：移除 hidden，强制浏览器重排一次（void menu.offsetWidth 读取布局属性触发 reflow）再移除 max-h-0/opacity-0、加上 max-h-96/opacity-100，
    // 这样 CSS transition 才能从 0 高度平滑展开到目标高度；如果同一帧里同时改类，浏览器不会播放过渡动画。
    // 关闭：反向改类，320 毫秒后再加 hidden（与 CSS 的 duration-300 对应），等收起动画播完才彻底移出布局。
    // 同时更新按钮的 aria-expanded（无障碍属性，读屏软件用它知道菜单是否展开），并切换“三条横线/关闭叉”两个图标。
    document.querySelectorAll('[data-mobile-toggle]').forEach(function (button) {
      button.addEventListener('click', function () {
        const menu = document.getElementById('mobile-menu');
        if (!menu) return;
        const open = menu.classList.contains('hidden');
        if (open) {
          menu.classList.remove('hidden');
          void menu.offsetWidth;
          menu.classList.remove('max-h-0', 'opacity-0');
          menu.classList.add('max-h-96', 'opacity-100');
        } else {
          menu.classList.remove('max-h-96', 'opacity-100');
          menu.classList.add('max-h-0', 'opacity-0');
          setTimeout(function () {
            if (menu.classList.contains('max-h-0')) menu.classList.add('hidden');
          }, 320);
        }
        button.setAttribute('aria-expanded', open ? 'true' : 'false');
        const openIcon = button.querySelector('[data-icon-open]');
        const closeIcon = button.querySelector('[data-icon-close]');
        if (openIcon) openIcon.classList.toggle('hidden', open);
        if (closeIcon) closeIcon.classList.toggle('hidden', !open);
      });
    });

    // 通知铃铛按钮（[data-notif-toggle]）控制下拉框 #notif-dropdown 的显示/隐藏。
    // event.stopPropagation() 阻止点击事件冒泡到 document：因为下面还有一个“点击下拉框外部就关闭”的全局监听，
    // 如果不阻止冒泡，点铃铛打开后事件会立刻冒泡到 document，被判断为点击了外部而马上关闭，表现为“点了没反应”。
    // 打开时先移除再加 lux-dropdown 类并强制重排，让下拉动画每次都重新播放；aria-expanded 同步更新。
    document.querySelectorAll('[data-notif-toggle]').forEach(function (button) {
      button.addEventListener('click', function (event) {
        event.stopPropagation();
        const dropdown = document.getElementById('notif-dropdown');
        if (!dropdown) return;
        const open = dropdown.classList.contains('hidden');
        dropdown.classList.toggle('hidden', !open);
        if (open) {
          dropdown.classList.remove('lux-dropdown');
          void dropdown.offsetWidth;
          dropdown.classList.add('lux-dropdown');
        }
        button.setAttribute('aria-expanded', open ? 'true' : 'false');
      });
    });

    // 点击通知下拉框以外的任意位置时收起下拉框。closest('#notif-dropdown') 判断点击目标是否在下拉框内部（包括其子元素），
    // 不在内部且当前是展开状态就加 hidden 关闭；下拉框不存在或本来就隐藏时什么都不做。
    document.addEventListener('click', function (event) {
      const dropdown = document.getElementById('notif-dropdown');
      if (dropdown && !dropdown.classList.contains('hidden') && !event.target.closest('#notif-dropdown')) {
        dropdown.classList.add('hidden');
      }
    });

    // 语言切换按钮（navbar.jspf 的 [data-lang-toggle]，属性值是目标语言：当前中文时是 'en'，当前英文时是 'zh'）。
    // 服务端渲染文案（JSP 的 ${msg.t(...)}）在页面生成时已固定，所以切换语言必须整页重新请求：先 saveLanguageSnapshot() 保存现场，
    // 再用 URL 对象在当前地址上 set('lang', 目标语言)，保留原有路径和查询参数，最后改 window.location.href 触发整页跳转。
    // 例子：在 /hotel/3?checkIn=2026-05-01 点 EN → 跳转 /hotel/3?checkIn=2026-05-01&lang=en → 服务端 ViewServlet.resolveLang 读到 lang=en，写入 Session 和 lux_lang Cookie，并用英文 Messages 重新渲染页面；刷新后 restoreLanguageSnapshot 再把滚动位置和表单填回。
    document.querySelectorAll('[data-lang-toggle]').forEach(function (button) {
      button.addEventListener('click', function () {
        // 语言切换会整页跳转，先保存当前滚动位置和填写中的业务状态，
        // 刷新后由 restoreLanguageSnapshot 还原。
        saveLanguageSnapshot();
        const url = new URL(window.location.href);
        url.searchParams.set('lang', button.dataset.langToggle);
        window.location.href = url.toString();
      });
    });

    // 退出登录：监听器挂在 document 上并用第三个参数 true 开启捕获阶段。捕获阶段从上往下传播，会在 <a> 的默认跳转发生之前执行，
    // 这样一点“退出”链接就立即清掉 localStorage 里的 user（含 JWT），不用等新页面加载；选择器 a[href$='/logout'] 匹配以 /logout 结尾的链接（navbar 里的桌面和移动端退出按钮）。
    // 跳转后请求 GET /logout 到 ViewServlet.logout：销毁 Session 并重定向首页；首页渲染时 body 没有 data-user-id，脚本顶部那段兜底逻辑会再清一次 localStorage。
    // 为什么清两次：捕获阶段清理保证当前页立刻没有令牌；服务端匿名渲染后的兜底清理保证即使用户用浏览器后退缓存看到旧页面，身份也已被清除。
    // 一旦点击退出就立即清空身份与 JWT；跳转后的匿名渲染会再清一次
    // localStorage，作为兜底。
    document.addEventListener('click', function (event) {
      const link = event.target.closest('a[href$="/logout"]');
      if (!link) return;
      LUX.saveUser(null);
      try {
        localStorage.removeItem('user');
      } catch (e) {
        // 忽略异常：localStorage 清理失败不影响跳转到退出地址。
      }
    }, true);

    // 密码显示/隐藏切换按钮（login.jsp 和 register.jsp 输入框右侧的小眼睛，data-password-toggle 的值是要控制的 input 的 id，如 login-password）。
    // 点击后在 type='password'（显示圆点）和 type='text'（明文）之间切换，并同步换成 i-eye / i-eye-off 图标。
    // 只改浏览器输入框的显示方式，不改变表单提交的字段名和值；找不到对应输入框时直接返回。
    document.querySelectorAll('[data-password-toggle]').forEach(function (button) {
      button.addEventListener('click', function () {
        const input = document.getElementById(button.dataset.passwordToggle);
        if (!input) return;
        input.type = input.type === 'password' ? 'text' : 'password';
        button.innerHTML = input.type === 'password'
          ? '<svg class="icon w-4 h-4"><use href="#i-eye"/></svg>'
          : '<svg class="icon w-4 h-4"><use href="#i-eye-off"/></svg>';
      });
    });

    // 页脚邮件订阅表单（footer.jspf 的 <form data-newsletter>）。当前是纯前端演示：阻止表单默认提交（event.preventDefault，避免刷新页面），
    // 直接弹出“订阅成功”的 toast 并清空输入框，并没有调用后端接口，也不会把邮箱写进数据库。答辩时如实说明这是界面演示，不要讲成真实订阅功能。
    document.querySelectorAll('[data-newsletter]').forEach(function (form) {
      form.addEventListener('submit', function (event) {
        event.preventDefault();
        LUX.toast(LUX.t('footer.subscribeSuccess'));
        form.reset();
      });
    });
  }

  // initReveals()：卡片滚动入场动画。页面里带 .lux-reveal 类的元素（如 home.jsp 的酒店卡片）初始被 CSS 设为透明并下移 30px，
  // 因为 html 上已加 lux-motion 类，规则 html.lux-motion .lux-reveal 才会生效；没有 JS 时不会加这个类，内容保持可见，不会出现白屏。
  // 如果用户开启了“减少动态效果”（reducedMotion）或浏览器不支持 IntersectionObserver，就跳过动画，直接给所有元素加 lux-in 显示出来。
  // 否则用 IntersectionObserver 监听：元素进入视口（阈值 0.01，即露出 1%）时加 lux-in 触发 CSS 入场动画，然后 unobserve 取消监听，保证每个元素只动画一次。
  function initReveals() {
    const nodes = document.querySelectorAll('.lux-reveal');
    if (!nodes.length) return;
    if (reducedMotion || !('IntersectionObserver' in window)) {
      nodes.forEach(function (node) { node.classList.add('lux-in'); });
      return;
    }
    const observer = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (!entry.isIntersecting) return;
        entry.target.classList.add('lux-in');
        observer.unobserve(entry.target);
      });
    }, { threshold: 0.01 });
    nodes.forEach(function (node) { observer.observe(node); });
  }

  // 页面 DOM 解析完成后统一初始化。顺序有讲究：
  // ① initToggles 先绑定所有按钮事件（页签按钮的点击逻辑在各页面内联脚本里，更早已绑定），
  // ② initNotifications 绑定通知点击并开启轮询，
  // ③ restoreActiveTab / restoreLanguageSnapshot 可能会调用页签按钮的 click()，所以放在事件绑定之后，
  // ④ initReveals 启动滚动入场动画。
  // 最后检查 URL 查询参数：服务端 ViewServlet 登录成功后重定向到带 login=1 的地址，注册成功后重定向到带 register=1 的地址，
  // 这里读到就弹出对应成功提示。例如 /home?login=1 会弹“登录成功”；因为提示由 URL 参数驱动，只要地址栏还带着该参数，刷新页面会再弹一次，点其它站内链接后参数消失就不再弹。
  // 另外提前用 URLSearchParams 解析查询串（比手写正则简单可靠），get 返回字符串或 null。
  document.addEventListener('DOMContentLoaded', function () {
    initToggles();
    initNotifications();
    restoreActiveTab();
    restoreLanguageSnapshot();
    initReveals();
    const params = new URLSearchParams(window.location.search);
    if (params.get('login') === '1') LUX.toast(LUX.t('login.success'), 'success');
    if (params.get('register') === '1') LUX.toast(LUX.t('register.success'), 'success');
  });

  // 把图标生成函数暴露到全局，其它页面脚本需要拼 SVG 图标字符串时可以直接调用 window.luxIcon('i-check', 'w-4 h-4')。
  // 到这一行 IIFE 结束：内部变量（body、ui、NOTIFICATION_PATTERNS 等）都留在闭包里，外部只能访问 window.LUX 和 window.luxIcon 这两个明确的入口。
  window.luxIcon = icon;
})();
