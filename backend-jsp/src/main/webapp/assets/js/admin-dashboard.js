/**
 * 管理员控制台前端逻辑。
 *
 * 页面数据（营收点、纵轴刻度、入住率明细、实体 JSON）仍由 JSP 以 JSON
 * 脚本块内联渲染，本文件只负责交互与 SVG 绘制，因此无需再请求接口。
 */
(function () {
  'use strict';

  const revenueCard = document.getElementById('revenue-chart');
  const revenueDataNode = document.getElementById('revenue-data');
  const revenueAxisNode = document.getElementById('revenue-axis');
  const revenueSvg = document.getElementById('revenue-svg');
  const revenueTip = document.getElementById('revenue-tooltip');
  const SVG_NS = 'http://www.w3.org/2000/svg';

  function svgNode(name, attrs) {
    const node = document.createElementNS(SVG_NS, name);
    Object.keys(attrs).forEach(function (key) { node.setAttribute(key, attrs[key]); });
    return node;
  }

  // Fritsch-Carlson 单调三次插值：与 Recharts 的 "monotone" 一致，不会过冲，
  // 因此连续的零值区间会保持完全水平。
  function monotonePath(points) {
    if (!points.length) return '';
    if (points.length === 1) return 'M' + points[0].x + ' ' + points[0].y;
    const n = points.length;
    const dx = [];
    const slope = [];
    for (let i = 0; i < n - 1; i++) {
      dx[i] = points[i + 1].x - points[i].x;
      slope[i] = dx[i] === 0 ? 0 : (points[i + 1].y - points[i].y) / dx[i];
    }
    const tangent = new Array(n);
    tangent[0] = slope[0];
    tangent[n - 1] = slope[n - 2];
    for (let i = 1; i < n - 1; i++) {
      tangent[i] = slope[i - 1] * slope[i] <= 0 ? 0 : (slope[i - 1] + slope[i]) / 2;
    }
    for (let i = 0; i < n - 1; i++) {
      if (slope[i] === 0) {
        tangent[i] = 0;
        tangent[i + 1] = 0;
      } else {
        const a = tangent[i] / slope[i];
        const b = tangent[i + 1] / slope[i];
        const squared = a * a + b * b;
        if (squared > 9) {
          const scale = 3 / Math.sqrt(squared);
          tangent[i] = scale * a * slope[i];
          tangent[i + 1] = scale * b * slope[i];
        }
      }
    }
    let d = 'M' + points[0].x + ' ' + points[0].y;
    for (let i = 0; i < n - 1; i++) {
      const third = dx[i] / 3;
      d += ' C ' + (points[i].x + third) + ' ' + (points[i].y + tangent[i] * third)
        + ', ' + (points[i + 1].x - third) + ' ' + (points[i + 1].y - tangent[i + 1] * third)
        + ', ' + points[i + 1].x + ' ' + points[i + 1].y;
    }
    return d;
  }

  function showRevenueTip(point) {
    if (!revenueTip) return;
    revenueTip.textContent = point.month + ' · ' + LUX.money(point.value);
    revenueTip.classList.remove('hidden');
    const rect = revenueSvg.getBoundingClientRect();
    revenueTip.style.left = Math.max(4, Math.min(rect.width - revenueTip.offsetWidth - 4, point.x - revenueTip.offsetWidth / 2)) + 'px';
    revenueTip.style.top = Math.max(4, point.y - revenueTip.offsetHeight - 12) + 'px';
  }

  function renderRevenue() {
    if (!revenueCard || !revenueSvg || !revenueDataNode || !revenueAxisNode) return;
    const points = JSON.parse(revenueDataNode.textContent || '[]');
    const ticks = JSON.parse(revenueAxisNode.textContent || '[]');
    if (!points.length) return;
    const tickMax = Number(revenueCard.dataset.tickMax) || 1;
    const width = revenueSvg.clientWidth || revenueCard.clientWidth;
    const height = revenueSvg.clientHeight || revenueCard.clientHeight;
    if (!width || !height) return;
    while (revenueSvg.firstChild) revenueSvg.removeChild(revenueSvg.firstChild);

    // 边距对齐 Recharts：左侧 YAxis 宽 60 + 图区留白 5，右侧留白 5，
    // 底部预留轴标签与图例空间。数据点铺满整个绘图区宽度。
    const left = 65;
    const right = 5;
    const top = 6;
    const bottom = 51;
    const plotW = Math.max(10, width - left - right);
    const plotH = Math.max(10, height - top - bottom);
    const yOf = function (value) {
      return top + plotH * (1 - Math.min(Math.max(Number(value), 0), tickMax) / tickMax);
    };
    const coords = points.map(function (point, index) {
      const ratio = points.length === 1 ? 0.5 : index / (points.length - 1);
      return {
        x: left + plotW * ratio,
        y: yOf(point.revenue),
        month: point.month,
        value: Number(point.revenue || 0)
      };
    });

    ticks.forEach(function (tick) {
      const y = yOf(tick.value);
      revenueSvg.appendChild(svgNode('line', {
        x1: left, y1: y, x2: left + plotW, y2: y, stroke: '#f0f0f0', 'stroke-dasharray': '3 3'
      }));
      const label = svgNode('text', {
        x: left - 8, y: y + 4, 'text-anchor': 'end', fill: '#666666', 'font-size': 12, 'font-weight': 400
      });
      label.textContent = tick.label;
      revenueSvg.appendChild(label);
    });
    coords.forEach(function (point) {
      revenueSvg.appendChild(svgNode('line', {
        x1: point.x, y1: top, x2: point.x, y2: top + plotH, stroke: '#f0f0f0', 'stroke-dasharray': '3 3'
      }));
    });
    revenueSvg.appendChild(svgNode('line', {
      x1: left, y1: top, x2: left, y2: top + plotH, stroke: '#666666'
    }));
    revenueSvg.appendChild(svgNode('path', {
      d: monotonePath(coords), fill: 'none', stroke: '#263D35', 'stroke-width': 3,
      'stroke-linejoin': 'round', 'stroke-linecap': 'round'
    }));
    coords.forEach(function (point) {
      revenueSvg.appendChild(svgNode('circle', {
        cx: point.x, cy: point.y, r: 5, fill: '#ffffff', stroke: '#263D35', 'stroke-width': 2
      }));
      const label = svgNode('text', {
        x: point.x, y: top + plotH + 18, 'text-anchor': 'middle', fill: '#666666', 'font-size': 12, 'font-weight': 400
      });
      label.textContent = point.month;
      revenueSvg.appendChild(label);
      const hit = svgNode('circle', {
        cx: point.x, cy: point.y, r: 14, fill: 'transparent',
        'data-month': point.month, 'data-value': point.value, class: 'revenue-hit'
      });
      hit.addEventListener('mouseenter', function () { showRevenueTip(point); });
      hit.addEventListener('mouseleave', function () { if (revenueTip) revenueTip.classList.add('hidden'); });
      revenueSvg.appendChild(hit);
    });

    const legendY = height - 9;
    const legend = svgNode('g', {});
    legend.appendChild(svgNode('line', {
      x1: 0, y1: legendY, x2: 18, y2: legendY, stroke: '#263D35', 'stroke-width': 3
    }));
    legend.appendChild(svgNode('circle', {
      cx: 9, cy: legendY, r: 4, fill: '#ffffff', stroke: '#263D35', 'stroke-width': 2
    }));
    const legendLabel = svgNode('text', {
      x: 26, y: legendY + 4, fill: '#666666', 'font-size': 12, 'font-weight': 400
    });
    legendLabel.textContent = LUX.t('admin.chart.revenueName');
    legend.appendChild(legendLabel);
    revenueSvg.appendChild(legend);
    try {
      const box = legend.getBBox();
      legend.setAttribute('transform', 'translate(' + (width / 2 - (box.x + box.width / 2)) + ',0)');
    } catch (e) {
      // 面板隐藏时 getBBox 不可用，保持默认位置即可。
    }
  }

  renderRevenue();
  if (revenueCard && 'ResizeObserver' in window) {
    let scheduled = false;
    new ResizeObserver(function () {
      if (scheduled) return;
      scheduled = true;
      requestAnimationFrame(function () {
        scheduled = false;
        renderRevenue();
      });
    }).observe(revenueCard);
  }

  // 入住率环图悬浮提示：把指针角度映射到对应的分类。
  const ring = document.getElementById('occupancy-ring');
  const ringWrap = ring ? ring.parentElement : null;
  const occupancyTip = document.getElementById('occupancy-tooltip');
  const occupancyNode = document.getElementById('occupancy-data');
  if (ring && ringWrap && occupancyTip && occupancyNode) {
    const rows = JSON.parse(occupancyNode.textContent || '[]');
    const total = rows.reduce(function (sum, row) { return sum + Number(row.value || 0); }, 0);
    ring.addEventListener('mousemove', function (event) {
      if (!total || !rows.length) return;
      const rect = ring.getBoundingClientRect();
      const wrapRect = ringWrap.getBoundingClientRect();
      const dx = event.clientX - (rect.left + rect.width / 2);
      const dy = event.clientY - (rect.top + rect.height / 2);
      let angle = Math.atan2(dy, dx) * 180 / Math.PI;
      if (angle < 0) angle += 360;
      let accumulated = 0;
      let hit = rows[rows.length - 1];
      for (let i = 0; i < rows.length; i++) {
        accumulated += Number(rows[i].value || 0) / total * 360;
        if (angle <= accumulated) { hit = rows[i]; break; }
      }
      occupancyTip.textContent = hit.label + ' · ' + hit.value + ' (' + hit.percent + '%)';
      occupancyTip.classList.remove('hidden');
      const x = event.clientX - rect.left + (rect.left - wrapRect.left);
      const y = event.clientY - rect.top + (rect.top - wrapRect.top);
      occupancyTip.style.left = Math.max(4, Math.min(wrapRect.width - occupancyTip.offsetWidth - 4, x + 12)) + 'px';
      occupancyTip.style.top = Math.max(4, Math.min(wrapRect.height - occupancyTip.offsetHeight - 4, y - occupancyTip.offsetHeight - 8)) + 'px';
    });
    ring.addEventListener('mouseleave', function () { occupancyTip.classList.add('hidden'); });
  }

  // 五个业务面板的切换。
  const tabs = document.querySelectorAll('[data-admin-tab]');
  const panels = document.querySelectorAll('[data-admin-panel]');
  tabs.forEach(function (tab) {
    tab.addEventListener('click', function () {
      tabs.forEach(function (other) {
        other.className = 'px-4 py-2.5 rounded-xl transition bg-gray-50 text-gray-600 hover:bg-gray-100';
      });
      tab.className = 'px-4 py-2.5 rounded-xl transition bg-primary text-white';
      panels.forEach(function (panel) {
        const active = panel.dataset.adminPanel === tab.dataset.adminTab;
        panel.classList.toggle('hidden', !active);
        panel.classList.toggle('flex', active);
        if (active) {
          panel.classList.remove('lux-fade-in');
          void panel.offsetWidth;
          panel.classList.add('lux-fade-in');
        }
      });
    });
  });

  // 酒店 / 房型 / 员工 / 优惠共用一个弹窗，靠表单显隐区分实体类型。
  const modal = document.getElementById('entity-modal');
  const title = document.getElementById('modal-title');
  const forms = {
    hotel: document.getElementById('hotel-form'),
    room: document.getElementById('room-form'),
    staff: document.getElementById('staff-form'),
    promo: document.getElementById('promo-form')
  };
  let currentType = null;
  let editingId = null;

  function value(id) { return document.getElementById(id).value; }
  function setValue(id, val) { document.getElementById(id).value = val == null ? '' : val; }
  function show(type) {
    currentType = type;
    Object.keys(forms).forEach(function (key) {
      const form = forms[key];
      form.classList.toggle('hidden', key !== type);
      form.classList.toggle('flex', key === type);
    });
    title.textContent = (editingId ? LUX.t('admin.form.edit') : LUX.t('admin.form.add')) + ' ' + LUX.t('admin.entity.' + type);
    modal.classList.remove('hidden');
    modal.classList.add('flex');
  }

  function close() {
    modal.classList.add('hidden');
    modal.classList.remove('flex');
    currentType = null;
    editingId = null;
  }
  document.getElementById('modal-close').addEventListener('click', close);

  // 酒店表单分为中英文两组字段，切换语言时同步 required，避免隐藏字段阻止提交。
  function hotelLang(lang) {
    document.querySelectorAll('[data-hotel-lang]').forEach(function (button) {
      button.className = button.dataset.hotelLang === lang
        ? 'flex-1 py-2 rounded-lg font-bold transition bg-primary text-white shadow'
        : 'flex-1 py-2 rounded-lg font-bold transition text-gray-500 hover:bg-gray-100';
    });
    document.getElementById('hotel-fields-zh').classList.toggle('hidden', lang !== 'zh');
    document.getElementById('hotel-fields-en').classList.toggle('hidden', lang !== 'en');
    document.getElementById('hotel-fields-zh').classList.toggle('flex', lang === 'zh');
    document.getElementById('hotel-fields-en').classList.toggle('flex', lang === 'en');
    ['hotel-name-zh', 'hotel-city-zh', 'hotel-country-zh', 'hotel-address-zh'].forEach(function (id) {
      const field = document.getElementById(id);
      if (field) field.required = lang === 'zh';
    });
  }
  document.querySelectorAll('[data-hotel-lang]').forEach(function (button) {
    button.addEventListener('click', function () { hotelLang(button.dataset.hotelLang); });
  });

  function openHotel(entity) {
    editingId = entity ? entity.hotelId : null;
    setValue('hotel-name', entity ? (entity.hotelName || '') : '');
    setValue('hotel-name-zh', entity ? (entity.hotelNameZh || LUX.data(entity.hotelName)) : '');
    setValue('hotel-description', entity ? (entity.description || '') : '');
    setValue('hotel-description-zh', entity ? (entity.descriptionZh || LUX.data(entity.description)) : '');
    setValue('hotel-city', entity ? (entity.city || '') : '');
    setValue('hotel-city-zh', entity ? (entity.cityZh || LUX.data(entity.city)) : '');
    setValue('hotel-country', entity ? (entity.country || '') : '');
    setValue('hotel-country-zh', entity ? (entity.countryZh || LUX.data(entity.country)) : '');
    setValue('hotel-address', entity ? (entity.address || '') : '');
    setValue('hotel-address-zh', entity ? (entity.addressZh || LUX.data(entity.address)) : '');
    setValue('hotel-rating', entity ? entity.starRating : 5);
    setValue('hotel-phone', entity ? (entity.contactNumber || '') : '');
    setValue('hotel-email', entity ? (entity.email || '') : '');
    setValue('hotel-image', entity ? (entity.image || '') : '');
    hotelLang('zh');
    show('hotel');
  }

  function openRoom(entity) {
    editingId = entity ? entity.roomId : null;
    setValue('room-hotel-id', entity ? entity.hotelId : (document.querySelector('#room-hotel-id option') || {}).value);
    setValue('room-number', entity ? entity.roomNumber : '');
    setValue('room-floor', entity ? entity.floorNumber : 1);
    setValue('room-category', entity ? entity.categoryId : 1);
    setValue('room-price', entity ? entity.pricePerNight : 300);
    setValue('room-capacity', entity ? entity.capacity : 2);
    setValue('room-size', entity ? entity.roomSize : 300);
    setValue('room-status', entity ? entity.roomStatus : 'AVAILABLE');
    setValue('room-image', entity ? (entity.image || '') : '');
    show('room');
  }

  function openStaff(entity) {
    editingId = entity ? entity.staffId : null;
    setValue('staff-first-name', entity ? entity.firstName : '');
    setValue('staff-last-name', entity ? entity.lastName : '');
    setValue('staff-email', entity ? entity.email : '');
    setValue('staff-role', entity ? entity.role : '');
    setValue('staff-salary', entity ? entity.salary : '');
    setValue('staff-hotel-id', entity ? entity.assignedHotelId : (document.querySelector('#staff-hotel-id option') || {}).value);
    show('staff');
  }

  function openPromo(entity) {
    editingId = entity ? entity.promotionId : null;
    setValue('promo-title', entity ? entity.title : '');
    setValue('promo-discount', entity ? entity.discountPercentage : 10);
    setValue('promo-start', entity ? entity.startDate : '');
    setValue('promo-end', entity ? entity.endDate : '');
    setValue('promo-status', entity ? entity.status : 'ACTIVE');
    show('promo');
  }

  // 编辑时直接读取 JSP 内联的实体 JSON，避免再发一次查询请求。
  function entityJson(type, id) {
    const node = document.querySelector('script[data-entity-json="' + type + '-' + id + '"]');
    return node ? JSON.parse(node.textContent) : null;
  }

  document.querySelectorAll('[data-add-entity]').forEach(function (button) {
    button.addEventListener('click', function () {
      const type = button.dataset.addEntity;
      if (type === 'hotel') openHotel(null);
      else if (type === 'room') openRoom(null);
      else if (type === 'staff') openStaff(null);
      else openPromo(null);
    });
  });

  document.querySelectorAll('[data-edit-entity]').forEach(function (button) {
    button.addEventListener('click', function () {
      const type = button.dataset.editEntity;
      const entity = entityJson(type, button.dataset.entityId);
      if (!entity) return;
      if (type === 'hotel') openHotel(entity);
      else if (type === 'room') openRoom(entity);
      else if (type === 'staff') openStaff(entity);
      else openPromo(entity);
    });
  });

  function submitEntity(path, payload, successKey) {
    return LUX.api(path.method, path.url, payload).then(function () {
      LUX.toast(LUX.t(successKey), 'success');
      close();
      setTimeout(function () { window.location.reload(); }, 600);
    });
  }

  forms.hotel.addEventListener('submit', async function (event) {
    event.preventDefault();
    const payload = {
      hotelName: value('hotel-name'),
      hotelNameZh: value('hotel-name-zh'),
      description: value('hotel-description'),
      descriptionZh: value('hotel-description-zh'),
      address: value('hotel-address'),
      addressZh: value('hotel-address-zh'),
      city: value('hotel-city'),
      cityZh: value('hotel-city-zh'),
      country: value('hotel-country'),
      countryZh: value('hotel-country-zh'),
      starRating: parseFloat(value('hotel-rating')) || 5,
      contactNumber: value('hotel-phone'),
      email: value('hotel-email'),
      image: value('hotel-image')
    };
    // 英文列为空时用中文列回填，保证必填字段非空。
    ['hotelName', 'description', 'address', 'city', 'country'].forEach(function (field) {
      if (!payload[field]) payload[field] = payload[field + 'Zh'] || '';
    });
    try {
      await submitEntity(
        { method: editingId ? 'PUT' : 'POST', url: '/hotels' + (editingId ? '/' + editingId : '') },
        payload,
        editingId ? 'admin.toast.hotelUpdated' : 'admin.toast.hotelCreated');
    } catch (e) {
      LUX.toast(LUX.t('admin.toast.failed'), 'error');
    }
  });

  forms.room.addEventListener('submit', async function (event) {
    event.preventDefault();
    const payload = {
      hotelId: Number(value('room-hotel-id')),
      categoryId: Number(value('room-category')),
      roomNumber: value('room-number'),
      floorNumber: Number(value('room-floor')),
      capacity: Number(value('room-capacity')),
      pricePerNight: Number(value('room-price')),
      roomSize: Number(value('room-size')),
      image: value('room-image'),
      roomStatus: value('room-status')
    };
    try {
      await submitEntity(
        { method: editingId ? 'PUT' : 'POST', url: '/rooms' + (editingId ? '/' + editingId : '') },
        payload,
        editingId ? 'admin.toast.roomUpdated' : 'admin.toast.roomCreated');
    } catch (e) {
      LUX.toast(LUX.t('admin.toast.failed'), 'error');
    }
  });

  forms.staff.addEventListener('submit', async function (event) {
    event.preventDefault();
    const payload = {
      firstName: value('staff-first-name'),
      lastName: value('staff-last-name'),
      email: value('staff-email'),
      role: value('staff-role'),
      salary: Number(value('staff-salary')),
      assignedHotelId: Number(value('staff-hotel-id'))
    };
    try {
      await submitEntity(
        { method: editingId ? 'PUT' : 'POST', url: '/staff' + (editingId ? '/' + editingId : '') },
        payload,
        editingId ? 'admin.toast.staffUpdated' : 'admin.toast.staffCreated');
    } catch (e) {
      LUX.toast(e.message || LUX.t('admin.toast.failed'), 'error');
    }
  });

  forms.promo.addEventListener('submit', async function (event) {
    event.preventDefault();
    const payload = {
      title: value('promo-title').toUpperCase(),
      discountPercentage: Number(value('promo-discount')),
      startDate: value('promo-start'),
      endDate: value('promo-end'),
      status: value('promo-status')
    };
    try {
      await submitEntity(
        { method: editingId ? 'PUT' : 'POST', url: '/promotions' + (editingId ? '/' + editingId : '') },
        payload,
        editingId ? 'admin.toast.promoUpdated' : 'admin.toast.promoCreated');
    } catch (e) {
      LUX.toast(LUX.t('admin.toast.failed'), 'error');
    }
  });

  const deleteConfig = {
    hotel: { path: '/hotels/', confirm: 'admin.confirm.deleteHotel', done: 'admin.toast.hotelDeleted' },
    room: { path: '/rooms/', confirm: 'admin.confirm.deleteRoom', done: 'admin.toast.roomDeleted' },
    staff: { path: '/staff/', confirm: 'admin.confirm.deleteStaff', done: 'admin.toast.staffRemoved' },
    promo: { path: '/promotions/', confirm: 'admin.confirm.deletePromo', done: 'admin.toast.promoDeleted' }
  };
  document.querySelectorAll('[data-delete-entity]').forEach(function (button) {
    button.addEventListener('click', async function () {
      const type = button.dataset.deleteEntity;
      const config = deleteConfig[type];
      if (!window.confirm(LUX.t(config.confirm))) return;
      try {
        await LUX.api('DELETE', config.path + button.dataset.entityId);
        LUX.toast(LUX.t(config.done), 'success');
        setTimeout(function () { window.location.reload(); }, 600);
      } catch (e) {
        LUX.toast(LUX.t('admin.toast.deleteFailed'), 'error');
      }
    });
  });
})();
