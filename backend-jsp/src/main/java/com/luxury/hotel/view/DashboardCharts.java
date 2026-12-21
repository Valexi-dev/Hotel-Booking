package com.luxury.hotel.view;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * 管理员概览页的图表数据计算。
 *
 * <p>这里只做纯计算，不依赖 Servlet、数据库和国际化词典：入参是业务层查询出的
 * 原始统计数据，出参是可以直接交给 JSP/EL 渲染的 Map 列表。这样图表刻度、
 * 占比和环形分段规则都能被单元测试直接覆盖。</p>
 *
 * <p>刻度算法与 Recharts 的 getNiceTickValues 保持一致，因此同一份数据在
 * React 对照版和 JSP 页面会得到完全相同的坐标轴。</p>
 */
// 【文件导读】这是管理员控制台概览页（GET /admin）的“图表数据计算器”，只做数学计算，不碰数据库、不碰 Servlet。
// 调用链：ViewServlet.adminDashboard() 先调用 AnalyticsService.getDashboardAnalytics() 拿到原始统计（近 6 个月营收、各房态数量），
// 再把这两个 Map 交给本类的 revenuePoints / revenueAxis / revenueTickMax / occupancyRows / occupancySegments 加工，
// 结果放进 request 属性，由 admin-dashboard.jsp 用 ${msg.json(...)} 嵌进页面里的 JSON 脚本块，
// 最后由浏览器端的 admin-dashboard.js 用 SVG 画出折线图和入住率圆环（不画图，只算坐标与虚线参数）。
// 为什么要单独拆出来：纯函数（同样的输入永远得到同样的输出）不依赖 Web 环境，可以被 DashboardChartsTest 直接单测；
// 同时刻度算法刻意对齐 React 对照版使用的 Recharts 图表库，保证两套界面画出来的坐标轴完全一致。
// 类声明成 final 且构造器私有，表示这是“工具类”：不需要 new，所有方法都是 static，直接用类名调用。
public final class DashboardCharts {

    /** 入住率环图的四种分类配色，顺序与 React 版一致。 */
    // 入住率环图的四种分类配色（深绿、棕金、浅金、灰绿），顺序与 React 对照版一致。
    // public static final：public 让 JSP/测试也能引用，static 表示属于类而不是某个对象，final 表示引用不能再指向别的数组；
    // 分配规则是按分类出现的位置对 4 取模循环使用（见 occupancyRows），所以第 1 类永远深绿、第 4 类永远灰绿。
    public static final String[] OCCUPANCY_COLORS = {"#263D35", "#806645", "#B49A72", "#6B7F73"};

    /** 环形图半径（200 单位 viewBox，内径 60、外径 80，取中线 70）。 */
    // 圆环半径常量，private 表示只在本类内部使用。
    // admin-dashboard.jsp 的 SVG 是 200×200 的 viewBox，圆心 (100,100)，circle 半径 70、线宽 20，
    // 所以内径是 70-10=60、外径是 70+10=80，正好对应 Recharts 环图的 innerRadius 60 / outerRadius 80，取中线 70 来计算弧长。
    private static final double RING_RADIUS = 70;

    // 私有构造器：工具类不需要创建对象，写成 private 后外部无法 new DashboardCharts()，避免被误用；
    // 方法体为空，只是为了阻止编译器自动生成 public 的默认构造器。
    private DashboardCharts() {
    }

    /**
     * 把「月份 → 营收」映射转成折线图数据点，月份名称按当前语言翻译。
     */
    // 把“月份 -> 营收”映射转成折线图数据点列表，每个点是 {month: 翻译后的月份名, revenue: 金额}。
    // 参数 revenueByMonth：AnalyticsService.revenueByMonth() 查出的近 6 个月营收，月份是英文缩写（Jan、Feb...），
    // 用 LinkedHashMap 按时间从早到晚排好；参数 label：翻译函数（UnaryOperator<String>，接收一个字符串返回一个字符串），
    // ViewServlet 传的是 msg::data 方法引用，中文界面下会把 "Jan" 换成词典里的中文月份。
    // 返回：ArrayList 里装 LinkedHashMap，保持输入顺序；输入为 null 或空时返回空列表，前端脚本看到空数组就不画线。
    // 金额为 null 时替换成 BigDecimal.ZERO，避免前端拿到 null 计算出 NaN。
    public static List<Map<String, Object>> revenuePoints(Map<String, BigDecimal> revenueByMonth,
                                                          UnaryOperator<String> label) {
        List<Map<String, Object>> points = new ArrayList<>();
        if (revenueByMonth == null || revenueByMonth.isEmpty()) {
            return points;
        }
        for (Map.Entry<String, BigDecimal> entry : revenueByMonth.entrySet()) {
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("month", label.apply(entry.getKey()));
            point.put("revenue", entry.getValue() == null ? BigDecimal.ZERO : entry.getValue());
            points.add(point);
        }
        return points;
    }

    /**
     * 纵轴刻度，按自上而下的顺序返回，方便 SVG 直接绘制。
     */
    // 生成折线图纵轴刻度行，每行是 {value: 数值, label: 显示文本}。
    // 刻度先由 revenueTicks 从小到大算出来，这里再倒序输出，所以列表第 0 行是最大值、最后一行是 0。
    // 为什么倒序：浏览器里的 SVG 坐标系原点在左上角、y 向下增大，从上往下画网格线时先画最大值更直观，
    // admin-dashboard.js 的 yOf(value) 会把数值换算成像素高度，value 越大 y 越小（越靠上）。
    public static List<Map<String, Object>> revenueAxis(Map<String, BigDecimal> revenueByMonth) {
        List<Double> ticks = revenueTicks(revenueByMonth);
        List<Map<String, Object>> axis = new ArrayList<>();
        // 倒着遍历刻度：i 从最后一个（最大值）走到第 0 个（最小值），所以 axis 列表第一行就是最上面的刻度。
        // 页面效果：纵轴从上到下依次显示 6000、4500、3000、1500、0。
        for (int i = ticks.size() - 1; i >= 0; i--) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("value", ticks.get(i));
            row.put("label", formatTick(ticks.get(i)));
            axis.add(row);
        }
        return axis;
    }

    /** 纵轴上界，用于把营收值换算成像素高度。 */
    // 返回纵轴的最大刻度值，页面把它写进 #revenue-chart 的 data-tick-max 属性。
    // 前端脚本用这个上界把每个月的营收换算成像素高度：y = 顶部 + 绘图高度 × (1 - 营收 / 上界)。
    // 如果刻度列表意外为空就返回 1，保证前端做除法时分母不为 0。
    public static double revenueTickMax(Map<String, BigDecimal> revenueByMonth) {
        List<Double> ticks = revenueTicks(revenueByMonth);
        return ticks.isEmpty() ? 1 : ticks.get(ticks.size() - 1);
    }

    /** 从 0 到数据最大值生成 5 个整齐刻度；没有数据时退回 0~1000。 */
    // 根据营收数据算出 5 个整齐刻度：先找出所有月份里最大的营收值（忽略 null），再交给 niceTicks 生成。
    // 如果最大营收小于等于 0（没有支付记录或全为 0），就把上界当作 1000 兜底，这样纵轴是 0、250、500、750、1000，
    // 页面不会因为没数据就画出一条扁平的轴线。
    // 举例：Jan=1200、Feb=4500 时最大是 4500，最终刻度是 0、1500、3000、4500、6000。
    public static List<Double> revenueTicks(Map<String, BigDecimal> revenueByMonth) {
        double max = 0;
        if (revenueByMonth != null) {
            for (BigDecimal value : revenueByMonth.values()) {
                if (value != null) {
                    max = Math.max(max, value.doubleValue());
                }
            }
        }
        if (max <= 0) {
            max = 1000;
        }
        return niceTicks(max, 5);
    }

    /**
     * 生成「好看」的刻度序列，行为与 Recharts 的 getNiceTickValues 一致。
     *
     * @param max       数据上界
     * @param tickCount 期望的刻度数量
     */
    // 生成“好看”的等距刻度序列，算法与 Recharts 的 getNiceTickValues 对齐。
    // 参数 max：数据上界；tickCount：期望刻度个数（本系统固定传 5，即 4 个间隔）。
    // 返回：从小到大排列的 Double 列表，长度等于 tickCount；max <= 0 时只返回一个 0。
    // 步骤：先用 niceStep(max/(tickCount-1), 0) 估一个步长，再计算“从 0 到覆盖 max 需要多少个步长 + 1”得到刻度数量 scaleCount；
    // 如果刻度太多（超过 tickCount）就把步长再放大一档（correction 加 1）重算；
    // 如果刻度不够（少于 tickCount）就把最后一个刻度继续往上加步长，凑够 tickCount 个。
    // 举例：max=6000 时步长 1500，刻度 0/1500/3000/4500/6000；max=3000 时步长 750，刻度 0/750/1500/2250/3000。
    // 1e-9 的作用：6000/1500 在浮点数里可能算成 4.0000000001，直接向上取整会多出一个刻度，减一个极小量避免这种误判。
    public static List<Double> niceTicks(double max, int tickCount) {
        List<Double> ticks = new ArrayList<>();
        if (max <= 0) {
            ticks.add(0d);
            return ticks;
        }
        // correction 是“步长放大档数”：初始 0 表示用第一档步长；只有刻度数量超过期望值时才 ++correction 再算一次。
        int correction = 0;
        double step = niceStep(max / (tickCount - 1), correction);
        // 循环调整：每次算出当前步长下“从 0 覆盖到 max 需要几个刻度”，直到刻度数量不多于 tickCount 就跳出。
        // 因为 correction 每轮只增不减、步长越来越大，刻度数必然下降，所以循环一定会结束。
        while (true) {
            double up = Math.ceil(max / step - 1e-9);
            double scaleCount = up + 1;
            // 刻度太密（例如算出 6 个刻度，但只想要 5 个）：把步长再放大一档，continue 重新计算。
            // 这是 niceTicks 里唯一的“重试”分支，也是 correction 参数存在的意义。
            if (scaleCount > tickCount) {
                // 刻度太密时逐步放大步长，直到数量不超过期望值。
                step = niceStep(max / (tickCount - 1), ++correction);
                continue;
            }
            // 刻度不够（例如只覆盖到 4 个刻度）：把最后一个刻度继续往上加步长，凑满 tickCount 个。
            // 页面效果：纵轴顶部刻度（如 6000）可能比真实最大营收（4500）略高，这是为了刻度整齐而留的余量。
            if (scaleCount < tickCount) {
                up += tickCount - scaleCount;
            }
            // 从 0 开始按步长逐个生成刻度：0、step、2×step……，每个值都用 round1 保留一位小数，
            // 避免 0.1+0.2 这类浮点误差让标签出现 0.30000000000000004。
            for (int i = 0; i <= (int) Math.round(up); i++) {
                ticks.add(round1(step * i));
            }
            return ticks;
        }
    }

    /** 把粗略步长对齐到 1/2/5 × 10^n 这类易读的数值。 */
    // 把一个粗略步长（如 max/4 = 1500）对齐到“整齐好读”的步长（类似 1、2、5 乘以 10 的幂）。
    // 步骤：digitCount = floor(log10(rough)) + 1 表示整数位数（1500 是 4 位）；digitValue = 10^digitCount（10000）；
    // ratio = rough / digitValue（0.15）；scale 在多位数字时取 0.05、只有 1 位时取 0.1；
    // 结果是 (ceil(ratio/scale) + correction) × scale × digitValue：1500 得到 3×0.05×10000=1500，750 得到 15×0.05×1000=750。
    // correction 是“档位修正量”，只有 niceTicks 发现刻度太密时才加 1，使步长变大一档；rough <= 0 时兜底返回 1。
    public static double niceStep(double rough, int correction) {
        if (rough <= 0) {
            return 1;
        }
        // 求 rough 的整数位数：例如 1500 的 log10≈3.176，向下取整得 3，再 +1 得 4 位；digitValue=10^4=10000。
        // 这样 ratio = rough/digitValue 落在 0.1~0.999 之间，再按 0.05（或 0.1）的格子向上取整，
        // 就能得到 1500、750、250 这类“整齐”的步长。
        int digitCount = (int) Math.floor(Math.log10(Math.abs(rough))) + 1;
        double digitValue = Math.pow(10, digitCount);
        double ratio = rough / digitValue;
        double scale = digitCount != 1 ? 0.05 : 0.1;
        return (Math.ceil(ratio / scale) + correction) * scale * digitValue;
    }

    /** 整数刻度不带小数点，其余去掉末尾多余的 0。 */
    // 把刻度数值格式化成纵轴标签文本。
    // 如果数值本身是整数（和四舍五入后的整数差距小于 1e-9），转成 long 再输出，所以 1500.0 显示为 "1500" 而不是 "1500.0"；
    // 否则用 BigDecimal 去掉末尾多余的 0 并用 toPlainString 输出，避免出现 1E+3 这类科学计数法；例如 750.5 显示为 "750.5"。
    public static String formatTick(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-9) {
            return String.valueOf((long) Math.rint(value));
        }
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    /**
     * 入住率分类明细：数量、百分比和颜色，供环图、图例和悬浮提示共用。
     */
    // 把“房态 -> 房间数量”映射整理成入住率明细行，供图例、悬浮提示和圆环分段共用。
    // 参数 occupancyRates：AnalyticsService.occupancyRates() 用 SQL「GROUP BY room_status」统计的结果，
    // 键是 rooms.room_status 的四个枚举值 AVAILABLE / BOOKED / OCCUPIED / MAINTENANCE；label 是翻译函数（ViewServlet 传 msg::data）。
    // 返回：每行包含 key（原始枚举）、label（可预订/已预订等中文）、value（数量）、percent（百分比，一位小数）、color（配色）；
    // percent 的算法是 Math.round(value × 1000.0 / total) / 10.0：先乘 1000 除总数四舍五入取整，再除 10 保留一位小数；
    // 例如总数 4、某类 2 间：2×1000/4=500，再 /10 得 50.0；总数为 0 时百分比直接给 0，避免除以 0。
    // 注意：本方法保留输入 Map 的迭代顺序并按位置循环分配颜色；生产数据来自 HashMap，实际顺序由哈希决定，
    // 测试里用 LinkedHashMap 把顺序固定下来；中文界面下四种颜色的对应关系以页面图例为准。
    public static List<Map<String, Object>> occupancyRows(Map<String, Long> occupancyRates,
                                                          UnaryOperator<String> label) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (occupancyRates == null) {
            return rows;
        }
        // 第一遍遍历先求出所有分类的房间总数，作为后面计算百分比的除数。
        long total = 0;
        for (Long value : occupancyRates.values()) {
            total += value == null ? 0 : value;
        }
        // 保持 Map 的迭代顺序，颜色按位置分配，与 React 图表的渲染顺序一致。
        int index = 0;
        for (Map.Entry<String, Long> entry : occupancyRates.entrySet()) {
            long value = entry.getValue() == null ? 0 : entry.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("key", entry.getKey());
            row.put("label", label.apply(entry.getKey()));
            row.put("value", value);
            // 百分比保留一位小数：value×1000/total 四舍五入后是“千分比整数”，再除 10 得到百分数（如 500→50.0）。
            // 页面效果：悬浮提示里显示「可预订 · 2 (50.0%)」。
            row.put("percent", total == 0 ? 0 : Math.round(value * 1000.0 / total) / 10.0);
            row.put("color", OCCUPANCY_COLORS[index % OCCUPANCY_COLORS.length]);
            rows.add(row);
            index++;
        }
        return rows;
    }

    /**
     * 把明细行换算成 SVG 圆环的虚线参数。
     *
     * <p>半径 70、线宽 20 对应 Recharts 环图的内径 60 / 外径 80；每段留 5°
     * 缺口，模拟原图的 paddingAngle。dashoffset 为负值，让分段沿顺时针排列。</p>
     */
    // 把入住率明细行换算成 SVG 圆环每段圆弧的虚线参数：每段是 {color, dash, offset}。
    // 原理：admin-dashboard.jsp 里每段都是一个完整的 circle，靠 stroke-dasharray 把圆周切成“实线长度 + 空白长度”，
    // 再用 stroke-dashoffset 把这段实线沿圆周顺时针挪到它该在的起点，于是多段拼起来就是环形图。
    // 关键数字：圆周长 circumference = 2π×70 ≈ 439.8；每段之间留 5 度缺口 gap = 圆周长×5/360 ≈ 6.1，模拟 Recharts 的 paddingAngle；
    // 每段弧长 arc = 圆周长 × 本类数量 / 总数，实线长度 length = max(0, arc - gap)；
    // cursor 记录前面所有段累计占用的弧长，当前段的 offset 写成 -cursor（负值表示沿绘制方向向前偏移），所以第二段紧接第一段结尾。
    // 数量为 0 的分类直接跳过（不生成弧段），避免画出长度为 0 的碎片；所有分类都为 0 或列表为空时返回空列表。
    // 举例：两类各 1 间时，弧长各约 219.9，扣掉缺口后实线约 213.8，第一段 offset 0.0，第二段 offset -219.9。
    public static List<Map<String, Object>> occupancySegments(List<Map<String, Object>> rows) {
        List<Map<String, Object>> segments = new ArrayList<>();
        if (rows == null || rows.isEmpty()) {
            return segments;
        }
        // 这里同样先求总数：只有总数为正才继续算圆环，否则所有分类都是 0，画不出任何弧段。
        long total = 0;
        for (Map<String, Object> row : rows) {
            total += ((Number) row.get("value")).longValue();
        }
        if (total <= 0) {
            return segments;
        }
        // 圆周长 = 2πr ≈ 439.8；5 度对应的弧长 gap ≈ 6.1，就是每段圆弧之间的空隙宽度。
        double circumference = 2 * Math.PI * RING_RADIUS;
        double gap = circumference * 5.0 / 360.0;
        double cursor = 0;
        for (Map<String, Object> row : rows) {
            long value = ((Number) row.get("value")).longValue();
            // 数量为 0 的分类不画弧段（但它在 occupancy 明细里仍然存在，图例照常显示）。
            if (value <= 0) {
                continue;
            }
            // 本段弧长 = 圆周长 × 本类数量 / 总数；实线长度再扣掉一个缺口 gap，所以多段拼起来不会首尾相连。
            // cursor 累加的是未扣缺口的弧长，保证下一段起点正好落在上一段原本的终点位置。
            double arc = circumference * value / (double) total;
            double length = Math.max(0, arc - gap);
            Map<String, Object> segment = new LinkedHashMap<>();
            segment.put("color", row.get("color"));
            segment.put("dash", round1(length) + " " + round1(circumference - length));
            segment.put("offset", round1(-cursor));
            segments.add(segment);
            cursor += arc;
        }
        return segments;
    }

    /** 保留一位小数，避免 JSP 输出过长的小数串。 */
    // 四舍五入保留一位小数：先乘 10 取整再除以 10。
    // 没有写 public 也没有写 private，是“包级可见”，同包的测试类可以直接调用；
    // 用途：dash、offset 这些值会拼成字符串写进 SVG 属性，如果保留一长串小数（如 213.80000000000004）既难看又浪费页面体积。
    static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
