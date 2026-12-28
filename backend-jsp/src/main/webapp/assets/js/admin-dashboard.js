/**
 * 管理员控制台前端逻辑。
 *
 * 页面数据（营收点、纵轴刻度、入住率明细、实体 JSON）仍由 JSP 以 JSON
 * 脚本块内联渲染，本文件只负责交互与 SVG 绘制，因此无需再请求接口。
 */
// 【文件导读】admin-dashboard.js 是管理员后台页面（页面地址 GET /admin，ViewServlet.adminDashboard() 转发到 admin-dashboard.jsp，只有 ADMIN 角色能进）专用的浏览器端脚本，在 JSP 最末尾引入，此时面板、JSON 数据块和弹窗都已在 DOM 里。
// 数据从哪来：KPI 数字、四个表格、入住率圆环的 SVG 圆弧都由 JSP 在服务端渲染好；营收折线图的点位、纵轴刻度和入住率明细由服务端放进三个 type 为 application/json 的数据块（#revenue-data、#revenue-axis、#occupancy-data），每行实体的完整 JSON 放在 script[data-entity-json=类型-编号] 里。因此本文件首屏不需要再请求查询接口。
// 本文件职责：① 读取 JSON 数据块，用 SVG 动态绘制营收折线图（网格线、坐标轴、单调三次插值曲线、数据圆点、月份标签、图例、悬浮提示），窗口尺寸变化时用 ResizeObserver 重绘；② 给服务端画好的入住率环图加鼠标悬浮提示（按指针角度换算命中哪一类）；③ 五个业务面板（overview/hotels/rooms/staff/promotions）的标签切换；④ 酒店、房型、员工、优惠券四类实体的新增/编辑弹窗（打开、回填、中英文切换）与提交；⑤ 删除确认与删除请求。
// 写操作走 REST 接口（LUX.api 封装 fetch + JWT）：POST/PUT /api/hotels、/api/rooms、/api/staff、/api/promotions，DELETE /api/hotels/{id}、/api/rooms/{id}、/api/staff/{id}、/api/promotions/{id}。分别由 HotelServlet、RoomServlet、StaffServlet、PromotionServlet 处理，写操作都要求 ADMIN。
// 成功后怎么更新页面：先弹成功 toast、关闭弹窗，600 毫秒后 window.location.reload() 整页刷新，让 /admin 重新执行 adminDashboard() 查库统计、重绘表格和 JSON 数据块——因为首屏数据是服务端渲染的，不刷新页面上的数字不会变。
// 安全相关：本文件写 DOM 全部用 textContent、setAttribute、className / classList，没有用 innerHTML 拼接 HTML，所以数据库里的文本（酒店名、优惠码等）不会被当成 HTML 执行；模板字符串（反引号）在本文件里没有使用，字符串都是加号拼接。
// 老师可能追问：为什么不给图表单独开接口？——数据在打开页面时已经由 Servlet 一次查好并序列化进页面，省掉二次请求；代价是增删改后必须整页刷新才能看到最新统计。
(function () {
  // 'use strict' 严格模式 + 外层立即执行函数 (function () { ... })()：内部变量和函数都在闭包里，不污染全局；脚本在 body 末尾加载，执行时页面元素都已存在，所以可以直接 getElementById，不必等 DOMContentLoaded。
  'use strict';

  // 缓存营收图相关节点：revenueCard 是带 data-tick-max 的图表容器；revenueDataNode、revenueAxisNode 是两个 JSON 数据块；revenueSvg 是要往里画图的空 svg；revenueTip 是悬浮提示 div。后面每个用到它们的地方都会判空，防止页面结构调整时脚本整体报错。
  const revenueCard = document.getElementById('revenue-chart');
  const revenueDataNode = document.getElementById('revenue-data');
  const revenueAxisNode = document.getElementById('revenue-axis');
  const revenueSvg = document.getElementById('revenue-svg');
  const revenueTip = document.getElementById('revenue-tooltip');
  // SVG_NS 是 SVG 元素的命名空间字符串。SVG 标签（line、path、circle、text）不能像 HTML 那样直接 document.createElement，必须用 createElementNS(SVG_NS, 标签名) 创建，否则浏览器不认识这些元素、画不出来。
  const SVG_NS = 'http://www.w3.org/2000/svg';

  // svgNode(name, attrs)：创建 SVG 元素的工具函数，用 createElementNS 建节点，再遍历 attrs 的每个键调用 setAttribute 设置属性，最后返回节点。例如 svgNode('circle', { cx: 10, cy: 20, r: 5 }) 得到一个圆心 (10,20)、半径 5 的圆。属性名里有连字符的（如 stroke-dasharray）用对象传参最方便。
  function svgNode(name, attrs) {
    const node = document.createElementNS(SVG_NS, name);
    // Object.keys(attrs) 返回对象自身所有键名组成的数组，forEach 遍历每个键，用 node.setAttribute(键, 值) 写到 SVG 节点上。
    Object.keys(attrs).forEach(function (key) { node.setAttribute(key, attrs[key]); });
    return node;
  }

  // Fritsch-Carlson 单调三次插值：与 Recharts 的 "monotone" 一致，不会过冲，
  // 因此连续的零值区间会保持完全水平。
  // monotonePath(points)：把数据点数组 [{x, y}, ...] 转成一条平滑曲线的 SVG path 的 d 属性字符串。用的是 Fritsch-Carlson 单调三次插值，与 React 对照版 Recharts 的 monotone 曲线算法一致：曲线经过每个点、不会在两点之间冲出上下界（不会过冲），所以连续为零的月份会保持完全水平，不会出现波浪。
  // 算法分四步：① 算每段相邻点的水平差 dx 和斜率 slope；② 给每个点定一个切线斜率 tangent（首尾取相邻段斜率，中间点若左右斜率异号或为 0 则切线为 0，否则取平均）；③ 用 Fritsch-Carlson 条件限制切线长度（a²+b²>9 时整体缩放），保证单调性；④ 每段用三次贝塞尔曲线 C 连接，控制点取在水平方向 1/3 处、高度按切线斜率延伸。
  // 老师可能追问：为什么不用折线？——折线在月份之间是尖角，平滑曲线更贴近 Recharts 对照版的视觉效果；而用「单调」插值而不是普通样条，是为了避免营收数据全为 0 的月份被插值成负数或波浪。
  function monotonePath(points) {
    // 边界情况：空数组返回空字符串，d 属性为空时 path 什么都不画；只有一个点时只输出 M x y（一个移动到该点的指令），不画曲线，点由后面的 circle 画出。
    if (!points.length) return '';
    if (points.length === 1) return 'M' + points[0].x + ' ' + points[0].y;
    const n = points.length;
    const dx = [];
    const slope = [];
    // 第一轮循环算每段的水平差 dx[i] 和斜率 slope[i] = Δy / Δx；dx 为 0（两个点横坐标相同，理论上不会出现）时斜率记 0，避免除以 0 得到 Infinity 或 NaN。slope 的长度比点数少 1。
    for (let i = 0; i < n - 1; i++) {
      dx[i] = points[i + 1].x - points[i].x;
      slope[i] = dx[i] === 0 ? 0 : (points[i + 1].y - points[i].y) / dx[i];
    }
    const tangent = new Array(n);
    // 给首尾两点定切线：第一个点的切线等于第一段斜率，最后一个点等于最后一段斜率；tangent 数组用 new Array(n) 先开好长度，后面按下标赋值。
    tangent[0] = slope[0];
    tangent[n - 1] = slope[n - 2];
    // 中间点的切线：左右两段斜率乘积小于等于 0（包含有一个为 0）说明这里是局部极值或水平段，切线取 0，曲线在这一点变平；否则取两段斜率的平均值作为切线斜率。
    for (let i = 1; i < n - 1; i++) {
      tangent[i] = slope[i - 1] * slope[i] <= 0 ? 0 : (slope[i - 1] + slope[i]) / 2;
    }
    // Fritsch-Carlson 限制：若某段斜率 slope[i] 为 0，就把这段两端点的切线都设为 0，保证水平段绝对平；否则算 a = 切线/斜率、b = 下一段切线/斜率，如果 a² + b² 超过 9，就按 3 / sqrt(a²+b²) 等比缩小两条切线。这一步是单调插值的关键，防止曲线在两个数据点之间鼓包或下凹。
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
    // 开始拼 SVG 路径字符串 d：M 表示「移动到」第一个点，后面的 C 表示三次贝塞尔曲线（每段需要两个控制点加一个终点）。字符串用加号拼接，每个坐标都要转成文本。
    let d = 'M' + points[0].x + ' ' + points[0].y;
    for (let i = 0; i < n - 1; i++) {
      const third = dx[i] / 3;
      // 每段三次贝塞尔：起点是 points[i]，终点是 points[i + 1]，第一个控制点在起点右侧 dx/3 处、高度为起点 y 加「切线 × dx/3」，第二个控制点在终点左侧 dx/3 处、高度为终点 y 减「切线 × dx/3」。控制点水平位置固定在 1/3 处，才能保证曲线在 x 方向均匀前进、不会来回折返。
      d += ' C ' + (points[i].x + third) + ' ' + (points[i].y + tangent[i] * third)
        + ', ' + (points[i + 1].x - third) + ' ' + (points[i + 1].y - tangent[i + 1] * third)
        + ', ' + points[i + 1].x + ' ' + points[i + 1].y;
    }
    return d;
  }

  // showRevenueTip(point)：鼠标移到某个数据点的感应圆上时显示提示框，内容为「月份 · 金额」（金额用 LUX.money 格式化，例如 ¥4,500.00）。提示框是 absolute 定位在图表容器里的 div，位置用 point.x / point.y 换算，并用 Math.max/Math.min 夹在容器范围内，避免提示框超出左右或顶部被裁掉。
  function showRevenueTip(point) {
    if (!revenueTip) return;
    revenueTip.textContent = point.month + ' · ' + LUX.money(point.value);
    revenueTip.classList.remove('hidden');
    // getBoundingClientRect() 返回元素在视口中的位置和宽高；这里用 rect.width 和提示框自身宽度 offsetWidth 计算 left：居中于数据点，最小 4px、最大不超过容器宽度减提示框宽度再减 4px，保证不贴边溢出；top 放在点的上方 12px 处，至少 4px。
    const rect = revenueSvg.getBoundingClientRect();
    revenueTip.style.left = Math.max(4, Math.min(rect.width - revenueTip.offsetWidth - 4, point.x - revenueTip.offsetWidth / 2)) + 'px';
    revenueTip.style.top = Math.max(4, point.y - revenueTip.offsetHeight - 12) + 'px';
  }

  // renderRevenue()：绘制营收折线图的主函数，首次加载调用一次，之后 ResizeObserver 检测到容器尺寸变化会再次调用（先清空 SVG 再重画）。步骤：读 JSON 数据块 → 算绘图区尺寸和边距 → 把每个月的营收映射成像素坐标 → 画横向网格线和纵轴刻度文字 → 画每个点的竖向网格线 → 画 Y 轴竖线 → 画平滑曲线 path → 画数据圆点、月份文字和透明感应圆（绑定悬浮提示）→ 画图例并水平居中。
  function renderRevenue() {
    // 判空保护：四个节点缺任何一个就直接返回，不画图也不报错。
    if (!revenueCard || !revenueSvg || !revenueDataNode || !revenueAxisNode) return;
    // 从数据块读出两个 JSON：points 是服务端 DashboardCharts.revenuePoints 生成的 [{month, revenue}, ...]（月份已按当前语言翻译）；ticks 是 revenueAxis 生成的纵轴刻度 [{value, label}, ...]，按从上到下排列。textContent 为空时用 '[]' 兜底，避免 JSON.parse 空串报错。
    const points = JSON.parse(revenueDataNode.textContent || '[]');
    const ticks = JSON.parse(revenueAxisNode.textContent || '[]');
    // 没有营收数据点就不画图，SVG 保持空白。
    if (!points.length) return;
    // tickMax 是纵轴上界，服务端写在 #revenue-chart 的 data-tick-max 属性里（DashboardCharts.revenueTickMax，无数据时为 1）；用 Number 转数字，为 0 或 NaN 时兜底成 1，保证下面除法分母不为 0。
    const tickMax = Number(revenueCard.dataset.tickMax) || 1;
    // 取绘图区的像素尺寸：优先用 svg 的 clientWidth/clientHeight（CSS 里 svg 是 w-full h-full），取不到再用外层容器；如果两个都是 0（例如概览面板被隐藏时），直接返回不画，等面板显示后 ResizeObserver 会触发重绘。
    const width = revenueSvg.clientWidth || revenueCard.clientWidth;
    const height = revenueSvg.clientHeight || revenueCard.clientHeight;
    if (!width || !height) return;
    // 重绘前清空 SVG：while 循环不断删除第一个子节点直到没有子节点，避免多次重绘叠加出重复的线和文字。DOM 里已有的 SVG 元素都是本函数之前画的，清掉重建比逐个更新简单可靠。
    while (revenueSvg.firstChild) revenueSvg.removeChild(revenueSvg.firstChild);

    // 边距对齐 Recharts：左侧 YAxis 宽 60 + 图区留白 5，右侧留白 5，
    // 底部预留轴标签与图例空间。数据点铺满整个绘图区宽度。
    // 绘图区边距，刻意对齐 Recharts 的默认留白：左边 65px 给纵轴刻度文字（YAxis 宽 60 加 5px 留白），右边 5px，顶部 6px，底部 51px 留给月份标签和图例。plotW/plotH 用 Math.max(10, ...) 兜底，容器极小时也不会得到负的绘图宽高。
    const left = 65;
    const right = 5;
    const top = 6;
    const bottom = 51;
    const plotW = Math.max(10, width - left - right);
    const plotH = Math.max(10, height - top - bottom);
    // yOf(value)：把金额换算成 SVG 的 y 像素坐标。SVG 坐标系原点在左上角、y 向下增大，所以数值越大 y 越小（越靠上）：先 Math.min(Math.max(数值, 0), tickMax) 夹到 [0, tickMax]，再算 top + plotH × (1 - 数值 / tickMax)。例：tickMax=6000，营收 6000 → y=top；营收 0 → y=top+plotH；营收 3000 → 正好在绘图区中线。
    const yOf = function (value) {
      return top + plotH * (1 - Math.min(Math.max(Number(value), 0), tickMax) / tickMax);
    };
    // 把数据点映射成像素坐标：x 按索引均匀铺满绘图区（index / (点数-1)），只有 1 个点时放在正中 ratio=0.5，避免除以 0；y 用 yOf(营收)；同时保留月份名和数值给标签与悬浮提示用。Math 运算都基于 DOM 实测像素，所以图表能随容器宽度自适应。
    const coords = points.map(function (point, index) {
      const ratio = points.length === 1 ? 0.5 : index / (points.length - 1);
      return {
        x: left + plotW * ratio,
        y: yOf(point.revenue),
        month: point.month,
        value: Number(point.revenue || 0)
      };
    });

    // 画横向网格线和纵轴刻度文字：每个刻度先算 y，再画一条从 left 到 left+plotW、颜色 #f0f0f0、虚线 stroke-dasharray 3 3 的横线；然后创建一个 text 元素，x 在 left 左侧 8px、text-anchor=end 让文字右对齐到刻度线，内容用 textContent 写入 tick.label（如 6000、4500）。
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
    // 画竖向网格线：每个数据点位置画一条从 top 到 top+plotH 的浅灰虚线，和横向网格线组成参考网格。
    coords.forEach(function (point) {
      revenueSvg.appendChild(svgNode('line', {
        x1: point.x, y1: top, x2: point.x, y2: top + plotH, stroke: '#f0f0f0', 'stroke-dasharray': '3 3'
      }));
    });
    // 画 Y 轴竖线：在 left 位置画一条从 top 到 top+plotH 的深灰实线（#666666），把纵轴和网格区分开。
    revenueSvg.appendChild(svgNode('line', {
      x1: left, y1: top, x2: left, y2: top + plotH, stroke: '#666666'
    }));
    // 画数据曲线：monotonePath(coords) 生成 d 字符串，fill 为 none（只描边不填充）、stroke 用主题深绿 #263D35、线宽 3、端点和拐角都圆角，视觉上和 Recharts 的折线一致。
    revenueSvg.appendChild(svgNode('path', {
      d: monotonePath(coords), fill: 'none', stroke: '#263D35', 'stroke-width': 3,
      'stroke-linejoin': 'round', 'stroke-linecap': 'round'
    }));
    // 逐个数据点画三样东西：① 半径 5 的白色填充、深绿描边的实心圆点；② 圆点下方 18px 处的月份文字（text-anchor=middle 居中）；③ 半径 14 的透明感应圆（fill: transparent 仍能接收鼠标事件），用来扩大鼠标命中范围，并在 data-month / data-value 属性上记录数据。注意感应圆比可见圆点大很多，用户稍微偏离圆点也能触发提示。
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
      // 给感应圆绑定 mouseenter / mouseleave：移入时调 showRevenueTip(point)，移出时给提示框加 hidden。这里每个圆点各自闭包捕获自己的 point，所以不需要事件委托；感应圆是本函数刚创建的节点，绑定完就插入 SVG，不会丢失监听。
      hit.addEventListener('mouseenter', function () { showRevenueTip(point); });
      hit.addEventListener('mouseleave', function () { if (revenueTip) revenueTip.classList.add('hidden'); });
      revenueSvg.appendChild(hit);
    });

    // 图例：放在图表底部（高度减 9px）的位置，用 SVG 的 g 元素包一组元素——一小段深绿线段、一个白底深绿描边的小圆点、以及文字「营收（¥）」（文案用 LUX.t('admin.chart.revenueName') 取当前语言）。这样图例和曲线用的是同样的视觉元素，一眼能对应上。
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
      // 用 getBBox() 取图例包围盒的实际宽高，再用 transform translate 把它水平移到容器正中（宽度的一半减去图例中心）。当概览面板被隐藏（display: none）时 getBBox 可能抛异常或返回 0，所以包在 try/catch 里，失败就保持默认靠左位置，不影响图表其余部分。
      const box = legend.getBBox();
      legend.setAttribute('transform', 'translate(' + (width / 2 - (box.x + box.width / 2)) + ',0)');
    } catch (e) {
      // 面板隐藏时 getBBox 不可用，保持默认位置即可。
    }
  }

  // 页面加载后立即画一次营收图。脚本在 body 末尾执行，此时 SVG 已经有布局尺寸。
  renderRevenue();
  // 窗口或容器尺寸变化时重绘：ResizeObserver 是浏览器内置的尺寸监听 API，observe(revenueCard) 表示监听图表容器的大小变化。用 scheduled 标志 + requestAnimationFrame 做节流：一次尺寸变化可能连续触发多次回调，这里只安排一帧重绘，同一帧内的多次回调直接跳过，避免高频重画卡顿。不支持 ResizeObserver 的旧浏览器只是不自动重绘，首次绘制仍正常。
  if (revenueCard && 'ResizeObserver' in window) {
    let scheduled = false;
    new ResizeObserver(function () {
      if (scheduled) return;
      scheduled = true;
      // requestAnimationFrame 把重绘推迟到浏览器下一帧绘制前执行，并把 scheduled 复位，允许下一次变化再次安排重绘。
      requestAnimationFrame(function () {
        scheduled = false;
        renderRevenue();
      });
    }).observe(revenueCard);
  }

  // 入住率环图悬浮提示：把指针角度映射到对应的分类。
  // 入住率环图交互：环图的 SVG 圆弧（每个房态一段，靠 stroke-dasharray / stroke-dashoffset 拼成圆环）是 JSP 用服务端算好的 occupancySegments 直接渲染的，本脚本不画环，只负责鼠标悬浮提示。ring 是 svg#occupancy-ring，ringWrap 是它的父容器（用来定位提示框），occupancyTip 是提示 div，occupancyNode 是入住率明细的 JSON 数据块。
  // 原理：从圆心指向鼠标的向量用 atan2 求角度（SVG 圆弧从 3 点钟方向开始顺时针排列），把 0~360° 按每个分类的数量占比切段，看鼠标角度落在哪一段就显示哪一类。
  const ring = document.getElementById('occupancy-ring');
  const ringWrap = ring ? ring.parentElement : null;
  const occupancyTip = document.getElementById('occupancy-tooltip');
  const occupancyNode = document.getElementById('occupancy-data');
  if (ring && ringWrap && occupancyTip && occupancyNode) {
    // 读取入住率明细行 [{key, label, value, percent, color}, ...]，来自服务端 DashboardCharts.occupancyRows：value 是该房态的房间数，percent 是保留一位小数的百分比，label 已翻译成中文。
    const rows = JSON.parse(occupancyNode.textContent || '[]');
    // reduce 把所有分类的 value 累加得到总房间数，作为把角度按比例分配的分母；total 为 0（没有任何房间）时后面的 mousemove 直接 return，避免除以 0。
    const total = rows.reduce(function (sum, row) { return sum + Number(row.value || 0); }, 0);
    // 鼠标在环图上移动时：计算指针相对圆心的向量 → 求角度 → 按数量占比累加角度找出命中的分类 → 把「分类名 · 数量 (百分比%)」写进提示框，并定位到鼠标右下方（加 12px 偏移），再用 Math.max/Math.min 夹在容器内，防止提示框跑出卡片。
    ring.addEventListener('mousemove', function (event) {
      if (!total || !rows.length) return;
      const rect = ring.getBoundingClientRect();
      const wrapRect = ringWrap.getBoundingClientRect();
      // 圆心坐标 = 元素包围盒的左边界加宽度一半、上边界加高度一半；event.clientX / clientY 是鼠标相对视口的坐标，相减得到从圆心指向鼠标的向量 dx、dy。
      const dx = event.clientX - (rect.left + rect.width / 2);
      const dy = event.clientY - (rect.top + rect.height / 2);
      // Math.atan2(dy, dx) 返回向量与 x 轴正方向的夹角（弧度，范围 -π~π）；乘 180 / Math.PI 转成角度。负角度加 360 归到 0~360°，这样 3 点钟方向是 0°、顺时针增大，正好和 SVG 圆的绘制方向一致。
      let angle = Math.atan2(dy, dx) * 180 / Math.PI;
      if (angle < 0) angle += 360;
      // 按顺序累加每类占的度数（数量 / 总数 × 360），第一个累计值大于等于鼠标角度的分类就是命中的分类；如果都没命中（浮点误差）就兜底取最后一个分类。例子：4 间房，可预订 2 间占 180°，已预订 1 间占 90°，已入住 1 间占 90°；鼠标角度 200° → 累计 180 没超过，加 90 得 270 超过 → 命中第二类。
      let accumulated = 0;
      let hit = rows[rows.length - 1];
      for (let i = 0; i < rows.length; i++) {
        accumulated += Number(rows[i].value || 0) / total * 360;
        if (angle <= accumulated) { hit = rows[i]; break; }
      }
      // 用 textContent 写入提示文本（纯文本，安全），格式如「可预订 · 2 (50.0%)」；去掉 hidden 显示提示框，再按鼠标位置设置 left/top。
      occupancyTip.textContent = hit.label + ' · ' + hit.value + ' (' + hit.percent + '%)';
      occupancyTip.classList.remove('hidden');
      const x = event.clientX - rect.left + (rect.left - wrapRect.left);
      const y = event.clientY - rect.top + (rect.top - wrapRect.top);
      occupancyTip.style.left = Math.max(4, Math.min(wrapRect.width - occupancyTip.offsetWidth - 4, x + 12)) + 'px';
      occupancyTip.style.top = Math.max(4, Math.min(wrapRect.height - occupancyTip.offsetHeight - 4, y - occupancyTip.offsetHeight - 8)) + 'px';
    });
    // 鼠标离开环图时隐藏提示框，避免提示残留。
    ring.addEventListener('mouseleave', function () { occupancyTip.classList.add('hidden'); });
  }

  // 五个业务面板的切换。
  // 五个业务面板切换：tabs 是顶部五个带 data-admin-tab 的按钮，panels 是五个带 data-admin-panel 的面板（overview 初始可见，其余带 hidden）。
  const tabs = document.querySelectorAll('[data-admin-tab]');
  const panels = document.querySelectorAll('[data-admin-panel]');
  tabs.forEach(function (tab) {
    // 每个标签按钮绑定 click（直接绑定，按钮固定不变）：先把所有按钮重置成未选中的灰色样式，再给当前按钮加主题色选中样式；然后遍历面板，data-admin-panel 等于当前标签值的面板显示（去掉 hidden 加 flex），其余隐藏；激活的面板先移除 lux-fade-in 再强制重排后加回，让淡入动画每次都重新播放。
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
          // 强制重排：移除再添加同一个动画类如果中间不让浏览器重新计算样式，动画不会重新触发；读一次 offsetWidth 就能让它重新开始。
          void panel.offsetWidth;
          panel.classList.add('lux-fade-in');
        }
      });
    });
  });

  // 酒店 / 房型 / 员工 / 优惠共用一个弹窗，靠表单显隐区分实体类型。
  // 实体弹窗：酒店、房型、员工、优惠券四类表单共用一个遮罩容器 #entity-modal，靠显示哪个 form 来区分实体类型。forms 把四种类型映射到各自表单；currentType 记当前打开的类型；editingId 为 null 表示新增，有值表示编辑那条记录的 id。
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

  // 两个小工具：value(id) 读输入框当前值；setValue(id, val) 写值，把 null/undefined 变成空串，避免输入框里显示成 null。表单字段是在提交那一刻才从 DOM 读取的，而不是打开弹窗时缓存。
  function value(id) { return document.getElementById(id).value; }
  function setValue(id, val) { document.getElementById(id).value = val == null ? '' : val; }
  // show(type)：显示弹窗。遍历 forms 的四个键，只显示 key 等于 type 的那个表单（hidden/flex 切换）；标题按「编辑/添加 + 实体名」拼出来，文案都用 LUX.t 从词典取（admin.form.edit/add、admin.entity.hotel/room/staff/promo）；最后去掉弹窗的 hidden 并加 flex 让它居中显示。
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

  // close()：隐藏弹窗并清空 currentType 和 editingId，保证下一次点新增时 editingId 一定是 null、不会被上一次编辑的 id 带偏。
  function close() {
    modal.classList.add('hidden');
    modal.classList.remove('flex');
    currentType = null;
    editingId = null;
  }
  // 关闭按钮 #modal-close 绑定 close()；JSP 里没有点遮罩关闭的逻辑，所以这是唯一关闭方式。
  document.getElementById('modal-close').addEventListener('click', close);

  // 酒店表单分为中英文两组字段，切换语言时同步 required，避免隐藏字段阻止提交。
  // hotelLang(lang)：酒店表单分中文组（#hotel-fields-zh）和英文组（#hotel-fields-en）两套字段，这里切换哪组显示、哪组隐藏，并把两个语言按钮的样式同步成选中/未选中。
  // 为什么还要改 required：中文组四个输入框在 JSP 里带 required，如果切到英文组后中文组只是隐藏但 required 还在，浏览器表单校验会报「请填写此字段」却无法聚焦隐藏输入框导致提交不了；所以按当前语言把中文组四个字段的 required 设为 lang === 'zh'。
  // 老师可能追问：为什么英文组不设 required？——数据库 hotels 表里 hotel_name、city、country、address、description 等英文列是 NOT NULL，但提交时脚本会用中文列回填英文列，所以只强制当前可见的那一组即可。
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
    // 四个必填字段 id 依次是酒店名、城市、国家、地址（中文组）；field.required = (lang === 'zh') 在英文模式把它们关掉，中文模式恢复。
    ['hotel-name-zh', 'hotel-city-zh', 'hotel-country-zh', 'hotel-address-zh'].forEach(function (id) {
      const field = document.getElementById(id);
      if (field) field.required = lang === 'zh';
    });
  }
  // 两个语言切换按钮（data-hotel-lang=zh / en）绑定点击，调用 hotelLang；点击只改前端显示与必填，不发请求。每次打开酒店弹窗都会调用 hotelLang('zh') 回到中文组。
  document.querySelectorAll('[data-hotel-lang]').forEach(function (button) {
    button.addEventListener('click', function () { hotelLang(button.dataset.hotelLang); });
  });

  // openHotel(entity)：打开酒店新增/编辑弹窗。entity 为 null 是新增（各字段空串、默认 5 星）；有值则回填各字段，英文列缺失时用 LUX.data(中文字段) 从词典翻译成英文兜底。填完调用 hotelLang('zh') 重置为中文视图并 show('hotel') 显示弹窗。
  function openHotel(entity) {
    // 记录编辑目标的 id：新增时为 null，提交时据此决定发 POST 还是 PUT。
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

  // openRoom(entity)：打开房型弹窗。新增时各字段给默认值（楼层 1、分类 1、价格 300、容量 2、面积 300、房态 AVAILABLE），所属酒店取下拉框第一个选项的 value（没有选项时给 undefined，setValue 会写成空串）；编辑时用实体值回填。字段 id 与 JSP 表单一一对应，提交时转成数字。
  function openRoom(entity) {
    editingId = entity ? entity.roomId : null;
    setValue('room-hotel-id', entity ? entity.hotelId : (document.querySelector('#room-hotel-id option') || {}).value);
    setValue('room-number', entity ? entity.roomNumber : '');
    setValue('room-floor', entity ? entity.floorNumber : 1);
    setValue('room-category', entity ? entity.categoryId : 1);
    setValue('room-price', entity ? entity.pricePerNight : 300);
    setValue('room-capacity', entity ? entity.capacity : 2);
    setValue('room-size', entity ? entity.roomSize : 300);
    const source = entity ? entity.roomStatusSource : 'AUTO';
    document.getElementById('keep-staff-status').hidden = source !== 'STAFF';
    const mode = source === 'ADMIN' ? entity.roomStatus : (source === 'STAFF' ? 'KEEP' : 'AUTO');
    setValue('room-status', mode);
    document.getElementById('room-status').dataset.initial = mode;
    setValue('room-image', entity ? (entity.image || '') : '');
    show('room');
  }

  // openStaff(entity)：打开员工弹窗。字段：名、姓、邮箱、岗位、薪资、所属酒店；新增时岗位为空（配合 required 让用户必须选）、所属酒店默认取下拉第一项；编辑时回填 assignedHotelId（staff 表的 assigned_hotel 外键）。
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

  // openPromo(entity)：打开优惠券弹窗。字段：标题（同时就是优惠码）、折扣百分比（默认 10）、生效日期、失效日期、状态（默认 ACTIVE）；日期用 input type=date，值是 yyyy-MM-dd 字符串，正好对应后端 PromotionDTO 的 LocalDate。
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
  // entityJson(type, id)：按类型和编号在页面里找隐藏的 JSON 数据块（例如 script[data-entity-json=hotel-3]），JSON.parse 后返回实体对象。这样点编辑时不用再发 GET 请求查详情；找不到节点时返回 null，调用方直接 return。
  function entityJson(type, id) {
    const node = document.querySelector('script[data-entity-json="' + type + '-' + id + '"]');
    return node ? JSON.parse(node.textContent) : null;
  }

  // 所有「新增」按钮（data-add-entity=hotel/room/staff/promo）绑定 click：按类型调用对应的 openXxx(null) 打开空白表单。
  document.querySelectorAll('[data-add-entity]').forEach(function (button) {
    button.addEventListener('click', function () {
      const type = button.dataset.addEntity;
      if (type === 'hotel') openHotel(null);
      else if (type === 'room') openRoom(null);
      else if (type === 'staff') openStaff(null);
      else openPromo(null);
    });
  });

  // 所有「编辑」按钮（data-edit-entity + data-entity-id）绑定 click：先从内联 JSON 数据块取出实体，取不到就忽略；再按类型调用 openXxx(entity) 回填表单。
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

  // submitEntity(path, payload, successKey)：四类表单共用的保存逻辑。path 里带 HTTP 方法和接口路径（例如 { method: 'PUT', url: '/hotels/3' }），payload 是表单数据对象；LUX.api 返回 Promise，成功（2xx）后弹 successKey 对应的成功 toast、关闭弹窗，600 毫秒后再整页刷新——延迟一下让用户看清提示，刷新后 /admin 会重新查库、重画图表和表格。失败时 Promise 会 reject，由调用方的 catch 处理。
  function submitEntity(path, payload, successKey) {
    // LUX.api 会带上 JWT、把 payload 序列化成 JSON 发送，非 2xx 时抛出带服务端 message 的 Error，所以这里 .then 只在成功时执行；.then 返回的 Promise 会继续把成功/失败状态传回 await submitEntity 的地方。
    return LUX.api(path.method, path.url, payload).then(function () {
      LUX.toast(LUX.t(successKey), 'success');
      close();
      setTimeout(function () { window.location.reload(); }, 600);
    });
  }

  // 酒店表单提交：浏览器先执行 HTML5 校验（当前可见的 required 字段、email 格式等），通过后才触发 submit 事件；脚本 preventDefault 阻止默认整页提交，自己拼 payload 发请求。
  // 字段映射：hotel-name→hotelName、hotel-name-zh→hotelNameZh、description/descriptionZh、address/addressZh、city/cityZh、country/countryZh、starRating（parseFloat，空值默认 5）、contactNumber、email、image，对应 HotelDTO 和 hotels 表的英文列与 _zh 列。
  // 失败处理：catch 里统一弹 admin.toast.failed（不展示后端具体 message，这是当前实现）；成功提示按新增/编辑分别用 admin.toast.hotelCreated / hotelUpdated。
  forms.hotel.addEventListener('submit', async function (event) {
    // preventDefault 阻止表单默认提交（否则页面会整页刷新，脚本的异步请求不会执行）；payload 里的值都在此刻用 value(id) 从输入框读取。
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
    // 英文列为空时用中文列回填：hotels 表英文列 NOT NULL，如果用户只在中文组填了内容，英文列会是空串，这里用对应中文字段兜底，保证必填字段非空、不会触发数据库约束错误。
    ['hotelName', 'description', 'address', 'city', 'country'].forEach(function (field) {
      if (!payload[field]) payload[field] = payload[field + 'Zh'] || '';
    });
    try {
      await submitEntity(
        // 接口选择：editingId 为空发 POST /api/hotels（新增，HotelServlet.doPost 返回 201），否则发 PUT /api/hotels/{id}（修改，doPut 返回 200）；两个接口都要求 ADMIN 角色。
        { method: editingId ? 'PUT' : 'POST', url: '/hotels' + (editingId ? '/' + editingId : '') },
        payload,
        editingId ? 'admin.toast.hotelUpdated' : 'admin.toast.hotelCreated');
    } catch (e) {
      LUX.toast(LUX.t('admin.toast.failed'), 'error');
    }
  });

  // 房型表单提交：payload 字段 hotelId、categoryId、roomNumber、floorNumber、capacity、pricePerNight、roomSize、image、roomStatus；其中 hotelId、categoryId、floorNumber、capacity、pricePerNight、roomSize 用 Number 转换，因为后端 RoomDTO 对应的是数字类型。新增 POST /api/rooms，编辑 PUT /api/rooms/{id}；RoomServlet 会校验房态是否在四个枚举值内、酒店是否存在、同一酒店内房间号是否唯一，失败只弹通用 admin.toast.failed。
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
      image: value('room-image')
    };
    // 不提交未改动的房态，防止仅编辑价格时把自动房锁死或覆盖别人刚保存的状态。
    const status = document.getElementById('room-status');
    if (!editingId || status.value !== status.dataset.initial) {
      if (status.value !== 'KEEP') payload.roomStatus = status.value;
    }
    try {
      await submitEntity(
        { method: editingId ? 'PUT' : 'POST', url: '/rooms' + (editingId ? '/' + editingId : '') },
        payload,
        editingId ? 'admin.toast.roomUpdated' : 'admin.toast.roomCreated');
    } catch (e) {
      LUX.toast(LUX.t('admin.toast.failed'), 'error');
    }
  });

  // 员工表单提交：payload 为 firstName、lastName、email、role、salary（Number）、assignedHotelId（Number）；新增 POST /api/staff，编辑 PUT /api/staff/{id}。后端 StaffService 新增时在同一事务里写 staff 表并创建 STAFF 登录账号（初始密码 staff123，BCrypt 存储），邮箱重复会返回 400。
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
      // 员工表单的失败分支比其他三类多显示了后端返回的 e.message（如邮箱已被占用），没有就退回通用文案 admin.toast.failed；其余三类表单 catch 里只弹通用失败提示。
      LUX.toast(e.message || LUX.t('admin.toast.failed'), 'error');
    }
  });

  // 优惠券表单提交：payload 为 title（提交前 toUpperCase 转大写，保证优惠码统一）、discountPercentage（Number）、startDate、endDate（yyyy-MM-dd）、status（ACTIVE/EXPIRED）；新增 POST /api/promotions，编辑 PUT /api/promotions/{id}，PromotionServlet 只允许 ADMIN。如实说明：后端不校验开始日期是否早于结束日期、折扣是否在 0~100、标题是否重复，只依赖表单的 required 和下拉选项；顾客端 verify 时还会额外比较今天是否在起止日期之间。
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

  // deleteConfig：删除按钮按实体类型查配置——path 是接口路径前缀（带尾部斜杠，后面拼实体 id），confirm 是确认框文案 key，done 是成功提示 key。四类分别对应 DELETE /api/hotels/{id}、/api/rooms/{id}、/api/staff/{id}、/api/promotions/{id}。
  const deleteConfig = {
    hotel: { path: '/hotels/', confirm: 'admin.confirm.deleteHotel', done: 'admin.toast.hotelDeleted' },
    room: { path: '/rooms/', confirm: 'admin.confirm.deleteRoom', done: 'admin.toast.roomDeleted' },
    staff: { path: '/staff/', confirm: 'admin.confirm.deleteStaff', done: 'admin.toast.staffRemoved' },
    promo: { path: '/promotions/', confirm: 'admin.confirm.deletePromo', done: 'admin.toast.promoDeleted' }
  };
  // 所有「删除」按钮（data-delete-entity + data-entity-id）绑定 click：先按类型取配置，再 window.confirm 弹浏览器确认框（用户点取消直接 return，不发请求）；确认后发 DELETE 请求，成功弹 done 提示并 600 毫秒后整页刷新；失败弹通用的 admin.toast.deleteFailed。
  document.querySelectorAll('[data-delete-entity]').forEach(function (button) {
    button.addEventListener('click', async function () {
      const type = button.dataset.deleteEntity;
      const config = deleteConfig[type];
      // window.confirm 是浏览器内置的阻塞式确认框，返回 true（确定）或 false（取消）；文案用 LUX.t(config.confirm) 取当前语言。这是防误删的第一道保险。
      if (!window.confirm(LUX.t(config.confirm))) return;
      try {
        // DELETE 请求路径由配置前缀加按钮上的 data-entity-id 拼成，例如点房间 5 的删除按钮发 DELETE /api/rooms/5。后端删除员工会同时删掉对应登录账号；删除酒店或房间时如果还有外键引用（例如酒店下还有房间或员工），数据库会拒绝并最终返回 500，页面只显示通用删除失败提示。
        await LUX.api('DELETE', config.path + button.dataset.entityId);
        LUX.toast(LUX.t(config.done), 'success');
        setTimeout(function () { window.location.reload(); }, 600);
      } catch (e) {
        LUX.toast(LUX.t('admin.toast.deleteFailed'), 'error');
      }
    });
  });
})();
