(function () {
  'use strict';

  const body = document.body;
  const ctx = body.dataset.context || '';
  const lang = body.dataset.lang || 'zh';
  const ui = window.LUX_I18N || {};
  const dataI18n = window.LUX_DATA || {};

  // Motion is opt-in through this class so content stays visible without JS.
  document.documentElement.classList.add('lux-motion');
  const reducedMotion = window.matchMedia
    && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  const RESTORE_KEY = 'lux:lang-restore';
  const ACTIVE_TAB_KEY = 'lux:active-tab';

  function readRestore() {
    try {
      return JSON.parse(sessionStorage.getItem(RESTORE_KEY) || 'null');
    } catch (e) {
      return null;
    }
  }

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
      // sessionStorage may be unavailable; language switch still works.
    }
  }

  function restoreLanguageSnapshot() {
    const snapshot = readRestore();
    if (!snapshot) return;
    try {
      sessionStorage.removeItem(RESTORE_KEY);
    } catch (e) {
      // ignore
    }
    if (snapshot.path !== window.location.pathname || Date.now() - (snapshot.ts || 0) > 30000) {
      return;
    }
    // Keep the restored scroll position from being overridden by page auto-scroll.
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
        // ignore
      }
    }
    const top = Number(snapshot.scrollY) || 0;
    requestAnimationFrame(function () {
      window.scrollTo(0, top);
      setTimeout(function () { window.scrollTo(0, top); }, 60);
    });
    setTimeout(function () { window.LUX_SUPPRESS_AUTO_SCROLL = false; }, 1600);
  }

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

  const LUX = window.LUX = {
    ctx,
    lang,
    t(key, vars) {
      let text = ui[key] || key;
      if (vars) {
        Object.keys(vars).forEach((name) => {
          text = text.split('{' + name + '}').join(vars[name] == null ? '' : vars[name]);
        });
      }
      return text;
    },
    data(value) {
      if (lang !== 'zh' || value == null) return value == null ? '' : value;
      return dataI18n[value] || value;
    },
    escape(value) {
      return String(value == null ? '' : value)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
    },
    money(value) {
      const number = Number(value || 0);
      return '¥' + number.toLocaleString(lang === 'zh' ? 'zh-CN' : 'en-US', {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2
      });
    },
    dateTime(value) {
      if (!value) return '';
      const date = new Date(value);
      return isNaN(date.getTime()) ? String(value) : date.toLocaleString(lang === 'zh' ? 'zh-CN' : 'en-US');
    },
    user() {
      try {
        return JSON.parse(localStorage.getItem('user') || 'null');
      } catch (e) {
        return null;
      }
    },
    saveUser(user) {
      if (user) localStorage.setItem('user', JSON.stringify(user));
      else localStorage.removeItem('user');
    },
    async api(method, path, payload, options) {
      const opts = options || {};
      const headers = {};
      const user = LUX.user();
      if (user && user.accessToken) headers.Authorization = 'Bearer ' + user.accessToken;
      let requestBody;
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
      if (!response.ok) {
        const message = data && (data.message || data.error) ? (data.message || data.error) : text;
        throw new Error(message || ('HTTP ' + response.status));
      }
      return data;
    },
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

  // Persist the JWT pair issued by the server-side login into localStorage so
  // page scripts can call the unchanged REST API.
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
    // The server session is authoritative: an anonymous render clears stale
    // identity/JWT left in localStorage by a previous login or logout.
    LUX.saveUser(null);
  }

  function icon(name, classes) {
    return '<svg class="icon ' + (classes || 'w-5 h-5') + '"><use href="#' + name + '"/></svg>';
  }

  const NOTIFICATION_PATTERNS = [
    [/^Your reservation at (.+), Room (.+) is pending payment\.$/, function (m) { return '您在' + m[1] + m[2] + '号房的预订正在等待付款。'; }],
    [/^Customer (.+) created booking ID #(\d+) for (.+)\.$/, function (m) { return '客户' + m[1] + '创建了预订 #' + m[2] + '（' + m[3] + '）。'; }],
    [/^Your payment of ¥(.+) for Room (.+) at (.+) is successful\.$/, function (m) { return '您支付 ¥' + m[1] + '（' + m[3] + ' ' + m[2] + '号房）已成功。'; }],
    [/^Your payment of ¥(.+) for Room (.+) has been successfully refunded to your original payment method\.$/, function (m) { return '您为' + m[2] + '号房支付的 ¥' + m[1] + ' 已成功退回原支付方式。'; }],
    [/^Your refund of \$(.+) for Booking ID: (\d+) has been processed\.$/, function (m) { return '您的退款 $' + m[1] + '（预订号 ' + m[2] + '）已处理。'; }],
    [/^Your booking reservation status for Room (.+) has been updated to (.+)\.$/, function (m) { return '您' + m[1] + '号房的预订状态已更新为' + LUX.data(m[2]) + '。'; }],
    [/^Booking ID #(\d+) status updated to (.+)\.$/, function (m) { return '预订 #' + m[1] + ' 的状态已更新为' + LUX.data(m[2]) + '。'; }]
  ];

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

  async function loadNotifications() {
    const user = LUX.user();
    if (!user) return;
    try {
      const list = await LUX.api('GET', '/notifications/user/' + user.userId);
      renderNotifications(Array.isArray(list) ? list : []);
    } catch (e) {
      // silent: the server-rendered list stays visible
    }
  }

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

  function initToggles() {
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

    document.addEventListener('click', function (event) {
      const dropdown = document.getElementById('notif-dropdown');
      if (dropdown && !dropdown.classList.contains('hidden') && !event.target.closest('#notif-dropdown')) {
        dropdown.classList.add('hidden');
      }
    });

    document.querySelectorAll('[data-lang-toggle]').forEach(function (button) {
      button.addEventListener('click', function () {
        // Preserve the current page position and in-progress business state
        // across the full page reload used by language switching.
        saveLanguageSnapshot();
        const url = new URL(window.location.href);
        url.searchParams.set('lang', button.dataset.langToggle);
        window.location.href = url.toString();
      });
    });

    // Clear identity and JWTs as soon as logout is requested; the anonymous
    // redirect target also clears them from localStorage on load.
    document.addEventListener('click', function (event) {
      const link = event.target.closest('a[href$="/logout"]');
      if (!link) return;
      LUX.saveUser(null);
      try {
        localStorage.removeItem('user');
      } catch (e) {
        // ignore
      }
    }, true);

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

    document.querySelectorAll('[data-newsletter]').forEach(function (form) {
      form.addEventListener('submit', function (event) {
        event.preventDefault();
        LUX.toast(LUX.t('footer.subscribeSuccess'));
        form.reset();
      });
    });
  }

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

  window.luxIcon = icon;
})();
